package io.github.harrythecake.cakeconfighub.shared;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Where the Cake folder is (ADR 0018, amends ADR 0014): the folder that holds {@code device.json5} and
 * {@code confighub/} (the shared folder). In this order: {@code -Dcakeconfighub.sharedDir=…}, the folder the player
 * picked on the Shared settings page (kept per instance), else the system's place for app data.
 */
public final class SharedDirs {
	public static final String PROPERTY = "cakeconfighub.sharedDir";

	private SharedDirs() {
	}

	/** Where a Cake folder came from, for the page and the log. */
	public enum Source {
		PROPERTY, PICKED, DEFAULT
	}

	public record Resolved(Path root, Source source) {
	}

	/** The Cake folder for this game: property, then picked, then the default. */
	public static Resolved resolve(String picked) {
		return resolve(System.getProperty(PROPERTY), picked, System.getProperty("os.name", ""), System.getenv(),
				System.getProperty("user.home", "."));
	}

	/** As {@link #resolve(String)}, from given values (for tests). */
	public static Resolved resolve(String property, String picked, String osName, Map<String, String> env, String home) {
		if (property != null && !property.isBlank()) {
			return new Resolved(Path.of(property.strip()).toAbsolutePath().normalize(), Source.PROPERTY);
		}
		if (picked != null && !picked.isBlank()) {
			return new Resolved(Path.of(picked.strip()).toAbsolutePath().normalize(), Source.PICKED);
		}
		return new Resolved(defaultRoot(osName, env, home), Source.DEFAULT);
	}

	/**
	 * The system's place: Windows {@code %APPDATA%/.cake}, macOS {@code ~/Library/Application Support/cake}, Linux and
	 * others {@code $XDG_DATA_HOME/cake} or {@code ~/.local/share/cake}.
	 */
	public static Path defaultRoot(String osName, Map<String, String> env, String home) {
		String os = osName.toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			String appData = env.get("APPDATA");
			Path base = appData != null && !appData.isBlank() ? Path.of(appData) : Path.of(home, "AppData", "Roaming");
			return base.resolve(".cake").toAbsolutePath().normalize();
		}
		if (os.contains("mac") || os.contains("darwin")) {
			return Path.of(home, "Library", "Application Support", "cake").toAbsolutePath().normalize();
		}
		String xdg = env.get("XDG_DATA_HOME");
		Path base = xdg != null && (xdg.startsWith("/") || Path.of(xdg).isAbsolute()) ? Path.of(xdg) : Path.of(home, ".local", "share");
		return base.resolve("cake").toAbsolutePath().normalize();
	}
}
