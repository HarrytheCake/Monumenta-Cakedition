package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.game.TextData;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.lib.PackLang;
import io.github.harrythecake.cakelua.sandbox.LibraryInstaller;
import io.github.harrythecake.cakelua.sandbox.Limits;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;

/**
 * The plain helper libraries every script pack gets (M2 question 1: helpers are globals, the game is under
 * {@code client}): {@code json}, {@code text}, {@code vec}, {@code time}, {@code i18n}. None of them reaches the game;
 * all values handed out are copies.
 */
final class HelperLibraries implements LibraryInstaller {
	static final List<String> GLOBALS = List.of("json", "text", "vec", "time", "i18n");

	private final PackManager manager;

	HelperLibraries(PackManager manager) {
		this.manager = manager;
	}

	@Override
	public void install(ScriptPack pack, LuaState state, LuaTable globals) throws LuaError {
		PackManager.Entry e = manager.entry(pack.id());
		if (e == null) throw new LuaError("no entry for " + pack.id());
		e.timers.clear();
		globals.rawset("json", json());
		globals.rawset("text", text());
		globals.rawset("vec", vec(state));
		globals.rawset("time", time(e));
		globals.rawset("i18n", i18n(e));
	}

	// region json

	private static LuaTable json() {
		LuaTable t = new LuaTable();
		t.rawset("encode", RegisteredFunction.of("encode", (s, v) -> LuaData.text(LuaData.json(LuaData.toJava(v, Limits.STRING_MAX, "json.encode")))).create());
		t.rawset("decode", RegisteredFunction.of("decode", (s, v) -> {
			String text = LuaData.string(v.checkLuaString());
			try {
				return LuaData.toLua(LuaData.fromJson(Json5.parse(text, "json")));
			} catch (Json5Exception ex) {
				throw new LuaError("json.decode: " + ascii(ex.problem) + (ex.line > 0 ? " (line " + ex.line + ")" : ""));
			}
		}).create());
		return t;
	}

	// endregion
	// region text

	private static LuaTable text() {
		LuaTable t = new LuaTable();
		t.rawset("of", RegisteredFunction.of("of", (s, str, style) -> {
			LuaTable copy = new LuaTable();
			if (style instanceof LuaTable st) {
				LuaValue k = Constants.NIL;
				while (true) {
					Varargs n = st.next(k);
					k = n.first();
					if (k.isNil()) break;
					copy.rawset(k, n.arg(2));
				}
			} else if (!style.isNil()) {
				throw new LuaError("text.of: the style must be a table like {color = \"gold\", bold = true}");
			}
			copy.rawset("text", str.isNil() ? LuaData.text("") : str.checkLuaString());
			return LuaData.toLua(TextData.fromLua(copy, "text.of").toData());
		}).create());
		t.rawset("join", RegisteredFunction.ofV("join", (s, args) -> {
			List<Object> parts = new ArrayList<>();
			for (int i = 1; i <= args.count(); i++) parts.add(TextData.fromLua(args.arg(i), "text.join").toData());
			return LuaData.toLua(Map.of("text", "", "extra", parts));
		}).create());
		t.rawset("plain", RegisteredFunction.of("plain", (s, v) -> LuaData.text(TextData.fromLua(v, "text.plain").plainText())).create());
		t.rawset("colors", RegisteredFunction.of("colors", s -> LuaData.toLua(new ArrayList<>(TextData.COLORS.keySet()))).create());
		return t;
	}

	// endregion
	// region vec

	/** 3D vectors {@code {x, y, z}} with arithmetic metamethods; written in Java so they cost no instructions. */
	private static LuaTable vec(LuaState state) throws LuaError {
		LuaTable lib = new LuaTable();
		LuaTable meta = new LuaTable();
		LuaTable methods = new LuaTable();
		meta.rawset("__index", methods);
		meta.rawset("__metatable", Constants.FALSE);

		VecMaker mk = (x, y, z) -> {
			LuaTable v = new LuaTable(0, 3);
			v.rawset("x", valueOf(x));
			v.rawset("y", valueOf(y));
			v.rawset("z", valueOf(z));
			v.setMetatable(state, meta);
			return v;
		};
		lib.rawset("new", RegisteredFunction.of("new", (s, x, y, z) -> mk.make(num(x, "x"), num(y, "y"), num(z, "z"))).create());
		lib.rawset("from", RegisteredFunction.of("from", (s, v) -> {
			double[] a = read(v);
			return mk.make(a[0], a[1], a[2]);
		}).create());

		methods.rawset("add", RegisteredFunction.of("add", (s, a, b) -> op(mk, a, b, 1)).create());
		methods.rawset("sub", RegisteredFunction.of("sub", (s, a, b) -> op(mk, a, b, -1)).create());
		methods.rawset("scale", RegisteredFunction.of("scale", (s, a, k) -> {
			double[] v = read(a);
			double f = num(k, "factor");
			return mk.make(v[0] * f, v[1] * f, v[2] * f);
		}).create());
		methods.rawset("dot", RegisteredFunction.of("dot", (s, a, b) -> {
			double[] u = read(a), v = read(b);
			return valueOf(u[0] * v[0] + u[1] * v[1] + u[2] * v[2]);
		}).create());
		methods.rawset("cross", RegisteredFunction.of("cross", (s, a, b) -> {
			double[] u = read(a), v = read(b);
			return mk.make(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]);
		}).create());
		methods.rawset("length", RegisteredFunction.of("length", (s, a) -> {
			double[] v = read(a);
			return valueOf(Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
		}).create());
		methods.rawset("distance", RegisteredFunction.of("distance", (s, a, b) -> {
			double[] u = read(a), v = read(b);
			double dx = u[0] - v[0], dy = u[1] - v[1], dz = u[2] - v[2];
			return valueOf(Math.sqrt(dx * dx + dy * dy + dz * dz));
		}).create());
		methods.rawset("normalize", RegisteredFunction.of("normalize", (s, a) -> {
			double[] v = read(a);
			double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
			return l == 0 ? mk.make(0, 0, 0) : mk.make(v[0] / l, v[1] / l, v[2] / l);
		}).create());
		methods.rawset("lerp", RegisteredFunction.of("lerp", (s, a, b, k) -> {
			double[] u = read(a), v = read(b);
			double f = num(k, "t");
			return mk.make(u[0] + (v[0] - u[0]) * f, u[1] + (v[1] - u[1]) * f, u[2] + (v[2] - u[2]) * f);
		}).create());
		methods.rawset("floor", RegisteredFunction.of("floor", (s, a) -> {
			double[] v = read(a);
			return mk.make(Math.floor(v[0]), Math.floor(v[1]), Math.floor(v[2]));
		}).create());
		methods.rawset("unpack", RegisteredFunction.ofV("unpack", (s, args) -> {
			double[] v = read(args.first());
			return io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf(valueOf(v[0]), valueOf(v[1]), valueOf(v[2]));
		}).create());
		for (String name : List.of("add", "sub", "scale", "dot", "cross", "length", "distance", "normalize", "lerp", "floor", "unpack")) {
			lib.rawset(name, methods.rawget(name));
		}

		meta.rawset("__add", methods.rawget("add"));
		meta.rawset("__sub", methods.rawget("sub"));
		meta.rawset("__mul", RegisteredFunction.of("__mul", (s, a, b) -> {
			if (a.type() == Constants.TNUMBER) return scale(mk, b, a.toDouble());
			if (b.type() == Constants.TNUMBER) return scale(mk, a, b.toDouble());
			double[] u = read(a), v = read(b);
			return mk.make(u[0] * v[0], u[1] * v[1], u[2] * v[2]);
		}).create());
		meta.rawset("__div", RegisteredFunction.of("__div", (s, a, b) -> scale(mk, a, 1 / num(b, "divisor"))).create());
		meta.rawset("__unm", RegisteredFunction.of("__unm", (s, a) -> scale(mk, a, -1)).create());
		meta.rawset("__eq", RegisteredFunction.of("__eq", (s, a, b) -> {
			double[] u = read(a), v = read(b);
			return valueOf(u[0] == v[0] && u[1] == v[1] && u[2] == v[2]);
		}).create());
		meta.rawset("__tostring", RegisteredFunction.of("__tostring", (s, a) -> {
			double[] v = read(a);
			return LuaData.text("vec(" + fmt(v[0]) + ", " + fmt(v[1]) + ", " + fmt(v[2]) + ")");
		}).create());
		return lib;
	}

	@FunctionalInterface
	private interface VecMaker {
		LuaTable make(double x, double y, double z) throws LuaError;
	}

	private static LuaValue op(VecMaker mk, LuaValue a, LuaValue b, int sign) throws LuaError {
		double[] u = read(a), v = read(b);
		return mk.make(u[0] + sign * v[0], u[1] + sign * v[1], u[2] + sign * v[2]);
	}

	private static LuaValue scale(VecMaker mk, LuaValue a, double f) throws LuaError {
		double[] v = read(a);
		return mk.make(v[0] * f, v[1] * f, v[2] * f);
	}

	/** {@code {x=, y=, z=}} or {@code {1, 2, 3}}. */
	static double[] read(LuaValue v) throws LuaError {
		if (!(v instanceof LuaTable t)) throw new LuaError("expected a vector {x = ..., y = ..., z = ...}");
		LuaValue x = t.rawget("x");
		if (x.isNil()) return new double[]{num(t.rawget(1), "1"), num(t.rawget(2), "2"), num(t.rawget(3), "3")};
		return new double[]{num(x, "x"), num(t.rawget("y"), "y"), num(t.rawget("z"), "z")};
	}

	private static double num(LuaValue v, String what) throws LuaError {
		if (v.type() != Constants.TNUMBER) throw new LuaError("vector " + what + " must be a number");
		return v.toDouble();
	}

	private static String fmt(double d) {
		return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : String.format(Locale.ROOT, "%.4g", d);
	}

	// endregion
	// region time

	private LuaTable time(PackManager.Entry e) {
		LuaTable t = new LuaTable();
		t.rawset("after", RegisteredFunction.of("after", (s, ticks, fn) ->
				valueOf(e.timers.add(manager.ticks(), ticksArg(ticks), 0, fn.checkFunction()))).create());
		t.rawset("every", RegisteredFunction.of("every", (s, ticks, fn) -> {
			long n = ticksArg(ticks);
			return valueOf(e.timers.add(manager.ticks(), n, n, fn.checkFunction()));
		}).create());
		t.rawset("cancel", RegisteredFunction.of("cancel", (s, id) -> valueOf(e.timers.cancel(id.checkInteger()))).create());
		t.rawset("ticks", RegisteredFunction.of("ticks", s -> valueOf((double) manager.ticks())).create());
		t.rawset("seconds", RegisteredFunction.of("seconds", s -> {
			var en = manager.engine();
			return valueOf(en == null ? 0 : (en.clock().nanoTime() - manager.startNanos()) / 1e9);
		}).create());
		return t;
	}

	private static long ticksArg(LuaValue v) throws LuaError {
		long n = v.checkLong();
		if (n < 1 || n > 20L * 60 * 60 * 24) throw new LuaError("ticks must be between 1 and 1728000 (one day)");
		return n;
	}

	/** Due timers start as tasks (the pack manager calls this every tick). */
	static void runTimers(PackManager.Entry e, long now, ScriptPack pack) {
		for (LuaFunction fn : e.timers.due(now)) pack.spawn(fn, Constants.NONE);
	}

	// endregion
	// region i18n

	private LuaTable i18n(PackManager.Entry e) {
		LuaTable t = new LuaTable();
		t.rawset("t", RegisteredFunction.ofV("t", (s, args) -> {
			String key = LuaData.string(args.arg(1).checkLuaString());
			PackLang lang = e.lang();
			String text = lang == null ? null : lang.get(manager.game().language(), key);
			if (text == null) text = key;
			return LuaData.text(format(text, args));
		}).create());
		t.rawset("has", RegisteredFunction.of("has", (s, key) -> {
			PackLang lang = e.lang();
			return valueOf(lang != null && lang.get(manager.game().language(), LuaData.string(key.checkLuaString())) != null);
		}).create());
		t.rawset("language", RegisteredFunction.of("language", s -> LuaData.text(manager.game().language())).create());
		return t;
	}

	/** {@code %s} takes the next argument (with tostring rules for numbers/booleans), {@code %%} is a percent sign. */
	static String format(String text, Varargs args) {
		StringBuilder sb = new StringBuilder();
		int next = 2;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '%' && i + 1 < text.length()) {
				char d = text.charAt(i + 1);
				if (d == '%') {
					sb.append('%');
					i++;
					continue;
				}
				if (d == 's') {
					LuaValue v = args.arg(next++);
					sb.append(v instanceof LuaString ls ? LuaData.string(ls) : v.isNil() ? "" : v.toString());
					i++;
					continue;
				}
			}
			sb.append(c);
		}
		return sb.toString();
	}

	// endregion

	private static String ascii(String s) {
		StringBuilder sb = new StringBuilder();
		for (char c : s.toCharArray()) sb.append(c < 128 ? c : '?');
		return sb.toString();
	}
}
