package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.packs.PackPaths;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.jetbrains.annotations.Nullable;

/**
 * An image a script names: a PNG inside its own pack's {@code assets/} ({@code "textures/logo.png"} is
 * {@code assets/textures/logo.png}). M2 question 5: images from the pack only; the game side loads them (at most
 * {@link #MAX_SIDE} pixels a side, {@link #MAX_BYTES} bytes).
 */
public final class ImagePath {
	public static final int MAX_SIDE = 1024;
	public static final int MAX_BYTES = 4 * 1024 * 1024;

	private ImagePath() {
	}

	/** @return The path inside the pack ({@code assets/...}), or null for nil. */
	public static @Nullable String check(@Nullable String path) throws LuaError {
		if (path == null) return null;
		if (!path.endsWith(".png") || !PackPaths.isSafe(path)) {
			throw new LuaError("image must be a .png path inside the pack's assets/ folder, like \"textures/logo.png\"");
		}
		return "assets/" + path;
	}
}
