package io.github.harrythecake.cakelua.sandbox;

import org.jetbrains.annotations.Nullable;

/**
 * What went wrong in a script pack, for the error screen and {@code logs/cakelua.log} (M1). Built only from raw
 * values: the host never runs a script's metamethods ({@code __tostring}, …) to describe a failure.
 *
 * @param packId  The script pack.
 * @param kind    What happened.
 * @param message The error text (a Lua error's message, or what limit was breached).
 * @param file    The script file nearest to where it happened ({@code scripts/main.lua}), if known.
 * @param line    The line in {@link #file}, or -1.
 * @param stack   The Lua stack traceback, or an empty string.
 * @param stopped Whether this stopped the script pack.
 */
public record Failure(String packId, Kind kind, String message, @Nullable String file, int line, String stack,
                      boolean stopped) {
	public enum Kind {
		/** A Lua error (a script error). Shown once; {@link Limits#errorsToStop} of them in the window stop the pack. */
		ERROR,
		/** Over the instruction or time budget of one call. Always stops the pack. */
		CPU,
		/** Over the string cap, or the game ran out of memory inside the pack. Always stops the pack. */
		MEMORY,
		/** The heap watchdog: the game's heap stayed too full after GC. Stops every pack. */
		WATCHDOG,
	}

	/** {@code file:line}, or whatever part is known. */
	public String where() {
		if (file == null) return "?";
		return line > 0 ? file + ":" + line : file;
	}

	@Override
	public String toString() {
		return packId + " " + kind + (stopped ? " (stopped)" : "") + " at " + where() + ": " + message;
	}
}
