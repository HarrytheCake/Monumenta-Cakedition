package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The client against the real server (the Go program, {@link GoServer}) without CakeConfighub: profiles kept in
 * memory, so this runs in the mirror's CI too (stub mode, where {@code SyncTest} can't). The protocol (hello, pairing,
 * slots, gzip, conflicts, names, web link, account delete) and one round of Sync now between two "PCs".
 */
class GoClientTest {
	@TempDir
	Path dir;
	GoServer server;

	/** A PC's profiles in memory, in CakeConfighub's profile format. */
	static final class Memory implements LocalProfiles {
		final Map<String, Map<String, Object>> profiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		final String device;

		Memory(String device) {
			this.device = device;
		}

		public String describe() {
			return "memory";
		}

		public List<String> names() {
			return new ArrayList<>(profiles.keySet());
		}

		public String deviceId() {
			return device;
		}

		public Map<String, Object> read(String name) {
			return profiles.get(name);
		}

		public synchronized void update(String name, Change change) throws CloudException {
			Map<String, Object> next = change.apply(profiles.get(name));
			if (next != null) {
				profiles.put(name, next);
			}
		}

		void set(String profile, String id, double value, String when) {
			Map<String, Object> p = profiles.computeIfAbsent(profile, n -> {
				Map<String, Object> m = new LinkedHashMap<>();
				m.put("format", 1);
				m.put("name", n);
				m.put("settings", new LinkedHashMap<String, Object>());
				return m;
			});
			@SuppressWarnings("unchecked")
			Map<String, Object> settings = (Map<String, Object>) p.get("settings");
			settings.put(id, new LinkedHashMap<>(Map.of("type", "number", "value", value, "changed", when, "by", device)));
		}

		Object value(String profile, String id) {
			Map<String, Object> p = profiles.get(profile);
			Map<String, Object> e = p == null ? null : Json.obj(Json.obj(p.get("settings")).get(id));
			return e == null ? null : e.get("value");
		}
	}

	CloudService pc(String name, Memory m, String code) {
		Path root = dir.resolve(name);
		CloudService s = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> m, () -> "Main");
		assertTrue(s.setServer(server.baseUrl).ok());
		assertEquals("cakeconfighub.cloud.signin.done", s.pair(code).key());
		return s;
	}

	@BeforeEach
	void start() throws Exception {
		server = GoServer.start(dir.resolve("server-data"));
	}

	@AfterEach
	void stop() {
		if (server != null) {
			server.close();
		}
	}

	@Test
	void helloSaysWhatTheServerOffers() throws Exception {
		HttpCloud.Hello h = new HttpCloud(server.baseUrl, null).hello();
		assertTrue(h.mojang());
		assertTrue(h.pairing());
		assertEquals(new Api.Limits(3, 1 << 20, 365), h.limits());
	}

	@Test
	void slotsConflictsAndNames() throws Exception {
		GoServer.Code code = server.pairingCode("Proto", null);
		Memory m = new Memory("device-aaaa-0001");
		CloudService s = pc("pcA", m, code.code());
		CloudConfig c = s.config();
		HttpCloud h = new HttpCloud(c.server, c.token);
		byte[] one = Gzip.pack("{\"format\":1,\"name\":\"Main\",\"settings\":{}}".getBytes(StandardCharsets.UTF_8));

		assertTrue(h.upload(1, 0, "Main", one).done());
		HttpCloud.Write stale = h.upload(1, 0, "Main", one);
		assertTrue(stale.conflict(), "base 0 on a used slot");
		assertEquals(1, stale.version());
		HttpCloud.Write taken = h.upload(2, 0, "Main", one);
		assertEquals(1, taken.takenBy(), "the name is in slot 1");
		assertFalse(taken.done());
		assertTrue(h.upload(1, 1, "Main", one).done());

		HttpCloud.Slots slots = h.profiles();
		assertEquals(3, slots.max());
		assertEquals(2, slots.byName("Main").version());
		assertNotNull(slots.keptUntil());
		assertNotNull(h.keptUntil(), "the header too");

		assertTrue(h.delete(1, 1).conflict(), "an old base doesn't delete");
		assertTrue(h.delete(1, 2).done());
		assertTrue(h.delete(1, 0).done(), "an empty slot counts as done");
		assertNull(h.download(1, Api.MAX_PROFILE));

		byte[] big = Gzip.pack(new byte[(1 << 20) + 1]);
		assertEquals(CloudException.Reason.TOO_LARGE, assertThrows(CloudException.class, () -> h.upload(1, 0, "Main", big)).reason);
	}

	@Test
	void syncNowBetweenTwoPcs() throws Exception {
		GoServer.Code first = server.pairingCode("Proto", null);
		Memory a = new Memory("device-aaaa-0001");
		Memory b = new Memory("device-bbbb-0002");
		CloudService pa = pc("pcA", a, first.code());
		CloudService pb = pc("pcB", b, server.pairingCode(null, first.account()).code());

		a.set("Main", "minecraft:fov", 95, "2026-12-09T10:00:00Z");
		assertEquals("cakeconfighub.cloud.sync.done", pa.sync().key());
		assertEquals("cakeconfighub.cloud.sync.done", pb.sync().key());
		assertEquals(95.0, ((Number) b.value("Main", "minecraft:fov")).doubleValue());
		b.set("Main", "minecraft:fov", 70, "2026-12-09T11:00:00Z");
		pb.sync();
		pa.sync();
		assertEquals(70.0, ((Number) a.value("Main", "minecraft:fov")).doubleValue());
		assertEquals("cakeconfighub.cloud.sync.same", pa.sync().key());
	}

	@Test
	void webLinkAndAccountDelete() throws Exception {
		GoServer.Code code = server.pairingCode("Proto", null);
		CloudService s = pc("pcA", new Memory("device-aaaa-0001"), code.code());
		assertTrue(s.webLink().startsWith(server.baseUrl + "/#link="));
		assertEquals("cakeconfighub.cloud.account.deleted", s.deleteAccount().key());
		assertFalse(s.config().paired());
		assertEquals("cakeconfighub.cloud.error.bad_code", s.pair(code.code()).key(), "a used code doesn't work again");
	}

	@Test
	void signInWithMinecraftThroughAFakeMojang() throws IOException {
		server.addPlayer("Cake_Tester", "0123456789abcdef0123456789abcdef");
		Path root = dir.resolve("pcM");
		CloudService s = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> new Memory("device-mmmm-0003"),
				() -> null);
		assertTrue(s.setServer(server.baseUrl).ok());
		assertEquals("cakeconfighub.cloud.error.no_session", s.signIn(server.session(null)).key(), "offline account");
		assertEquals("cakeconfighub.cloud.error.signin_failed", s.signIn(server.session("Someone_Else")).key());
		assertEquals("cakeconfighub.cloud.signin.done", s.signIn(server.session("Cake_Tester")).key());
	}
}
