package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.game.GameView;
import io.github.harrythecake.cakelua.game.HudElement;
import io.github.harrythecake.cakelua.game.ItemIds;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackClient;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.game.Props;
import io.github.harrythecake.cakelua.game.Terminal;
import io.github.harrythecake.cakelua.game.TextData;
import io.github.harrythecake.cakelua.game.WorldElement;
import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.sandbox.LibraryInstaller;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;

/**
 * The client API (Q17, M2): the global {@code client} with {@code player}, {@code world}, {@code hud}, {@code draw3d},
 * {@code screen}, {@code sound}, {@code particles}, {@code chat}, {@code title}, {@code keys}, {@code send}, plus
 * {@code mode()}, {@code inWorld()} and {@code toast()}. Everything goes through {@link GameView}; reads return fresh
 * copies, drawings are kept in the pack's {@link PackClient} and drawn by the game side.
 * <p>
 * Rules kept here: permissions ({@code screens}, {@code keys}, {@code send}); the send gate (ADR 0012: only inside a
 * press handler, once per press); per-tick allowances so one pack can't spend the frame on reads; strict-mode caps.
 * Fair play inside the reads themselves is the game side's ({@link GameView}).
 */
final class ClientLibraries implements LibraryInstaller {
	static final List<String> GLOBALS = List.of("client");

	/** How far entity lists reach (blocks). */
	static final double STRICT_RADIUS = 64;
	static final double OPEN_RADIUS = 128;
	static final int CHAT_MAX = 256;

	private final PackManager manager;

	ClientLibraries(PackManager manager) {
		this.manager = manager;
	}

	@Override
	public void install(ScriptPack pack, LuaState state, LuaTable globals) throws LuaError {
		PackManager.Entry e = manager.entry(pack.id());
		if (e == null || e.manifest() == null) throw new LuaError("no manifest for " + pack.id());
		Manifest m = e.manifest();
		PackClient pc = new PackClient(pack.id());
		PackClient old = e.client;
		if (old != null && old.screen() != null) game().closeScreen(old.screen());
		e.client = pc;

		LuaTable client = new LuaTable();
		client.rawset("mode", RegisteredFunction.of("mode", s -> LuaData.text(game().mode().id())).create());
		client.rawset("inWorld", RegisteredFunction.of("inWorld", s -> valueOf(game().inWorld())).create());
		client.rawset("toast", RegisteredFunction.of("toast", (s, title, text) -> {
			message(pc);
			game().toast(TextData.fromLua(title, "client.toast"), text.isNil() ? null : TextData.fromLua(text, "client.toast"));
			return Constants.NIL;
		}).create());
		client.rawset("player", player());
		client.rawset("world", world(pc));
		client.rawset("hud", hud(state, pc));
		client.rawset("draw3d", draw3d(state, pc));
		client.rawset("screen", screen(m, pc));
		client.rawset("sound", sound(pc));
		client.rawset("particles", particles(pc));
		client.rawset("chat", chat(pc));
		client.rawset("title", title(pc));
		client.rawset("keys", keys(m));
		client.rawset("send", send(m));
		globals.rawset("client", client);
	}

	private GameView game() {
		return manager.game();
	}

	private long tick() {
		return manager.ticks();
	}

	private void message(PackClient pc) throws LuaError {
		if (!pc.use(tick(), 4)) throw new LuaError("too many messages in one tick (the limit is " + PackClient.MESSAGES + ")");
	}

	// region player and world

	private LuaTable player() {
		LuaTable t = new LuaTable();
		t.rawset("get", RegisteredFunction.of("get", s -> LuaData.toLua(game().player())).create());
		t.rawset("inventory", RegisteredFunction.of("inventory", s -> {
			List<Object> inv = game().inventory();
			return inv == null ? Constants.NIL : LuaData.toLua(inv);
		}).create());
		t.rawset("held", RegisteredFunction.of("held", (s, hand) -> {
			List<Object> inv = game().inventory();
			Map<String, Object> p = game().player();
			if (inv == null || p == null) return Constants.NIL;
			boolean off = !hand.isNil() && "offhand".equals(LuaData.string(hand.checkLuaString()));
			int slot = off ? 40 : ((Number) p.getOrDefault("slot", 1)).intValue() - 1;
			return slot >= 0 && slot < inv.size() ? LuaData.toLua(inv.get(slot)) : Constants.NIL;
		}).create());
		return t;
	}

	private LuaTable world(PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("info", RegisteredFunction.of("info", s -> LuaData.toLua(game().world())).create());
		t.rawset("block", RegisteredFunction.of("block", (s, x, y, z) -> {
			if (!pc.useBlock(tick())) throw new LuaError("too many block reads in one tick (the limit is " + PackClient.BLOCK_READS + ")");
			return LuaData.toLua(game().block(coord(x, "x"), coord(y, "y"), coord(z, "z")));
		}).create());
		t.rawset("entities", RegisteredFunction.of("entities", (s, radius, type) -> {
			if (!pc.useEntities(tick())) throw new LuaError("too many entity lists in one tick (the limit is " + PackClient.ENTITY_LISTS + ")");
			double max = game().mode() == Mode.OPEN ? OPEN_RADIUS : STRICT_RADIUS;
			double r = radius.isNil() ? max : Math.min(max, Math.max(0, radius.checkDouble()));
			String ty = type.isNil() ? null : ItemIds.check(LuaData.string(type.checkLuaString()));
			return LuaData.toLua(new ArrayList<Object>(game().entities(r, ty)));
		}).create());
		t.rawset("target", RegisteredFunction.of("target", s -> LuaData.toLua(game().target())).create());
		return t;
	}

	private static int coord(LuaValue v, String what) throws LuaError {
		double d = v.checkDouble();
		if (!(Math.abs(d) <= 30_000_000)) throw new LuaError(what + " is outside the world");
		return (int) Math.floor(d);
	}

	// endregion
	// region hud and draw3d

	private LuaTable hud(LuaState state, PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("add", RegisteredFunction.of("add", (s, props) -> {
			if (pc.hudCount() >= PackClient.MAX_HUD) throw new LuaError("too many HUD elements (the limit is " + PackClient.MAX_HUD + ")");
			Props p = Props.of(props, "client.hud.add", HudElement.PROPS);
			String kind = p.choice("kind", "text", HudElement.KINDS);
			HudElement el = pc.addHud(HudElement.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT)), p);
			return handle(el.id, (self, v) -> pc.setHud(el.id, Props.of(v, "hud element", HudElement.PROPS)), () -> pc.removeHud(el.id));
		}).create());
		t.rawset("clear", RegisteredFunction.of("clear", s -> {
			pc.clearHud();
			return Constants.NIL;
		}).create());
		t.rawset("count", RegisteredFunction.of("count", s -> valueOf(pc.hudCount())).create());
		return t;
	}

	private LuaTable draw3d(LuaState state, PackClient pc) {
		LuaTable t = new LuaTable();
		for (WorldElement.Kind kind : WorldElement.Kind.values()) {
			String name = kind.name().toLowerCase(java.util.Locale.ROOT);
			Set<String> allowed = kind == WorldElement.Kind.TEXT ? WorldElement.PROPS_TEXT : WorldElement.PROPS_BOX;
			t.rawset(name, RegisteredFunction.of(name, (s, props) -> {
				if (pc.worldCount() >= PackClient.MAX_WORLD) throw new LuaError("too many world drawings (the limit is " + PackClient.MAX_WORLD + ")");
				WorldElement el = pc.addWorld(kind, Props.of(props, "client.draw3d." + name, allowed));
				return handle(el.id, (self, v) -> pc.setWorld(el.id, Props.of(v, "draw3d " + name, allowed)), () -> pc.removeWorld(el.id));
			}).create());
		}
		t.rawset("clear", RegisteredFunction.of("clear", s -> {
			pc.clearWorld();
			return Constants.NIL;
		}).create());
		t.rawset("count", RegisteredFunction.of("count", s -> valueOf(pc.worldCount())).create());
		return t;
	}

	@FunctionalInterface
	private interface Setter {
		void set(LuaTable self, LuaValue props) throws LuaError;
	}

	@FunctionalInterface
	private interface Remover {
		boolean remove();
	}

	/** A handle: {@code {id = n, set = fn(self, props), remove = fn(self)}}; works with {@code :} and {@code .}. */
	private static LuaTable handle(int id, Setter setter, Remover remover) {
		LuaTable h = new LuaTable();
		h.rawset("id", valueOf(id));
		h.rawset("set", RegisteredFunction.ofV("set", (s, args) -> {
			setter.set(h, Props.methodArg(args, h));
			return Constants.NONE;
		}).create());
		h.rawset("remove", RegisteredFunction.of("remove", s -> valueOf(remover.remove())).create());
		return h;
	}

	// endregion
	// region screen

	private LuaTable screen(Manifest m, PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("open", RegisteredFunction.of("open", (s, def) -> {
			need(m, Permission.SCREENS, "client.screen.open");
			PackScreen screen = pc.openScreen(def);
			game().openScreen(screen);
			LuaTable h = new LuaTable();
			h.rawset("set", RegisteredFunction.ofV("set", (st, args) -> {
				int i = args.first() == h ? 2 : 1;
				pc.setWidget(screen, name(args.arg(i)), args.arg(i + 1));
				return Constants.NONE;
			}).create());
			h.rawset("get", RegisteredFunction.ofV("get", (st, args) -> {
				int i = args.first() == h ? 2 : 1;
				return LuaData.toLua(pc.widgetValue(screen, name(args.arg(i))));
			}).create());
			h.rawset("close", RegisteredFunction.of("close", st -> {
				game().closeScreen(screen);
				pc.screenClosed(screen);
				return Constants.NIL;
			}).create());
			h.rawset("isOpen", RegisteredFunction.of("isOpen", st -> valueOf(!screen.closed())).create());
			h.rawset("term", RegisteredFunction.ofV("term", (st, args) -> {
				int i = args.first() == h ? 2 : 1;
				String id = name(args.arg(i));
				PackScreen.Widget w = screen.widget(id);
				if (w == null || w.term == null) throw new LuaError("no terminal '" + (id.length() > 64 ? id.substring(0, 64) : id) + "' on this screen");
				return term(w.term);
			}).create());
			return h;
		}).create());
		t.rawset("close", RegisteredFunction.of("close", s -> {
			PackScreen screen = pc.screen();
			if (screen != null) {
				game().closeScreen(screen);
				pc.screenClosed(screen);
			}
			return Constants.NIL;
		}).create());
		t.rawset("isOpen", RegisteredFunction.of("isOpen", s -> valueOf(pc.screen() != null)).create());
		LuaTable colors = new LuaTable();
		Terminal.colors().forEach((k, v) -> colors.rawset(k, valueOf(v)));
		t.rawset("colors", colors);
		return t;
	}

	/** One terminal widget as a table of CC-style term functions; each works with : and with . */
	private static LuaTable term(Terminal term) {
		LuaTable t = new LuaTable();
		termFn(t, "write", (args, i) -> {
			term.write(text(args.arg(i), "write"));
			return Constants.NONE;
		});
		termFn(t, "blit", (args, i) -> {
			term.blit(text(args.arg(i), "blit"), text(args.arg(i + 1), "blit"), text(args.arg(i + 2), "blit"));
			return Constants.NONE;
		});
		termFn(t, "clear", (args, i) -> {
			term.clear();
			return Constants.NONE;
		});
		termFn(t, "clearLine", (args, i) -> {
			term.clearLine();
			return Constants.NONE;
		});
		termFn(t, "scroll", (args, i) -> {
			term.scroll(args.arg(i).checkInteger());
			return Constants.NONE;
		});
		termFn(t, "getCursorPos", (args, i) -> io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf(valueOf(term.cursorX()), valueOf(term.cursorY())));
		termFn(t, "setCursorPos", (args, i) -> {
			term.setCursorPos(args.arg(i).checkInteger(), args.arg(i + 1).checkInteger());
			return Constants.NONE;
		});
		termFn(t, "getCursorBlink", (args, i) -> valueOf(term.blink()));
		termFn(t, "setCursorBlink", (args, i) -> {
			term.setBlink(args.arg(i).checkBoolean());
			return Constants.NONE;
		});
		termFn(t, "getSize", (args, i) -> io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf(valueOf(term.cols()), valueOf(term.rows())));
		termFn(t, "isColor", (args, i) -> Constants.TRUE);
		for (String spelling : List.of("Color", "Colour")) {
			termFn(t, "getText" + spelling, (args, i) -> valueOf(1 << term.textColor()));
			termFn(t, "setText" + spelling, (args, i) -> {
				term.setTextColor(Terminal.colorIndex(colorArg(args.arg(i)), "setText" + spelling));
				return Constants.NONE;
			});
			termFn(t, "getBackground" + spelling, (args, i) -> valueOf(1 << term.backgroundColor()));
			termFn(t, "setBackground" + spelling, (args, i) -> {
				term.setBackgroundColor(Terminal.colorIndex(colorArg(args.arg(i)), "setBackground" + spelling));
				return Constants.NONE;
			});
		}
		t.rawset("isColour", t.rawget("isColor"));
		return t;
	}

	private interface TermBody {
		io.github.harrythecake.cakelua.shadow.cobalt.Varargs run(io.github.harrythecake.cakelua.shadow.cobalt.Varargs args, int first) throws LuaError;
	}

	private static void termFn(LuaTable t, String name, TermBody body) {
		t.rawset(name, RegisteredFunction.ofV(name, (s, args) -> body.run(args, args.first() == t ? 2 : 1)).create());
	}

	private static Object colorArg(LuaValue v) throws LuaError {
		if (v instanceof LuaString s) return LuaData.string(s);
		if (v.isNumber()) return v.checkDouble();
		return null;
	}

	/** A string or number argument as text (like CC's term.write). */
	private static String text(LuaValue v, String fn) throws LuaError {
		if (v instanceof LuaString s) {
			if (s.length() > 4096) throw new LuaError(fn + ": at most 4096 characters at a time");
			return LuaData.string(s);
		}
		if (v.isNumber()) return v.toString();
		throw new LuaError(fn + ": expected a string");
	}

	private static String name(LuaValue v) throws LuaError {
		if (!(v instanceof LuaString s)) throw new LuaError("a widget id must be a string");
		return LuaData.string(s);
	}

	// endregion
	// region sound, particles, chat, title

	private LuaTable sound(PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("play", RegisteredFunction.of("play", (s, id, volume, pitch) -> {
			if (!pc.use(tick(), 2)) throw new LuaError("too many sounds in one tick (the limit is " + PackClient.SOUNDS + ")");
			String sid = ItemIds.check(LuaData.string(id.checkLuaString()));
			float v = (float) (volume.isNil() ? 1 : clamp(volume.checkDouble(), 0, 1));
			float p = (float) (pitch.isNil() ? 1 : clamp(pitch.checkDouble(), 0.5, 2));
			return valueOf(game().playSound(sid, v, p));
		}).create());
		return t;
	}

	private static final Set<String> PARTICLE_PROPS = Set.of("id", "x", "y", "z", "dx", "dy", "dz", "count", "speed");

	private LuaTable particles(PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("spawn", RegisteredFunction.of("spawn", (s, props) -> {
			if (!pc.use(tick(), 3)) throw new LuaError("too many particle calls in one tick (the limit is " + PackClient.PARTICLES + ")");
			Props p = Props.of(props, "client.particles.spawn", PARTICLE_PROPS);
			String id = ItemIds.check(p.string("id", null, 128));
			if (id == null) throw new LuaError("client.particles.spawn: id is missing");
			double big = 30_000_000;
			return valueOf(game().particle(id, p.number("x", 0, -big, big), p.number("y", 0, -big, big), p.number("z", 0, -big, big),
					p.number("dx", 0, -64, 64), p.number("dy", 0, -64, 64), p.number("dz", 0, -64, 64),
					p.integer("count", 1, 0, 256), p.number("speed", 0, 0, 16)));
		}).create());
		return t;
	}

	private LuaTable chat(PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("show", RegisteredFunction.of("show", (s, text) -> {
			message(pc);
			game().chatShow(TextData.fromLua(text, "client.chat.show"));
			return Constants.NIL;
		}).create());
		return t;
	}

	private static final Set<String> TIMES = Set.of("fadeIn", "stay", "fadeOut");

	private LuaTable title(PackClient pc) {
		LuaTable t = new LuaTable();
		t.rawset("show", RegisteredFunction.of("show", (s, title, subtitle, times) -> {
			message(pc);
			int in = 10, stay = 70, out = 20;
			if (!times.isNil()) {
				Props p = Props.of(times, "client.title.show times", TIMES);
				in = p.integer("fadeIn", in, 0, 200);
				stay = p.integer("stay", stay, 0, 1200);
				out = p.integer("fadeOut", out, 0, 200);
			}
			game().titleShow(title.isNil() ? null : TextData.fromLua(title, "client.title.show"),
					subtitle.isNil() ? null : TextData.fromLua(subtitle, "client.title.show"), in, stay, out);
			return Constants.NIL;
		}).create());
		t.rawset("actionbar", RegisteredFunction.of("actionbar", (s, text) -> {
			message(pc);
			game().actionbarShow(TextData.fromLua(text, "client.title.actionbar"));
			return Constants.NIL;
		}).create());
		return t;
	}

	// endregion
	// region keys and send

	private LuaTable keys(Manifest m) {
		LuaTable t = new LuaTable();
		t.rawset("isDown", RegisteredFunction.of("isDown", (s, id) -> {
			need(m, Permission.KEYS, "client.keys.isDown");
			String k = LuaData.string(id.checkLuaString());
			if (m.key(k) == null) throw new LuaError("no key '" + cut(k) + "' in cakelua.json5 (keys: [...])");
			return valueOf(game().keyDown(m.id(), k));
		}).create());
		t.rawset("list", RegisteredFunction.of("list", s -> {
			List<Object> ids = new ArrayList<>();
			m.keys().forEach(k -> ids.add(k.id()));
			return LuaData.toLua(ids);
		}).create());
		return t;
	}

	private LuaTable send(Manifest m) {
		LuaTable t = new LuaTable();
		t.rawset("chat", RegisteredFunction.of("chat", (s, text) -> {
			String line = line(text, "client.send.chat");
			manager.useSend(m, "client.send.chat");
			game().sendChat(line);
			return Constants.NIL;
		}).create());
		t.rawset("command", RegisteredFunction.of("command", (s, text) -> {
			String cmd = line(text, "client.send.command");
			if (cmd.startsWith("/")) cmd = cmd.substring(1);
			if (cmd.isBlank()) throw new LuaError("client.send.command: the command is empty");
			manager.useSend(m, "client.send.command");
			game().sendCommand(cmd);
			return Constants.NIL;
		}).create());
		t.rawset("canSend", RegisteredFunction.of("canSend", s -> valueOf(m.has(Permission.SEND) && manager.canSend(m.id()))).create());
		return t;
	}

	private static String line(LuaValue v, String what) throws LuaError {
		String s = LuaData.string(v.checkLuaString());
		if (s.length() > CHAT_MAX) throw new LuaError(what + ": at most " + CHAT_MAX + " characters");
		for (char c : s.toCharArray()) {
			if (c < 32 || c == 127 || c == '§') throw new LuaError(what + ": no line breaks, control characters or section signs");
		}
		return s;
	}

	// endregion

	static void need(Manifest m, Permission p, String what) throws LuaError {
		if (!m.has(p)) throw new LuaError(what + " needs the permission \"" + p.id + "\" in cakelua.json5 (permissions: [\"" + p.id + "\"])");
	}

	private static double clamp(double d, double lo, double hi) {
		return Double.isNaN(d) ? lo : Math.max(lo, Math.min(hi, d));
	}

	private static String cut(String s) {
		return s.length() > 32 ? s.substring(0, 32) + "..." : s;
	}
}
