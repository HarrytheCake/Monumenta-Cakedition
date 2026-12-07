package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns what happens in the game into script events: join/leave, world (dimension) changes, screens opening and
 * closing, death and respawn come from watching the game every tick; chat, action bar and title text come from the
 * loader's message events and the title mixin. Data is built only when a running pack listens.
 */
public final class GameEvents {
	private static boolean inWorld;
	private static @Nullable String dimension;
	private static @Nullable Screen lastScreen;
	private static boolean dead;

	private GameEvents() {
	}

	private static @Nullable PackManager listening(GameEvent e) {
		PackManager m = CakeLuaClient.manager();
		return m != null && m.listens(e) ? m : null;
	}

	/** End of every client tick, before the packs' tick. */
	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		boolean now = mc.level != null && p != null;
		if (now != inWorld) {
			inWorld = now;
			Sight.get().clear();
			if (now) {
				PackManager m = listening(GameEvent.JOIN);
				if (m != null) {
					Map<String, Object> d = new LinkedHashMap<>();
					Map<String, Object> w = new McGameView().world();
					if (w != null && w.get("server") != null) d.put("server", w.get("server"));
					d.put("mode", McGameView.modeNow().id());
					m.fire(GameEvent.JOIN, d);
				}
			} else {
				dimension = null;
				dead = false;
				PackManager m = listening(GameEvent.LEAVE);
				if (m != null) m.fire(GameEvent.LEAVE);
			}
		}
		if (now) {
			Sight.get().tick(mc.level.getGameTime());
			String dim = mc.level.dimension().location().toString();
			if (!dim.equals(dimension)) {
				boolean first = dimension == null;
				dimension = dim;
				PackManager m = first ? null : listening(GameEvent.WORLD_CHANGE);
				if (m != null) m.fire(GameEvent.WORLD_CHANGE, Map.of("dimension", dim));
			}
			if (dead && p.isAlive()) {
				dead = false;
				PackManager m = listening(GameEvent.RESPAWN);
				if (m != null) m.fire(GameEvent.RESPAWN);
			}
		}
		Screen s = mc.screen;
		if (s != lastScreen) {
			if (lastScreen != null) {
				PackManager m = listening(GameEvent.SCREEN_CLOSE);
				if (m != null) m.fire(GameEvent.SCREEN_CLOSE, Map.of("kind", kind(lastScreen)));
			}
			lastScreen = s;
			if (s != null) {
				PackManager m = listening(GameEvent.SCREEN_OPEN);
				if (m != null) m.fire(GameEvent.SCREEN_OPEN, Map.of("kind", kind(s), "title", s.getTitle().getString()));
			}
		}
	}

	/** A short name for a screen: vanilla's class name without "Screen" in lower case ({@code inventory}, {@code container}, {@code chat}, …), {@code cakelua} for a pack's own screen, else {@code other}. */
	static String kind(Screen s) {
		if (s instanceof LuaScreen) return "cakelua";
		String n = s.getClass().getName();
		if (!n.startsWith("net.minecraft.")) return "other";
		String simple = s.getClass().getSimpleName();
		if (simple.endsWith("Screen")) simple = simple.substring(0, simple.length() - "Screen".length());
		return simple.isEmpty() ? "other" : Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
	}

	/** The death message arrived (the death screen opens). */
	public static void death(Component message) {
		dead = true;
		PackManager m = listening(GameEvent.DEATH);
		if (m != null) m.fire(GameEvent.DEATH, Map.of("message", message.getString()));
	}

	/** A chat line from the server (player chat and system lines alike). */
	public static void chat(Component message) {
		PackManager m = listening(GameEvent.CHAT);
		if (m != null) m.fire(GameEvent.CHAT, text(message));
	}

	public static void actionbar(Component message) {
		PackManager m = listening(GameEvent.ACTIONBAR);
		if (m != null) m.fire(GameEvent.ACTIONBAR, text(message));
	}

	/** A title or subtitle the server set (not one a script showed). */
	public static void title(String kind, Component message) {
		if (McGameView.scriptTitle) return;
		PackManager m = listening(GameEvent.TITLE);
		if (m == null) return;
		Map<String, Object> d = text(message);
		d.put("kind", kind);
		m.fire(GameEvent.TITLE, d);
	}

	private static Map<String, Object> text(Component c) {
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("text", c.getString());
		d.put("component", Texts.data(c).toData());
		return d;
	}

	static boolean strict() {
		return McGameView.modeNow() == Mode.STRICT;
	}
}
