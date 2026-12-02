package io.github.harrythecake.cakeconfighub.shared;

import java.util.Locale;

/** The three groups of shared settings (Q3), each switchable per profile. */
public enum Group {
	/** Key bindings, vanilla and mods' (the game's key binding list). */
	KEYS,
	/** Vanilla options that are player preferences (the built-in {@code minecraft} maps). */
	VANILLA,
	/** Mods' options through config maps. */
	MODS;

	/** The name in files: keys, vanilla, mods. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static Group of(String id) {
		for (Group g : values()) {
			if (g.id().equals(id)) {
				return g;
			}
		}
		return null;
	}
}
