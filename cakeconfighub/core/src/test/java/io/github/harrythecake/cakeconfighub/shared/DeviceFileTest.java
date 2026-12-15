package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Cake folder's device.json5: the device id (made once, never changed) and the favorite profile. */
class DeviceFileTest {
	@TempDir
	Path cake;

	@Test
	void anOldFileWithoutAFavoriteStillLoads() throws Exception {
		Files.writeString(cake.resolve("device.json5"), "// This PC's device id\n{ format: 1, id: \"0a1b2c3d\" }\n", StandardCharsets.UTF_8);
		DeviceFile d = new DeviceFile(cake);
		assertEquals("0a1b2c3d", d.id());
		assertNull(d.favorite());
		assertEquals("0a1b2c3d", new FolderStorage(cake).deviceId(), "the storage reads the same id");
	}

	@Test
	void favoriteRoundTripsAndKeepsTheIdAndUnknownFields() throws Exception {
		Files.writeString(cake.resolve("device.json5"), "{ format: 1, id: \"0a1b2c3d\", cloud: { account: \"x\" }, later: [1, 2] }\n", StandardCharsets.UTF_8);
		DeviceFile d = new DeviceFile(cake);
		d.setFavorite("Tech packs 科技");
		assertEquals("Tech packs 科技", new DeviceFile(cake).favorite());
		DeviceFile.Data data = new DeviceFile(cake).read();
		assertEquals("0a1b2c3d", data.id());
		assertEquals("[\"cloud\", \"later\"]".replace("\"", ""), data.extra().keySet().toString().replace("\"", ""));
		d.setFavorite("Main");
		assertEquals("Main", d.favorite());
		assertEquals("0a1b2c3d", d.id());
		d.setFavorite(null);
		assertNull(d.favorite());
		assertEquals("0a1b2c3d", d.id());
		assertEquals(2, d.read().extra().size());
	}

	@Test
	void noFileNoFavoriteAndReadingMakesNothing() throws Exception {
		DeviceFile d = new DeviceFile(cake.resolve("new"));
		assertNull(d.favorite());
		assertNull(d.read());
		assertFalse(Files.exists(cake.resolve("new")));
		d.setFavorite("Main");  // makes the file with a new id first
		String id = d.id();
		assertFalse(id.isBlank());
		assertEquals("Main", d.favorite());
		assertEquals(id, new FolderStorage(cake.resolve("new")).deviceId());
	}

	@Test
	void anUnreadableFileIsNeverWrittenOver() throws Exception {
		Path f = cake.resolve("device.json5");
		Files.writeString(f, "{ broken", StandardCharsets.UTF_8);
		DeviceFile d = new DeviceFile(cake);
		assertNull(d.favorite());
		assertThrows(ProfileException.class, () -> d.setFavorite("Main"));
		assertEquals("{ broken", Files.readString(f), "untouched");
		Files.writeString(f, "{ format: 1 }", StandardCharsets.UTF_8);
		assertThrows(ProfileException.class, () -> d.setFavorite("Main"), "no id: never makes a new one over the file");
		assertEquals("{ format: 1 }", Files.readString(f));
	}

	@Test
	void writesOnlyWhenTheFavoriteChanges() throws Exception {
		DeviceFile d = new DeviceFile(cake);
		d.setFavorite("Main");
		Path f = cake.resolve("device.json5");
		java.nio.file.attribute.FileTime old = java.nio.file.attribute.FileTime.fromMillis(1_600_000_000_000L);
		Files.setLastModifiedTime(f, old);
		d.setFavorite("Main");
		assertEquals(old, Files.getLastModifiedTime(f));
		d.setFavorite("Combat");
		assertTrue(Files.getLastModifiedTime(f).compareTo(old) > 0);
	}

	// ---- per-PC place (author, 2026-12-09) ----

	@Test
	void theDeviceFileIsPerPcNotInAPickedFolder() {
		Path appData = cake.resolve("appdata");
		Map<String, String> env = Map.of("APPDATA", appData.toString());
		Path system = SharedDirs.defaultRoot("Windows 11", env, "C:/home");
		SharedDirs.Resolved picked = SharedDirs.resolve(null, cake.resolve("OneDrive/cake").toString(), "Windows 11", env, "C:/home");
		assertEquals(system, SharedDirs.deviceRoot(picked, null, "Windows 11", env, "C:/home"), "picked (maybe synced): the system's folder");
		SharedDirs.Resolved byDefault = SharedDirs.resolve(null, null, "Windows 11", env, "C:/home");
		assertEquals(byDefault.root(), SharedDirs.deviceRoot(byDefault, null, "Windows 11", env, "C:/home"), "default: the same folder");
		SharedDirs.Resolved byProperty = SharedDirs.resolve(cake.resolve("scratch").toString(), null, "Windows 11", env, "C:/home");
		assertEquals(byProperty.root(), SharedDirs.deviceRoot(byProperty, null, "Windows 11", env, "C:/home"), "-D sharedDir (tests): one folder");
		Path own = cake.resolve("dev");
		assertEquals(own.toAbsolutePath().normalize(), SharedDirs.deviceRoot(picked, own.toString(), "Windows 11", env, "C:/home"), "-D deviceDir wins");
	}

	@Test
	void anOldFileInTheCakeFolderIsClaimedOnce() throws Exception {
		Path shared = cake.resolve("synced");
		Files.createDirectories(shared);
		Files.writeString(shared.resolve("device.json5"), "{ format: 1, id: \"0a1b2c3d\", favorite: \"Main\" }\n", StandardCharsets.UTF_8);
		DeviceFile pcA = new DeviceFile(cake.resolve("pcA"));
		assertTrue(pcA.claimFrom(shared), "the first PC takes the old file");
		assertEquals("0a1b2c3d", pcA.id());
		assertEquals("Main", pcA.favorite());
		assertFalse(Files.exists(shared.resolve("device.json5")), "gone from the shared folder");
		try (var left = Files.list(shared)) {
			assertEquals(0, left.count(), "no claimed copy left behind");
		}
		DeviceFile pcB = new DeviceFile(cake.resolve("pcB"));
		assertFalse(pcB.claimFrom(shared), "the second PC finds nothing to take");
		assertFalse(pcB.id().equals(pcA.id()), "so it makes its own id");
		assertFalse(pcA.claimFrom(shared), "nothing twice");
	}

	@Test
	void aPcThatAlreadyHasOneLeavesTheOldFileAlone() throws Exception {
		Path shared = cake.resolve("synced");
		Files.createDirectories(shared);
		Files.writeString(shared.resolve("device.json5"), "{ format: 1, id: \"0a1b2c3d\" }\n", StandardCharsets.UTF_8);
		DeviceFile pc = new DeviceFile(cake.resolve("pc"));
		String own = pc.id();
		assertFalse(pc.claimFrom(shared));
		assertEquals(own, pc.id());
		assertTrue(Files.exists(shared.resolve("device.json5")), "another PC may still claim it");
		assertFalse(new DeviceFile(shared).claimFrom(shared), "same place: nothing to move");
	}

	@Test
	void theStorageUsesThePerPcFile() throws Exception {
		Path shared = cake.resolve("synced");
		Files.createDirectories(shared);
		Files.writeString(shared.resolve("device.json5"), "{ format: 1, id: \"0a1b2c3d\" }\n", StandardCharsets.UTF_8);
		FolderStorage s = new FolderStorage(shared, cake.resolve("pc"));
		new DeviceFile(cake.resolve("pc")).claimFrom(shared);
		assertEquals("0a1b2c3d", s.deviceId());
		assertEquals(cake.resolve("pc").resolve("device.json5").toAbsolutePath().normalize(), s.device().file());
	}
}
