/*
 * Added by CakeLua (not part of upstream Cobalt). Same MIT licence as the rest of this Cobalt copy
 * (licenses/cobalt-LICENSE). See cakelua/cobalt/PATCHES.md.
 */
package org.squiddev.cobalt;

import java.util.function.LongConsumer;

/**
 * The longest string a script may build. Checked before the bytes are allocated wherever a script can grow a string
 * without limit: concatenation ({@code ..}, {@link LuaString#valueOfStrings}), {@link Buffer} (table.concat,
 * string.format, string.gsub, string.char …), string.rep and string.pack.
 * <p>
 * Over the limit, the listener is told first (CakeLua stops the script pack that was running), then a {@link LuaError}
 * is thrown so nothing is allocated. The error alone could be caught by pcall; the listener is what makes the stop
 * final.
 */
public final class LengthLimit {
	/** 1 MiB. */
	public static final int DEFAULT_MAX = 1 << 20;

	private static volatile int max = DEFAULT_MAX;
	private static volatile LongConsumer listener = length -> {
	};

	private LengthLimit() {
	}

	public static int max() {
		return max;
	}

	public static void setMax(int newMax) {
		if (newMax < 1) throw new IllegalArgumentException("max must be positive");
		max = newMax;
	}

	public static void setListener(LongConsumer newListener) {
		listener = newListener == null ? length -> {
		} : newListener;
	}

	/**
	 * Check a length a string is about to have. Negative lengths come from int overflow and are always too long.
	 *
	 * @param length The new length in bytes.
	 */
	public static void check(long length) {
		if (length < 0 || length > max) exceeded(length);
	}

	private static void exceeded(long length) {
		try {
			listener.accept(length);
		} catch (RuntimeException ignored) {
			// The listener must never stop the error below from being thrown.
		}
		throw LengthLimit.<RuntimeException>sneaky(new LuaError("string too long (the limit is " + max + " bytes)"));
	}

	@SuppressWarnings("unchecked")
	private static <T extends Throwable> T sneaky(Throwable t) throws T {
		throw (T) t;
	}
}
