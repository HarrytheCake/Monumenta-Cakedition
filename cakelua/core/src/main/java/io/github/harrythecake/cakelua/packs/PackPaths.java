package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The only file paths CakeLua reads inside a script pack: {@code /}-separated segments of letters, digits,
 * {@code _ - .}, no empty, {@code .} or {@code ..} segment, nothing absolute, at most 255 characters. Every
 * {@link io.github.harrythecake.cakelua.sandbox.PackFiles} implementation checks this before touching a file.
 */
public final class PackPaths {
	private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_.-]{1,128}");
	public static final int MAX = 255;

	private PackPaths() {
	}

	public static boolean isSafe(@Nullable String path) {
		if (path == null || path.isEmpty() || path.length() > MAX) return false;
		for (String segment : path.split("/", -1)) {
			if (!SEGMENT.matcher(segment).matches() || segment.equals(".") || segment.equals("..")) return false;
		}
		return true;
	}

	/** A zip entry name made safe ({@code \} → {@code /}), or null when it isn't a safe path. */
	public static @Nullable String fromZip(String name) {
		String n = name.replace('\\', '/');
		while (n.endsWith("/")) n = n.substring(0, n.length() - 1);
		return isSafe(n) ? n : null;
	}
}
