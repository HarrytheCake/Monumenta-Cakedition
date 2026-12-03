package io.github.harrythecake.cakecloud.local;

import io.github.harrythecake.cakecloud.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Where CakeCloud's files are. The <b>Cake folder</b> is found exactly as CakeConfighub's {@code SharedDirs} finds it
 * (ADR 0018; a unit test checks both agree):
 * <ol>
 * <li>{@code -Dcakeconfighub.sharedDir=…} (the Cake folder itself, the one holding {@code device.json5} and
 * {@code confighub/})</li>
 * <li>the Cake folder picked on CakeConfighub's Shared settings page (this instance's
 * {@code config/cakeconfighub/shared.json5}, key {@code folder})</li>
 * <li>the default: {@code %APPDATA%/.cake} (macOS {@code ~/Library/Application Support/cake}, Linux
 * {@code $XDG_DATA_HOME/cake} or {@code ~/.local/share/cake})</li>
 * </ol>
 * In the game CakeCloud asks CakeConfighub for it ({@code CakeConfighubApi.cakeFolder()}, {@link #of}); this
 * resolution is the fallback when CakeConfighub 0.2.0 isn't installed (CakeCloud then can't sync, but its screen still
 * shows the right folders and the device id).
 * CakeCloud's own files (this PC's token and sync state) are in {@code <Cake folder>/cloud/}; {@code -Dcakecloud.dir=…}
 * moves them (tests). The profiles themselves are CakeConfighub's: CakeCloud reaches them only through its storage API.
 */
public record CakePaths(Path cakeRoot, Path cloudDir) {
	public static final String PROP_SHARED = "cakeconfighub.sharedDir";
	public static final String PROP_CLOUD = "cakecloud.dir";

	public Path deviceFile() {
		return cakeRoot.resolve("device.json5");
	}

	/** The paths for a Cake folder CakeConfighub resolved ({@code -Dcakecloud.dir} still moves CakeCloud's own files). */
	public static CakePaths of(Path cakeRoot) {
		return withCloud(cakeRoot.toAbsolutePath().normalize(), System::getProperty);
	}

	private static CakePaths withCloud(Path root, Function<String, String> prop) {
		String c = prop.apply(PROP_CLOUD);
		Path cloud = c != null && !c.isBlank() ? Path.of(c.strip()).toAbsolutePath().normalize() : root.resolve("cloud");
		return new CakePaths(root, cloud);
	}

	/** Without CakeConfighub: the real game's paths, resolved as CakeConfighub would (properties, environment, OS). */
	public static CakePaths forGame(Path gameDir) {
		return resolve(gameDir, System::getProperty, System::getenv, System.getProperty("os.name", ""), System.getProperty("user.home", "."));
	}

	/** Testable form: {@code prop} = system properties, {@code env} = environment variables. */
	public static CakePaths resolve(Path gameDir, Function<String, String> prop, Function<String, String> env, String osName, String home) {
		String picked = gameDir == null ? "" : pickedFolder(stateFile(gameDir));
		Path root;
		String p = prop.apply(PROP_SHARED);
		if (p != null && !p.isBlank()) {
			root = Path.of(p.strip());
		} else if (!picked.isBlank()) {
			root = Path.of(picked.strip());
		} else {
			root = defaultRoot(env, osName, home);
		}
		return withCloud(root.toAbsolutePath().normalize(), prop);
	}

	/** The system's place for the Cake folder, as CakeConfighub's {@code SharedDirs.defaultRoot}. */
	static Path defaultRoot(Function<String, String> env, String osName, String home) {
		String os = osName.toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			String appData = env.apply("APPDATA");
			Path base = appData != null && !appData.isBlank() ? Path.of(appData) : Path.of(home, "AppData", "Roaming");
			return base.resolve(".cake");
		}
		if (os.contains("mac") || os.contains("darwin")) {
			return Path.of(home, "Library", "Application Support", "cake");
		}
		String xdg = env.apply("XDG_DATA_HOME");
		Path base = xdg != null && (xdg.startsWith("/") || Path.of(xdg).isAbsolute()) ? Path.of(xdg) : Path.of(home, ".local", "share");
		return base.resolve("cake");
	}

	/** CakeConfighub's per-instance state file. */
	static Path stateFile(Path gameDir) {
		return gameDir.resolve("config").resolve("cakeconfighub").resolve("shared.json5");
	}

	/** The {@code folder} key of CakeConfighub's per-instance state, or "". */
	static String pickedFolder(Path sharedJson5) {
		if (!Files.isRegularFile(sharedJson5)) {
			return "";
		}
		try {
			Map<String, Object> m = Json.parseObject(Files.readString(sharedJson5, StandardCharsets.UTF_8), sharedJson5.getFileName().toString());
			String dir = Json.str(m.get("folder"));
			return dir == null ? "" : dir.strip();
		} catch (IOException | RuntimeException e) {
			return "";
		}
	}

	/**
	 * This PC's device id from {@code <Cake folder>/device.json5} ({@code { format: 1, id: "…" }}, the file CakeConfighub
	 * makes), made once if missing. Used only when CakeConfighub's storage isn't there to ask.
	 */
	public String deviceId() throws IOException {
		Path f = deviceFile();
		for (int attempt = 0; attempt < 3; attempt++) {
			if (Files.isRegularFile(f)) {
				try {
					String id = Json.str(Json.parseObject(Files.readString(f, StandardCharsets.UTF_8), "device.json5").get("id"));
					if (id != null && !id.isBlank()) {
						return id;
					}
				} catch (RuntimeException e) {
					// unreadable: reported below
				}
				throw new IOException("device.json5 has no usable id: " + f);
			}
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling("device.json5." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
			Files.writeString(tmp, "// This PC's device id for Cake mods' shared data (random, made once). Device-only shared settings are\n"
					+ "// kept under it inside each profile.\n{ format: 1, id: \"" + UUID.randomUUID() + "\" }\n", StandardCharsets.UTF_8);
			try {
				Files.move(tmp, f);  // never over one another game made a moment ago
			} catch (FileAlreadyExistsException e) {
				Files.deleteIfExists(tmp);
			}
		}
		throw new IOException("can't make " + f);
	}
}
