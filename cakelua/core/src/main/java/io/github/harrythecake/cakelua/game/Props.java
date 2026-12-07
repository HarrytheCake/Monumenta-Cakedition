package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * Reads a script's property table ({@code {x = 4, y = 4, text = "hi"}}) with type checks. Unknown keys are errors, so
 * a typo ({@code colour}) is found at once instead of silently doing nothing. Only raw reads: no metamethod runs.
 */
public final class Props {
	private final LuaTable t;
	private final String what;

	private Props(LuaTable t, String what) {
		this.t = t;
		this.what = what;
	}

	/**
	 * @param allowed Every key this kind of table may have.
	 */
	public static Props of(LuaValue v, String what, Set<String> allowed) throws LuaError {
		if (!(v instanceof LuaTable t)) throw new LuaError(what + ": expected a table of properties");
		LuaValue k = Constants.NIL;
		int n = 0;
		while (true) {
			Varargs next = t.next(k);
			k = next.first();
			if (k.isNil()) break;
			if (++n > 64) throw new LuaError(what + ": too many properties");
			if (!(k instanceof LuaString s) || !allowed.contains(LuaData.string(s))) {
				throw new LuaError(what + ": unknown property '" + cut(k.toString()) + "' (known: " + String.join(", ", allowed.stream().sorted().toList()) + ")");
			}
		}
		return new Props(t, what);
	}

	/** A handle method's property table: {@code h:set{...}} passes the handle first, {@code h.set{...}} doesn't. */
	public static LuaValue methodArg(Varargs args, LuaTable self) {
		return args.first() == self ? args.arg(2) : args.first();
	}

	public boolean has(String key) {
		return !t.rawget(key).isNil();
	}

	public LuaValue raw(String key) {
		return t.rawget(key);
	}

	public double number(String key, double def) throws LuaError {
		LuaValue v = t.rawget(key);
		if (v.isNil()) return def;
		if (v.type() != Constants.TNUMBER) throw new LuaError(what + ": " + key + " must be a number");
		double d = v.toDouble();
		if (Double.isNaN(d) || Double.isInfinite(d)) throw new LuaError(what + ": " + key + " must be a finite number");
		return d;
	}

	public double number(String key, double def, double min, double max) throws LuaError {
		double d = number(key, def);
		if (d < min || d > max) throw new LuaError(what + ": " + key + " must be between " + fmt(min) + " and " + fmt(max));
		return d;
	}

	public int integer(String key, int def, int min, int max) throws LuaError {
		return (int) Math.round(number(key, def, min, max));
	}

	public boolean bool(String key, boolean def) throws LuaError {
		LuaValue v = t.rawget(key);
		if (v.isNil()) return def;
		if (v.type() != Constants.TBOOLEAN) throw new LuaError(what + ": " + key + " must be true or false");
		return v.toBoolean();
	}

	public @Nullable String string(String key, @Nullable String def, int maxLength) throws LuaError {
		LuaValue v = t.rawget(key);
		if (v.isNil()) return def;
		if (!(v instanceof LuaString s)) throw new LuaError(what + ": " + key + " must be a string");
		String out = LuaData.string(s);
		if (out.length() > maxLength) throw new LuaError(what + ": " + key + " is too long (the limit is " + maxLength + ")");
		return out;
	}

	public @Nullable TextData text(String key, @Nullable TextData def) throws LuaError {
		LuaValue v = t.rawget(key);
		return v.isNil() ? def : TextData.fromLua(v, what + " " + key);
	}

	/** One of the given words (lowercase). */
	public String choice(String key, String def, Set<String> options) throws LuaError {
		String v = string(key, def, 32);
		if (v == null || !options.contains(v)) {
			throw new LuaError(what + ": " + key + " must be one of " + String.join(", ", options.stream().sorted().toList()));
		}
		return v;
	}

	/**
	 * A colour with alpha: a name, {@code "#rrggbb"}, {@code "#aarrggbb"}, or a number ({@code 0xRRGGBB}, or
	 * {@code 0xAARRGGBB} when above 0xFFFFFF).
	 *
	 * @return ARGB.
	 */
	public int argb(String key, int def) throws LuaError {
		LuaValue v = t.rawget(key);
		if (v.isNil()) return def;
		return argb(v, what + " " + key);
	}

	public static int argb(LuaValue v, String what) throws LuaError {
		if (v.type() == Constants.TNUMBER) {
			long n = (long) v.toDouble();
			if (n < 0 || n > 0xFFFFFFFFL) throw new LuaError(what + ": colour out of range");
			return n > 0xFFFFFF ? (int) n : 0xFF000000 | (int) n;
		}
		if (v instanceof LuaString s) {
			String c = LuaData.string(s).toLowerCase(Locale.ROOT);
			if (c.matches("#[0-9a-f]{8}")) return (int) Long.parseLong(c.substring(1), 16);
		}
		Integer rgb = TextData.color(v, what);
		return 0xFF000000 | (rgb == null ? 0xFFFFFF : rgb);
	}

	private static String fmt(double d) {
		return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
	}

	private static String cut(String s) {
		return s.length() > 32 ? s.substring(0, 32) + "..." : s;
	}
}
