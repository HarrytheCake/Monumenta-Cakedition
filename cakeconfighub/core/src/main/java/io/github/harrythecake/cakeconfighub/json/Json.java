package io.github.harrythecake.cakeconfighub.json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-Java JSON for CakeCloud, with no library: {@link #parse} reads JSON or JSON5 (through {@link Json5}) into
 * {@code Map<String, Object>} (insertion order kept), {@code List<Object>}, {@code String}, {@code Long} (whole
 * numbers), {@code Double}, {@code Boolean} and {@code null}; {@link #write} writes those back as standard JSON (which
 * is also valid JSON5, so a CakeConfighub profile written here stays readable there).
 */
public final class Json {
	private Json() {
	}

	/**
	 * Parses JSON or JSON5 text; throws {@link Json5Exception} on bad input, also on text nested deeper than
	 * {@link Json5#MAX_DEPTH} (so the recursive helpers here never see deeper values from outside).
	 */
	public static Object parse(String text, String file) {
		return toJava(Json5.parse(text, file));
	}

	/** Parses text that must be an object; throws {@link Json5Exception} otherwise. */
	@SuppressWarnings("unchecked")
	public static Map<String, Object> parseObject(String text, String file) {
		Object o = parse(text, file);
		if (!(o instanceof Map)) {
			throw new Json5Exception(file, 1, "expected an object");
		}
		return (Map<String, Object>) o;
	}

	public static Object toJava(JValue v) {
		if (v instanceof JValue.JObject o) {
			Map<String, Object> m = new LinkedHashMap<>();
			o.map.forEach((k, x) -> m.put(k, toJava(x)));
			return m;
		}
		if (v instanceof JValue.JArray a) {
			List<Object> l = new ArrayList<>(a.list.size());
			a.list.forEach(x -> l.add(toJava(x)));
			return l;
		}
		if (v instanceof JValue.JString s) {
			return s.value;
		}
		if (v instanceof JValue.JNumber n) {
			double d = n.value;
			if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 9.007199254740992E15) {
				return (long) d;
			}
			return d;
		}
		if (v instanceof JValue.JBool b) {
			return b.value;
		}
		return null;
	}

	/** Standard JSON; {@code pretty} = tab-indented, one key per line. */
	public static String write(Object value, boolean pretty) {
		StringBuilder sb = new StringBuilder();
		write(sb, value, pretty, 0);
		if (pretty) {
			sb.append('\n');
		}
		return sb.toString();
	}

	private static void write(StringBuilder sb, Object v, boolean pretty, int depth) {
		if (v == null) {
			sb.append("null");
		} else if (v instanceof String s) {
			string(sb, s);
		} else if (v instanceof Boolean b) {
			sb.append(b);
		} else if (v instanceof Double d) {
			if (d.isNaN() || d.isInfinite()) {
				sb.append("null");
			} else if (d == Math.rint(d) && Math.abs(d) < 1e15) {
				sb.append((long) d.doubleValue()).append(".0");
			} else {
				sb.append(d);
			}
		} else if (v instanceof Float f) {
			write(sb, f.doubleValue(), pretty, depth);
		} else if (v instanceof Number n) {
			sb.append(n.longValue());
		} else if (v instanceof Map<?, ?> m) {
			if (m.isEmpty()) {
				sb.append("{}");
				return;
			}
			sb.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : m.entrySet()) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				newline(sb, pretty, depth + 1);
				string(sb, String.valueOf(e.getKey()));
				sb.append(pretty ? ": " : ":");
				write(sb, e.getValue(), pretty, depth + 1);
			}
			newline(sb, pretty, depth);
			sb.append('}');
		} else if (v instanceof List<?> l) {
			if (l.isEmpty()) {
				sb.append("[]");
				return;
			}
			sb.append('[');
			boolean first = true;
			for (Object x : l) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				newline(sb, pretty, depth + 1);
				write(sb, x, pretty, depth + 1);
			}
			newline(sb, pretty, depth);
			sb.append(']');
		} else {
			string(sb, v.toString());
		}
	}

	/**
	 * One fixed text per value, for comparing and hashing: keys sorted, no spaces, and a number written the same
	 * whether it was read as 1 or 1.0 (so a file that went through another JSON writer still compares equal).
	 */
	public static String canonical(Object value) {
		StringBuilder sb = new StringBuilder();
		canonical(sb, value);
		return sb.toString();
	}

	private static void canonical(StringBuilder sb, Object v) {
		if (v instanceof Map<?, ?> m) {
			List<String> keys = new java.util.ArrayList<>();
			for (Object k : m.keySet()) {
				keys.add(String.valueOf(k));
			}
			java.util.Collections.sort(keys);
			sb.append('{');
			for (int i = 0; i < keys.size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				string(sb, keys.get(i));
				sb.append(':');
				canonical(sb, m.get(keys.get(i)));
			}
			sb.append('}');
		} else if (v instanceof List<?> l) {
			sb.append('[');
			for (int i = 0; i < l.size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				canonical(sb, l.get(i));
			}
			sb.append(']');
		} else if (v instanceof Double || v instanceof Float) {
			double d = ((Number) v).doubleValue();
			if (d == Math.rint(d) && Math.abs(d) < 9.007199254740992e15) {
				sb.append((long) d);
			} else {
				write(sb, d, false, 0);
			}
		} else {
			write(sb, v, false, 0);
		}
	}

	private static void newline(StringBuilder sb, boolean pretty, int depth) {
		if (pretty) {
			sb.append('\n');
			sb.append("\t".repeat(depth));
		}
	}

	private static void string(StringBuilder sb, String s) {
		sb.append('"');
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				case '\b' -> sb.append("\\b");
				case '\f' -> sb.append("\\f");
				default -> {
					if (c < 0x20 || c == 0x2028 || c == 0x2029) {
						sb.append(String.format("\\u%04x", (int) c));
					} else {
						sb.append(c);
					}
				}
			}
		}
		sb.append('"');
	}

	// small typed getters for the plain-Java maps

	@SuppressWarnings("unchecked")
	public static Map<String, Object> obj(Object o) {
		return o instanceof Map ? (Map<String, Object>) o : null;
	}

	public static String str(Object o) {
		return o instanceof String s ? s : null;
	}

	public static long num(Object o, long fallback) {
		return o instanceof Number n ? n.longValue() : fallback;
	}
}
