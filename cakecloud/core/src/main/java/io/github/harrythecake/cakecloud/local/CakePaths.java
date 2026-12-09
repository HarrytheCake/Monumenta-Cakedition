package io.github.harrythecake.cakecloud.local;

import io.github.harrythecake.cakecloud.CakeCloud;
import io.github.harrythecake.cakecloud.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
 * <p>
 * <b>CakeCloud's own files</b> (this PC's device token and sync state) are per PC, so they are <b>never</b> in the Cake
 * folder: the player may move that one into a cloud-synced folder (OneDrive, Dropbox, …) to share profiles, which
 * would copy the token to every PC and to the folder's provider. They are always in the system's default Cake folder's
 * {@code cloud/} ({@code %APPDATA%/.cake/cloud}, macOS {@code ~/Library/Application Support/cake/cloud}, Linux
 * {@code $XDG_DATA_HOME/cake/cloud}), whatever Cake folder CakeConfighub resolved; {@code -Dcakecloud.dir=…} moves them
 * (tests). Before 2026-12-08 they were in {@code <Cake folder>/cloud/}: {@link #migrateOldCloudFiles} moves them once.
 * The profiles themselves are CakeConfighub's: CakeCloud reaches them only through its storage API.
 * <p>
 * <b>{@code device.json5}</b> (this PC's device id) is per PC too since 2026-12-09 (author; CakeConfighub's
 * {@code SharedDirs.deviceRoot}): {@code -Dcakeconfighub.deviceDir}, else the Cake folder when
 * {@code -Dcakeconfighub.sharedDir} chose it (tests), else the system's default Cake folder, never a picked one.
 */
public record CakePaths(Path cakeRoot, Path cloudDir, Path deviceRoot) {
	public static final String PROP_SHARED = "cakeconfighub.sharedDir";
	public static final String PROP_DEVICE = "cakeconfighub.deviceDir";
	public static final String PROP_CLOUD = "cakecloud.dir";

	/** Tests: the device file in the Cake folder itself. */
	public CakePaths(Path cakeRoot, Path cloudDir) {
		this(cakeRoot, cloudDir, cakeRoot);
	}

	public Path deviceFile() {
		return deviceRoot.resolve("device.json5");
	}

	/** Where CakeCloud's files were before 2026-12-08: inside the Cake folder, which may be a shared one. */
	public Path oldCloudDir() {
		return cakeRoot.resolve("cloud");
	}

	/** The paths for a Cake folder CakeConfighub resolved (CakeCloud's own files stay in the system's default place). */
	public static CakePaths of(Path cakeRoot) {
		return of(cakeRoot, System::getProperty, System::getenv, System.getProperty("os.name", ""), System.getProperty("user.home", "."));
	}

	/** Testable form of {@link #of(Path)}. */
	public static CakePaths of(Path cakeRoot, Function<String, String> prop, Function<String, String> env, String osName, String home) {
		return new CakePaths(cakeRoot.toAbsolutePath().normalize(), cloudDir(prop, env, osName, home),
				deviceRoot(cakeRoot, prop, env, osName, home));
	}

	/** As CakeConfighub's {@code SharedDirs.deviceRoot}: where this PC's device.json5 is. */
	static Path deviceRoot(Path cakeRoot, Function<String, String> prop, Function<String, String> env, String osName, String home) {
		String d = prop.apply(PROP_DEVICE);
		if (d != null && !d.isBlank()) {
			return Path.of(d.strip()).toAbsolutePath().normalize();
		}
		String s = prop.apply(PROP_SHARED);
		if (s != null && !s.isBlank()) {
			return cakeRoot.toAbsolutePath().normalize();
		}
		return defaultRoot(env, osName, home).toAbsolutePath().normalize();
	}

	/** {@code -Dcakecloud.dir}, else {@code cloud/} in the system's default Cake folder (never a moved one). */
	static Path cloudDir(Function<String, String> prop, Function<String, String> env, String osName, String home) {
		String c = prop.apply(PROP_CLOUD);
		Path cloud = c != null && !c.isBlank() ? Path.of(c.strip()) : defaultRoot(env, osName, home).resolve("cloud");
		return cloud.toAbsolutePath().normalize();
	}

	/**
	 * Once, at client start: when {@code <Cake folder>/cloud/client.json} (where it was before 2026-12-08) exists and
	 * {@link #cloudDir} has none, moves it there together with {@code sync-state.json}, and logs it. Nothing when
	 * {@code -Dcakecloud.dir} is set (tests), or when the Cake folder is the default one (same place).
	 *
	 * @return true when files were moved
	 */
	public boolean migrateOldCloudFiles() {
		return migrateOldCloudFiles(System::getProperty);
	}

	boolean migrateOldCloudFiles(Function<String, String> prop) {
		String c = prop.apply(PROP_CLOUD);
		if (c != null && !c.isBlank()) {
			return false;
		}
		Path from = oldCloudDir().toAbsolutePath().normalize();
		Path to = cloudDir.toAbsolutePath().normalize();
		if (from.equals(to) || !Files.isRegularFile(from.resolve(CloudConfig.FILE))) {
			return false;
		}
		if (Files.exists(to.resolve(CloudConfig.FILE))) {
			CakeCloud.LOG.warn("[CakeCloud] an old {} is still in {} (the Cake folder); CakeCloud uses the one in {} and no longer reads the old one. "
					+ "It holds a device token: delete it if that folder is shared.", CloudConfig.FILE, from, to);
			return false;
		}
		List<String> moved = new ArrayList<>();
		try {
			Files.createDirectories(to);
			// the sync state first: client.json is the "not moved yet" mark, so an interrupted move is finished next time
			for (String name : List.of(SyncState.FILE, CloudConfig.FILE)) {
				Path f = from.resolve(name);
				if (Files.isRegularFile(f) && !Files.exists(to.resolve(name))) {
					Files.move(f, to.resolve(name));
					moved.add(name);
				}
			}
		} catch (IOException e) {
			CakeCloud.LOG.warn("[CakeCloud] can't move CakeCloud's files from {} to {}: {}", from, to, e.toString());
			return !moved.isEmpty();
		}
		try {
			Files.deleteIfExists(from);  // only when empty
		} catch (DirectoryNotEmptyException e) {
			// other files: left alone
		} catch (IOException e) {
			CakeCloud.LOG.debug("[CakeCloud] can't remove {}: {}", from, e.toString());
		}
		CakeCloud.LOG.info("[CakeCloud] moved this PC's CakeCloud files {} from the Cake folder ({}) to {}: the token is per PC and must not "
				+ "travel with a shared Cake folder", moved, from, to);
		return true;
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
		return of(root, prop, env, osName, home);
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
	 * This PC's device id from {@link #deviceFile()} ({@code { format: 1, id: "…" }}, the file CakeConfighub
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
