package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.CommandHelp;
import io.github.harrythecake.cakelua.packs.PackDiscovery;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.Reason;
import io.github.harrythecake.cakelua.sandbox.Failure;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The game side of CakeLua (Minecraft classes, no loader classes): holds the one {@link PackManager}, shows failures as
 * toasts, and builds the texts the screens and {@code /cakelua} share.
 */
public final class CakeLuaClient {
	/** Our own toast kind: one at a time, replaced by the next, shown 8 s. */
	private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(8000L);
	/** At most one toast per pack in this time. */
	private static final long TOAST_GAP_MS = 10_000;

	private static @Nullable PackManager manager;
	private static final Map<String, Long> lastToast = new HashMap<>();
	private static boolean openList;
	private static int toasts;

	/** Toasts shown since the game started (the self-test checks it). */
	public static int toastCount() {
		return toasts;
	}

	private CakeLuaClient() {
	}

	/** Called once when the game has started: script packs start with the game (Q26). */
	public static void start(PackManager m) {
		manager = m;
		m.load();
	}

	public static @Nullable PackManager manager() {
		return manager;
	}

	/** End of every client tick: the screen {@code /cakelua} asked for, then the packs' tick. */
	public static void tick(Minecraft mc) {
		if (openList) {
			openList = false;
			mc.setScreen(listScreen(mc.screen));
		}
		GameEvents.tick(mc);
		PackKeys.tick(manager);
		DevMode.tick(mc);
		if (mc.level != null && mc.level.getGameTime() % 20 == 0) CakeLuaCommand.hintServerNames(mc);
		if (manager != null) manager.tick();
	}

	/** The client API's view of the game (one for the whole session). */
	public static final McGameView GAME = new McGameView();

	/** The pack list (Mod Menu's Configure, {@code /cakelua}). */
	public static Screen listScreen(@Nullable Screen parent) {
		return new PackListScreen(parent);
	}

	/** {@code /cakelua}: the chat screen is still open while the command runs, so the list opens on the next tick. */
	public static void openListNextTick() {
		openList = true;
	}

	/** {@code /cakelua reload}: reads the packs folder and the config again and starts every pack again. */
	public static Component reloadAll() {
		if (manager == null) return Component.translatable("cakelua.command.reloaded", 0);
		PackImages.clear();
		manager.load();
		return Component.translatable("cakelua.command.reloaded", running());
	}

	/** {@code /cakelua reload <pack>}: starts one pack again. */
	public static Component reloadOne(String id) {
		if (manager == null || !manager.restart(id)) return Component.translatable("cakelua.command.unknownPack", id);
		PackManager.Entry e = manager.entry(id);
		return Component.translatable("cakelua.command.restarted", e == null ? id : e.name(language()));
	}

	public static void close() {
		if (manager != null) manager.close();
		manager = null;
	}

	public static String language() {
		return Minecraft.getInstance().getLanguageManager().getSelected();
	}

	/** A failure as a toast (pack name, what, where); at most one per pack every 10 s. Every failure is in cakelua.log. */
	public static void onFailure(PackManager.Entry entry, Failure f) {
		Minecraft mc = Minecraft.getInstance();
		long now = Util.getMillis();
		Long last = lastToast.get(entry.id());
		if (last != null && now - last < TOAST_GAP_MS && !f.stopped()) return;
		lastToast.put(entry.id(), now);
		Component title = Component.translatable("cakelua.toast.title", entry.name(language()));
		Component body = Component.translatable(f.stopped() ? "cakelua.toast.stopped" : "cakelua.toast.error", kind(f.kind()), f.where());
		Runnable show = () -> {
			SystemToast.addOrUpdate(mc.getToasts(), TOAST, title, body);
			toasts++;
		};
		if (mc.isSameThread()) show.run();
		else mc.execute(show);
	}

	public static Component kind(Failure.Kind kind) {
		return Component.translatable("cakelua.failure." + kind.name().toLowerCase(Locale.ROOT));
	}

	public static Component reason(Reason r) {
		return Component.translatable(r.langKey(), r.args().toArray());
	}

	public static Component state(PackManager.State s) {
		ChatFormatting colour = switch (s) {
			case RUNNING -> ChatFormatting.GREEN;
			case OFF -> ChatFormatting.GRAY;
			case NEEDS_PERMISSION -> ChatFormatting.YELLOW;
			default -> ChatFormatting.RED;
		};
		return Component.translatable("cakelua.state." + s.name().toLowerCase(Locale.ROOT)).withStyle(colour);
	}

	public static Component source(PackManager.Entry e) {
		PackDiscovery.Candidate c = e.candidate();
		return switch (c.source()) {
			case MOD -> Component.translatable("cakelua.list.source.mod", c.modId());
			case FOLDER -> Component.translatable("cakelua.list.source.folder", c.location());
			case ZIP -> Component.translatable("cakelua.list.source.zip", c.location());
		};
	}

	/** {@code <game>/cakeseries/cakelua/packs/} in the system's file browser (made if missing): only on the player's press. */
	public static void openPacksFolder() {
		if (manager == null) return;
		try {
			Files.createDirectories(manager.packsDir());
		} catch (IOException ignored) {
			// the browser will say it's missing
		}
		Util.getPlatform().openFile(manager.packsDir().toFile());
	}

	/** {@code /cakelua help}: the title, then one line per entry. */
	public static List<Component> helpLines() {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(CommandHelp.TITLE).withStyle(ChatFormatting.GOLD));
		for (CommandHelp.Line l : CommandHelp.LINES) {
			lines.add(Component.literal(l.usage()).withStyle(ChatFormatting.YELLOW)
					.append(Component.literal(" – ").withStyle(ChatFormatting.GRAY))
					.append(Component.translatable(l.key())));
		}
		return lines;
	}

	/** Packs running now. */
	public static int running() {
		if (manager == null) return 0;
		return (int) manager.entries().stream().filter(e -> e.state() == PackManager.State.RUNNING).count();
	}
}
