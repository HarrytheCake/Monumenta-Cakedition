package io.github.harrythecake.cakeconfighub.configmap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * How a mod writes a hotkey of its own in its config file (option {@code type: "key"}, map field {@code format}), and
 * the one canonical form every format is read into: Minecraft's key name ({@code key.keyboard.g}, {@code key.mouse.left},
 * {@code key.keyboard.unknown} = not bound) plus the modifiers alt / control / shift, as text
 * {@code "control+key.keyboard.g"} (modifiers sorted, joined with "+", then the key). That canonical form is the typed
 * value of a key option (hub, pack defaults) and becomes a shared {@code key} value, the same kind vanilla key bindings
 * use, so a profile holds every hotkey alike.
 *
 * <p>A file value is read as one of: {@link Status#KEY} (a key + modifiers the canonical form holds), {@link Status#COMBO}
 * (a real hotkey of that format the canonical form can't hold, e.g. MaLiLib's "M,A" = hold M, press A) or
 * {@link Status#BAD} (not that format at all). Only KEY values are shared or written over; a COMBO or BAD value stays the
 * player's own. A canonical value a format can't write ({@link #write} null) isn't written.
 *
 * <p>Formats (each checked against live config files the mod wrote; see PROGRESS-shared.md "Key type"):
 * <ul>
 * <li>{@code vanilla}: the key name alone, no modifiers ("key.keyboard.left.shift"; Shulker Box Tooltip's
 * {@code previewKey.code}).</li>
 * <li>{@code malilib}: MaLiLib's key list ("LEFT_CONTROL,LEFT_ALT,S"; "" = not bound): GLFW's key names without
 * {@code GLFW_KEY_}, mouse buttons {@code BUTTON_1..8}. Written: LEFT_CONTROL, LEFT_SHIFT, LEFT_ALT (those present, in
 * that order), then the key. Read: only a list written exactly that way is a KEY (so every read value is written back
 * unchanged); right-hand modifiers before a key, two plain keys ("M,A"), modifiers after the key or in another order:
 * COMBO (kept).</li>
 * <li>{@code rei}: Roughly Enough Items' object {@code { keyCode: "<key name>", modifier: <bits> }}; the option's key is
 * the object. The bits are Cloth Config's {@code Modifier} (REI's public source; author's answer K3, 2026-12-10): alt 1,
 * control 2, shift 4, OR-ed into a short (the live file's Ctrl+O default = 2). Any other bit (a newer REI) makes the value
 * COMBO (kept); a negative or non-whole number, or one over a short, is BAD.</li>
 * <li>{@code emi}: EMI's text in {@code emi.css} ({@code "ctrl shift key.mouse.left"}): modifier words, one space each,
 * then Minecraft's key name; {@code "key.keyboard.unknown"} = not bound. Live files (EMI 1.0.30, 1.1.22, 1.1.24) show
 * {@code ctrl}, {@code shift} and the order {@code ctrl shift}; Alt isn't in one yet, so {@code alt ...} is COMBO (kept)
 * and a value with Alt isn't written. A key EMI writes several times ({@link ConfigDoc.Repeated}: one line per bind) is
 * COMBO too.</li>
 * </ul>
 */
public enum KeyFormat {
	VANILLA("vanilla") {
		@Override
		public Parsed parse(Object raw) {
			if (!(raw instanceof String s) || !knownKey(s)) {
				return Parsed.BAD;
			}
			return new Parsed(Status.KEY, new Combo(s, List.of()));
		}

		@Override
		public Object write(Combo c) {
			return c.modifiers().isEmpty() ? c.key() : null;
		}
	},

	MALILIB("malilib") {
		@Override
		public Parsed parse(Object raw) {
			if (!(raw instanceof String s)) {
				return Parsed.BAD;
			}
			if (s.isEmpty()) {
				return new Parsed(Status.KEY, Combo.UNBOUND);
			}
			if (s.length() > MAX_TEXT) {
				return Parsed.BAD;
			}
			String[] tokens = s.split(",", -1);
			List<String> keys = new ArrayList<>();
			for (String t : tokens) {
				String key = MALILIB_TO_KEY.get(t.trim());
				if (key == null) {
					return Parsed.BAD;  // not a MaLiLib key name (or an empty part)
				}
				keys.add(key);
			}
			// modifiers first (left-hand ones only: they are what "control" writes back), then exactly one key
			Set<String> mods = new LinkedHashSet<>();
			for (int i = 0; i < keys.size() - 1; i++) {
				String m = LEFT_MODIFIER_OF.get(keys.get(i));
				if (m == null || !mods.add(m)) {
					return new Parsed(Status.COMBO, null);
				}
			}
			Combo c = new Combo(keys.get(keys.size() - 1), List.copyOf(mods));
			// only what is written back exactly as it was counts (MaLiLib may care about the order keys are pressed in)
			return s.equals(write(c)) ? new Parsed(Status.KEY, c) : new Parsed(Status.COMBO, null);
		}

		@Override
		public Object write(Combo c) {
			if (c.unbound()) {
				return "";
			}
			String main = KEY_TO_MALILIB.get(c.key());
			if (main == null) {
				return null;
			}
			StringBuilder sb = new StringBuilder();
			for (String m : MALILIB_MODIFIER_ORDER) {
				if (c.modifiers().contains(m)) {
					sb.append(KEY_TO_MALILIB.get(LEFT_KEY_OF.get(m))).append(',');
				}
			}
			return sb.append(main).toString();
		}
	},

	REI("rei") {
		private static final String KEY_CODE = "keyCode";
		private static final String MODIFIER = "modifier";
		/**
		 * REI's modifier bits: Cloth Config's {@code Modifier} constants (ALT 1, CONTROL 2, SHIFT 4; only the constants were
		 * read, author's answer K3); the live file's Ctrl+O default (2) agrees.
		 */
		private static final Map<String, Integer> KNOWN_BITS = Map.of("alt", 1, "control", 2, "shift", 4);
		/** The modifier is a short: anything above it isn't REI's value. Bits other than KNOWN_BITS: kept, never written. */
		private static final int MAX_MODIFIER = Short.MAX_VALUE;

		@Override
		public List<String> fields() {
			return List.of(KEY_CODE, MODIFIER);
		}

		@Override
		public Parsed parse(Object raw) {
			if (!(raw instanceof Fields f) || !(f.values().get(KEY_CODE) instanceof String key) || !knownKey(key)
					|| !(f.values().get(MODIFIER) instanceof Number n)) {
				return Parsed.BAD;
			}
			double d = n.doubleValue();
			if (d != Math.rint(d) || d < 0 || d > MAX_MODIFIER) {
				return Parsed.BAD;
			}
			int bits = (int) d;
			List<String> mods = new ArrayList<>();
			for (Map.Entry<String, Integer> e : KNOWN_BITS.entrySet()) {
				if ((bits & e.getValue()) != 0) {
					mods.add(e.getKey());
					bits &= ~e.getValue();
				}
			}
			if (bits != 0 || (UNBOUND_KEY.equals(key) && !mods.isEmpty())) {
				return new Parsed(Status.COMBO, null);
			}
			return new Parsed(Status.KEY, new Combo(key, mods));
		}

		@Override
		public Object write(Combo c) {
			long bits = 0;
			for (String m : c.modifiers()) {
				Integer b = KNOWN_BITS.get(m);
				if (b == null) {
					return null;
				}
				bits |= b;
			}
			Map<String, Object> out = new LinkedHashMap<>();
			out.put(KEY_CODE, c.key());
			out.put(MODIFIER, bits);
			return new Fields(out);
		}
	},

	EMI("emi") {
		/** EMI's modifier words seen in live files ("ctrl shift key.mouse.left") → canonical modifiers. */
		private static final Map<String, String> KNOWN_WORDS = Map.of("ctrl", "control", "shift", "shift");
		/** The order EMI writes them in. */
		private static final List<String> WRITE_ORDER = List.of("control", "shift");

		@Override
		public Parsed parse(Object raw) {
			if (raw instanceof ConfigDoc.Repeated r) {
				// several binds for one action (EMI's view-recipes: R and left click): a real hotkey, not one key
				if (r.values().isEmpty()) {
					return Parsed.BAD;
				}
				for (String v : r.values()) {
					if (parse(v).status() == Status.BAD) {
						return Parsed.BAD;
					}
				}
				return new Parsed(Status.COMBO, null);
			}
			if (!(raw instanceof String s) || s.isBlank() || s.length() > MAX_TEXT) {
				return Parsed.BAD;
			}
			String[] tokens = s.trim().split(" +");
			String key = tokens[tokens.length - 1];
			if (!knownKey(key)) {
				return Parsed.BAD;
			}
			List<String> mods = new ArrayList<>();
			boolean unconfirmed = false;
			for (int i = 0; i < tokens.length - 1; i++) {
				String m = KNOWN_WORDS.get(tokens[i]);
				if (m == null && tokens[i].equals("alt")) {
					m = "alt";
					unconfirmed = true;  // EMI's word for Alt isn't in a live file yet: kept, never written
				}
				if (m == null) {
					return Parsed.BAD;
				}
				if (mods.contains(m)) {
					return new Parsed(Status.COMBO, null);
				}
				mods.add(m);
			}
			Combo c = unconfirmed ? null : Combo.of(key, mods);
			// only what is written back exactly as it was counts (order "ctrl shift", one space each)
			return c != null && s.equals(write(c)) ? new Parsed(Status.KEY, c) : new Parsed(Status.COMBO, null);
		}

		@Override
		public Object write(Combo c) {
			for (String m : c.modifiers()) {
				if (!WRITE_ORDER.contains(m)) {
					return null;
				}
			}
			StringBuilder sb = new StringBuilder();
			for (String m : WRITE_ORDER) {
				if (c.modifiers().contains(m)) {
					sb.append(m.equals("control") ? "ctrl" : m).append(' ');
				}
			}
			return sb.append(c.key()).toString();
		}
	};

	/** The canonical key name of "not bound". */
	public static final String UNBOUND_KEY = "key.keyboard.unknown";
	/** The modifiers a key may have, in canonical (sorted) order: the same as a shared key value's. */
	public static final List<String> MODIFIERS = List.of("alt", "control", "shift");
	/** A file's key text longer than this isn't read (every real one is far shorter). */
	public static final int MAX_TEXT = 256;

	/** The map's name of the format ({@code format: "malilib"}). */
	public final String id;

	KeyFormat(String id) {
		this.id = id;
	}

	/** The format with this map name, or null. */
	public static KeyFormat of(String id) {
		for (KeyFormat f : values()) {
			if (f.id.equals(id)) {
				return f;
			}
		}
		return null;
	}

	/** The map names of every format, for messages. */
	public static String ids() {
		List<String> out = new ArrayList<>();
		for (KeyFormat f : values()) {
			out.add(f.id);
		}
		return String.join(", ", out);
	}

	/**
	 * The fields under the option's key that together hold one hotkey (REI: keyCode + modifier), or empty when the
	 * option's key holds the whole value as one text.
	 */
	public List<String> fields() {
		return List.of();
	}

	/** A file value (the text, or {@link Fields} for a format with {@link #fields}) read in this format. */
	public abstract Parsed parse(Object raw);

	/**
	 * A canonical key as this format writes it: the text, or {@link Fields} for a format with {@link #fields}; null when
	 * the format can't hold it (then nothing is written).
	 */
	public abstract Object write(Combo c);

	public boolean expresses(Combo c) {
		return c != null && write(c) != null;
	}

	/** What a file value is: a key, a real hotkey of the format the canonical form can't hold, or not this format. */
	public enum Status {
		KEY, COMBO, BAD
	}

	/** A file value read: its status and, for {@link Status#KEY}, the key. */
	public record Parsed(Status status, Combo combo) {
		static final Parsed BAD = new Parsed(Status.BAD, null);
	}

	/** A hotkey held in several fields of the file (field name → the value read or to write). */
	public record Fields(Map<String, Object> values) {
		public Fields {
			values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
		}
	}

	/** A key in canonical form: a known Minecraft key name and the modifiers (sorted alt, control, shift; no repeats). */
	public record Combo(String key, List<String> modifiers) {
		public static final Combo UNBOUND = new Combo(UNBOUND_KEY, List.of());

		public Combo {
			TreeSet<String> sorted = new TreeSet<>(modifiers);
			if (!knownKey(key) || !MODIFIERS.containsAll(sorted) || sorted.size() != modifiers.size()
					|| (UNBOUND_KEY.equals(key) && !sorted.isEmpty())) {
				throw new IllegalArgumentException("not a key: " + key + " " + modifiers);
			}
			modifiers = List.copyOf(sorted);
		}

		/** The key, or null when the name isn't a Minecraft key or the modifiers aren't alt/control/shift. */
		public static Combo of(String key, Collection<String> modifiers) {
			try {
				return new Combo(key, new ArrayList<>(modifiers));
			} catch (IllegalArgumentException | NullPointerException e) {
				return null;
			}
		}

		public boolean unbound() {
			return UNBOUND_KEY.equals(key);
		}

		/** The canonical text: {@code "alt+control+key.keyboard.g"}. */
		public String text() {
			return modifiers.isEmpty() ? key : String.join("+", modifiers) + "+" + key;
		}

		@Override
		public String toString() {
			return text();
		}
	}

	/** Canonical text ({@link Combo#text}) as a key, or null when it isn't one. */
	public static Combo canonical(String text) {
		if (text == null || text.isEmpty() || text.length() > MAX_TEXT) {
			return null;
		}
		String[] parts = text.split("\\+", -1);
		List<String> mods = new ArrayList<>();
		for (int i = 0; i < parts.length - 1; i++) {
			mods.add(parts[i].trim().toLowerCase(Locale.ROOT));
		}
		return Combo.of(parts[parts.length - 1].trim(), mods);
	}

	/** Whether this is one of Minecraft's key names ({@code InputConstants}: keyboard keys and mouse buttons 1-8). */
	public static boolean knownKey(String name) {
		return name != null && KEY_NAMES.contains(name);
	}

	// ---- key names ----

	private static final Set<String> KEY_NAMES = new LinkedHashSet<>();
	/** MaLiLib's (GLFW's) key names → Minecraft's. */
	private static final Map<String, String> MALILIB_TO_KEY = new LinkedHashMap<>();
	private static final Map<String, String> KEY_TO_MALILIB = new LinkedHashMap<>();
	/** Left-hand modifier keys → the modifier they stand for in MaLiLib's lists. */
	private static final Map<String, String> LEFT_MODIFIER_OF = Map.of(
			"key.keyboard.left.alt", "alt", "key.keyboard.left.control", "control", "key.keyboard.left.shift", "shift");
	private static final Map<String, String> LEFT_KEY_OF = Map.of(
			"alt", "key.keyboard.left.alt", "control", "key.keyboard.left.control", "shift", "key.keyboard.left.shift");
	/** The order MaLiLib's lists are written in (a live file: "LEFT_CONTROL,LEFT_ALT,S"). */
	private static final List<String> MALILIB_MODIFIER_ORDER = List.of("control", "shift", "alt");

	private static void key(String minecraft, String malilib) {
		KEY_NAMES.add(minecraft);
		if (malilib != null) {
			MALILIB_TO_KEY.put(malilib, minecraft);
			KEY_TO_MALILIB.put(minecraft, malilib);
		}
	}

	static {
		key(UNBOUND_KEY, null);
		key("key.mouse.left", "BUTTON_1");
		key("key.mouse.right", "BUTTON_2");
		key("key.mouse.middle", "BUTTON_3");
		for (int i = 4; i <= 8; i++) {
			key("key.mouse." + i, "BUTTON_" + i);
		}
		for (char c = '0'; c <= '9'; c++) {
			key("key.keyboard." + c, String.valueOf(c));
		}
		for (char c = 'a'; c <= 'z'; c++) {
			key("key.keyboard." + c, String.valueOf(c).toUpperCase(Locale.ROOT));
		}
		for (int i = 1; i <= 25; i++) {
			key("key.keyboard.f" + i, "F" + i);
		}
		for (int i = 0; i <= 9; i++) {
			key("key.keyboard.keypad." + i, "KP_" + i);
		}
		for (String k : List.of("add", "decimal", "enter", "equal", "multiply", "divide", "subtract")) {
			key("key.keyboard.keypad." + k, "KP_" + k.toUpperCase(Locale.ROOT));
		}
		// the rest: GLFW's name with "_" → "." in lower case (LEFT_BRACKET → left.bracket), except the Windows keys
		for (String k : List.of("NUM_LOCK", "DOWN", "LEFT", "RIGHT", "UP", "APOSTROPHE", "BACKSLASH", "COMMA", "EQUAL", "GRAVE_ACCENT",
				"LEFT_BRACKET", "MINUS", "PERIOD", "RIGHT_BRACKET", "SEMICOLON", "SLASH", "SPACE", "TAB", "LEFT_ALT", "LEFT_CONTROL",
				"LEFT_SHIFT", "RIGHT_ALT", "RIGHT_CONTROL", "RIGHT_SHIFT", "ENTER", "ESCAPE", "BACKSPACE", "DELETE", "END", "HOME",
				"INSERT", "PAGE_DOWN", "PAGE_UP", "CAPS_LOCK", "PAUSE", "SCROLL_LOCK", "MENU", "PRINT_SCREEN", "WORLD_1", "WORLD_2")) {
			key("key.keyboard." + k.toLowerCase(Locale.ROOT).replace('_', '.'), k);
		}
		key("key.keyboard.left.win", "LEFT_SUPER");
		key("key.keyboard.right.win", "RIGHT_SUPER");
	}
}
