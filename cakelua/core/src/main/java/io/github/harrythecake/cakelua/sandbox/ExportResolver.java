package io.github.harrythecake.cakelua.sandbox;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The seam for {@code require("otherpack:module")} (M1): finds a module in another script pack's {@code exports/}.
 * The code is then compiled and run inside the requiring script pack's own Lua state, so nothing is shared between
 * the two packs. M1 also checks that the requiring pack declared the other one in {@code requires}.
 */
@FunctionalInterface
public interface ExportResolver {
	/** M0: no script pack can reach another's exports yet. */
	ExportResolver NONE = (from, pack, module) -> null;

	/**
	 * @param fromPack The requiring script pack.
	 * @param packId   The script pack whose exports are wanted.
	 * @param name     The checked module name.
	 * @return The module's source, or {@code null} when it isn't available.
	 */
	@Nullable Source resolve(String fromPack, String packId, ModulePath.Name name) throws IOException;

	/**
	 * @param chunkName What errors call the file ({@code otherpack:exports/util.lua}).
	 * @param bytes     The Lua source.
	 */
	record Source(String chunkName, byte[] bytes) {
	}
}
