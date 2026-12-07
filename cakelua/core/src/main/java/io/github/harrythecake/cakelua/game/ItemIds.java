package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/** Game ids a script names (items, sounds, particles, entity types): {@code namespace:path}, or a bare vanilla path. */
public final class ItemIds {
	private static final Pattern ID = Pattern.compile("([a-z0-9_.-]{1,64}:)?[a-z0-9_./-]{1,128}");

	private ItemIds() {
	}

	/** @return {@code namespace:path} (minecraft: added), or null for nil. */
	public static @Nullable String check(@Nullable String id) throws LuaError {
		if (id == null) return null;
		if (!ID.matcher(id).matches()) throw new LuaError("'" + (id.length() > 64 ? id.substring(0, 64) + "..." : id) + "' isn't a game id like \"minecraft:diamond\"");
		return id.contains(":") ? id : "minecraft:" + id;
	}
}
