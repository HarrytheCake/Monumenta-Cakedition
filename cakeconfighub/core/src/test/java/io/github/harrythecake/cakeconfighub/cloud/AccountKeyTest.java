package io.github.harrythecake.cakeconfighub.cloud;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Account keys and share links (author 2026-12-10, after Mojang refused the official host's Worker): the formats
 * without a server, then the whole flow against the real Go server: make an account, a second PC signs in with the key
 * typed any way, a new key stops the old one, the owner shares a profile, a friend with no account saves a copy and
 * updates it from the link, the link ends.
 */
class AccountKeyTest {
	@TempDir
	Path dir;

	// ---- formats (no server) ----

	@Test
	void keysAreNormalizedAndShownInGroups() {
		String norm = "CAKEABCDEFGHJKMNPQRSTUVWXYZ2";
		assertEquals("CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", Api.formatKey(norm));
		for (String typed : new String[] {"CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", " cake abcd efgh jkmn pqrs tuvw xyz2 ",
				"https://cloud.example.org/#key=CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", "https://cloud.example.org/#key=cake%20abcd-efgh-jkmn-pqrs-tuvw-xyz2"}) {
			assertEquals(norm, Api.normalizeKey(typed, Api.KEY_PREFIX), typed);
		}
		for (String bad : new String[] {null, "", "CAKE", "CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ0", "CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2A",
				"SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", "x".repeat(600)}) {
			assertNull(Api.normalizeKey(bad, Api.KEY_PREFIX), String.valueOf(bad));
		}
		assertEquals("SHAREABCDEFGHJKMNPQRSTUVWXYZ2", Api.normalizeKey("https://h.example/#share=SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", Api.SHARE_PREFIX));
		assertEquals("SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", Api.formatKey("SHAREABCDEFGHJKMNPQRSTUVWXYZ2"));
	}

	@Test
	void linksNameTheirServer() {
		assertEquals(URI.create("https://cloud.example.org"), Api.linkServer("https://cloud.example.org/#share=SHARE-X", "share"));
		assertEquals(URI.create("http://127.0.0.1:8253"), Api.linkServer("http://127.0.0.1:8253/#key=CAKE-X", "key"));
		assertNull(Api.linkServer("http://cloud.example.org/#share=SHARE-X", "share"), "plain http only on this PC");
		assertNull(Api.linkServer("https://cloud.example.org/other#share=SHARE-X", "share"), "path");
		assertNull(Api.linkServer("https://cloud.example.org/?a=b#share=SHARE-X", "share"), "query");
		assertNull(Api.linkServer("CAKE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", "key"), "a plain key has no server");
		URI s = URI.create("https://cloud.example.org");
		String code = "SHAREABCDEFGHJKMNPQRSTUVWXYZ2";
		assertTrue(Api.validShareLink(s, "https://cloud.example.org/#share=SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", code));
		assertFalse(Api.validShareLink(s, "https://evil.example/#share=SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", code), "another site");
		assertFalse(Api.validShareLink(s, "https://cloud.example.org/#share=SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ3", code), "another code");
	}

	@Test
	void sharedCopiesGetFreeNames() {
		assertEquals("Main (shared)", CloudService.sharedName("Main", 1));
		assertEquals("Main (shared 3)", CloudService.sharedName("Main", 3));
		String longName = "x".repeat(64);
		String n = CloudService.sharedName(longName, 2);
		assertNotNull(n);
		assertTrue(n.length() <= 64 && n.endsWith(" (shared 2)"), n);
	}

	@Test
	void sharedLinksSurviveASaveAndDropJunk() throws Exception {
		Path cloud = dir.resolve("cloud");
		SharedLinks l = new SharedLinks();
		l.put("Main (shared)", new SharedLinks.Link("https://cloud.example.org", "SHAREABCDEFGHJKMNPQRSTUVWXYZ2", "Main", 3, "2026-12-10T10:00:00Z"));
		l.save(cloud);
		SharedLinks back = SharedLinks.load(cloud);
		SharedLinks.Link got = back.get("main (SHARED)");
		assertNotNull(got);
		assertEquals("https://cloud.example.org/#share=SHARE-ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2", got.url());
		Files.writeString(cloud.resolve(SharedLinks.FILE), "{\"links\":{\"A\":{\"server\":\"http://evil.example\",\"code\":\"SHAREABCDEFGHJKMNPQRSTUVWXYZ2\"},"
				+ "\"B\":{\"server\":\"https://ok.example\",\"code\":\"nope\"},\"C\":[1]}}");
		assertTrue(SharedLinks.load(cloud).all().isEmpty(), "a bad server or code is dropped");
		Files.writeString(cloud.resolve(SharedLinks.FILE), "[[[");
		assertTrue(SharedLinks.load(cloud).all().isEmpty(), "unreadable = none");
	}

	// ---- against the real server ----

	GoServer server;

	@BeforeEach
	void start() throws Exception {
		if (!System.getProperty("cakeconfighub.goServer", "").isEmpty() && Files.isRegularFile(Path.of(System.getProperty("cakeconfighub.goServer")))) {
			server = GoServer.start(dir.resolve("server-data"));
		}
	}

	@AfterEach
	void stop() {
		if (server != null) {
			server.close();
		}
	}

	CloudService pc(String name, GoClientTest.Memory m) {
		GoServer.binary();
		Path root = dir.resolve(name);
		CloudService s = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> m, () -> "Main");
		assertTrue(s.setServer(server.baseUrl).ok());
		return s;
	}

	@Test
	void anAccountKeyCarriesTheAccountToAnotherPc() throws Exception {
		GoClientTest.Memory a = new GoClientTest.Memory("device-aaaa-0001");
		GoClientTest.Memory b = new GoClientTest.Memory("device-bbbb-0002");
		CloudService pa = pc("pcA", a);
		CloudService.Message made = pa.createAccount();
		assertEquals("cakeconfighub.cloud.account.created", made.key(), made.toString());
		String key = made.copy();
		assertNotNull(Api.normalizeKey(key, Api.KEY_PREFIX), key);
		assertTrue(made.args().isEmpty(), "the key is never part of the text (chat goes into the game log)");
		assertEquals(key, pa.config().key, "this PC keeps a copy");
		assertEquals(key, pa.key().copy());
		assertEquals(server.baseUrl + "/#key=" + key, pa.keyLink());
		assertEquals("cakeconfighub.cloud.error.signed_in", pa.createAccount().key());

		a.set("Main", "minecraft:fov", 95, "2026-12-10T10:00:00Z");
		assertEquals("cakeconfighub.cloud.sync.done", pa.sync().key());

		// the other PC: typed in lower case with spaces, or as a key link
		CloudService pb = pc("pcB", b);
		assertEquals("cakeconfighub.cloud.error.bad_key", pb.signInWithKey("CAKE-nope").key());
		assertEquals("cakeconfighub.cloud.signin.done", pb.signInWithKey(key.toLowerCase().replace('-', ' ')).key());
		assertEquals(key, pb.config().key);
		assertEquals("cakeconfighub.cloud.sync.done", pb.sync().key());
		assertEquals(95.0, ((Number) b.value("Main", "minecraft:fov")).doubleValue());

		// a new key on B: the old one stops, A stays signed in and learns nothing (its copy is old now)
		CloudService.Message nk = pb.newKey();
		assertEquals("cakeconfighub.cloud.key.new", nk.key());
		assertNotEquals(key, nk.copy());
		CloudService pc = pc("pcC", new GoClientTest.Memory("device-cccc-0003"));
		assertEquals("cakeconfighub.cloud.error.key_refused", pc.signInWithKey(key).key());
		assertEquals("cakeconfighub.cloud.signin.done", pc.signInWithKey(pb.keyLink()).key(), "a key link works too");
		assertEquals("cakeconfighub.cloud.sync.same", pa.sync().key(), "A is still signed in");

		// signing out shows the key once more, then forgets it
		CloudService.Message out = pc.unpair();
		assertEquals("cakeconfighub.cloud.unpair.done_key", out.key());
		assertEquals(nk.copy(), out.copy());
		assertNull(pc.config().key);
		assertEquals("cakeconfighub.cloud.error.not_paired", pc.key().key());
	}

	@Test
	void aFriendGetsACopyAndUpdatesItUntilTheLinkEnds() throws Exception {
		GoClientTest.Memory a = new GoClientTest.Memory("device-aaaa-0001");
		CloudService owner = pc("owner", a);
		assertEquals("cakeconfighub.cloud.account.created", owner.createAccount().key());
		a.set("Main", "minecraft:fov", 95, "2026-12-10T10:00:00Z");
		a.set("Local", "minecraft:fov", 80, "2026-12-10T10:00:00Z");
		assertEquals("cakeconfighub.cloud.share.not_synced", owner.share("Main").key(), "not on the server yet");
		owner.sync();
		assertEquals("cakeconfighub.cloud.share.not_synced", owner.share("Local").key(), "never ticked");
		CloudService.Message sh = owner.share("Main");
		assertEquals("cakeconfighub.cloud.share.made", sh.key(), sh.toString());
		String link = sh.copy();
		assertTrue(link.startsWith(server.baseUrl + "/#share=SHARE-"), link);
		assertEquals(link, owner.share("Main").copy(), "the same link when asked again");
		assertEquals(1, owner.shares().shares().size());

		// a friend with no account and no server set
		GoClientTest.Memory f = new GoClientTest.Memory("device-ffff-0009");
		Path root = dir.resolve("friend");
		CloudService friend = new CloudService(new CloudPaths(root, root.resolve("cloud")), Clock.systemUTC(), () -> f, () -> null);
		assertEquals("cakeconfighub.cloud.error.bad_share", friend.addShared("SHARE-ABCD").key());
		CloudService.Message added = friend.addShared(link);
		assertEquals("cakeconfighub.cloud.shared.added", added.key(), added.toString());
		assertEquals("Main (shared)", added.args().get(0));
		assertEquals(95.0, ((Number) f.value("Main (shared)", "minecraft:fov")).doubleValue());
		assertEquals("Main (shared)", f.read("Main (shared)").get("name"), "the copy carries its own name");
		assertEquals("cakeconfighub.cloud.shared.same", friend.updateShared("Main (shared)").key(), "nothing new right after adding");
		assertEquals("Main (shared)", f.read("Main (shared)").get("name"), "an update keeps the copy's name");
		assertFalse(added.toString().contains("SHARE-") || owner.key().toString().contains("CAKE-"), "logs never show a key or link");
		assertEquals("Main (shared 2)", friend.addShared(link).args().get(0), "a second copy gets the next name");
		Map<String, SharedLinks.Link> copies = friend.sharedCopies();
		assertEquals(2, copies.size());
		assertEquals("Main", copies.get("Main (shared)").from());

		// the owner changes it; the friend's own later change to another setting stays
		a.set("Main", "minecraft:fov", 70, "2026-12-10T11:00:00Z");
		owner.sync();
		f.set("Main (shared)", "minecraft:gamma", 1, "2026-12-10T12:00:00Z");
		assertEquals("cakeconfighub.cloud.shared.updated", friend.updateShared("main (shared)").key());
		assertEquals(70.0, ((Number) f.value("Main (shared)", "minecraft:fov")).doubleValue());
		assertEquals(1.0, ((Number) f.value("Main (shared)", "minecraft:gamma")).doubleValue());
		assertEquals("cakeconfighub.cloud.shared.same", friend.updateShared("Main (shared)").key());

		// the owner stops sharing: the copy stays, its updates end
		assertEquals("cakeconfighub.cloud.share.stopped", owner.stopSharing("Main").key());
		assertEquals("cakeconfighub.cloud.share.none", owner.stopSharing("Main").key());
		assertEquals("cakeconfighub.cloud.shared.ended", friend.updateShared("Main (shared)").key());
		assertEquals(70.0, ((Number) f.value("Main (shared)", "minecraft:fov")).doubleValue(), "the copy stays");
		assertEquals("cakeconfighub.cloud.shared.gone", friend.addShared(link).key());
		assertEquals("cakeconfighub.cloud.shared.forgot", friend.forgetShared("Main (shared)").key());
		assertEquals("cakeconfighub.cloud.shared.not_shared", friend.updateShared("Main (shared)").key());
		assertNotNull(f.read("Main (shared)"), "forgetting the link keeps the profile");
	}
}
