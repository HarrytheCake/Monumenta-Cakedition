package io.github.harrythecake.cakeconfighub.shared;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Where the Cake folder is (ADR 0018, amends ADR 0014): the folder that holds {@code confighub/} (the shared folder).
 * In this order: {@code -Dcakeconfighub.sharedDir=…}, the folder the player picked on the Shared settings page (kept
 * per instance), else the system's place for app data.
 * <p>
 * This PC's {@code device.json5} (device id + favorite profile) is per PC, so it is <b>not</b> in a picked Cake folder
 * (that one may be cloud-synced between PCs, which would give them one device id): {@link #deviceRoot} (author,
 * 2026-12-09).
 */
public final class SharedDirs {
	public static final String PROPERTY = "cakeconfighub.sharedDir";
	/** Moves this PC's {@code device.json5} (tests, dev runs). */
	public static final String DEVICE_PROPERTY = "cakeconfighub.deviceDir";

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
	 * The folder of this PC's {@code device.json5}: {@code -Dcakeconfighub.deviceDir=…}; else the Cake folder itself
	 * when {@code -Dcakeconfighub.sharedDir} chose it (dev runs and self-tests keep everything in one scratch folder);
	 * else the system's default Cake folder, never a picked one (it may be shared between PCs).
	 */
	public static Path deviceRoot(Resolved cake) {
		return deviceRoot(cake, System.getProperty(DEVICE_PROPERTY), System.getProperty("os.name", ""), System.getenv(),
				System.getProperty("user.home", "."));
	}

	/** As {@link #deviceRoot(Resolved)}, from given values (for tests). */
	public static Path deviceRoot(Resolved cake, String deviceProperty, String osName, Map<String, String> env, String home) {
		if (deviceProperty != null && !deviceProperty.isBlank()) {
			return Path.of(deviceProperty.strip()).toAbsolutePath().normalize();
		}
		if (cake.source() == Source.PROPERTY) {
			return cake.root();
		}
		return defaultRoot(osName, env, home);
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
