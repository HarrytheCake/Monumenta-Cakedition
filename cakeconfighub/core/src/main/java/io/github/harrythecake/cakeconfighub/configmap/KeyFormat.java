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
 * <p><b>Key lists</b> (author's answer K1, 2026-12-10): a hotkey that is several keys held together in order (MaLiLib's
 * "M,A" = hold M, press A; "RIGHT_CONTROL,G"; "LEFT_ALT,LEFT_CONTROL,S") is a {@link KeyList}: Minecraft's key names in
 * order, modifier keys included as keys ({@code key.keyboard.left.control}), canonical text joined with ","
 * ({@code "key.keyboard.m,key.keyboard.a"}); it is shared as a {@code keys} value. A list that is exactly the left-hand
 * modifier keys in the order control, shift, alt and then one key ({@link Combo#keys}) <i>is</i> that {@link Combo}
 * ({@link #ofKeys}), so "LEFT_CONTROL,M" stays control+M and still meets vanilla key bindings; any other list only meets
 * other key lists. Up to {@link #MAX_KEYS} keys, no repeats, never "not bound".
 *
 * <p>A file value is read as one of: {@link Status#KEY} (a {@link Hotkey} the canonical form holds: a key + modifiers or a
 * key list), {@link Status#COMBO} (a real hotkey of that format the canonical form can't hold: EMI's action bound to two
 * keys on two lines (alternatives, not keys held together), a REI modifier bit it doesn't know, a MaLiLib list with spaces,
 * a repeated key or over {@link #MAX_KEYS} keys) or {@link Status#BAD} (not that format at all). Only KEY values are
 * shared or written over; a COMBO or BAD value stays the player's own. A canonical value a format can't write
 * ({@link #write} null: a key list for every format but malilib) isn't written.
 *
 * <p>Formats (each checked against live config files the mod wrote; see PROGRESS-shared.md "Key type"):
 * <ul>
 * <li>{@code vanilla}: the key name alone, no modifiers ("key.keyboard.left.shift"; Shulker Box Tooltip's
 * {@code previewKey.code}).</li>
 * <li>{@code malilib}: MaLiLib's key list ("LEFT_CONTROL,LEFT_ALT,S"; "" = not bound): GLFW's key names without
 * {@code GLFW_KEY_}, mouse buttons {@code BUTTON_1..8}, joined with "," in the order they are held. A key + modifiers is
 * written LEFT_CONTROL, LEFT_SHIFT, LEFT_ALT (those present, in that order), then the key; a {@link KeyList} as its keys
 * in order. Read: every list of MaLiLib names is a KEY (a {@link Combo} when {@link #ofKeys} makes one, else a key
 * list), as long as it is written back exactly as it was read (no spaces, no repeats, at most {@link #MAX_KEYS}); else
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
		public Object write(Hotkey h) {
			return h instanceof Combo c && c.modifiers().isEmpty() ? c.key() : null;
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
			Hotkey h = ofKeys(keys);  // null: a key held twice, or more than MAX_KEYS
			// only what is written back exactly as it was counts (MaLiLib cares about the order keys are held in)
			return h != null && s.equals(write(h)) ? new Parsed(Status.KEY, h) : new Parsed(Status.COMBO, null);
		}

		@Override
		public Object write(Hotkey h) {
			if (h instanceof Combo c && c.unbound()) {
				return "";
			}
			List<String> names = new ArrayList<>();
			for (String k : h.keys()) {
				String name = KEY_TO_MALILIB.get(k);
				if (name == null) {
					return null;
				}
				names.add(name);
			}
			return String.join(",", names);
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
		public Object write(Hotkey h) {
			if (!(h instanceof Combo c)) {
				return null;  // REI holds one key + modifier bits, never several keys
			}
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
				// several binds for one action (EMI's view-recipes: R or left click): alternatives, not keys held together
				// (a key list would mean "all of these at once"), so kept as the instance's own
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
		public Object write(Hotkey h) {
			if (!(h instanceof Combo c)) {
				return null;  // EMI's bind is modifier words + one key; a line per bind is an alternative, not keys held together
			}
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
	/** The most keys a {@link KeyList} holds (live MaLiLib lists have 2-3; a longer one stays the instance's own). */
	public static final int MAX_KEYS = 8;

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
	 * A canonical hotkey as this format writes it: the text, or {@link Fields} for a format with {@link #fields}; null when
	 * the format can't hold it (then nothing is written). Only malilib writes a {@link KeyList}.
	 */
	public abstract Object write(Hotkey h);

	public boolean expresses(Hotkey h) {
		return h != null && write(h) != null;
	}

	/** What a file value is: a key, a real hotkey of the format the canonical form can't hold, or not this format. */
	public enum Status {
		KEY, COMBO, BAD
	}

	/** A file value read: its status and, for {@link Status#KEY}, the hotkey. */
	public record Parsed(Status status, Hotkey hotkey) {
		static final Parsed BAD = new Parsed(Status.BAD, null);

		/** The hotkey when it is one key + modifiers, else null. */
		public Combo combo() {
			return hotkey instanceof Combo c ? c : null;
		}
	}

	/** A hotkey in canonical form: one key + modifiers ({@link Combo}) or several keys held together ({@link KeyList}). */
	public sealed interface Hotkey permits Combo, KeyList {
		/** The canonical text: {@code "control+key.keyboard.g"} or {@code "key.keyboard.m,key.keyboard.a"}. */
		String text();

		/** The keys held, in order, modifiers as their left-hand keys ({@link Combo#keys}). */
		List<String> keys();
	}

	/** A hotkey held in several fields of the file (field name → the value read or to write). */
	public record Fields(Map<String, Object> values) {
		public Fields {
			values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
		}
	}

	/** A key in canonical form: a known Minecraft key name and the modifiers (sorted alt, control, shift; no repeats). */
	public record Combo(String key, List<String> modifiers) implements Hotkey {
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
		@Override
		public String text() {
			return modifiers.isEmpty() ? key : String.join("+", modifiers) + "+" + key;
		}

		/**
		 * As keys held in order: the left-hand modifier keys in the order control, shift, alt (MaLiLib's), then the key
		 * (empty when not bound). The one key list that {@link #ofKeys} reads back as this combo.
		 */
		@Override
		public List<String> keys() {
			if (unbound()) {
				return List.of();
			}
			List<String> out = new ArrayList<>();
			for (String m : LIST_MODIFIER_ORDER) {
				if (modifiers.contains(m)) {
					out.add(LEFT_KEY_OF.get(m));
				}
			}
			out.add(key);
			return List.copyOf(out);
		}

		@Override
		public String toString() {
			return text();
		}
	}

	/**
	 * Several keys held together, in order (2 to {@link #MAX_KEYS} of Minecraft's key names, no repeats, never "not
	 * bound"), that aren't one key + modifiers: build it with {@link #ofKeys}, which turns a list that is a {@link Combo}
	 * into the combo.
	 */
	public record KeyList(List<String> keys) implements Hotkey {
		public KeyList {
			keys = List.copyOf(keys);
			if (keys.size() < 2 || keys.size() > MAX_KEYS || new LinkedHashSet<>(keys).size() != keys.size()
					|| !keys.stream().allMatch(k -> knownKey(k) && !UNBOUND_KEY.equals(k)) || comboOf(keys) != null) {
				throw new IllegalArgumentException("not a key list: " + keys);
			}
		}

		@Override
		public String text() {
			return String.join(",", keys);
		}

		@Override
		public String toString() {
			return text();
		}
	}

	/**
	 * Keys held in order as a hotkey: the {@link Combo} when the list is exactly {@link Combo#keys} of one (a single key;
	 * left Ctrl, Shift, Alt in that order before one key), else a {@link KeyList}; null when it can't be one (empty, a
	 * name that isn't Minecraft's, "not bound" in a list, a repeat, more than {@link #MAX_KEYS}).
	 */
	public static Hotkey ofKeys(List<String> keys) {
		if (keys == null || keys.isEmpty() || keys.size() > MAX_KEYS) {
			return null;
		}
		Combo c = comboOf(keys);
		if (c != null) {
			return c;
		}
		try {
			return new KeyList(keys);
		} catch (IllegalArgumentException | NullPointerException e) {
			return null;
		}
	}

	/** The combo whose {@link Combo#keys} are exactly these, or null. */
	private static Combo comboOf(List<String> keys) {
		if (keys.size() == 1) {
			return Combo.of(keys.get(0), List.of());
		}
		Set<String> mods = new LinkedHashSet<>();
		for (int i = 0; i < keys.size() - 1; i++) {
			String m = LEFT_MODIFIER_OF.get(keys.get(i));
			if (m == null || !mods.add(m)) {
				return null;
			}
		}
		Combo c = Combo.of(keys.get(keys.size() - 1), mods);
		return c != null && c.keys().equals(keys) ? c : null;
	}

	/**
	 * Canonical text as a hotkey: a key list ({@code "key.keyboard.m,key.keyboard.a"}, through {@link #ofKeys}, so
	 * {@code "key.keyboard.left.control,key.keyboard.m"} is control+M) or a key + modifiers ({@link #canonical}); null
	 * when it is neither.
	 */
	public static Hotkey hotkey(String text) {
		if (text == null || text.isEmpty() || text.length() > MAX_TEXT) {
			return null;
		}
		if (!text.contains(",")) {
			return canonical(text);
		}
		List<String> keys = new ArrayList<>();
		for (String part : text.split(",", -1)) {
			keys.add(part.trim());
		}
		return ofKeys(keys);
	}

	/** Canonical text ({@link Combo#text}) as one key + modifiers, or null when it isn't one. */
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
	/** The order a key + modifiers is held as a key list: MaLiLib's (a live file: "LEFT_CONTROL,LEFT_ALT,S"). */
	private static final List<String> LIST_MODIFIER_ORDER = List.of("control", "shift", "alt");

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
