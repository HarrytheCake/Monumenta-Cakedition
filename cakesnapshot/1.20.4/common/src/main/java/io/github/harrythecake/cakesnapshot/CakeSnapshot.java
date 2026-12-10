package io.github.harrythecake.cakesnapshot;

import io.github.harrythecake.cakesnapshot.platform.Services;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * CakeSnapshot's client state: settings, groups, this server's snapshots, what is live, the shown group, pick
 * mode, and capturing snapshots of the live screen. Everything here only reads and draws; the only code that
 * sends anything to the server is {@link Navigator} (one switch per press, ADR 0012).
 */
public final class CakeSnapshot {
	public static final String MOD_ID = "cakesnapshot";
	static final Logger LOG = LoggerFactory.getLogger("CakeSnapshot");

	/** A box CakeSnapshot opened: where it is, so its tile is hidden while it is live and its snapshot kept fresh. */
	record BoxRef(Member.Parent parent, int slot) {
	}

	static Settings settings = new Settings();
	static Groups groups = new Groups();
	static Snapshots snapshots = new Snapshots();
	static Path snapshotFile;
	static int ticks;

	static String lastCommand;
	static int lastCommandTick = -100000;

	/** The live container: its id, the command that opened it (normalised, lower case) or null, the box it is. */
	static int liveContainerId = -1;
	static String liveCommand;
	static String liveCommandTyped;
	static BoxRef liveBox;

	static int shownGroup = -1;
	static int page;
	static boolean pickMode;
	static Group pickGroup;
	static int pickIndex = -1;

	static Component message;
	static int messageUntil;

	static final Navigator NAV = new Navigator();

	private CakeSnapshot() {
	}

	static Path configDir() {
		return Services.PLATFORM.configDir().resolve(MOD_ID);
	}

	public static void load() {
		settings = Settings.load(configDir().resolve("config.json5"));
		groups = Groups.load(configDir().resolve("groups.json5"));
		if (shownGroup >= groups.groups.size()) {
			shownGroup = -1;
		}
	}

	static void saveGroups() {
		groups.save(configDir().resolve("groups.json5"));
	}

	public static void onJoin(String server) {
		Minecraft mc = Minecraft.getInstance();
		snapshotFile = CakeSeriesDir.of(mc.gameDirectory.toPath(), MOD_ID, LOG::info).resolve(Snapshots.folderName(server)).resolve("snapshots.json");
		snapshots = Snapshots.load(snapshotFile);
	}

	public static void onLeave() {
		saveSnapshots();
		snapshots = new Snapshots();
		snapshotFile = null;
		shownGroup = -1;
		pickMode = false;
		liveContainerId = -1;
		liveBox = null;
		liveCommand = null;
		NAV.cancel();
	}

	static void saveSnapshots() {
		if (snapshotFile != null) {
			snapshots.saveIfChanged(snapshotFile);
		}
	}

	public static void clearSnapshots() {
		snapshots.clear();
		saveSnapshots();
	}

	/** The player sent a command (watched only, never changed). */
	public static void noteCommand(String command) {
		lastCommand = Member.normaliseCommand(command);
		lastCommandTick = ticks;
	}

	static void say(Component c) {
		message = c;
		messageUntil = ticks + 80;
	}

	/** Container screens the group view is drawn on (the creative inventory isn't one). */
	public static boolean hosts(Screen s) {
		return s instanceof AbstractContainerScreen<?> && !(s instanceof CreativeModeInventoryScreen);
	}

	static boolean isEnderChest(AbstractContainerScreen<?> s) {
		if (!(s.getMenu() instanceof ChestMenu)) {
			return false;
		}
		Component t = s.getTitle();
		if (t.getContents() instanceof TranslatableContents tc && tc.getKey().equals("container.enderchest")) {
			return true;
		}
		String plain = t.getString();
		return settings.enderChestTitles.stream().anyMatch(x -> x != null && x.equalsIgnoreCase(plain));
	}

	static Planner.Live live(Screen s) {
		if (s == null) {
			return Planner.Live.NONE;
		}
		if (s instanceof InventoryScreen) {
			return Planner.Live.INVENTORY;
		}
		if (!(s instanceof AbstractContainerScreen<?> cs) || s instanceof CreativeModeInventoryScreen) {
			return Planner.Live.NONE;
		}
		if (isEnderChest(cs)) {
			return Planner.Live.ENDER_CHEST;
		}
		if (cs.getMenu() instanceof ShulkerBoxMenu || liveBox != null) {
			return Planner.Live.SHULKER;
		}
		return liveCommand != null ? Planner.Live.COMMAND : Planner.Live.OTHER;
	}

	/** A host screen was set up: a new container (not just a resize) gets its command / trigger worked out. */
	public static void onScreenInit(Screen screen) {
		if (!(screen instanceof AbstractContainerScreen<?> cs)) {
			return;
		}
		int id = cs.getMenu().containerId;
		if (id == liveContainerId && !(screen instanceof InventoryScreen)) {
			return; // a resize of the same screen
		}
		liveContainerId = screen instanceof InventoryScreen ? -1 : id;
		liveBox = null; // the navigator sets it again when this is the box it opened
		liveCommand = null;
		liveCommandTyped = null;
		if (!(screen instanceof InventoryScreen) && !isEnderChest(cs) && !(cs.getMenu() instanceof ShulkerBoxMenu)) {
			String title = cs.getTitle().getString();
			if (lastCommand != null && ticks - lastCommandTick <= settings.commandWindowTicks) {
				liveCommandTyped = lastCommand;
				liveCommand = lastCommand.toLowerCase(Locale.ROOT);
				lastCommand = null;
			} else {
				for (Group g : groups.groups) {
					for (Member m : g.members) {
						if (m.kind == Member.Kind.COMMAND && m.title != null && m.title.equals(title)) {
							liveCommandTyped = m.command;
							liveCommand = Member.normaliseCommand(m.command).toLowerCase(Locale.ROOT);
						}
					}
				}
			}
		}
		page = 0;
		if (shownGroup < 0 && !NAV.active() && !pickMode) {
			shownGroup = triggeredGroup(live(screen));
		}
	}

	private static int triggeredGroup(Planner.Live live) {
		Member.Kind kind = switch (live) {
			case INVENTORY -> Member.Kind.INVENTORY;
			case ENDER_CHEST -> Member.Kind.ENDER_CHEST;
			case COMMAND -> Member.Kind.COMMAND;
			default -> null;
		};
		if (kind == null) {
			return -1;
		}
		for (int i = 0; i < groups.groups.size(); i++) {
			Group g = groups.groups.get(i);
			if (!g.triggeredBy(kind)) {
				continue;
			}
			if (kind != Member.Kind.COMMAND) {
				return i;
			}
			for (Member m : g.members) { // a command trigger: only this group's own command screens
				if (m.kind == Member.Kind.COMMAND && ("cmd:" + liveCommand).equals(m.snapshotKey())) {
					return i;
				}
			}
		}
		return -1;
	}

	/** End of every client tick: the switch in progress, closing the view with the screen, capturing snapshots. */
	public static void tick(Minecraft mc) {
		ticks++;
		NAV.tick(mc);
		if (mc.player == null) {
			return;
		}
		if (mc.screen == null && !NAV.active()) {
			if (shownGroup >= 0 || pickMode) {
				shownGroup = -1;
				pickMode = false;
				pickGroup = null;
			}
			if (liveContainerId != -1 || liveBox != null) {
				liveContainerId = -1;
				liveBox = null;
				liveCommand = null;
				saveSnapshots();
			}
		}
		if (ticks % 10 == 0 && mc.screen instanceof AbstractContainerScreen<?> cs && hosts(cs)) {
			capture(mc, cs);
		}
	}

	/** Takes a snapshot of the live ender chest / command screen; keeps an ender-chest box's contents fresh while it is open. */
	static void capture(Minecraft mc, AbstractContainerScreen<?> cs) {
		Inventory inv = mc.player.getInventory();
		Planner.Live live = live(cs);
		if (live == Planner.Live.ENDER_CHEST || live == Planner.Live.COMMAND) {
			List<Slot> top = Items.topSlots(cs.getMenu(), inv);
			List<String> items = new ArrayList<>(top.size());
			for (Slot s : top) {
				items.add(Items.snbt(s.getItem()));
			}
			String key = live == Planner.Live.ENDER_CHEST ? Snapshots.ENDER_CHEST : "cmd:" + liveCommand;
			String title = Component.Serializer.toJson(cs.getTitle());
			Snapshots.Snapshot old = snapshots.get(key);
			Snapshots.Snapshot now = new Snapshots.Snapshot(title, (top.size() + 8) / 9, items, System.currentTimeMillis());
			snapshots.put(key, now);
			if (old != null && snapshots.get(key) != old) {
				Items.forget(old);
			}
		} else if (live == Planner.Live.SHULKER && liveBox != null && liveBox.parent() == Member.Parent.ENDER_CHEST
				&& cs.getMenu() instanceof ShulkerBoxMenu) {
			Snapshots.Snapshot ec = snapshots.get(Snapshots.ENDER_CHEST);
			if (ec == null || liveBox.slot() >= ec.items.size()) {
				return;
			}
			ItemStack box = Items.parse(ec.items.get(liveBox.slot()));
			if (!Items.isShulker(box)) {
				return;
			}
			List<ItemStack> now = new ArrayList<>();
			for (Slot s : Items.topSlots(cs.getMenu(), inv)) {
				now.add(s.getItem());
			}
			List<String> items = new ArrayList<>(ec.items);
			items.set(liveBox.slot(), Items.snbt(Items.withContents(box, now)));
			Snapshots.Snapshot fresh = new Snapshots.Snapshot(ec.title, ec.rows, items, ec.time);
			snapshots.put(Snapshots.ENDER_CHEST, fresh);
			if (snapshots.get(Snapshots.ENDER_CHEST) != ec) {
				Items.forget(ec);
			}
		}
	}

	/** Player-inventory index (0–35) of a portable ender chest item, or -1. */
	static int enderItem(Inventory inv) {
		for (int i = 0; i < inv.items.size(); i++) {
			ItemStack s = inv.items.get(i);
			if (!s.isEmpty() && Boxes.isEnderChestItem(s.getHoverName().getString(), settings.enderChestItems)) {
				return i;
			}
		}
		return -1;
	}

	/** The shown group, or null. */
	static Group shown() {
		if (pickMode && pickGroup != null) {
			return pickGroup;
		}
		return shownGroup >= 0 && shownGroup < groups.groups.size() ? groups.groups.get(shownGroup) : null;
	}

	/** Key "show/hide": the last shown group (or the first), or hide. */
	static void toggle() {
		if (shownGroup >= 0) {
			shownGroup = -1;
		} else if (groups.groups.isEmpty()) {
			say(Component.translatable("cakesnapshot.msg.no_groups"));
		} else {
			shownGroup = Math.max(0, Math.min(lastShown, groups.groups.size() - 1));
		}
		page = 0;
	}

	static int lastShown;

	static void show(int index) {
		if (index < 0 || index >= groups.groups.size()) {
			say(Component.translatable("cakesnapshot.msg.no_group", index + 1));
			return;
		}
		shownGroup = shownGroup == index ? -1 : index;
		if (shownGroup >= 0) {
			lastShown = shownGroup;
		}
		page = 0;
	}

	static void startPick() {
		if (pickMode) {
			return;
		}
		pickMode = true;
		if (shownGroup >= 0 && shownGroup < groups.groups.size()) {
			pickIndex = shownGroup;
			pickGroup = groups.groups.get(shownGroup).copy();
		} else {
			pickIndex = -1;
			pickGroup = new Group(groups.freshName(Component.translatable("cakesnapshot.group.default").getString()));
		}
		say(Component.translatable("cakesnapshot.msg.pick_start"));
	}

	static void finishPick(boolean keep) {
		if (!pickMode) {
			return;
		}
		if (keep && pickGroup != null && !pickGroup.members.isEmpty()) {
			if (pickIndex >= 0 && pickIndex < groups.groups.size()) {
				groups.groups.set(pickIndex, pickGroup);
				shownGroup = pickIndex;
			} else {
				groups.groups.add(pickGroup);
				shownGroup = groups.groups.size() - 1;
			}
			lastShown = shownGroup;
			saveGroups();
			say(Component.translatable("cakesnapshot.msg.saved", pickGroup.name));
		} else if (keep) {
			say(Component.translatable("cakesnapshot.msg.empty"));
		}
		pickMode = false;
		pickGroup = null;
		pickIndex = -1;
	}

	static String serverKey(Minecraft mc) {
		if (mc.getCurrentServer() != null) {
			return mc.getCurrentServer().ip;
		}
		return mc.hasSingleplayerServer() ? "singleplayer" : "unknown";
	}
}
