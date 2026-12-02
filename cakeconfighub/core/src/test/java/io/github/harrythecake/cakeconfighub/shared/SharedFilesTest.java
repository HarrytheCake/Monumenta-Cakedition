package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Cake folder's place, the instance state, backups, export/import, storages. */
class SharedFilesTest {
	@TempDir
	Path dir;

	@AfterEach
	void storages() {
		Storages.reset();
	}

	@Test
	void cakeFolderOrder() {
		Map<String, String> env = Map.of("APPDATA", "C:\\Users\\someone\\AppData\\Roaming", "XDG_DATA_HOME", "/data/someone");
		assertEquals(Path.of("C:\\Users\\someone\\AppData\\Roaming", ".cake").toAbsolutePath().normalize(),
				SharedDirs.resolve(null, "", "Windows 11", env, "C:\\Users\\someone").root());
		assertEquals(SharedDirs.Source.DEFAULT, SharedDirs.resolve(null, "", "Windows 11", env, "h").source());
		assertEquals(Path.of("/home/someone", "Library", "Application Support", "cake").toAbsolutePath().normalize(),
				SharedDirs.resolve(null, null, "Mac OS X", Map.of(), "/home/someone").root());
		assertEquals(Path.of("/data/someone", "cake").toAbsolutePath().normalize(), SharedDirs.resolve(null, null, "Linux", env, "/home/someone").root());
		assertEquals(Path.of("/home/someone", ".local", "share", "cake").toAbsolutePath().normalize(),
				SharedDirs.resolve(null, null, "Linux", Map.of(), "/home/someone").root());
		SharedDirs.Resolved picked = SharedDirs.resolve(null, dir.resolve("picked").toString(), "Windows 11", env, "h");
		assertEquals(SharedDirs.Source.PICKED, picked.source());
		SharedDirs.Resolved prop = SharedDirs.resolve(dir.resolve("prop").toString(), dir.resolve("picked").toString(), "Windows 11", env, "h");
		assertEquals(SharedDirs.Source.PROPERTY, prop.source());
		assertEquals(dir.resolve("prop").toAbsolutePath().normalize(), prop.root());
	}

	@Test
	void instanceStateRoundTrips() throws Exception {
		InstanceState s = new InstanceState();
		s.enabled = true;
		s.profile = "Main";
		s.label = "Pack A";
		s.joinedAs = "use";
		s.joinedAt = Instant.parse("2026-12-02T10:00:00Z");
		s.pins.add("minecraft:key.jump");
		s.lastSync = Instant.parse("2026-12-02T10:05:00Z");
		s.lastSummary = "3 applied from Main";
		s.synced.put("minecraft:fov", new InstanceState.Base(Value.number(80), Instant.parse("2026-12-02T09:00:00Z")));
		s.synced.put("minecraft:key.jump", new InstanceState.Base(Value.key("key.keyboard.g", List.of("control")), null));
		Path f = dir.resolve("config/cakeconfighub/shared.json5");
		s.write(f);
		List<String> problems = new ArrayList<>();
		InstanceState back = InstanceState.read(f, problems);
		assertEquals(List.of(), problems);
		assertEquals(s.text(), back.text());
		assertTrue(back.enabled);
		assertEquals("folder", back.storage);
		Files.writeString(f, "{ broken", StandardCharsets.UTF_8);
		InstanceState broken = InstanceState.read(f, problems);
		assertFalse(broken.enabled, "an unreadable state is off");
		assertEquals(1, problems.size());
	}

	@Test
	void backupsAndRestore() throws Exception {
		Path game = dir.resolve("game");
		Files.createDirectories(game.resolve("config"));
		Files.writeString(game.resolve("options.txt"), "fov:0.0\n");
		Files.writeString(game.resolve("config/somemod.json"), "{ \"a\": 1 }");
		Backups b = new Backups(game, game.resolve("config/cakeconfighub/backups"));
		Backups.Backup made = b.make(List.of(game.resolve("options.txt"), game.resolve("config/somemod.json"), game.resolve("missing.txt"),
				dir.resolve("outside.txt")), "join Main", Instant.parse("2026-12-02T10:00:00Z"));
		assertEquals(List.of("options.txt", "config/somemod.json"), made.files());
		Files.writeString(game.resolve("options.txt"), "fov:1.0\n");
		Files.writeString(game.resolve("config/somemod.json"), "{ \"a\": 2 }");
		List<Backups.Backup> all = b.list();
		assertEquals(1, all.size());
		assertEquals("join Main", all.get(0).reason());
		assertEquals(2, b.restore(all.get(0)).size());
		assertEquals("fov:0.0\n", Files.readString(game.resolve("options.txt")));
		assertEquals("{ \"a\": 1 }", Files.readString(game.resolve("config/somemod.json")));
		for (int i = 1; i <= Backups.KEEP + 2; i++) {
			b.make(List.of(game.resolve("options.txt")), "join Main", Instant.parse("2026-12-02T10:00:00Z").plusSeconds(i));
		}
		assertEquals(Backups.KEEP, b.list().size(), "the newest are kept");
		assertTrue(b.list().get(0).made().isAfter(b.list().get(1).made()), "newest first");
	}

	@Test
	void exportLeavesOutDeviceOnlyAndImportMakesANewProfile() throws Exception {
		Profile p = new Profile("Main");
		Instant t = Instant.parse("2026-12-02T10:00:00Z");
		p.settings.put("minecraft:fov", new Profile.Entry(Value.number(80), t, "Pack A"));
		p.settings.put("minecraft:gamma", new Profile.Entry(Value.number(0.5), t, "Pack A"));
		p.settings.put("minecraft:maxFps", new Profile.Entry(Value.number(120), t, "Pack A"));  // device-only by default
		p.deviceOnly.put("minecraft:gamma", true);
		p.device.computeIfAbsent("dev-1", d -> new java.util.TreeMap<>()).put("minecraft:renderDistance", new Profile.Entry(Value.number(12), t, "Pack A"));
		String text = ProfileTransfer.export(p, id -> id.equals("minecraft:maxFps"));
		assertFalse(text.contains("renderDistance") || text.contains("gamma") || text.contains("maxFps") || text.contains("Pack A")
				|| text.contains("dev-1") || text.contains("deviceOnly"), text);
		assertTrue(text.contains("minecraft:fov"));
		FolderStorage s = new FolderStorage(dir.resolve("cake"));
		s.create(new Profile("Main"));
		Profile in = ProfileTransfer.importText(text, "Main.json5");
		in.name = ProfileTransfer.freeName(in.name, s.list());
		assertEquals("Main (2)", in.name);
		s.create(in);
		assertEquals(1, s.read("Main (2)").settings.size());
		assertEquals("Imported", ProfileTransfer.freeName("bad/name", List.of()));
	}

	@Test
	void storagesCanBeAddedButNotTheFolder() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> Storages.register("folder", "x", picked -> null));
		Storages.register("testcloud", "Test cloud", picked -> new FolderStorage(dir.resolve("cloud")));
		assertEquals(List.of("folder", "testcloud"), Storages.ids());
		Storage cloud = Storages.open("testcloud", "");
		cloud.create(new Profile("Main"));
		assertEquals(List.of("Main"), cloud.list());
		ProfileException e = assertThrows(ProfileException.class, () -> Storages.open("gone", ""));
		assertTrue(e.getMessage().contains("isn't installed"));
		Storages.addAction("testcloud", "Sync now", () -> { });
		Storages.addAction("testcloud", "Sync now", () -> { });
		assertEquals(1, Storages.actions().size(), "adding the same button again replaces it");
		assertNull(Storage.nameProblem("Main"));
	}
}
