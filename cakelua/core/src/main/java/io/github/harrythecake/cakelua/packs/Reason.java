package io.github.harrythecake.cakelua.packs;

import java.util.List;
import java.util.Map;

/**
 * Why a script pack can't run, as a lang key ({@code cakelua.reason.<key>}) with its arguments, so the pack list can
 * show it in the player's language; {@link #english()} is the same text for logs and tests.
 */
public record Reason(String key, List<String> args) {
	private static final Map<String, String> ENGLISH = Map.ofEntries(
			Map.entry("manifest_missing", "it has no cakelua.json5"),
			Map.entry("manifest_bad", "its cakelua.json5 has a problem: %s"),
			Map.entry("unreadable", "it can't be read: %s"),
			Map.entry("duplicate", "another script pack has the id %s (%s)"),
			Map.entry("api_newer", "it needs a newer CakeLua (API %s; this CakeLua has API %s)"),
			Map.entry("mod_missing", "it needs the mod %s %s"),
			Map.entry("mod_version", "it needs the mod %s %s (installed: %s)"),
			Map.entry("pack_missing", "it needs the script pack %s %s"),
			Map.entry("pack_version", "it needs the script pack %s %s (installed: %s)"),
			Map.entry("pack_off", "it needs the script pack %s, which is off"),
			Map.entry("pack_blocked", "it needs the script pack %s, which can't run"),
			Map.entry("cycle", "its required script packs form a loop: %s"),
			Map.entry("permissions_new", "it asks for permissions you haven't allowed yet: %s (turn it on again to allow them)"));

	public static Reason of(String key, Object... args) {
		if (!ENGLISH.containsKey(key)) throw new IllegalArgumentException("unknown reason " + key);
		return new Reason(key, java.util.Arrays.stream(args).map(String::valueOf).toList());
	}

	/** Every reason key (a unit test checks each is translated). */
	public static java.util.Set<String> keys() {
		return ENGLISH.keySet();
	}

	public String langKey() {
		return "cakelua.reason." + key;
	}

	public String english() {
		return String.format(ENGLISH.get(key), args.toArray());
	}

	@Override
	public String toString() {
		return english();
	}
}
