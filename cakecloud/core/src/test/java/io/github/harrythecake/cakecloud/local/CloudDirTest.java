package io.github.harrythecake.cakecloud.local;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CakeCloud's per-PC files (token, sync state) stay in the system's default Cake folder even when the player moves the
 * Cake folder (e.g. into OneDrive to share profiles), and move there once from where they were before. Everything here
 * is in a temp folder: the "system default" is a fake APPDATA / home.
 */
class CloudDirTest {
	@TempDir
	Path dir;

	Map<String, String> env() {
		return Map.of("APPDATA", dir.resolve("roaming").toString());
	}

	Path defaultCloud() {
		return dir.resolve("roaming").resolve(".cake").resolve("cloud").toAbsolutePath().normalize();
	}

	CakePaths paths(Path cakeRoot, Map<String, String> props) {
		return CakePaths.of(cakeRoot, props::get, env()::get, "Windows 11", dir.resolve("home").toString());
	}

	@Test
	void theTokenStaysPutWhenTheCakeFolderMoves() {
		Map<String, String> none = Map.of();
		assertEquals(defaultCloud(), paths(dir.resolve("roaming/.cake"), none).cloudDir(), "default Cake folder");
		assertEquals(defaultCloud(), paths(dir.resolve("OneDrive/cake"), none).cloudDir(), "Cake folder moved into a synced folder");
		assertEquals(dir.resolve("OneDrive/cake").toAbsolutePath().normalize(), paths(dir.resolve("OneDrive/cake"), none).cakeRoot());

		// the same through the fallback resolution (no CakeConfighub): -Dcakeconfighub.sharedDir moves the Cake folder only
		Map<String, String> props = new HashMap<>(Map.of(CakePaths.PROP_SHARED, dir.resolve("shared").toString()));
		CakePaths p = CakePaths.resolve(null, props::get, env()::get, "Windows 11", dir.resolve("home").toString());
		assertEquals(dir.resolve("shared").toAbsolutePath().normalize(), p.cakeRoot());
		assertEquals(defaultCloud(), p.cloudDir());

		// -Dcakecloud.dir still moves CakeCloud's own files (tests)
		props.put(CakePaths.PROP_CLOUD, dir.resolve("scratch").toString());
		assertEquals(dir.resolve("scratch").toAbsolutePath().normalize(), paths(dir.resolve("OneDrive/cake"), props).cloudDir());

		// macOS / Linux defaults
		assertEquals(Path.of(dir.resolve("home").toString(), "Library", "Application Support", "cake", "cloud").toAbsolutePath().normalize(),
				CakePaths.of(dir.resolve("x"), Map.<String, String>of()::get, Map.<String, String>of()::get, "Mac OS X", dir.resolve("home").toString()).cloudDir());
		assertEquals(Path.of(dir.resolve("home").toString(), ".local", "share", "cake", "cloud").toAbsolutePath().normalize(),
				CakePaths.of(dir.resolve("x"), Map.<String, String>of()::get, Map.<String, String>of()::get, "Linux", dir.resolve("home").toString()).cloudDir());
	}

	void write(Path f, String text) throws Exception {
		Files.createDirectories(f.getParent());
		Files.writeString(f, text, StandardCharsets.UTF_8);
	}

	@Test
	void oldFilesMoveOnceFromTheCakeFolder() throws Exception {
		Path cake = dir.resolve("OneDrive/cake");
		CakePaths p = paths(cake, Map.of());
		write(p.oldCloudDir().resolve(CloudConfig.FILE), "{ token: \"old-token\" }");
		write(p.oldCloudDir().resolve(SyncState.FILE), "{ format: 1 }");

		assertTrue(p.migrateOldCloudFiles(Map.<String, String>of()::get));
		assertEquals("{ token: \"old-token\" }", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertEquals("{ format: 1 }", Files.readString(defaultCloud().resolve(SyncState.FILE)));
		assertFalse(Files.exists(p.oldCloudDir()), "the emptied old folder is gone, so nothing token-like stays in the shared folder");

		assertFalse(p.migrateOldCloudFiles(Map.<String, String>of()::get), "only once");
	}

	@Test
	void anExistingNewFileIsNeverOverwritten() throws Exception {
		CakePaths p = paths(dir.resolve("OneDrive/cake"), Map.of());
		write(p.oldCloudDir().resolve(CloudConfig.FILE), "old");
		write(p.oldCloudDir().resolve("other.txt"), "not ours");
		write(defaultCloud().resolve(CloudConfig.FILE), "new");
		assertFalse(p.migrateOldCloudFiles(Map.<String, String>of()::get));
		assertEquals("new", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertEquals("old", Files.readString(p.oldCloudDir().resolve(CloudConfig.FILE)), "left for the player to delete (logged)");

		// an old folder with other files in it: ours move, the rest stays
		Files.delete(defaultCloud().resolve(CloudConfig.FILE));
		assertTrue(p.migrateOldCloudFiles(Map.<String, String>of()::get));
		assertEquals("old", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertTrue(Files.exists(p.oldCloudDir().resolve("other.txt")));
	}

	@Test
	void noMoveWithCakecloudDirOrInTheDefaultFolder() throws Exception {
		CakePaths moved = paths(dir.resolve("OneDrive/cake"), Map.of(CakePaths.PROP_CLOUD, dir.resolve("scratch").toString()));
		write(moved.oldCloudDir().resolve(CloudConfig.FILE), "old");
		assertFalse(moved.migrateOldCloudFiles(Map.of(CakePaths.PROP_CLOUD, dir.resolve("scratch").toString())::get), "-Dcakecloud.dir = tests: never move");
		assertTrue(Files.exists(moved.oldCloudDir().resolve(CloudConfig.FILE)));

		CakePaths def = paths(dir.resolve("roaming/.cake"), Map.of());
		write(defaultCloud().resolve(CloudConfig.FILE), "here");
		assertFalse(def.migrateOldCloudFiles(Map.<String, String>of()::get), "same place: nothing to move");
		assertEquals("here", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
	}

	@Test
	void aSavedLabelIsCleanedAndABadTokenIsNotPaired() throws Exception {
		Path cloud = dir.resolve("cloud");
		write(cloud.resolve(CloudConfig.FILE), "{ server: \"http://127.0.0.1:8253\", token: \"" + "a".repeat(64)
				+ "\", account: \"acc1\", label: \"§aMy\\u0007 PCs\\n" + "y".repeat(100) + "\" }");
		CloudConfig c = CloudConfig.load(cloud);
		assertTrue(c.paired());
		assertEquals(("My PCs" + "y".repeat(100)).substring(0, 64), c.label);

		write(cloud.resolve(CloudConfig.FILE), "{ token: \"bad token\\r\\nX: 1\", account: \"acc1\", label: \"x\" }");
		CloudConfig bad = CloudConfig.load(cloud);
		assertFalse(bad.paired(), "a token that can't go into a header counts as not paired");
	}
}
