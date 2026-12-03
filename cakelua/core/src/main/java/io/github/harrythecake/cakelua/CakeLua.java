package io.github.harrythecake.cakelua;

import io.github.harrythecake.cakelua.sandbox.Limits;

/**
 * CakeLua: sandboxed Lua script packs for Minecraft (ADR 0016). The engine is the {@code sandbox} package (M0), the
 * script-pack loader the {@code packs} package (M1); the client API comes with M2.
 */
public final class CakeLua {
	public static final String MOD_ID = "cakelua";
	public static final String NAME = "CakeLua";
	/** The Lua runtime inside the jar (patched and relocated: cobalt/PATCHES.md). */
	public static final String COBALT_VERSION = "0.9.10";
	/** The script-pack API version this CakeLua offers (a manifest's {@code api}; Q29). */
	public static final int API_VERSION = 1;

	private CakeLua() {
	}

	/** One line for the log at start-up; touching {@link Limits} also proves the embedded Cobalt loads. */
	public static String banner(String version) {
		return NAME + " " + version + ": Lua 5.2 on Cobalt " + COBALT_VERSION + " (sandboxed; strings up to "
				+ Limits.STRING_MAX + " bytes, " + Limits.DEFAULT.callMillis() + " ms and "
				+ Limits.DEFAULT.callInstructions() + " instructions per call). Script pack API " + API_VERSION + ".";
	}
}
