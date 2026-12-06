package io.github.harrythecake.cakechat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads and changes a config object's plain settings by dotted path ({@code compact.seconds}), for the
 * {@code /<mod> get|set} commands. Plain Java with no dependencies, written to be copied unchanged (apart from the
 * package line) into any Cake mod's core: the paths are the config file's own field names, so a mod's command and its
 * file always agree.
 *
 * <p>A <b>setting</b> is a public, non-static, non-transient field of type boolean, int, long, double, String or an
 * enum, found on the root object or inside a nested object field (any class outside {@code java.*}). Lists, maps and
 * arrays are not settings (a mod gives those their own commands). A {@link Spec} hides paths, limits numbers and adds
 * checks; the value text may be quoted ({@code " (x{count})"}) to keep spaces at its ends.
 */
public final class ConfigPaths {
	private ConfigPaths() {
	}

	/** What a {@link #set} did. */
	public enum Status {
		/** Changed (or already that value). */
		OK,
		/** No setting has this path. */
		UNKNOWN,
		/** Not true/false (on/off, yes/no). */
		NOT_BOOLEAN,
		/** Not a whole number. */
		NOT_WHOLE,
		/** Not a number. */
		NOT_NUMBER,
		/** Not one of the enum's names; {@link Result#detail} lists them. */
		NOT_CHOICE,
		/** Outside the {@link Spec#range}; {@link Result#detail} is "min..max". */
		OUT_OF_RANGE,
		/** A {@link Spec#check} refused it; {@link Result#detail} says why. */
		REFUSED
	}

	/**
	 * A set's outcome: the path as the config spells it, the value before and after (as {@link #get} shows them), and
	 * for a refusal what was wrong.
	 */
	public record Result(Status status, String path, String before, String after, String detail) {
		public boolean ok() {
			return status == Status.OK;
		}
	}

	/** Per-config rules: hidden paths, number ranges, extra checks. Paths are written as the config spells them. */
	public static final class Spec {
		private final Set<String> hidden = new HashSet<>();
		private final Map<String, double[]> ranges = new HashMap<>();
		private final Map<String, Function<String, String>> checks = new HashMap<>();

		public static Spec of() {
			return new Spec();
		}

		/** These paths (and everything under them) are neither shown nor changed, e.g. a file-format version. */
		public Spec hide(String... paths) {
			hidden.addAll(List.of(paths));
			return this;
		}

		/** A number setting must stay within min..max (both included). */
		public Spec range(String path, double min, double max) {
			ranges.put(path, new double[] {min, max});
			return this;
		}

		/** {@code check} gets the new value as text and returns why it's refused, or null to accept it. */
		public Spec check(String path, Function<String, String> check) {
			checks.put(path, check);
			return this;
		}

		boolean hides(String path) {
			for (String h : hidden) {
				if (path.equals(h) || path.startsWith(h + ".")) {
					return true;
				}
			}
			return false;
		}
	}

	/** Every setting's path, in field order (nested objects in place), with its current value as {@link #get} shows it. */
	public static Map<String, String> values(Object root, Spec spec) {
		Map<String, String> out = new LinkedHashMap<>();
		for (Map.Entry<String, Slot> e : slots(root, spec).entrySet()) {
			out.put(e.getKey(), e.getValue().text());
		}
		return out;
	}

	/** Every setting's path. */
	public static List<String> paths(Object root, Spec spec) {
		return new ArrayList<>(slots(root, spec).keySet());
	}

	/** The path as the config spells it (paths match ignoring case), or null when there's no such setting. */
	public static String find(Object root, Spec spec, String path) {
		Slot s = slot(root, spec, path);
		return s == null ? null : s.path;
	}

	/** A setting's value as text (a String as it is, an enum by name, numbers and booleans plainly); null = no such setting. */
	public static String get(Object root, Spec spec, String path) {
		Slot s = slot(root, spec, path);
		return s == null ? null : s.text();
	}

	/** Values worth suggesting for a setting: true/false, an enum's names, else the current value; empty when unknown. */
	public static List<String> hints(Object root, Spec spec, String path) {
		Slot s = slot(root, spec, path);
		if (s == null) {
			return List.of();
		}
		Class<?> type = s.field.getType();
		if (type == boolean.class) {
			return List.of("true", "false");
		}
		if (type.isEnum()) {
			List<String> names = new ArrayList<>();
			for (Object c : type.getEnumConstants()) {
				names.add(((Enum<?>) c).name().toLowerCase(Locale.ROOT));
			}
			return names;
		}
		String now = s.text();
		return List.of(type == String.class ? quoteIfNeeded(now) : now);
	}

	/**
	 * Changes one setting from text. Nothing changes unless the result is {@link Status#OK}. Booleans take
	 * true/false, on/off, yes/no; enums their name in any case; a value in double quotes loses the quotes (so
	 * {@code " (x{count})"} keeps its leading space, and {@code ""} is the empty text).
	 */
	public static Result set(Object root, Spec spec, String path, String raw) {
		Slot s = slot(root, spec, path);
		if (s == null) {
			return new Result(Status.UNKNOWN, path, null, null, null);
		}
		String before = s.text();
		String text = unquote(raw == null ? "" : raw.strip());
		Class<?> type = s.field.getType();
		Object value;
		if (type == boolean.class) {
			String t = text.toLowerCase(Locale.ROOT);
			if (t.equals("true") || t.equals("on") || t.equals("yes")) {
				value = true;
			} else if (t.equals("false") || t.equals("off") || t.equals("no")) {
				value = false;
			} else {
				return refuse(Status.NOT_BOOLEAN, s, before, null);
			}
		} else if (type == int.class || type == long.class) {
			long n;
			try {
				n = Long.parseLong(text);
			} catch (NumberFormatException e) {
				return refuse(Status.NOT_WHOLE, s, before, null);
			}
			if (type == int.class && (n < Integer.MIN_VALUE || n > Integer.MAX_VALUE)) {
				return refuse(Status.OUT_OF_RANGE, s, before, Integer.MIN_VALUE + ".." + Integer.MAX_VALUE);
			}
			Result r = rangeCheck(spec, s, before, n);
			if (r != null) {
				return r;
			}
			value = type == int.class ? (Object) (int) n : (Object) n;
		} else if (type == double.class) {
			double d;
			try {
				d = Double.parseDouble(text);
			} catch (NumberFormatException e) {
				return refuse(Status.NOT_NUMBER, s, before, null);
			}
			if (Double.isNaN(d) || Double.isInfinite(d)) {
				return refuse(Status.NOT_NUMBER, s, before, null);
			}
			Result r = rangeCheck(spec, s, before, d);
			if (r != null) {
				return r;
			}
			value = d;
		} else if (type.isEnum()) {
			value = null;
			List<String> names = new ArrayList<>();
			for (Object c : type.getEnumConstants()) {
				String name = ((Enum<?>) c).name();
				names.add(name.toLowerCase(Locale.ROOT));
				if (name.equalsIgnoreCase(text)) {
					value = c;
				}
			}
			if (value == null) {
				return refuse(Status.NOT_CHOICE, s, before, String.join(", ", names));
			}
		} else {
			value = text;
		}
		Function<String, String> check = spec.checks.get(s.path);
		if (check != null) {
			String why = check.apply(text);
			if (why != null) {
				return refuse(Status.REFUSED, s, before, why);
			}
		}
		try {
			s.field.set(s.owner, value);
		} catch (IllegalAccessException e) {
			return refuse(Status.UNKNOWN, s, before, null);
		}
		return new Result(Status.OK, s.path, before, s.text(), null);
	}

	/** Takes off one pair of surrounding double quotes; anything else is returned as it is. */
	public static String unquote(String text) {
		if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
			return text.substring(1, text.length() - 1);
		}
		return text;
	}

	/** Text as a command would need it to keep its spaces at the ends (or to be empty): in quotes then. */
	public static String quoteIfNeeded(String text) {
		if (text.isEmpty() || !text.equals(text.strip()) || text.contains("  ")) {
			return "\"" + text + "\"";
		}
		return text;
	}

	private static Result rangeCheck(Spec spec, Slot s, String before, double n) {
		double[] range = spec.ranges.get(s.path);
		if (range != null && (n < range[0] || n > range[1])) {
			return refuse(Status.OUT_OF_RANGE, s, before, plain(range[0]) + ".." + plain(range[1]));
		}
		return null;
	}

	private static String plain(double d) {
		return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
	}

	private static Result refuse(Status status, Slot s, String before, String detail) {
		return new Result(status, s.path, before, before, detail);
	}

	/** One setting: the object holding it and its field. */
	private record Slot(String path, Object owner, Field field) {
		String text() {
			try {
				Object v = field.get(owner);
				if (v == null) {
					return "";
				}
				if (v instanceof Enum<?> e) {
					return e.name().toLowerCase(Locale.ROOT);
				}
				return v.toString();
			} catch (IllegalAccessException e) {
				return "";
			}
		}
	}

	private static Slot slot(Object root, Spec spec, String path) {
		if (path == null) {
			return null;
		}
		for (Map.Entry<String, Slot> e : slots(root, spec).entrySet()) {
			if (e.getKey().equalsIgnoreCase(path)) {
				return e.getValue();
			}
		}
		return null;
	}

	private static Map<String, Slot> slots(Object root, Spec spec) {
		Map<String, Slot> out = new LinkedHashMap<>();
		collect(root, "", spec, out, 0);
		return out;
	}

	private static void collect(Object owner, String prefix, Spec spec, Map<String, Slot> out, int depth) {
		if (owner == null || depth > 8) {
			return;
		}
		for (Field f : owner.getClass().getFields()) {
			int mod = f.getModifiers();
			if (Modifier.isStatic(mod) || Modifier.isTransient(mod) || Modifier.isFinal(mod)) {
				continue;
			}
			String path = prefix + f.getName();
			if (spec.hides(path)) {
				continue;
			}
			Class<?> type = f.getType();
			if (isSetting(type)) {
				out.put(path, new Slot(path, owner, f));
			} else if (!type.isPrimitive() && !type.isArray() && !type.getName().startsWith("java.")) {
				try {
					collect(f.get(owner), path + ".", spec, out, depth + 1);
				} catch (IllegalAccessException ignored) {
					// a public field is always readable
				}
			}
		}
	}

	private static boolean isSetting(Class<?> type) {
		return type == boolean.class || type == int.class || type == long.class || type == double.class
				|| type == String.class || type.isEnum();
	}
}
