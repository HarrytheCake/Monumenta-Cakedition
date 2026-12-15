package io.github.harrythecake.cakeconfighub.shared.discovery;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Candidate data roots, not an assertion that any launcher is installed. */
record LauncherLocations(Path home, Path data, Path config, Path vanilla, Path modrinth, boolean linux) {
	static LauncherLocations system() {
		return of(System.getProperty("os.name"), Path.of(System.getProperty("user.home")), System.getenv());
	}

	static LauncherLocations of(String os, Path home, Map<String, String> env) {
		String name = os.toLowerCase(Locale.ROOT);
		boolean windows = name.startsWith("windows");
		boolean mac = name.startsWith("mac") || name.startsWith("darwin");
		boolean linux = !windows && !mac;
		Path data = windows ? override(env, "APPDATA", home.resolve("AppData/Roaming"))
				: mac ? home.resolve("Library/Application Support") : override(env, "XDG_DATA_HOME", home.resolve(".local/share"));
		Path config = linux ? override(env, "XDG_CONFIG_HOME", home.resolve(".config")) : data;
		Path vanilla = mac ? data.resolve("minecraft") : (windows ? data : home).resolve(".minecraft");
		return new LauncherLocations(home, data, config, vanilla, override(env, "THESEUS_CONFIG_DIR", data.resolve("ModrinthApp")), linux);
	}

	private static Path override(Map<String, String> env, String key, Path fallback) {
		String value = env.get(key);
		if (value != null && !value.isBlank()) {
			try {
				Path path = Path.of(value);
				if (path.isAbsolute()) return path.normalize();
			} catch (InvalidPathException ignored) {
				// Use the platform default.
			}
		}
		return fallback;
	}
}
