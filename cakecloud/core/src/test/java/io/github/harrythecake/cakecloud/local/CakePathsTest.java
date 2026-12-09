package io.github.harrythecake.cakecloud.local;

import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CakeCloud finds the same Cake folder CakeConfighub does (its {@code SharedDirs}), whatever decides it. */
class CakePathsTest {
	@TempDir
	Path dir;

	CakePaths paths(Path game, Map<String, String> props, Map<String, String> env, String os, String home) {
		return CakePaths.resolve(game, props::get, env::get, os, home);
	}

	void same(Path game, Map<String, String> props, Map<String, String> env, String os, String home) {
		CakePaths mine = paths(game, props, env, os, home);
		SharedDirs.Resolved theirs = SharedDirs.resolve(props.get(SharedDirs.PROPERTY), game == null ? "" : CakePaths.pickedFolder(CakePaths.stateFile(game)), os, env, home);
		assertEquals(theirs.root(), mine.cakeRoot(), "CakeConfighub and CakeCloud disagree for " + props + " " + env + " " + os);
	}

	@Test
	void sameCakeFolderAsCakeConfighub() throws Exception {
		Path game = dir.resolve("game");
		Map<String, String> env = new HashMap<>(Map.of("APPDATA", dir.resolve("roaming").toString()));
		String home = dir.resolve("home").toString();
		Map<String, String> none = new HashMap<>();
		same(game, none, env, "Windows 11", home);
		same(game, none, Map.of(), "Windows 11", home);
		same(game, none, Map.of(), "Mac OS X", home);
		same(game, none, Map.of(), "Linux", home);
		same(game, none, Map.of("XDG_DATA_HOME", "/xdg"), "Linux", home);
		same(game, none, Map.of("XDG_DATA_HOME", "relative"), "Linux", home);
		same(game, Map.of(SharedDirs.PROPERTY, dir.resolve("prop").toString()), env, "Windows 11", home);
		assertEquals(dir.resolve("roaming").resolve(".cake").toAbsolutePath().normalize(), paths(game, none, env, "Windows 11", home).cakeRoot());

		Path state = game.resolve("config/cakeconfighub/shared.json5");
		Files.createDirectories(state.getParent());
		Files.writeString(state, "{ enabled: false, storage: \"folder\", folder: \"" + dir.resolve("picked").toString().replace("\\", "\\\\") + "\" }");
		CakePaths picked = paths(game, none, env, "Windows 11", home);
		assertEquals(dir.resolve("picked").toAbsolutePath().normalize(), picked.cakeRoot());
		same(game, none, env, "Windows 11", home);
		same(game, Map.of(SharedDirs.PROPERTY, dir.resolve("prop").toString()), env, "Windows 11", home);
	}

	@Test
	void cloudFilesStayInTheDefaultFolderUnlessMoved() {
		// per-PC files never follow a moved (maybe shared) Cake folder; CloudDirTest has the rest
		Map<String, String> props = new HashMap<>(Map.of(CakePaths.PROP_SHARED, dir.resolve("cake").toString()));
		Map<String, String> env = Map.of("APPDATA", dir.resolve("roaming").toString());
		assertEquals(dir.resolve("roaming").resolve(".cake").resolve("cloud").toAbsolutePath().normalize(), paths(null, props, env, "Windows", "h").cloudDir());
		props.put(CakePaths.PROP_CLOUD, dir.resolve("elsewhere").toString());
		assertEquals(dir.resolve("elsewhere").toAbsolutePath().normalize(), paths(null, props, Map.of(), "Windows", "h").cloudDir());
	}

	@Test
	void deviceIdIsMadeOnceInCakeConfighubsFormat() throws Exception {
		CakePaths p = paths(null, Map.of(CakePaths.PROP_SHARED, dir.resolve("cake").toString()), Map.of(), "Windows", "h");
		String id = p.deviceId();
		assertEquals(id, p.deviceId());
		assertEquals(id, new io.github.harrythecake.cakeconfighub.shared.FolderStorage(p.cakeRoot()).deviceId(), "CakeConfighub reads the same id");
		assertTrue(io.github.harrythecake.cakecloud.protocol.Api.validDevice(id));
	}

	@Test
	void theDeviceFileIsPerPcNotInAPickedFolder() throws Exception {
		// as CakeConfighub's SharedDirs.deviceRoot (author, 2026-12-09)
		Map<String, String> env = Map.of("APPDATA", dir.resolve("roaming").toString());
		Path system = dir.resolve("roaming").resolve(".cake").toAbsolutePath().normalize();
		Path game = dir.resolve("game2");
		Path state = game.resolve("config/cakeconfighub/shared.json5");
		Files.createDirectories(state.getParent());
		Files.writeString(state, "{ folder: \"" + dir.resolve("OneDrive").toString().replace("\\", "\\\\") + "\" }");
		CakePaths picked = paths(game, Map.of(), env, "Windows 11", "h");
		assertEquals(dir.resolve("OneDrive").toAbsolutePath().normalize(), picked.cakeRoot());
		assertEquals(system.resolve("device.json5"), picked.deviceFile(), "picked (maybe synced): the system's folder");
		CakePaths byProperty = paths(null, Map.of(CakePaths.PROP_SHARED, dir.resolve("cake").toString()), env, "Windows 11", "h");
		assertEquals(byProperty.cakeRoot().resolve("device.json5"), byProperty.deviceFile(), "-D sharedDir (tests): one folder");
		CakePaths own = paths(game, Map.of(CakePaths.PROP_DEVICE, dir.resolve("dev").toString()), env, "Windows 11", "h");
		assertEquals(dir.resolve("dev").toAbsolutePath().normalize().resolve("device.json5"), own.deviceFile(), "-D deviceDir wins");
	}
}
