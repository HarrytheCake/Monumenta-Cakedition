package io.github.harrythecake.cakelua;

import io.github.harrythecake.cakelua.sandbox.Limits;

/**
 * CakeLua: sandboxed Lua script packs for Minecraft (ADR 0016). M0 is the engine only ({@code sandbox} package);
 * the script-pack loader, pack list and {@code /cakelua} come with M1, the client API with M2.
 */
public final class CakeLua {
	public static final String MOD_ID = "cakelua";
	public static final String NAME = "CakeLua";
	/** The Lua runtime inside the jar (patched and relocated: cobalt/PATCHES.md). */
	public static final String COBALT_VERSION = "0.9.10";

	private CakeLua() {
	}

	/** One line for the log at start-up; touching {@link Limits} also proves the embedded Cobalt loads. */
	public static String banner(String version) {
		return NAME + " " + version + ": Lua 5.2 on Cobalt " + COBALT_VERSION + " (sandboxed; strings up to "
				+ Limits.STRING_MAX + " bytes, " + Limits.DEFAULT.callMillis() + " ms and "
				+ Limits.DEFAULT.callInstructions() + " instructions per call). Script packs arrive with the pack loader (M1).";
	}
}
