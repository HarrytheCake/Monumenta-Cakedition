package io.github.harrythecake.cakelua.lib;

import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain data that leaves a Lua state (storage, pack events) and comes back as fresh tables in another (or the same)
 * state: nil, booleans, finite numbers, strings, and tables whose keys are all strings or exactly 1..n. Java side:
 * {@code null}, {@link Boolean}, {@link Double}, {@link String}, unmodifiable {@link Map} (string keys, in order) and
 * {@link List}.
 * <p>
 * Reading a table uses raw access only ({@code next}/{@code rawget}): no metamethod and no script code runs inside
 * Java. Depth, node count and size are capped, so a cyclic or huge table is a clean Lua error, never a hang.
 */
public final class LuaData {
	public static final int MAX_DEPTH = 32;
	public static final int MAX_NODES = 100_000;

	private LuaData() {
	}

	/** Lua text from Java text, as UTF-8 (Cobalt's own {@code valueOf(String)} keeps only Latin-1). */
	public static LuaString text(String s) {
		return LuaString.valueOf(s.getBytes(StandardCharsets.UTF_8));
	}

	/** Java text from Lua text (UTF-8; broken bytes become U+FFFD). */
	public static String string(LuaString s) {
		byte[] bytes = new byte[s.length()];
		s.copyTo(bytes, 0);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	/**
	 * Lua → data.
	 *
	 * @param maxBytes The largest JSON size it may have (checked while converting).
	 * @param what     What the data is for, in error messages ("storage value").
	 */
	public static @Nullable Object toJava(LuaValue value, long maxBytes, String what) throws LuaError {
		Converter c = new Converter(maxBytes, what);
		return c.convert(value, 0);
	}

	private static final class Converter {
		final long maxBytes;
		final String what;
		long bytes;
		int nodes;

		Converter(long maxBytes, String what) {
			this.maxBytes = maxBytes;
			this.what = what;
		}

		void count(long n) throws LuaError {
			bytes += n;
			if (++nodes > MAX_NODES) throw new LuaError(what + " has more than " + MAX_NODES + " values");
			if (bytes > maxBytes) throw new LuaError(what + " is too big (the limit is " + maxBytes + " bytes)");
		}

		@Nullable Object convert(LuaValue v, int depth) throws LuaError {
			switch (v.type()) {
				case Constants.TNIL:
					count(4);
					return null;
				case Constants.TBOOLEAN:
					count(5);
					return v.toBoolean();
				case Constants.TNUMBER: {
					double d = v.toDouble();
					if (!Double.isFinite(d)) throw new LuaError(what + " can't hold nan or inf");
					count(24);
					return d;
				}
				case Constants.TSTRING: {
					LuaString s = (LuaString) v;
					count(s.length() + 2L);
					return string(s);
				}
				case Constants.TTABLE:
					return table((LuaTable) v, depth);
				default:
					throw new LuaError(what + " can't hold a " + v.typeName() + " value");
			}
		}

		Object table(LuaTable t, int depth) throws LuaError {
			if (depth >= MAX_DEPTH) throw new LuaError(what + " is nested deeper than " + MAX_DEPTH + " tables (or holds itself)");
			count(2);
			List<LuaValue> keys = new ArrayList<>();
			List<LuaValue> values = new ArrayList<>();
			boolean allStrings = true;
			LuaValue k = Constants.NIL;
			while (true) {
				Varargs n = t.next(k);
				k = n.first();
				if (k.isNil()) break;
				count(1);
				keys.add(k);
				values.add(n.arg(2));
				if (k.type() != Constants.TSTRING) allStrings = false;
			}
			int size = keys.size();
			if (!allStrings) {
				// a list: keys exactly 1..n
				boolean[] seen = new boolean[size + 1];
				for (LuaValue key : keys) {
					if (key.type() != Constants.TNUMBER) throw mixed();
					double d = key.toDouble();
					if (d != Math.floor(d) || d < 1 || d > size || seen[(int) d]) throw mixed();
					seen[(int) d] = true;
				}
				Object[] list = new Object[size];
				for (int i = 0; i < size; i++) list[(int) keys.get(i).toDouble() - 1] = convert(values.get(i), depth + 1);
				return Collections.unmodifiableList(java.util.Arrays.asList(list));
			}
			Map<String, Object> map = new LinkedHashMap<>();
			for (int i = 0; i < size; i++) {
				LuaString key = (LuaString) keys.get(i);
				count(key.length() + 3L);
				map.put(string(key), convert(values.get(i), depth + 1));
			}
			return Collections.unmodifiableMap(map);
		}

		LuaError mixed() {
			return new LuaError(what + ": a table's keys must be all strings, or exactly 1, 2, 3, ... (a list)");
		}
	}

	/** Data → a fresh Lua value (new tables every time: nothing is shared). */
	public static LuaValue toLua(@Nullable Object data) {
		if (data == null) return Constants.NIL;
		if (data instanceof Boolean b) return ValueFactory.valueOf(b);
		if (data instanceof Number n) {
			double d = n.doubleValue();
			if (d == Math.rint(d) && Math.abs(d) <= Integer.MAX_VALUE) return ValueFactory.valueOf((int) d);
			return ValueFactory.valueOf(d);
		}
		if (data instanceof String s) return text(s);
		LuaTable t = new LuaTable();
		if (data instanceof List<?> list) {
			for (int i = 0; i < list.size(); i++) t.rawset(i + 1, toLua(list.get(i)));
		} else if (data instanceof Map<?, ?> map) {
			for (Map.Entry<?, ?> e : map.entrySet()) {
				if (e.getValue() == null) continue;
				try {
					t.rawset(text(String.valueOf(e.getKey())), toLua(e.getValue()));
				} catch (LuaError impossible) {
					throw new IllegalStateException(impossible); // only nil and NaN keys fail, and a string key is neither
				}
			}
		}
		return t;
	}

	/** Data → compact JSON (numbers that are whole are written without a fraction). */
	public static String json(@Nullable Object data) {
		StringBuilder sb = new StringBuilder();
		write(sb, data);
		return sb.toString();
	}

	private static void write(StringBuilder sb, @Nullable Object data) {
		if (data == null) {
			sb.append("null");
		} else if (data instanceof Boolean b) {
			sb.append(b);
		} else if (data instanceof Number n) {
			double d = n.doubleValue();
			if (d == Math.rint(d) && Math.abs(d) < 1e15) sb.append((long) d);
			else sb.append(d);
		} else if (data instanceof String s) {
			quote(sb, s);
		} else if (data instanceof List<?> list) {
			sb.append('[');
			for (int i = 0; i < list.size(); i++) {
				if (i > 0) sb.append(',');
				write(sb, list.get(i));
			}
			sb.append(']');
		} else if (data instanceof Map<?, ?> map) {
			sb.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : map.entrySet()) {
				if (!first) sb.append(',');
				first = false;
				quote(sb, String.valueOf(e.getKey()));
				sb.append(':');
				write(sb, e.getValue());
			}
			sb.append('}');
		} else {
			throw new IllegalArgumentException("not plain data: " + data.getClass());
		}
	}

	public static void quote(StringBuilder sb, String s) {
		sb.append('"');
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					if (c < 0x20 || c == 0x2028 || c == 0x2029) sb.append(String.format("\\u%04x", (int) c));
					else sb.append(c);
				}
			}
		}
		sb.append('"');
	}

	/** A parsed JSON(5) value → data (for files CakeLua wrote). */
	public static @Nullable Object fromJson(JValue v) {
		if (v instanceof JValue.JBool b) return b.value;
		if (v instanceof JValue.JNumber n) return Double.isFinite(n.value) ? n.value : null;
		if (v instanceof JValue.JString s) return s.value;
		if (v instanceof JValue.JArray a) {
			List<Object> list = new ArrayList<>();
			for (JValue x : a.list) list.add(fromJson(x));
			return Collections.unmodifiableList(list);
		}
		if (v instanceof JValue.JObject o) {
			Map<String, Object> map = new LinkedHashMap<>();
			for (Map.Entry<String, JValue> e : o.map.entrySet()) map.put(e.getKey(), fromJson(e.getValue()));
			return Collections.unmodifiableMap(map);
		}
		return null;
	}
}
