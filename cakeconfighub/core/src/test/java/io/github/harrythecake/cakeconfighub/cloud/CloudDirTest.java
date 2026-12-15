package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The cloud's per-PC files (token, sync state) stay next to this PC's {@code device.json5} (the system's default Cake
 * folder) even when the player moves the Cake folder (e.g. into OneDrive to share profiles), and move there once from
 * where CakeCloud kept them before 2026-12-08. Everything here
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

	SharedDirs.Resolved cake(Path root) {
		Path r = root.toAbsolutePath().normalize();
		return new SharedDirs.Resolved(r, r.equals(dir.resolve("roaming/.cake").toAbsolutePath().normalize())
				? SharedDirs.Source.DEFAULT : SharedDirs.Source.PICKED);
	}

	/** The paths for a picked (or the default) Cake folder, as the game makes them; {@code cloudProperty} = -Dcakeconfighub.cloudDir. */
	CloudPaths paths(Path cakeRoot, String cloudProperty) {
		SharedDirs.Resolved c = cake(cakeRoot);
		return CloudPaths.of(c, cloudProperty, SharedDirs.deviceRoot(c, null, "Windows 11", env(), dir.resolve("home").toString()));
	}

	@Test
	void theTokenStaysPutWhenTheCakeFolderMoves() {
		assertEquals(defaultCloud(), paths(dir.resolve("roaming/.cake"), null).cloudDir(), "default Cake folder");
		assertEquals(defaultCloud(), paths(dir.resolve("OneDrive/cake"), null).cloudDir(), "Cake folder moved into a synced folder");
		assertEquals(dir.resolve("OneDrive/cake").toAbsolutePath().normalize(), paths(dir.resolve("OneDrive/cake"), null).cakeRoot());

		// -Dcakeconfighub.sharedDir (dev runs, self-tests): the cloud's files in that scratch folder, never the real one
		SharedDirs.Resolved prop = SharedDirs.resolve(dir.resolve("scratch").toString(), "", "Windows 11", env(), dir.resolve("home").toString());
		CloudPaths p = CloudPaths.of(prop, null, SharedDirs.deviceRoot(prop, null, "Windows 11", env(), dir.resolve("home").toString()));
		assertEquals(dir.resolve("scratch").resolve("cloud").toAbsolutePath().normalize(), p.cloudDir());

		// -Dcakeconfighub.cloudDir moves only the cloud's own files (tests)
		assertEquals(dir.resolve("only-cloud").toAbsolutePath().normalize(),
				paths(dir.resolve("OneDrive/cake"), dir.resolve("only-cloud").toString()).cloudDir());

		// macOS / Linux defaults
		Map<String, String> noEnv = Map.of();
		SharedDirs.Resolved x = cake(dir.resolve("x"));
		assertEquals(Path.of(dir.resolve("home").toString(), "Library", "Application Support", "cake", "cloud").toAbsolutePath().normalize(),
				CloudPaths.of(x, null, SharedDirs.deviceRoot(x, null, "Mac OS X", noEnv, dir.resolve("home").toString())).cloudDir());
		assertEquals(Path.of(dir.resolve("home").toString(), ".local", "share", "cake", "cloud").toAbsolutePath().normalize(),
				CloudPaths.of(x, null, SharedDirs.deviceRoot(x, null, "Linux", noEnv, dir.resolve("home").toString())).cloudDir());
	}

	void write(Path f, String text) throws Exception {
		Files.createDirectories(f.getParent());
		Files.writeString(f, text, StandardCharsets.UTF_8);
	}

	@Test
	void oldFilesMoveOnceFromTheCakeFolder() throws Exception {
		Path cake = dir.resolve("OneDrive/cake");
		CloudPaths p = paths(cake, null);
		write(p.oldCloudDir().resolve(CloudConfig.FILE), "{ token: \"old-token\" }");
		write(p.oldCloudDir().resolve(SyncState.FILE), "{ format: 1 }");

		assertTrue(p.migrateOldCloudFiles(null));
		assertEquals("{ token: \"old-token\" }", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertEquals("{ format: 1 }", Files.readString(defaultCloud().resolve(SyncState.FILE)));
		assertFalse(Files.exists(p.oldCloudDir()), "the emptied old folder is gone, so nothing token-like stays in the shared folder");

		assertFalse(p.migrateOldCloudFiles(null), "only once");
	}

	@Test
	void anExistingNewFileIsNeverOverwritten() throws Exception {
		CloudPaths p = paths(dir.resolve("OneDrive/cake"), null);
		write(p.oldCloudDir().resolve(CloudConfig.FILE), "old");
		write(p.oldCloudDir().resolve("other.txt"), "not ours");
		write(defaultCloud().resolve(CloudConfig.FILE), "new");
		assertFalse(p.migrateOldCloudFiles(null));
		assertEquals("new", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertEquals("old", Files.readString(p.oldCloudDir().resolve(CloudConfig.FILE)), "left for the player to delete (logged)");

		// an old folder with other files in it: ours move, the rest stays
		Files.delete(defaultCloud().resolve(CloudConfig.FILE));
		assertTrue(p.migrateOldCloudFiles(null));
		assertEquals("old", Files.readString(defaultCloud().resolve(CloudConfig.FILE)));
		assertTrue(Files.exists(p.oldCloudDir().resolve("other.txt")));
	}

	@Test
	void noMoveWithTheTestPropertyOrInTheDefaultFolder() throws Exception {
		String scratch = dir.resolve("scratch").toString();
		CloudPaths moved = paths(dir.resolve("OneDrive/cake"), scratch);
		write(moved.oldCloudDir().resolve(CloudConfig.FILE), "old");
		assertFalse(moved.migrateOldCloudFiles(scratch), "-Dcakeconfighub.cloudDir = tests: never move");
		assertTrue(Files.exists(moved.oldCloudDir().resolve(CloudConfig.FILE)));

		CloudPaths def = paths(dir.resolve("roaming/.cake"), null);
		write(defaultCloud().resolve(CloudConfig.FILE), "here");
		assertFalse(def.migrateOldCloudFiles(null), "same place: nothing to move");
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

	@Test
	void thePackSwitch() throws Exception {
		Path f = dir.resolve("config/cakeconfighub").resolve(Cloud.SWITCH_FILE);
		assertFalse(Cloud.DEFAULT_ON, "0.2.0 ships without the cloud until the author's cloud test (2026-12-16)");
		assertEquals(Cloud.DEFAULT_ON, Cloud.readSwitch(f, null), "no file: a plain install gets the default");
		assertEquals(Cloud.DEFAULT_ON, Cloud.readSwitch(null, null));
		write(f, "{ format: 1, enabled: false }");
		assertFalse(Cloud.readSwitch(f, null), "the pack turned it off");
		write(f, "// the pack's\n{ enabled: true }");
		assertTrue(Cloud.readSwitch(f, null));
		write(f, "{ format: 1 }");
		assertEquals(Cloud.DEFAULT_ON, Cloud.readSwitch(f, null), "no enabled key = the default");
		write(f, "{ enabled: \"no\" }");
		assertFalse(Cloud.readSwitch(f, null), "a value that isn't true/false: off");
		write(f, "{ enabled: false");
		assertFalse(Cloud.readSwitch(f, null), "a file that doesn't parse: off (a typo never turns it back on)");
		write(f, "[]");
		assertFalse(Cloud.readSwitch(f, null), "not an object: off");
		assertTrue(Cloud.readSwitch(f, "true"), "-Dcakeconfighub.cloud wins");
		assertTrue(Cloud.readSwitch(null, "true"), "-Dcakeconfighub.cloud=true turns a plain install's cloud on");
		write(f, "{ enabled: true }");
		assertFalse(Cloud.readSwitch(f, "false"));
	}
}
