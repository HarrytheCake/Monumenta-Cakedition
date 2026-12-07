package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A script pack's {@code cakelua.json5} (Q8, Q15, Q16, Q28, Q29), checked by {@link ManifestParser}.
 *
 * @param api           The CakeLua API version the pack was written for.
 * @param requiredMods  Mod id → accepted versions (Fabric mod ids; {@code minecraft} works too).
 * @param requiredPacks Script pack id → accepted versions; also the packs whose {@code exports/} it may require.
 * @param keys          Keys for the Controls screen (permission {@code keys}).
 * @param warnings      Things that don't stop the pack (unknown keys), for its author.
 */
public record Manifest(String id, String name, Version version, List<String> authors, String description, int api,
                       Map<String, VersionRange> requiredMods, Map<String, VersionRange> requiredPacks,
                       Set<Permission> permissions, List<SettingDef> settings, List<KeyDef> keys, List<String> warnings) {
	public static final String FILE = "cakelua.json5";

	public boolean has(Permission p) {
		return permissions.contains(p);
	}

	public @Nullable KeyDef key(String id) {
		for (KeyDef k : keys) {
			if (k.id().equals(id)) return k;
		}
		return null;
	}

	public @Nullable SettingDef setting(String id) {
		for (SettingDef s : settings) {
			if (s.id().equals(id)) return s;
		}
		return null;
	}
}
