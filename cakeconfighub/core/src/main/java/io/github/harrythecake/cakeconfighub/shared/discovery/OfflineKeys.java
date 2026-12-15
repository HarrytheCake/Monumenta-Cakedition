package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;
import io.github.harrythecake.cakeconfighub.shared.KeySettings;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Modifiers;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Skipped;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Why;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Key bindings of a game that isn't running, read from its files: never set or saved. Same names, keys and modifiers
 * the running game's {@code SharedKeyAccess} would give, so {@link KeySettings} turns them into the same setting ids.
 *
 * <ul>
 *   <li>options.txt {@code key_<binding>:<key>}; Forge/NeoForge add {@code :CONTROL|SHIFT|ALT} (their one modifier).</li>
 *   <li>Amecs (Fabric) keeps modifiers in {@code options.amecs.key_modifiers.txt}, or the older
 *       {@code options.amecsapi.txt}, which Amecs reads first when it exists: {@code key_modifiers_<binding>: alt,control};
 *       older Amecs wrote {@code 0,1,0} (alt, control, shift) or a hex bit mask (alt 1, control 2, shift 4). Only
 *       bindings whose modifiers differ from the mod's default are listed; a missing line = no modifiers.</li>
 * </ul>
 * A binding whose key or modifier this can't read is left out ({@link #skipped}), never imported without its modifiers.
 */
final class OfflineKeys implements KeySettings.KeyAccess {
	static final String AMECS = "options.amecs.key_modifiers.txt";
	static final String AMECS_OLD = "options.amecsapi.txt";
	private static final String PREFIX = "key_";
	private static final String AMECS_PREFIX = "key_modifiers_";
	/** Amecs's legacy ids: the position in "0,1,0" and the bit in the hex mask. */
	private static final List<String> LEGACY = List.of("alt", "control", "shift");

	private final List<Binding> bindings = new ArrayList<>();
	private final List<Skipped> skipped = new ArrayList<>();
	private Modifiers modifiers = Modifiers.NONE;

	/** {@code amecs}: the Amecs file's text, or null when there is none. */
	OfflineKeys(String options, String amecs) {
		Map<String, String> raw = new LinkedHashMap<>();
		for (String line : options.split("\r?\n")) {
			int colon = line.indexOf(':');
			if (line.startsWith(PREFIX) && colon > PREFIX.length()) {
				raw.put(line.substring(PREFIX.length(), colon), line.substring(colon + 1));  // the game keeps the last one
			}
		}
		Map<String, List<String>> amecsMods = amecs == null ? Map.of() : amecs(amecs);
		for (Map.Entry<String, String> e : raw.entrySet()) {
			String name = e.getKey();
			String[] parts = e.getValue().strip().split(":", -1);
			String key = parts[0].strip();
			if (!keyName(key)) {
				// before 1.13 options.txt held key codes ("key_key.attack:-100", Forge "-100:NONE:"); Amecs's scroll keys
				skipped.add(new Skipped(name, Why.KEY));
				continue;
			}
			List<String> mods;
			Modifiers from;
			if (parts.length == 1) {
				mods = amecsMods.containsKey(name) ? amecsMods.get(name) : List.of();
				from = Modifiers.AMECS;
			} else {
				mods = parts.length == 2 ? loaderModifier(parts[1]) : null;
				from = Modifiers.LOADER;
			}
			if (mods == null) {
				skipped.add(new Skipped(name, Why.MODIFIER));
				continue;
			}
			if (key.equals(KeyFormat.UNBOUND_KEY)) {
				mods = List.of();  // Amecs and the loaders drop modifiers of an unbound key
			}
			if (!mods.isEmpty() && modifiers == Modifiers.NONE) {
				modifiers = from;
			}
			bindings.add(new Binding(name, key, mods));
		}
	}

	/**
	 * A key name a game wrote: Minecraft's keyboard and mouse names, plus what live sharing passes on as well: mouse
	 * buttons past 8 and {@code scancode.<n>} (a key without a key code). Not {@link KeyFormat#knownKey}'s mouse limit,
	 * which is for mods' own hotkey formats.
	 */
	static boolean keyName(String key) {
		return KeyFormat.knownKey(key) || key.matches("key\\.mouse\\.[1-9]\\d{0,2}|scancode\\.\\d{1,4}");
	}

	/** Forge/NeoForge's modifier after the key; null = one this can't hold. */
	private static List<String> loaderModifier(String text) {
		String m = text.strip().toUpperCase(Locale.ROOT);
		return switch (m) {
			case "NONE" -> List.of();
			case "CONTROL", "CONTROL_OR_COMMAND" -> List.of("control");  // NeoForge 26.1: Control (Cmd on macOS), as live
			case "SHIFT" -> List.of("shift");
			case "ALT" -> List.of("alt");
			default -> null;
		};
	}

	/** binding → its modifiers; null = a line naming a modifier Amecs doesn't have (the binding is left out). */
	private static Map<String, List<String>> amecs(String text) {
		Map<String, List<String>> out = new LinkedHashMap<>();
		for (String line : text.split("\r?\n")) {
			int colon = line.indexOf(':');
			if (colon <= 0 || !line.startsWith(AMECS_PREFIX)) {
				continue;  // Amecs only warns about these
			}
			out.put(line.substring(AMECS_PREFIX.length(), colon), amecsValue(line.substring(colon + 1).strip()));
		}
		return out;
	}

	/** As Amecs's {@code deserializeKeyModifiers}: hex mask, then "0,1,0" flags or names. */
	static List<String> amecsValue(String value) {
		TreeSet<String> mods = new TreeSet<>();
		if (value.isEmpty()) {
			return List.of();
		}
		if (!value.contains(",")) {
			try {
				long packed = Long.parseLong(value, 16);
				for (int i = 0; i < LEGACY.size(); i++) {
					if ((packed & (1L << i)) != 0) {
						mods.add(LEGACY.get(i));
					}
				}
				return List.copyOf(mods);
			} catch (NumberFormatException notHex) {
				// a name
			}
		}
		String[] parts = value.split(",");
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i].strip();
			if (part.equals("1")) {
				if (i < LEGACY.size()) {
					mods.add(LEGACY.get(i));
				}
			} else if (LEGACY.contains(part)) {
				mods.add(part);
			} else if (!part.equals("0")) {
				return null;  // another mod's modifier: this can't hold it
			}
		}
		return List.copyOf(mods);
	}

	List<Skipped> skipped() {
		return List.copyOf(skipped);
	}

	Modifiers modifiers() {
		return modifiers;
	}

	@Override
	public List<Binding> bindings() {
		return List.copyOf(bindings);
	}

	/** Reading only: every modifier read is kept (whether the importing instance can set it is checked there). */
	@Override
	public int maxModifiers() {
		return LEGACY.size();
	}

	@Override
	public String set(String name, String key, List<String> modifiers) {
		return "read only";
	}

	@Override
	public void save() {
		throw new UnsupportedOperationException("another game's key bindings are only read");
	}
}
