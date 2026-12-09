package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two "PCs" (two Cake folders, each with CakeConfighub's real {@link FolderStorage} and its own device id) against the
 * real server (the Go program, {@link GoServer}: 127.0.0.1, a free port, data in a temporary folder). Skipped when Go
 * isn't installed.
 */
class SyncTest {
	static final Instant T0 = Instant.parse("2026-12-02T10:00:00Z");

	@TempDir
	Path dir;
	GoServer server;
	String account;
	Pc a;
	Pc b;

	/** One PC: its Cake folder (CakeConfighub's storage) and its CakeCloud service. */
	final class Pc {
		final Path root;
		final FolderStorage storage;
		final CloudService service;
		final String device;
		/** CakeConfighub's favorite profile on this PC (the one it joins). */
		final AtomicReference<String> favorite = new AtomicReference<>("Main");

		Pc(String name) throws Exception {
			root = dir.resolve(name).resolve(".cake");
			storage = new FolderStorage(root);
			device = storage.deviceId();
			service = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> new StorageProfiles(storage),
					favorite::get);
			assertTrue(service.setServer(server.baseUrl).ok());
			GoServer.Code code = server.pairingCode("Two PCs", account);
			if (account == null) {
				account = code.account();
			}
			CloudService.Message m = service.pair(code.code());
			assertEquals("cakeconfighub.cloud.signin.done", m.key(), m.toString());
		}

		/** What CakeConfighub does when the player changes a setting here. */
		void change(String profile, String id, double value, Instant when) throws IOException {
			if (storage.read(profile) == null) {
				storage.create(new Profile(profile));
			}
			storage.update(profile, p -> p.put(id, new Profile.Entry(Value.number(value), when, "PC " + root.getParent().getFileName()), device, false));
		}

		void change(String id, double value, Instant when) throws IOException {
			change("Main", id, value, when);
		}

		void deviceOnly(String id, double value) throws IOException {
			if (storage.read("Main") == null) {
				storage.create(new Profile("Main"));
			}
			storage.update("Main", p -> p.put(id, new Profile.Entry(Value.number(value), T0, "here"), device, true));
		}

		Double value(String profile, String id) throws IOException {
			Profile p = storage.read(profile);
			Profile.Entry e = p == null ? null : p.settings.get(id);
			return e == null ? null : e.value().asNumber();
		}

		Double value(String id) throws IOException {
			return value("Main", id);
		}

		CloudService.Message sync() {
			return service.sync();
		}

		HttpCloud cloud() throws CloudException {
			CloudConfig c = service.config();
			return new HttpCloud(c.server, c.token);
		}

		boolean ticked(String profile) {
			return service.overview().profiles().stream().filter(p -> p.name().equals(profile)).findFirst().orElseThrow().ticked();
		}
	}

	@BeforeEach
	void start() throws Exception {
		server = GoServer.start(dir.resolve("server-data"));
		a = new Pc("pcA");
		b = new Pc("pcB");
		assertFalse(a.device.equals(b.device));
	}

	@AfterEach
	void stop() {
		if (server != null) {
			server.close();
		}
	}

	Map<String, Object> serverCopy(String name) throws Exception {
		HttpCloud c = a.cloud();
		HttpCloud.Slot s = c.profiles().byName(name);
		if (s == null) {
			return null;
		}
		return Json.parseObject(new String(c.download(s.slot(), Api.MAX_PROFILE).json(), StandardCharsets.UTF_8), "server copy");
	}

	@Test
	void aChangeTravelsFromOnePcToTheOther() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.deviceOnly("minecraft:renderDistance", 10);
		assertEquals("cakeconfighub.cloud.sync.done", a.sync().key());
		Map<String, Object> there = serverCopy("Main");
		assertNotNull(there);
		assertFalse(there.containsKey("device"), "no device-only values on the server");
		assertFalse(Json.canonical(there).contains(a.device), "not even the device id");

		CloudService.Message m = b.sync();
		assertEquals("cakeconfighub.cloud.sync.done", m.key(), m.toString());
		assertEquals(95.0, b.value("minecraft:fov"));
		assertTrue(b.storage.read("Main").device.isEmpty(), "A's device-only values never reach B");

		b.change("minecraft:fov", 100, T0.plusSeconds(60));
		b.sync();
		assertEquals("cakeconfighub.cloud.sync.done", a.sync().key());
		assertEquals(100.0, a.value("minecraft:fov"));
		assertEquals(10.0, a.storage.read("Main").device.get(a.device).get("minecraft:renderDistance").value().asNumber(), "A's own stay");
		assertEquals("cakeconfighub.cloud.sync.same", a.sync().key(), "nothing new the second time");
		CloudService.Overview o = a.service.overview();
		assertEquals(1, o.used());
		assertEquals(3, o.max());
		assertNotNull(o.keptUntil(), "kept-until shown after a press");
		assertEquals("3", a.service.status().args().get(4), a.service.status().toString());
	}

	@Test
	void theProfileOnTheWireIsGzip() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.sync();
		HttpCloud.Download d = a.cloud().download(1, Api.MAX_PROFILE);
		assertEquals("Main", d.name());
		assertTrue(new String(d.json(), StandardCharsets.UTF_8).contains("minecraft:fov"));
		assertNull(a.cloud().download(2, Api.MAX_PROFILE), "an empty slot");
	}

	@Test
	void onlyTickedProfilesTravelAndTheFavoriteIsTickedByDefault() throws Exception {
		a.change("Main", "minecraft:fov", 95, T0);
		a.change("Private", "minecraft:fov", 30, T0);
		a.sync();
		assertNotNull(serverCopy("Main"), "the favorite syncs by default");
		assertNull(serverCopy("Private"), "another profile only once ticked");
		assertTrue(a.service.setTick("Private", true).ok());
		a.sync();
		assertNotNull(serverCopy("Private"));
		b.sync();
		assertEquals(30.0, b.value("Private", "minecraft:fov"), "B gets every profile on the server");
	}

	@Test
	void untickingRemovesTheServerCopyAndTheOtherPcUnticksIt() throws Exception {
		a.change("minecraft:fov", 95, T0);
		a.sync();
		b.sync();
		assertTrue(a.service.setTick("Main", false).ok());
		a.sync();
		assertNull(serverCopy("Main"), "gone from the server");
		assertEquals(95.0, a.value("minecraft:fov"), "kept on this PC");
		b.change("minecraft:fov", 70, T0.plusSeconds(60));
		b.sync();
		assertNull(serverCopy("Main"), "B saw it go and doesn't send it back");
		assertEquals(70.0, b.value("minecraft:fov"), "kept on B too");
		assertFalse(b.ticked("Main"), "unticked on B");
	}

	@Test
	void aFourthProfileWaitsUntilTheOwnerPicksASlotToReplace() throws Exception {
		a.favorite.set(null);
		for (String n : List.of("One", "Two", "Three", "Four")) {
			a.change(n, "minecraft:fov", 80, T0);
			a.service.setTick(n, true);
		}
		CloudService.Message m = a.sync();
		assertEquals("cakeconfighub.cloud.sync.no_room", m.key(), m.toString());
		List<String> waiting = a.service.overview().noRoom();
		assertEquals(1, waiting.size(), "three fit, one waits");
		String late = waiting.get(0);
		HttpCloud.Slots slots = a.cloud().profiles();
		assertEquals(3, slots.profiles().size());
		HttpCloud.Slot victim = slots.profiles().get(0);
		assertTrue(a.service.setReplace(late, victim.slot()).ok());
		assertEquals("cakeconfighub.cloud.sync.done", a.sync().key());
		slots = a.cloud().profiles();
		assertEquals(late, slots.bySlot(victim.slot()).name(), "took the chosen slot");
		assertNull(slots.byName(victim.name()));
		assertFalse(a.ticked(victim.name()), "the replaced one is unticked (stays on this PC)");
		assertNotNull(a.storage.read(victim.name()));
		assertEquals("cakeconfighub.cloud.sync.same", a.sync().key(), "and stays that way");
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
		assertEquals("cakeconfighub.cloud.error.unreachable", m.key());
		assertArrayEquals(before, Files.readAllBytes(file));
		assertTrue(a.service.config().paired(), "a server that's down doesn't sign the PC out");
	}

	@Test
	void aRevokedPcForgetsItsToken() throws Exception {
		a.change("minecraft:fov", 95, T0);
		server.revoke(b.service.config().token, a.device);
		CloudService.Message m = a.sync();
		assertEquals("cakeconfighub.cloud.error.unauthorized", m.key());
		assertFalse(a.service.config().paired());
		assertEquals("cakeconfighub.cloud.error.not_paired", a.sync().key());
		assertEquals("cakeconfighub.cloud.sync.none", b.sync().key(), "the other PC is still signed in");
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
		LocalProfiles real = new StorageProfiles(a.storage);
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
					assertEquals("cakeconfighub.cloud.sync.done", b.sync().key());
				}
				real.update(name, change);
			}
		};
		CloudService aRacing = new CloudService(new CloudPaths(a.root, a.root.resolve("cloud")), Clock.systemUTC(), () -> racing, () -> "Main");
		CloudService.Message m = aRacing.sync();
		assertEquals("cakeconfighub.cloud.sync.done", m.key(), m.toString());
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
		assertEquals("cakeconfighub.cloud.sync.done", b.sync().key());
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
		byte[] json = Json.write(Map.of("format", 2, "name", "Main", "settings", Map.of()), false).getBytes(StandardCharsets.UTF_8);
		assertTrue(a.cloud().upload(1, 0, "Main", Gzip.pack(json)).done());
		CloudService.Message m = b.sync();
		assertEquals("cakeconfighub.cloud.error.newer_format", m.key());
		assertNull(b.storage.read("Main"));
	}

	@Test
	void nothingToSyncAtFirst() {
		assertEquals("cakeconfighub.cloud.sync.none", a.sync().key());
	}

	@Test
	void signInWithMinecraft() throws Exception {
		server.addPlayer("Cake_Tester", "0123456789abcdef0123456789abcdef");
		Path root = dir.resolve("pcM/.cake");
		FolderStorage st = new FolderStorage(root);
		CloudService m = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> new StorageProfiles(st), () -> null);
		assertTrue(m.setServer(server.baseUrl).ok());
		assertEquals("cakeconfighub.cloud.error.signin_failed", m.signIn(server.session("Not_Known")).key(), "Mojang doesn't know them");
		assertFalse(m.config().paired());
		CloudService.Message ok = m.signIn(server.session("Cake_Tester"));
		assertEquals("cakeconfighub.cloud.signin.done", ok.key(), ok.toString());
		assertTrue(m.config().paired());
		String link = m.webLink();
		assertTrue(link.startsWith(server.baseUrl + "/#link="), link);
		assertEquals("cakeconfighub.cloud.account.deleted", m.deleteAccount().key());
		assertFalse(m.config().paired());
	}

}
