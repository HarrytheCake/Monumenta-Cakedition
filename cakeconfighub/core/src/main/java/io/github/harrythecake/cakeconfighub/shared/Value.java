package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigDoc;
import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;
import io.github.harrythecake.cakeconfighub.json.JValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * A shared setting's value, the same in every version and loader (Q4): true/false, a number, a text, a key
 * (Minecraft's key name + modifiers), several keys held together in order ({@code keys}: a mod's own hotkey like
 * MaLiLib's "M,A"; author's answer K1, 2026-12-10) or a colour ("#RRGGBB" or "#AARRGGBB").
 *
 * <p>A {@code keys} value is never one key + modifiers ({@link KeyFormat#ofKeys}): such a list is read as a {@code key}
 * value, so it meets vanilla key bindings. Older 0.2.0 builds don't know the type and keep such an entry untouched.
 *
 * @param type what it is
 * @param data Boolean, Double, String, {@link Key}, the keys (an unmodifiable list of Minecraft's key names) or the
 *             colour's text (upper case)
 */
public record Value(Type type, Object data) {
	public enum Type {
		BOOL, NUMBER, TEXT, KEY, KEYS, COLOUR;

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		static Type of(String id) {
			for (Type t : values()) {
				if (t.id().equals(id)) {
					return t;
				}
			}
			return null;
		}
	}

	/** The modifiers a key may have, in the order they are written. */
	public static final List<String> MODIFIERS = List.of("alt", "control", "shift");

	/**
	 * A key binding: Minecraft's key name ("key.keyboard.g", "key.mouse.left", "key.keyboard.unknown" = not bound) and
	 * its modifiers (alt, control, shift; sorted, no repeats).
	 */
	public record Key(String key, List<String> modifiers) {
		public Key {
			TreeSet<String> sorted = new TreeSet<>(modifiers);
			if (!MODIFIERS.containsAll(sorted)) {
				throw new IllegalArgumentException("modifiers are alt, control, shift");
			}
			modifiers = List.copyOf(sorted);
		}

		@Override
		public String toString() {
			return modifiers.isEmpty() ? key : String.join("+", modifiers) + "+" + key;
		}
	}

	public static Value bool(boolean b) {
		return new Value(Type.BOOL, b);
	}

	public static Value number(double d) {
		if (Double.isNaN(d) || Double.isInfinite(d)) {
			throw new IllegalArgumentException("not a number: " + d);
		}
		return new Value(Type.NUMBER, d == 0 ? 0.0 : d);  // no -0.0
	}

	public static Value text(String s) {
		return new Value(Type.TEXT, s);
	}

	public static Value key(String key, Collection<String> modifiers) {
		return new Value(Type.KEY, new Key(key, new ArrayList<>(modifiers)));
	}

	/** Several keys held together, in order (Minecraft's key names; not checked here: a side checks them on apply). */
	public static Value keys(List<String> keys) {
		if (keys.isEmpty()) {
			throw new IllegalArgumentException("no keys");
		}
		return new Value(Type.KEYS, List.copyOf(keys));
	}

	/** A colour from its ARGB bits; {@code alpha} false = "#RRGGBB" (the alpha bits are dropped). */
	public static Value colour(long argb, boolean alpha) {
		return new Value(Type.COLOUR, alpha ? String.format("#%08X", argb & 0xFFFFFFFFL) : String.format("#%06X", argb & 0xFFFFFF));
	}

	public boolean asBool() {
		return (Boolean) data;
	}

	public double asNumber() {
		return (Double) data;
	}

	public String asText() {
		return (String) data;
	}

	public Key asKey() {
		return (Key) data;
	}

	@SuppressWarnings("unchecked")
	public List<String> asKeys() {
		return (List<String>) data;
	}

	/** A colour's ARGB bits (alpha FF when the colour has none). */
	public long argb() {
		String hex = ((String) data).substring(1);
		long c = Long.parseLong(hex, 16);
		return hex.length() == 6 ? 0xFF000000L | c : c;
	}

	public boolean hasAlpha() {
		return ((String) data).length() == 9;
	}

	/** Same meaning: same type and value (numbers within a billionth, so 0.1 × 3 matches 0.3). */
	public boolean same(Value o) {
		if (o == null || o.type != type) {
			return false;
		}
		if (type == Type.NUMBER) {
			double a = asNumber(), b = o.asNumber();
			return a == b || Math.abs(a - b) <= 1e-9 * Math.max(1, Math.max(Math.abs(a), Math.abs(b)));
		}
		return data.equals(o.data);
	}

	public static boolean same(Value a, Value b) {
		return a == null ? b == null : a.same(b);
	}

	/** The value as written in a profile (JSON5). */
	public String json5() {
		return switch (type) {
			case BOOL -> data.toString();
			case NUMBER -> J5.number(asNumber());
			case TEXT, COLOUR -> ConfigDoc.quoted((String) data);
			case KEY -> {
				StringBuilder sb = new StringBuilder("{ key: ").append(ConfigDoc.quoted(asKey().key())).append(", modifiers: [");
				List<String> mods = asKey().modifiers();
				for (int i = 0; i < mods.size(); i++) {
					sb.append(i == 0 ? "" : ", ").append(ConfigDoc.quoted(mods.get(i)));
				}
				yield sb.append("] }").toString();
			}
			case KEYS -> {
				StringBuilder sb = new StringBuilder("[");
				List<String> keys = asKeys();
				for (int i = 0; i < keys.size(); i++) {
					sb.append(i == 0 ? "" : ", ").append(ConfigDoc.quoted(keys.get(i)));
				}
				yield sb.append("]").toString();
			}
		};
	}

	/** Short text for logs and the settings list. */
	public String display() {
		return switch (type) {
			case NUMBER -> J5.number(asNumber());
			case TEXT -> "\"" + SafeText.clip((String) data, SafeText.SHOWN_CHARS) + "\"";
			case KEYS -> SafeText.clip(String.join(",", asKeys()), SafeText.SHOWN_CHARS);
			default -> SafeText.clip(data.toString(), SafeText.SHOWN_CHARS);
		};
	}

	@Override
	public String toString() {
		return display();
	}

	/**
	 * Reads a value written in a profile. {@code type} is the entry's type tag (null = guessed from the value); a value
	 * that doesn't match its tag, or an unknown tag, is null (the entry is then kept as it is, for newer versions).
	 */
	public static Value read(JValue v, String type) {
		Type t = type == null ? guess(v) : Type.of(type);
		if (t == null || v == null) {
			return null;
		}
		try {
			return switch (t) {
				case BOOL -> v instanceof JValue.JBool b ? bool(b.value) : null;
				case NUMBER -> v instanceof JValue.JNumber n && !Double.isNaN(n.value) && !Double.isInfinite(n.value) ? number(n.value) : null;
				case TEXT -> v instanceof JValue.JString s ? text(s.value) : null;
				case COLOUR -> v instanceof JValue.JString s && s.value.matches("#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")
						? new Value(Type.COLOUR, s.value.toUpperCase(Locale.ROOT)) : null;
				case KEY -> {
					if (!(v instanceof JValue.JObject o) || !(o.get("key") instanceof JValue.JString k) || k.value.isBlank()) {
						yield null;
					}
					List<String> mods = new ArrayList<>();
					if (o.get("modifiers") instanceof JValue.JArray arr) {
						for (JValue m : arr.list) {
							if (!(m instanceof JValue.JString ms) || !MODIFIERS.contains(ms.value)) {
								yield null;
							}
							mods.add(ms.value);
						}
					} else if (o.get("modifiers") != null) {
						yield null;
					}
					yield key(k.value, mods);
				}
				case KEYS -> {
					// a list of key names; one that is a single key + modifiers is that key value (KeyFormat.ofKeys)
					if (!(v instanceof JValue.JArray arr) || arr.list.isEmpty() || arr.list.size() > Limits.KEY_LIST_READ) {
						yield null;
					}
					List<String> keys = new ArrayList<>();
					for (JValue k : arr.list) {
						if (!(k instanceof JValue.JString ks) || ks.value.isBlank()) {
							yield null;
						}
						keys.add(ks.value);
					}
					if (KeyFormat.ofKeys(keys) instanceof KeyFormat.Combo c) {
						yield key(c.key(), c.modifiers());
					}
					yield keys(keys);
				}
			};
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static Type guess(JValue v) {
		if (v instanceof JValue.JBool) {
			return Type.BOOL;
		}
		if (v instanceof JValue.JNumber) {
			return Type.NUMBER;
		}
		if (v instanceof JValue.JString) {
			return Type.TEXT;
		}
		if (v instanceof JValue.JObject) {
			return Type.KEY;
		}
		return null;
	}
}
