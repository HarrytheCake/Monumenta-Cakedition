package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shared folder as storage: names, lock + re-read + newest wins, several games at once. */
class FolderStorageTest {
	@TempDir
	Path cake;

	@Test
	void anUpdateThatChangesNothingDoesNotWrite() throws Exception {
		FolderStorage s = new FolderStorage(cake);
		s.create(new Profile("Main"));
		Path f = cake.resolve("confighub/profiles/Main.json5");
		java.nio.file.attribute.FileTime old = java.nio.file.attribute.FileTime.from(Instant.parse("2020-01-01T00:00:00Z"));
		Files.setLastModifiedTime(f, old);
		s.update("Main", p -> { });
		assertEquals(old, Files.getLastModifiedTime(f), "unchanged");
		s.update("Main", p -> p.groups.put(Group.KEYS, false));
		assertFalse(old.equals(Files.getLastModifiedTime(f)), "written");
	}

	@Test
	void createListReadRenameDelete() throws Exception {
		FolderStorage s = new FolderStorage(cake);
		assertEquals(List.of(), s.list());
		s.create(new Profile("Main"));
		s.create(new Profile("tech packs"));
		assertThrows(ProfileException.class, () -> s.create(new Profile("MAIN")), "names are unique, case ignored");
		assertEquals(List.of("Main", "tech packs"), s.list());
		assertTrue(Files.isRegularFile(cake.resolve("confighub/profiles/Main.json5")));
		assertNotNull(s.read("main"), "found with any case");
		assertNull(s.read("Nothing"));
		s.rename("tech packs", "Tech Packs");
		assertEquals(List.of("Main", "Tech Packs"), s.list());
		assertEquals("Tech Packs", s.read("Tech Packs").name);
		assertThrows(ProfileException.class, () -> s.rename("Main", "tech packs"));
		s.rename("Main", "Combat");
		assertEquals(List.of("Combat", "Tech Packs"), s.list());
		s.delete("Combat");
		assertEquals(List.of("Tech Packs"), s.list());
		assertThrows(ProfileException.class, () -> s.update("Combat", p -> { }));
	}

	@Test
	void badNamesAreRefused() {
		FolderStorage s = new FolderStorage(cake);
		for (String bad : new String[] {"", " Main", "a/b", "what?", "CON", "nul.txt", "x".repeat(65), "dot."}) {
			assertNotNull(Storage.nameProblem(bad), bad);
			assertThrows(ProfileException.class, () -> s.create(new Profile(bad)), bad);
		}
		assertNull(Storage.nameProblem("Main 2 (copy)"));
		assertNull(Storage.nameProblem("配置档案"));
	}

	@Test
	void deviceIdIsMadeOnceAndKept() throws Exception {
		String a = new FolderStorage(cake).deviceId();
		String b = new FolderStorage(cake).deviceId();
		assertEquals(a, b);
		assertTrue(Files.isRegularFile(cake.resolve("device.json5")));
		Path other = cake.resolve("other");
		assertFalse(a.equals(new FolderStorage(other).deviceId()));
	}

	@Test
	void aFailedChangeWritesNothingAndFreesTheLock() throws Exception {
		FolderStorage s = new FolderStorage(cake);
		s.create(new Profile("Main"));
		String before = Files.readString(cake.resolve("confighub/profiles/Main.json5"));
		assertThrows(IllegalStateException.class, () -> s.update("Main", p -> {
			p.settings.put("x:y", new Profile.Entry(Value.bool(true), Instant.now(), "Pack A"));
			throw new IllegalStateException("boom");
		}));
		assertEquals(before, Files.readString(cake.resolve("confighub/profiles/Main.json5")));
		s.update("Main", p -> p.settings.put("x:y", new Profile.Entry(Value.bool(true), Instant.now(), "Pack A")));
		assertEquals(1, s.read("Main").settings.size());
	}

	/** Several games (each its own storage object, on threads) writing one profile at once lose nothing. */
	@Test
	void concurrentGamesMergePerSetting() throws Exception {
		new FolderStorage(cake).create(new Profile("Main"));
		int games = 6, writes = 15;
		CountDownLatch start = new CountDownLatch(1);
		ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();
		List<Thread> threads = new ArrayList<>();
		Instant base = Instant.parse("2026-12-02T10:00:00Z");
		for (int g = 0; g < games; g++) {
			int game = g;
			Thread t = new Thread(() -> {
				FolderStorage s = new FolderStorage(cake);
				try {
					start.await();
					for (int i = 0; i < writes; i++) {
						int n = i;
						s.update("Main", p -> {
							p.put("game" + game + ":setting" + n, new Profile.Entry(Value.number(n), base, "Pack " + game), "dev", false);
							// everyone writes the same setting; the newest time must win in the end
							p.put("shared:fov", new Profile.Entry(Value.number(game * 100 + n), base.plusSeconds(game * 100L + n), "Pack " + game), "dev", false);
						});
						s.read("Main");  // readers in between never see half a file
					}
				} catch (Throwable e) {
					errors.add(e);
				}
			});
			threads.add(t);
			t.start();
		}
		start.countDown();
		for (Thread t : threads) {
			t.join(60_000);
		}
		assertTrue(errors.isEmpty(), () -> "errors: " + errors);
		Profile p = new FolderStorage(cake).read("Main");
		assertEquals(games * writes + 1, p.settings.size(), "every game's settings are there");
		assertEquals((games - 1) * 100 + writes - 1, p.settings.get("shared:fov").value().asNumber(), "the newest change won");
		try (var files = Files.list(cake.resolve("confighub/profiles"))) {
			assertTrue(files.noneMatch(f -> f.toString().endsWith(".tmp")), "no temporary files left");
		}
	}

	@Test
	void unreadableProfileIsReportedNotOverwritten() throws Exception {
		FolderStorage s = new FolderStorage(cake);
		Files.createDirectories(cake.resolve("confighub/profiles"));
		Files.writeString(cake.resolve("confighub/profiles/Future.json5"), "{ format: 7, name: \"Future\" }");
		assertThrows(ProfileException.class, () -> s.read("Future"));
		assertThrows(ProfileException.class, () -> s.update("Future", p -> { }));
		assertEquals("{ format: 7, name: \"Future\" }", Files.readString(cake.resolve("confighub/profiles/Future.json5")));
	}
}
