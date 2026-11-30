package io.github.harrythecake.cakeui.effects;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which effects the player chose not to see (author, 2026-12-01: "choose which buffs to exclude from the display"),
 * and the text side of {@code /cakeui effects fake}. Plain Java, unit-tested.
 *
 * <p>An effect's <b>key</b>: a vanilla effect's id ("minecraft:night_vision", whatever its level), a custom effect's
 * name in lower case ("damage dealt"). {@link #keyFor} turns what the player typed into a key: an id, a vanilla
 * effect's shown name with or without its level ("Night Vision", "Speed II"), or a custom effect's name.
 */
public final class EffectFilter {
	private static final Pattern LEVEL = Pattern.compile("\\s+(?:[IVX]+|\\d+)$");
	private static final Pattern POWER = Pattern.compile("^(.*\\S)\\s+([+-]\\d+(?:\\.\\d+)?%?)$");

	private EffectFilter() {
	}

	public static String key(EffectEntry e) {
		return !e.custom() && e.icon() != null ? e.icon() : e.name().strip().toLowerCase(Locale.ROOT);
	}

	public static boolean hidden(EffectEntry e, Collection<String> hidden) {
		return !hidden.isEmpty() && hidden.contains(key(e));
	}

	public static List<EffectEntry> without(List<EffectEntry> list, Collection<String> hidden) {
		if (hidden.isEmpty()) {
			return list;
		}
		List<EffectEntry> out = new ArrayList<>(list.size());
		for (EffectEntry e : list) {
			if (!hidden(e, hidden)) {
				out.add(e);
			}
		}
		return out;
	}

	/** A vanilla effect's shown name without its level: "Speed II" → "Speed". */
	public static String baseName(String name) {
		return LEVEL.matcher(name.strip()).replaceAll("");
	}

	/**
	 * The key for what the player typed, looked up in {@code known} (the effects showing now): an id with a colon is
	 * taken as is; else a known effect whose name (with or without level) matches, case ignored; else the typed
	 * text as a custom effect's name.
	 */
	public static String keyFor(String typed, List<EffectEntry> known) {
		String t = typed.strip();
		if (t.contains(":") && t.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			return t;
		}
		String lower = t.toLowerCase(Locale.ROOT);
		for (EffectEntry e : known) {
			if (e.name().strip().equalsIgnoreCase(t) || baseName(e.name()).equalsIgnoreCase(t)) {
				return key(e);
			}
		}
		return lower;
	}

	/** A fake effect's name and power from what was typed: "Damage Dealt +10%" → {"Damage Dealt", "+10%"}. */
	public static String[] namePower(String typed) {
		Matcher m = POWER.matcher(typed.strip());
		return m.matches() ? new String[] {m.group(1), m.group(2)} : new String[] {typed.strip(), ""};
	}
}
