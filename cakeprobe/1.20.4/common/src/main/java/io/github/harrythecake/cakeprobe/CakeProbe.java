package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonObject;
import io.github.harrythecake.cakeprobe.nbt.Nbt;
import io.github.harrythecake.cakeprobe.nbt.Snbt;
import io.github.harrythecake.cakeprobe.platform.Services;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * CakeProbe's state and the item capture pipeline (client thread only, except the background writer).
 * <p>
 * One item: the cache {@code (item id, tag)} → hash answers for a stack seen before, so it only counts a sighting;
 * otherwise {@code stack.save} → {@link NbtConvert} → {@link Redactor} → {@link ItemProbe#hash}; a new hash also gets
 * the summary, the {@link ModelInfo resolved model} and the context, and is queued in the {@link CaptureStore}.
 */
public final class CakeProbe {
	public static final String MOD_ID = "cakeprobe";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);
	private static final int CACHE_SIZE = 4096;

	private static ProbeConfig config = new ProbeConfig();
	private static final RateLimit RATE = new RateLimit(2000);
	private static @Nullable CaptureStore store;
	private static final BackgroundWriter WRITER = new BackgroundWriter(() -> store);
	private static volatile boolean recording;
	private static int newThisRecording;
	/** Full reads (stack.save + redaction + hash) this session: the self-test checks this stays still while idle. */
	private static long converted;
	private static Redactor redactor = Redactor.NONE;
	private static final Map<CacheKey, String> CACHE = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<CacheKey, String> eldest) {
			return size() > CACHE_SIZE;
		}
	};

	/** The last container (not the player's inventory): its non-player slots, kept for {@code item container}. */
	private static int lastContainerId = -1;
	private static @Nullable String lastContainerTitle;
	private static final TreeMap<Integer, ItemStack> LAST_CONTAINER = new TreeMap<>();

	private record CacheKey(ResourceLocation id, @Nullable CompoundTag tag) {
	}

	/** Where a capture happened, beyond the source (all optional). */
	public record Where(@Nullable String container, @Nullable String entity, @Nullable String slot) {
		public static final Where NONE = new Where(null, null, null);
	}

	/** The answer of a press: how many stacks were looked at, how many were new. */
	public record Result(int total, int fresh, @Nullable Component problem) {
	}

	private CakeProbe() {
	}

	// ---- set-up ----

	public static void init() {
		loadConfig();
	}

	public static void loadConfig() {
		config = ProbeConfig.load(Services.PLATFORM.configDir().resolve(MOD_ID).resolve("config.json"));
		RATE.setLimit(config.rateLimitPerMinute);
		WRITER.start(config.flushSeconds);
	}

	public static ProbeConfig config() {
		return config;
	}

	/** {@code <game>/cakeseries/cakeprobe} (Cakedition ADR 0026; {@code <game>/cakeprobe} before, moved once). */
	public static Path dataRoot() {
		return CakeSeriesDir.of(Services.PLATFORM.gameDir(), MOD_ID, LOG::info);
	}

	/** The server key of the current connection, or null outside a world (same rule as CakeMap). */
	public static @Nullable String serverKey(Minecraft mc) {
		IntegratedServer sp = mc.getSingleplayerServer();
		if (sp != null) {
			Path folder = sp.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
			return ServerKeys.singleplayer(folder == null ? "world" : folder.toString());
		}
		ServerData info = mc.getCurrentServer();
		if (info != null) {
			return ServerKeys.server(info.ip);
		}
		return mc.level == null ? null : "mp_unknown";
	}

	/** This connection's store, opened (and loaded) on first use. */
	public static @Nullable CaptureStore store(Minecraft mc) {
		String key = serverKey(mc);
		if (key == null) {
			return null;
		}
		CaptureStore s = store;
		if (s == null || !s.serverKey().equals(key)) {
			if (s != null) {
				CaptureStore old = s;
				WRITER.submit(old::compact);
			}
			s = new CaptureStore(dataRoot().resolve(key), key);
			s.load();
			store = s;
			CACHE.clear();
		}
		return s;
	}

	public static @Nullable CaptureStore currentStore() {
		return store;
	}

	public static void onJoin(Minecraft mc) {
		store(mc);
	}

	/** Leaving a world or server: recording stops, the store is compacted on the writer thread and closed. */
	public static void onLeave() {
		recording = false;
		CaptureStore s = store;
		store = null;
		if (s != null) {
			WRITER.submit(s::compact);
		}
		CACHE.clear();
		LAST_CONTAINER.clear();
		lastContainerId = -1;
		lastContainerTitle = null;
		redactor = Redactor.NONE;
	}

	/** Quitting the game: like leaving, but waits for the writer (at most 5 s). */
	public static void onStop() {
		onLeave();
		WRITER.await(5000);
	}

	/** Waits until the writer has written everything queued so far (the self-test). */
	public static void flushNow() {
		CaptureStore s = store;
		if (s != null) {
			WRITER.submit(() -> s.flush(true));
		}
		WRITER.await(5000);
	}

	public static long converted() {
		return converted;
	}

	/** Self-test only: closes this connection's store, deletes its folder and opens it again empty. */
	public static void resetStoreForSelfTest(Minecraft mc) throws java.io.IOException {
		String key = serverKey(mc);
		onLeave();
		WRITER.await(5000);
		Path dir = dataRoot().resolve(key);
		if (java.nio.file.Files.exists(dir)) {
			try (var walk = java.nio.file.Files.walk(dir)) {
				for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
					java.nio.file.Files.delete(p);
				}
			}
		}
		converted = 0;
		store(mc);
	}

	public static boolean recording() {
		return recording;
	}

	// ---- recording ----

	public static Component startRecording(Minecraft mc) {
		CaptureStore s = store(mc);
		if (s == null) {
			return Component.translatable("cakeprobe.capture.noworld");
		}
		if (recording) {
			return Component.translatable("cakeprobe.record.already");
		}
		RATE.reset();
		newThisRecording = 0;
		recording = true;
		LOG.info("CakeProbe: recording on {}", s.serverKey());
		return Component.translatable("cakeprobe.record.started", s.serverKey());
	}

	public static Component stopRecording() {
		if (!recording) {
			return Component.translatable("cakeprobe.record.notrecording");
		}
		recording = false;
		CaptureStore s = store;
		if (s != null) {
			WRITER.submit(s::compact);
		}
		LOG.info("CakeProbe: recording stopped, {} new", newThisRecording);
		return Component.translatable("cakeprobe.record.stopped", newThisRecording);
	}

	public static Component toggleRecording(Minecraft mc) {
		return recording ? stopRecording() : startRecording(mc);
	}

	public static Component status(Minecraft mc) {
		CaptureStore s = store(mc);
		Component state = Component.translatable(recording ? "cakeprobe.state.on" : "cakeprobe.state.off");
		if (s == null) {
			return Component.translatable("cakeprobe.capture.noworld");
		}
		return Component.translatable("cakeprobe.record.status", state, s.serverKey(), s.count(Kind.ITEM), s.sightings(Kind.ITEM));
	}

	static void pauseForRate(Minecraft mc) {
		recording = false;
		LOG.warn("CakeProbe: more than {} new items in a minute; recording paused", config.rateLimitPerMinute);
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.translatable("cakeprobe.record.paused", config.rateLimitPerMinute)
					.withStyle(ChatFormatting.RED));
		}
	}

	// ---- presses ----

	public static Result captureHand(Minecraft mc) {
		Player p = mc.player;
		if (p == null) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.noworld"));
		}
		return press(mc, List.of(p.getMainHandItem()), Source.HAND, Where.NONE);
	}

	public static Result captureInventory(Minecraft mc) {
		Player p = mc.player;
		if (p == null) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.noworld"));
		}
		Inventory inv = p.getInventory();
		List<ItemStack> stacks = new ArrayList<>();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			stacks.add(inv.getItem(i));
		}
		return press(mc, stacks, Source.INVENTORY, Where.NONE);
	}

	/** The open container screen's own slots, else the last container seen since joining. */
	public static Result captureContainer(Minecraft mc) {
		if (mc.player == null) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.noworld"));
		}
		if (mc.screen instanceof AbstractContainerScreen<?> screen) {
			AbstractContainerMenu menu = screen.getMenu();
			List<ItemStack> stacks = new ArrayList<>();
			for (Slot slot : menu.slots) {
				if (!(slot.container instanceof Inventory)) {
					stacks.add(slot.getItem());
				}
			}
			if (stacks.isEmpty()) {
				return captureInventory(mc);  // the player's own inventory screen
			}
			return press(mc, stacks, Source.CONTAINER, new Where(screen.getTitle().getString(), null, null));
		}
		if (lastContainerId < 0 || LAST_CONTAINER.isEmpty()) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.nocontainer"));
		}
		return press(mc, new ArrayList<>(LAST_CONTAINER.values()), Source.CONTAINER, new Where(lastContainerTitle, null, null));
	}

	public static Result captureHovered(Minecraft mc, @Nullable Slot slot, @Nullable String title) {
		if (slot == null || !slot.hasItem()) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.nothing"));
		}
		return press(mc, List.of(slot.getItem()), Source.HOVERED, new Where(title, null, null));
	}

	private static Result press(Minecraft mc, List<ItemStack> stacks, Source source, Where where) {
		if (store(mc) == null) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.noworld"));
		}
		int total = 0;
		int fresh = 0;
		for (ItemStack s : stacks) {
			int r = capture(mc, s, source, where);
			if (r >= 0) {
				total++;
				fresh += r;
			}
		}
		if (total == 0) {
			return new Result(0, 0, Component.translatable("cakeprobe.capture.nothing"));
		}
		CaptureStore s = store;
		if (s != null) {
			WRITER.submit(() -> s.flush(false));  // so the file exists when the chat line is clicked
		}
		return new Result(total, fresh, null);
	}

	/** The chat line for a press: counts + a click that opens items.jsonl. */
	public static Component message(Result r) {
		if (r.problem() != null) {
			return r.problem();
		}
		CaptureStore s = store;
		String file = Kind.ITEM.fileName();
		MutableComponent name = Component.literal(file).withStyle(ChatFormatting.UNDERLINE, ChatFormatting.AQUA);
		if (s != null) {
			String path = s.file(Kind.ITEM).toAbsolutePath().toString();
			name = name.withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, path))
					.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("cakeprobe.capture.open"))));
		}
		return Component.translatable("cakeprobe.capture.done", r.total(), r.fresh(), name);
	}

	public static void openFolder(Minecraft mc) {
		CaptureStore s = store(mc);
		Path dir = s == null ? dataRoot() : s.dir();
		dir.toFile().mkdirs();
		Util.getPlatform().openFile(dir.toFile());
	}

	// ---- the pipeline ----

	/**
	 * One stack: 1 = new capture, 0 = known (a sighting counted), -1 = nothing captured (empty, no world, or recording
	 * just paused by the rate limit).
	 */
	public static int capture(Minecraft mc, ItemStack stack, Source source, Where where) {
		if (stack == null || stack.isEmpty()) {
			return -1;
		}
		CaptureStore s = store(mc);
		if (s == null) {
			return -1;
		}
		refreshRedactor(mc);
		long now = System.currentTimeMillis();
		ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		CompoundTag tag = stack.getTag();
		String hash = CACHE.get(new CacheKey(id, tag));
		if (hash != null && s.bump(Kind.ITEM, hash, now)) {
			return 0;
		}
		converted++;
		Nbt.Compound red = (Nbt.Compound) redactor.nbt(NbtConvert.of(stack.save(new CompoundTag())));
		hash = ItemProbe.hash(red);
		CACHE.put(new CacheKey(id, tag == null ? null : tag.copy()), hash);
		if (s.bump(Kind.ITEM, hash, now)) {
			return 0;
		}
		if (source.recorded() && recording && !RATE.allow(now)) {
			pauseForRate(mc);
			return -1;
		}
		JsonObject summary = ItemProbe.summary(red);
		summary.add("model", ModelInfo.of(mc, stack));
		s.offer(new Capture(Kind.ITEM, hash, source, now, now, 1, summary, context(mc, s, where, now), Snbt.write(red)));
		if (recording) {
			newThisRecording++;
		}
		return 1;
	}

	private static JsonObject context(Minecraft mc, CaptureStore s, Where where, long now) {
		JsonObject c = new JsonObject();
		c.addProperty("server", s.serverKey());
		String dim = mc.level == null ? null : mc.level.dimension().location().toString();
		String shard = Umm.shard();
		if (shard == null && dim != null) {
			shard = dim.substring(dim.indexOf(':') + 1);
		}
		if (shard != null) {
			c.addProperty("shard", shard);
		}
		if (dim != null) {
			c.addProperty("dimension", dim);
		}
		if (where.container() != null) {
			c.addProperty("container", redactor.text(where.container()));
		}
		if (where.entity() != null) {
			c.addProperty("entity", where.entity());
		}
		if (where.slot() != null) {
			c.addProperty("slot", where.slot());
		}
		c.addProperty("time", Capture.time(now));
		return c;
	}

	/** The redactor knows the own name and every name in the tab list and the world; rebuilt only when they change. */
	private static void refreshRedactor(Minecraft mc) {
		String own = mc.getUser().getName();
		List<String> others = new ArrayList<>();
		if (mc.getConnection() != null) {
			for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
				others.add(info.getProfile().getName());
			}
		}
		if (mc.level != null) {
			for (Player p : mc.level.players()) {
				others.add(p.getGameProfile().getName());
			}
		}
		if (!redactor.sameNames(own, others)) {
			redactor = new Redactor(own, others);
			CACHE.clear();  // the same stack may redact differently now
		}
	}

	// ---- container memory (kept also while not recording, for item container from chat) ----

	static void rememberContainer(Minecraft mc, int containerId, List<ItemStack> items) {
		if (containerId == 0 || mc.player == null) {
			return;
		}
		LAST_CONTAINER.clear();
		lastContainerId = containerId;
		AbstractContainerMenu menu = mc.player.containerMenu;
		if (menu != null && menu.containerId == containerId) {
			for (int i = 0; i < menu.slots.size() && i < items.size(); i++) {
				if (!(menu.slots.get(i).container instanceof Inventory)) {
					LAST_CONTAINER.put(i, items.get(i).copy());
				}
			}
		} else {
			for (int i = 0; i < items.size(); i++) {
				LAST_CONTAINER.put(i, items.get(i).copy());
			}
		}
		lastContainerTitle = mc.screen instanceof AbstractContainerScreen<?> scr && scr.getMenu().containerId == containerId
				? scr.getTitle().getString() : null;
	}

	static void rememberSlot(int containerId, int slot, ItemStack stack) {
		if (containerId == lastContainerId && LAST_CONTAINER.containsKey(slot)) {
			LAST_CONTAINER.put(slot, stack.copy());
		}
	}

	/** True when this menu slot belongs to the player's inventory (for a container packet's source). */
	static boolean playerSlot(Minecraft mc, int containerId, int slot) {
		if (containerId == 0) {
			return true;
		}
		AbstractContainerMenu menu = mc.player == null ? null : mc.player.containerMenu;
		return menu != null && menu.containerId == containerId && slot >= 0 && slot < menu.slots.size()
				&& menu.slots.get(slot).container instanceof Inventory;
	}

	static @Nullable String lastContainerTitle() {
		return lastContainerTitle;
	}

	public static int rememberedContainerSize() {
		return LAST_CONTAINER.size();
	}
}
