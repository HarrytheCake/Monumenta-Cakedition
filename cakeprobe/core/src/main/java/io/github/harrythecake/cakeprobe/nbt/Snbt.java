package io.github.harrythecake.cakeprobe.nbt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * SNBT ("stringified NBT") the way Minecraft 1.20.4 writes it ({@code StringTagVisitor}: compound keys sorted, keys
 * quoted only when they need it, strings in {@code "} unless they hold one, then in {@code '}) and reads it
 * ({@code TagParser}: number suffixes, typed arrays {@code [B; [I; [L;}, {@code true}/{@code false} as bytes).
 * {@link #write} is the canonical form CakeProbe hashes and stores.
 */
public final class Snbt {
	private static final Pattern SIMPLE_KEY = Pattern.compile("[A-Za-z0-9._+-]+");
	private static final Pattern DOUBLE_NOSUFFIX = Pattern.compile("[-+]?(?:[0-9]+[.]|[0-9]*[.][0-9]+)(?:e[-+]?[0-9]+)?", Pattern.CASE_INSENSITIVE);
	private static final Pattern DOUBLE = Pattern.compile("[-+]?(?:[0-9]+[.]?|[0-9]*[.][0-9]+)(?:e[-+]?[0-9]+)?d", Pattern.CASE_INSENSITIVE);
	private static final Pattern FLOAT = Pattern.compile("[-+]?(?:[0-9]+[.]?|[0-9]*[.][0-9]+)(?:e[-+]?[0-9]+)?f", Pattern.CASE_INSENSITIVE);
	private static final Pattern BYTE = Pattern.compile("[-+]?(?:0|[1-9][0-9]*)b", Pattern.CASE_INSENSITIVE);
	private static final Pattern LONG = Pattern.compile("[-+]?(?:0|[1-9][0-9]*)l", Pattern.CASE_INSENSITIVE);
	private static final Pattern SHORT = Pattern.compile("[-+]?(?:0|[1-9][0-9]*)s", Pattern.CASE_INSENSITIVE);
	private static final Pattern INT = Pattern.compile("[-+]?(?:0|[1-9][0-9]*)");

	private Snbt() {
	}

	// ---- writing ----

	public static String write(Nbt n) {
		StringBuilder sb = new StringBuilder();
		write(n, sb);
		return sb.toString();
	}

	private static void write(Nbt n, StringBuilder sb) {
		if (n instanceof Nbt.Str s) {
			sb.append(quote(s.value()));
		} else if (n instanceof Nbt.Num num) {
			sb.append(num.text());
		} else if (n instanceof Nbt.Arr a) {
			sb.append('[').append(a.type()).append(';');
			String suffix = a.type() == 'B' ? "B" : a.type() == 'L' ? "L" : "";
			for (int i = 0; i < a.values().size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				sb.append(a.values().get(i)).append(suffix);
			}
			sb.append(']');
		} else if (n instanceof Nbt.ListOf l) {
			sb.append('[');
			for (int i = 0; i < l.items().size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				write(l.items().get(i), sb);
			}
			sb.append(']');
		} else if (n instanceof Nbt.Compound c) {
			sb.append('{');
			boolean first = true;
			for (Map.Entry<String, Nbt> e : new TreeMap<>(c.map()).entrySet()) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				sb.append(SIMPLE_KEY.matcher(e.getKey()).matches() ? e.getKey() : quote(e.getKey())).append(':');
				write(e.getValue(), sb);
			}
			sb.append('}');
		}
	}

	/** Minecraft's {@code StringTag.quoteAndEscape}. */
	public static String quote(String s) {
		StringBuilder sb = new StringBuilder(" ");
		char quote = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\\') {
				sb.append('\\');
			} else if (c == '"' || c == '\'') {
				if (quote == 0) {
					quote = c == '"' ? '\'' : '"';
				}
				if (quote == c) {
					sb.append('\\');
				}
			}
			sb.append(c);
		}
		if (quote == 0) {
			quote = '"';
		}
		sb.setCharAt(0, quote);
		sb.append(quote);
		return sb.toString();
	}

	// ---- reading ----

	public static Nbt parse(String s) {
		Reader r = new Reader(s);
		Nbt n = r.value();
		r.skipWs();
		if (r.i != s.length()) {
			throw r.error("trailing data");
		}
		return n;
	}

	/** A number or a bare word, typed as Minecraft's {@code TagParser.type} does. */
	static Nbt typed(String t) {
		try {
			if (FLOAT.matcher(t).matches()) {
				return new Nbt.Num(Float.parseFloat(t.substring(0, t.length() - 1)) + "f");
			}
			if (BYTE.matcher(t).matches()) {
				return new Nbt.Num(Byte.parseByte(t.substring(0, t.length() - 1)) + "b");
			}
			if (LONG.matcher(t).matches()) {
				return new Nbt.Num(Long.parseLong(t.substring(0, t.length() - 1)) + "L");
			}
			if (SHORT.matcher(t).matches()) {
				return new Nbt.Num(Short.parseShort(t.substring(0, t.length() - 1)) + "s");
			}
			if (INT.matcher(t).matches()) {
				return new Nbt.Num(Integer.toString(Integer.parseInt(t)));
			}
			if (DOUBLE.matcher(t).matches()) {
				return new Nbt.Num(Double.parseDouble(t.substring(0, t.length() - 1)) + "d");
			}
			if (DOUBLE_NOSUFFIX.matcher(t).matches()) {
				return new Nbt.Num(Double.parseDouble(t) + "d");
			}
			if (t.equalsIgnoreCase("true")) {
				return new Nbt.Num("1b");
			}
			if (t.equalsIgnoreCase("false")) {
				return new Nbt.Num("0b");
			}
		} catch (NumberFormatException e) {
			// out of range: Minecraft keeps it as a string too
		}
		return new Nbt.Str(t);
	}

	private static final class Reader {
		final String s;
		int i;

		Reader(String s) {
			this.s = s;
		}

		IllegalArgumentException error(String what) {
			return new IllegalArgumentException("SNBT: " + what + " at " + i);
		}

		void skipWs() {
			while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
				i++;
			}
		}

		char peek() {
			skipWs();
			if (i >= s.length()) {
				throw error("unexpected end");
			}
			return s.charAt(i);
		}

		void expect(char c) {
			if (peek() != c) {
				throw error("expected '" + c + "'");
			}
			i++;
		}

		static boolean unquotedChar(char c) {
			return c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c == '_' || c == '-' || c == '.' || c == '+';
		}

		String unquoted() {
			int start = i;
			while (i < s.length() && unquotedChar(s.charAt(i))) {
				i++;
			}
			if (start == i) {
				throw error("expected a value");
			}
			return s.substring(start, i);
		}

		String quoted() {
			char q = s.charAt(i++);
			StringBuilder sb = new StringBuilder();
			while (true) {
				if (i >= s.length()) {
					throw error("unclosed string");
				}
				char c = s.charAt(i++);
				if (c == '\\') {
					if (i >= s.length()) {
						throw error("unclosed string");
					}
					char e = s.charAt(i++);
					if (e != '\\' && e != q) {
						throw error("bad escape");
					}
					sb.append(e);
				} else if (c == q) {
					return sb.toString();
				} else {
					sb.append(c);
				}
			}
		}

		String key() {
			char c = peek();
			return c == '"' || c == '\'' ? quoted() : unquoted();
		}

		Nbt value() {
			char c = peek();
			if (c == '{') {
				return compound();
			}
			if (c == '[') {
				if (i + 2 < s.length() && s.charAt(i + 2) == ';' && "BIL".indexOf(s.charAt(i + 1)) >= 0) {
					return array();
				}
				return list();
			}
			if (c == '"' || c == '\'') {
				return new Nbt.Str(quoted());
			}
			return typed(unquoted());
		}

		Nbt compound() {
			expect('{');
			Map<String, Nbt> map = new LinkedHashMap<>();
			if (peek() == '}') {
				i++;
				return new Nbt.Compound(map);
			}
			while (true) {
				String k = key();
				expect(':');
				map.put(k, value());
				char c = peek();
				i++;
				if (c == '}') {
					return new Nbt.Compound(map);
				}
				if (c != ',') {
					i--;
					throw error("expected ',' or '}'");
				}
			}
		}

		Nbt list() {
			expect('[');
			List<Nbt> items = new ArrayList<>();
			if (peek() == ']') {
				i++;
				return new Nbt.ListOf(items);
			}
			while (true) {
				items.add(value());
				char c = peek();
				i++;
				if (c == ']') {
					return new Nbt.ListOf(items);
				}
				if (c != ',') {
					i--;
					throw error("expected ',' or ']'");
				}
			}
		}

		Nbt array() {
			expect('[');
			char type = s.charAt(i);
			i += 2;
			List<Long> values = new ArrayList<>();
			if (peek() == ']') {
				i++;
				return new Nbt.Arr(type, values);
			}
			while (true) {
				String t = unquoted();
				String lower = t.toLowerCase(Locale.ROOT);
				if (type == 'B' && lower.endsWith("b") || type == 'L' && lower.endsWith("l")) {
					t = t.substring(0, t.length() - 1);
				}
				try {
					values.add(Long.parseLong(t));
				} catch (NumberFormatException e) {
					throw error("bad array number '" + t + "'");
				}
				char c = peek();
				i++;
				if (c == ']') {
					return new Nbt.Arr(type, values);
				}
				if (c != ',') {
					i--;
					throw error("expected ',' or ']'");
				}
			}
		}
	}
}
