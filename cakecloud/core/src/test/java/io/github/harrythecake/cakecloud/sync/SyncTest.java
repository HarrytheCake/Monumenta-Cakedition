package io.github.harrythecake.cakecloud.sync;

import io.github.harrythecake.cakecloud.CloudService;
import io.github.harrythecake.cakecloud.client.CloudException;
import io.github.harrythecake.cakecloud.client.HttpCloud;
import io.github.harrythecake.cakecloud.confighub.ConfighubProfiles;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.local.CakePaths;
import io.github.harrythecake.cakecloud.local.CloudConfig;
import io.github.harrythecake.cakecloud.protocol.Api;
import io.github.harrythecake.cakecloud.server.CakeCloudServer;
import io.github.harrythecake.cakecloud.server.Store;
import io.github.harrythecake.cakeconfighub.shared.FolderStorage;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.Value;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two "PCs" (two Cake folders, each with CakeConfighub's real {@link FolderStorage} and its own device id) against the
 * real test server in this process (127.0.0.1, a free port, data in a temporary folder).
 */
class SyncTest {
	static final Instant T0 = Instant.parse("2026-12-02T10:00:00Z");

	@TempDir
	Path dir;
	CakeCloudServer server;
	Store.Account account;
	Pc a;
	Pc b;

	/** One PC: its Cake folder (CakeConfighub's storage) and its CakeCloud service. */
	final class Pc {
		final Path root;
		final FolderStorage storage;
		final CloudService service;
		final String device;

		Pc(String name) throws IOException {
			root = dir.resolve(name).resolve(".cake");
			storage = new FolderStorage(root);
			device = storage.deviceId();
			service = new CloudService(new CakePaths(root, "", root.resolve("cloud")), Clock.systemUTC(), () -> new ConfighubProfiles(storage));
			assertTrue(service.setServer(server.baseUrl()).ok());
			CloudService.Message m = service.pair(server.store().newCode(account.id()));
			assertEquals("cakecloud.pair.done", m.key(), m.toString());
		}

		/** What CakeConfighub does when the player changes a setting here. */
		void change(String id, double value, Instant when) throws IOException {
			if (storage.read("Main") == null) {
				storage.create(new Profile("Main"));
			}
			storage.update("Main", p -> p.put(id, new Profile.Entry(Value.number(value), when, "PC " + root.getParent().getFileName()), device, false));
		}

		void deviceOnly(String id, double value) throws IOException {
			if (storage.read("Main") == null) {
				storage.create(new Profile("Main"));
			}
			storage.update("Main", p -> p.put(id, new Profile.Entry(Value.number(value), T0, "here"), device, true));
		}

		Double value(String id) throws IOException {
			Profile p = storage.read("Main");
			Profile.Entry e = p == null ? null : p.settings.get(id);
			return e == null ? null : e.value().asNumber();
		}

		CloudService.Message sync() {
			return service.sync();
		}
	}

	@BeforeEach
	void start() throws IOException {
		server = CakeCloudServer.start("127.0.0.1", 0, dir.resolve("server-data"), Clock.systemUTC());
		account = server.store().createAccount("Two PCs");
		a = new Pc("pcA");
		b = new Pc("pcB");
		assertFalse(a.device.equals(b.device));
	}

	@AfterEach
	void stop() throws IOException {
		server.close();
	}

	Map<String, Object> serverCopy() throws CloudException {
		CloudConfig c = a.service.config();
		HttpCloud.Doc d = new HttpCloud(c.server, c.token).get(Api.KIND_PROFILE, "Main");
		return d == null ? null : d.body();
	}

	@Test
	void aChangeTravelsFromOnePcToTheOther() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.deviceOnly("minecraft:renderDistance", 10);
		assertEquals("cakecloud.sync.done", a.sync().key());
		Map<String, Object> there = serverCopy();
		assertNotNull(there);
		assertFalse(there.containsKey("device"), "no device-only values on the server");
		assertFalse(Json.canonical(there).contains(a.device), "not even the device id");

		CloudService.Message m = b.sync();
		assertEquals("cakecloud.sync.done", m.key(), m.toString());
		assertEquals(95.0, b.value("minecraft:fov"));
		assertTrue(b.storage.read("Main").device.isEmpty(), "A's device-only values never reach B");

		b.change("minecraft:fov", 100, T0.plusSeconds(60));
		b.sync();
		assertEquals("cakecloud.sync.done", a.sync().key());
		assertEquals(100.0, a.value("minecraft:fov"));
		assertEquals(10.0, a.storage.read("Main").device.get(a.device).get("minecraft:renderDistance").value().asNumber(), "A's own stay");
		assertEquals("cakecloud.sync.same", a.sync().key(), "nothing new the second time");
	}

	@Test
	void newestChangePerSettingWinsBothWays() throws Exception {
		a.change("minecraft:fov", 90, T0);
		a.change("minecraft:guiScale", 2, T0.plusSeconds(300));
		b.change("minecraft:fov", 100, T0.plusSeconds(60));
		b.change("minecraft:guiScale", 4, T0.minusSeconds(60));
		a.sync();
		b.sync();
		a.sync();
		for (Pc pc : List.of(a, b)) {
			assertEquals(100.0, pc.value("minecraft:fov"));
			assertEquals(2.0, pc.value("minecraft:guiScale"));
		}
	}

	@Test
	void serverDownChangesNothingHere() throws Exception {
		a.change("minecraft:fov", 95, T0);
		Path file = a.storage.profilesFolder().resolve("Main.json5");
		byte[] before = Files.readAllBytes(file);
		server.close();
		CloudService.Message m = a.sync();
		assertFalse(m.ok());
		assertEquals("cakecloud.error.unreachable", m.key());
		assertArrayEquals(before, Files.readAllBytes(file));
		assertTrue(a.service.config().paired(), "a server that's down doesn't sign the PC out");
	}

	@Test
	void aRevokedPcForgetsItsToken() throws Exception {
		a.change("minecraft:fov", 95, T0);
		server.store().revoke(account.id(), a.device);
		CloudService.Message m = a.sync();
		assertEquals("cakecloud.error.unauthorized", m.key());
		assertFalse(a.service.config().paired());
		assertEquals("cakecloud.error.not_paired", a.sync().key());
		assertEquals("cakecloud.sync.none", b.sync().key(), "the other PC is still signed in");
	}

	@Test
	void aConcurrentWriteOnTheServerIsMergedNotLost() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.sync();
		b.sync();
		b.change("minecraft:guiScale", 3, T0.plusSeconds(120));
		a.change("minecraft:fov", 70, T0.plusSeconds(60));
		// A's sync: between A reading the server's copy and writing it, B's sync gets in first
		AtomicBoolean once = new AtomicBoolean();
		LocalProfiles real = new ConfighubProfiles(a.storage);
		LocalProfiles racing = new LocalProfiles() {
			public String describe() {
				return real.describe();
			}

			public List<String> names() throws IOException {
				return real.names();
			}

			public String deviceId() throws IOException {
				return real.deviceId();
			}

			public Map<String, Object> read(String name) throws IOException {
				return real.read(name);
			}

			public void update(String name, Change change) throws IOException, CloudException {
				if (once.compareAndSet(false, true)) {
					assertEquals("cakecloud.sync.done", b.sync().key());
				}
				real.update(name, change);
			}
		};
		CloudService aRacing = new CloudService(new CakePaths(a.root, "", a.root.resolve("cloud")), Clock.systemUTC(), () -> racing);
		CloudService.Message m = aRacing.sync();
		assertEquals("cakecloud.sync.done", m.key(), m.toString());
		assertTrue(once.get());
		b.sync();
		for (Pc pc : List.of(a, b)) {
			assertEquals(70.0, pc.value("minecraft:fov"));
			assertEquals(3.0, pc.value("minecraft:guiScale"));
		}
	}

	@Test
	void groupSwitchesAndDeviceOnlyMarksTravelByWhoChangedThem() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.sync();
		b.sync();
		a.storage.update("Main", p -> {
			p.groups.put(Group.MODS, false);
			p.deviceOnly.put("minecraft:fov", true);
		});
		a.sync();
		b.sync();
		Profile onB = b.storage.read("Main");
		assertFalse(onB.group(Group.MODS));
		assertEquals(Boolean.TRUE, onB.deviceOnly.get("minecraft:fov"));
		b.storage.update("Main", p -> p.groups.put(Group.KEYS, false));
		b.sync();
		a.sync();
		Profile onA = a.storage.read("Main");
		assertFalse(onA.group(Group.KEYS));
		assertFalse(onA.group(Group.MODS), "A's own earlier switch isn't undone by B's");
	}

	@Test
	void entriesThisCakeConfighubCantReadStillTravel() throws Exception {
		a.change("minecraft:fov", 95, T0);
		// a newer CakeConfighub on B wrote a setting type this one doesn't know, and a new top-level field
		Files.createDirectories(b.storage.profilesFolder());
		Files.writeString(b.storage.profilesFolder().resolve("Main.json5"), "{ format: 1, name: 'Main', settings: {"
				+ " 'future:gradient': { type: 'gradient', value: ['#ffffff', '#000000'], changed: '2026-12-02T10:00:00Z', by: 'B' } },"
				+ " futureField: { x: 1 } }", StandardCharsets.UTF_8);
		assertEquals("cakecloud.sync.done", b.sync().key());
		a.sync();
		String onA = Files.readString(a.storage.profilesFolder().resolve("Main.json5"));
		assertTrue(onA.contains("future:gradient"), onA);
		assertTrue(onA.contains("futureField"), onA);
		assertEquals(95.0, a.value("minecraft:fov"));
		b.sync();
		assertEquals(95.0, b.value("minecraft:fov"));
		assertTrue(Files.readString(b.storage.profilesFolder().resolve("Main.json5")).contains("future:gradient"));
	}

	@Test
	void aNewerProfileFormatOnTheServerIsLeftAlone() throws Exception {
		CloudConfig c = a.service.config();
		new HttpCloud(c.server, c.token).put(Api.KIND_PROFILE, "Main", 0, Map.of("format", 2, "settings", Map.of()));
		CloudService.Message m = b.sync();
		assertEquals("cakecloud.error.newer_format", m.key());
		assertNull(b.storage.read("Main"));
	}

	@Test
	void nothingToSyncAtFirst() {
		assertEquals("cakecloud.sync.none", a.sync().key());
	}

	@Test
	void withoutCakeConfighubNothingIsSynced() throws Exception {
		Path root = dir.resolve("pcC/.cake");
		CloudService c = new CloudService(new CakePaths(root, "", root.resolve("cloud")), Clock.systemUTC(), () -> {
			throw new io.github.harrythecake.cakecloud.confighub.Confighub.NoConfighub("not installed");
		});
		c.setServer(server.baseUrl());
		assertEquals("cakecloud.pair.done", c.pair(server.store().newCode(account.id())).key(), "pairing works without it (device id from device.json5)");
		assertEquals("cakecloud.error.no_confighub", c.sync().key());
	}
}
