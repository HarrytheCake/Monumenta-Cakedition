package io.github.harrythecake.cakelua.sandbox;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Read-only access to one script pack's own files, by pack-relative path ({@code scripts/main.lua}). Paths reaching
 * this interface were already checked by {@link ModulePath}: no {@code ..}, no absolute paths, no backslashes. M1
 * implements it over a folder or a {@code .zip}; tests use {@link #of(Map)}.
 */
@FunctionalInterface
public interface PackFiles {
	/**
	 * @param path A pack-relative path with {@code /} separators.
	 * @return The file's bytes, or {@code null} when there is no such file.
	 */
	byte @Nullable [] read(String path) throws IOException;

	/** An in-memory pack: path → UTF-8 text. */
	static PackFiles of(Map<String, String> files) {
		Map<String, byte[]> bytes = new HashMap<>();
		files.forEach((k, v) -> bytes.put(k, v.getBytes(StandardCharsets.UTF_8)));
		return path -> {
			byte[] b = bytes.get(path);
			return b == null ? null : b.clone();
		};
	}
}
