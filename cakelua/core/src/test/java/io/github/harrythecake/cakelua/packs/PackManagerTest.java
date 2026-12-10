package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.Limits;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The pack manager end to end on a fake game folder (fake clock, so only instruction counts can stop work): the
 * example pack, requirements, exports, pack events, storage, settings, permissions, failures and the log. Script errors
 * don't add up to a stop here (errorsToStop 1000): many checks provoke one on purpose.
 */
class PackManagerTest {
	@TempDir
	Path game;
	final List<Failure> failures = new ArrayList<>();
	final Map<String, String> mods = new HashMap<>(Map.of("minecraft", "1.20.4", "cakelua", "0.1.0"));
	final List<PackDiscovery.ModPacks> modPacks = new ArrayList<>();
	String serverKey;
	PackManager manager;

	static Path examples() {
		return Path.of(System.getProperty("cakelua.examples", "../examples"));
	}

	@BeforeEach
	void setUp() {
		PackManager.Host host = new PackManager.Host() {
			@Override
			public Path gameDir() {
				return game;
			}

			@Override
			public Path configDir() {
				return game.resolve("config/cakelua");
			}

			@Override
			public List<PackDiscovery.ModPacks> modPacks() {
				return modPacks;
			}

			@Override
			public String modVersion(String modId) {
				return mods.get(modId);
			}

			@Override
			public String serverKey() {
				return serverKey;
			}

			@Override
			public void onFailure(PackManager.Entry entry, Failure failure) {
				failures.add(failure);
			}
		};
		manager = new PackManager(host, Limits.DEFAULT.toBuilder().errorsToStop(1000).build(), new CakeLuaLog(game.resolve("logs/cakelua.log")), b -> b.clock(() -> 0L));
	}

	@AfterEach
	void tearDown() {
		manager.close();
	}

	void pack(String folder, String manifest, String main) throws IOException {
		write(game.resolve("cakeseries/cakelua/packs/" + folder + "/cakelua.json5"), manifest);
		write(game.resolve("cakeseries/cakelua/packs/" + folder + "/scripts/main.lua"), main);
	}

	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

	static void copy(Path from, Path to) throws IOException {
		try (Stream<Path> s = Files.walk(from)) {
			for (Path p : s.toList()) {
				Path target = to.resolve(from.relativize(p).toString());
				if (Files.isDirectory(p)) Files.createDirectories(target);
				else Files.copy(p, target);
			}
		}
	}

	List<String> log(String id) {
		PackManager.Entry e = manager.entry(id);
		assertNotNull(e, id);
		assertNotNull(e.pack(), id + " has no Lua state: " + e.state() + " " + e.reason());
		return e.pack().log();
	}

	Outcome run(String id, String lua) {
		return manager.entry(id).pack().runChunk("scripts/test.lua", lua);
	}

	String error(String id, String lua) {
		Outcome o = run(id, lua);
		assertEquals(Outcome.Status.FAILED, o.status(), lua);
		return o.failure().message();
	}

	void ticks(int n) {
		for (int i = 0; i < n; i++) manager.tick();
	}

	@Test
	void examplePackRunsEndToEnd() throws Exception {
		copy(examples().resolve("hello"), game.resolve("cakeseries/cakelua/packs/hello"));
		manager.load();
		assertEquals(PackManager.State.OFF, manager.entry("hello").state(), "a dropped-in pack starts off");

		manager.setOn("hello", true);
		PackManager.Entry hello = manager.entry("hello");
		assertEquals(PackManager.State.RUNNING, hello.state(), String.valueOf(hello.reason()));
		assertEquals(List.of("Hello, world! (start 1)", "Hello, world! (start 1)"), log("hello"));
		assertEquals("Hello", hello.name("en_us"));
		assertEquals("你好", hello.name("zh_cn"));
		assertEquals("Greeting word", hello.lang().get("de_de", "setting.greeting"), "falls back to en_us");

		ticks(70);
		assertTrue(log("hello").contains("heard hello's greeting #3"), log("hello").toString());
		assertTrue(log("hello").contains("Hello is done greeting."), log("hello").toString());
		manager.flush();
		String saved = Files.readString(game.resolve("cakeseries/cakelua/storage/hello/global.json"));
		assertTrue(saved.contains("\"starts\": 1") && saved.contains("\"heard\": 3"), saved);

		// settings: the player's values, checked against the manifest
		hello.settings().set("greeting", "Hi");
		hello.settings().set("loud", true);
		hello.settings().set("repeats", 99.0);
		assertTrue(manager.restart("hello"));
		assertEquals(5, log("hello").stream().filter(l -> l.equals("HI, WORLD! (start 2)")).count(), "repeats clamped to 5");
		assertTrue(Files.readString(game.resolve("config/cakelua/settings/hello.json")).contains("\"greeting\":\"Hi\""));

		// load again from disk: the choice and the storage are remembered
		manager.load();
		assertEquals(PackManager.State.RUNNING, manager.entry("hello").state());
		assertTrue(log("hello").contains("HI, WORLD! (start 3)"), log("hello").toString());
		assertTrue(Files.readString(game.resolve("logs/cakelua.log")).contains("[hello] HI, WORLD! (start 3)"));
	}

	@Test
	void packsUseEachOthersExportsAndEvents() throws Exception {
		copy(examples().resolve("hello"), game.resolve("cakeseries/cakelua/packs/hello"));
		pack("friend", "{ id: 'friend', version: '1.0', api: 1, requires: { packs: { hello: '>=1.0' } } }", """
				local g = require("hello:greet")
				print(g.greet("friend"))
				events.on("hello:greeted", function(d, from)
				  print("friend heard #" .. d.count .. " from " .. from)
				  d.count = 99 -- only this copy changes
				end)
				""");
		pack("stranger", "{ id: 'stranger', version: '1.0', api: 1 }", "");
		manager.load();
		manager.setOn("hello", true);
		manager.setOn("friend", true);
		manager.setOn("stranger", true);
		assertEquals(PackManager.State.RUNNING, manager.entry("friend").state(), String.valueOf(manager.entry("friend").reason()));
		assertEquals("Hello, friend!", log("friend").get(0));
		ticks(25);
		assertTrue(log("friend").contains("friend heard #1 from hello"), log("friend").toString());
		assertTrue(log("hello").contains("heard hello's greeting #1"), "hello's own copy kept count = 1: " + log("hello"));

		String msg = error("stranger", "return require('hello:greet')");
		assertTrue(msg.contains("requires.packs"), msg);
		assertTrue(error("friend", "return require('hello:main')").contains("exports/main.lua"), "only exports/, never scripts/");
		assertTrue(error("friend", "events.emit('hello:greeted', {})").contains("only emit its own"));
		assertTrue(error("friend", "events.emit('tick', {})").contains("<pack id>:<event>"));
		assertTrue(error("friend", "events.emit('friend:x', { f = print })").contains("function"));
		assertTrue(run("friend", "local t = {} t.self = t events.emit('friend:x', t)").failure().message().contains("nested deeper"));
		assertTrue(run("friend", "events.emit('friend:ok', { 1, 2, { a = 'b' } })").isDone());

		// a required pack turned off blocks its dependant, with the reason
		manager.setOn("hello", false);
		assertEquals(PackManager.State.BLOCKED, manager.entry("friend").state());
		assertEquals("pack_off", manager.entry("friend").reason().key());
	}

	@Test
	void storageRules() throws Exception {
		pack("nostore", "{ id: 'nostore', version: '1', api: 1 }", "");
		pack("store", "{ id: 'store', version: '1', api: 1, permissions: ['storage'] }", "");
		manager.load();
		manager.setOn("nostore", true);
		manager.setOn("store", true);

		assertTrue(error("nostore", "storage.global.set('a', 1)").contains("permission \"storage\""));
		assertTrue(run("nostore", "return cakelua.hasPermission('storage') == false and cakelua.pack == 'nostore' and cakelua.api == 1").first().toBoolean());

		assertTrue(run("store", """
				storage.global.set('t', { name = '雪', list = { 1, 2.5, true }, nested = { x = { y = 'z' } } })
				local t = storage.global.get('t')
				t.name = 'changed' -- a copy
				local again = storage.global.get('t')
				return again.name == '雪' and again.list[2] == 2.5 and again.nested.x.y == 'z' and #storage.global.keys() == 1
				""").first().toBoolean());
		assertTrue(error("store", "storage.global.set('f', print)").contains("function"));
		assertTrue(error("store", "storage.global.set('m', { 1, 2, x = 3 })").contains("keys must be all strings"));
		assertTrue(error("store", "storage.global.set('n', 0/0)").contains("nan"));
		assertTrue(error("store", "storage.global.set('big', { string.rep('x', 600000), string.rep('y', 600000) })").contains("too big"));
		assertTrue(error("store", "storage.global.set('" + "k".repeat(200) + "', 1)").contains("1 to 128"));
		// raw reads only: a metatable's __index / __pairs never runs
		assertTrue(run("store", """
				local hits = 0
				local t = setmetatable({ a = 1 }, { __index = function() hits = hits + 1 return 5 end,
				  __pairs = function() hits = hits + 1 return next, {}, nil end })
				storage.global.set('meta', t)
				return hits == 0 and storage.global.get('meta').a == 1
				""").first().toBoolean());

		// the limit counts global + the server in use
		assertTrue(run("store", "for i = 1, 3 do storage.global.set('fill' .. i, string.rep('a', 300000)) end").isDone());
		assertTrue(error("store", "storage.global.set('fill4', string.rep('a', 300000))").contains("full"));
		assertTrue(run("store", "storage.global.set('fill1', nil) return storage.used() < storage.limit()").first().toBoolean());

		assertTrue(error("store", "storage.server.get('x')").contains("needs a server or world"));
		assertTrue(run("store", "return storage.server.available() == false").first().toBoolean());
		serverKey = "server_play.example.net";
		assertTrue(run("store", "storage.server.set('where', 'a') return storage.server.get('where')").first().toString().equals("a"));
		serverKey = "world_New World";
		assertTrue(run("store", "return storage.server.get('where') == nil").first().toBoolean(), "another world, another store");
		manager.flush();
		assertTrue(Files.exists(game.resolve("cakeseries/cakelua/storage/store/server/server_play.example.net.json")));
		try (Stream<Path> s = Files.list(game.resolve("cakeseries/cakelua/storage/store/server"))) {
			assertEquals(1, s.count(), "an empty store isn't written");
		}

		// a broken storage file: reported, left alone, the pack starts with empty storage
		manager.close();
		write(game.resolve("cakeseries/cakelua/storage/store/global.json"), "{ broken");
		setUp();
		manager.load();
		assertTrue(run("store", "return storage.global.get('t') == nil").first().toBoolean());
		assertEquals("{ broken", Files.readString(game.resolve("cakeseries/cakelua/storage/store/global.json")));
	}

	@Test
	void settingsAreCheckedAndUnknownOnesFail() throws Exception {
		pack("s", "{ id: 's', version: '1', api: 1, settings: [ { id: 'n', type: 'slider', min: 0, max: 10, default: 3 }, "
				+ "{ id: 'c', type: 'choice', options: ['a', 'b'] } ] }", "");
		write(game.resolve("config/cakelua/settings/s.json"), "{ n: 500, c: 'zzz', other: 1 }");
		manager.load();
		manager.setOn("s", true);
		assertTrue(run("s", "local a = settings.all() return settings.get('n') == 10 and settings.get('c') == 'a' and a.n == 10").first().toBoolean());
		assertTrue(error("s", "return settings.get('other')").contains("no setting 'other'"));
	}

	@Test
	void blockedBrokenAndModPacks() throws Exception {
		pack("needsmod", "{ id: 'needsmod', version: '1', api: 1, requires: { mods: { cakemap: '>=0.2.0' } } }", "");
		pack("future", "{ id: 'future', version: '1', api: 9 }", "");
		pack("broken", "{ id: 'broken', version: '1' }", "");
		write(game.resolve("modjar/cakelua/packs/shipped/cakelua.json5"), "{ id: 'shipped', version: '2.0', api: 1 }");
		write(game.resolve("modjar/cakelua/packs/shipped/scripts/main.lua"), "print('from a mod')");
		modPacks.add(new PackDiscovery.ModPacks("somemod", game.resolve("modjar/cakelua/packs")));
		manager.load();
		assertEquals(PackManager.State.RUNNING, manager.entry("shipped").state(), "a mod's pack starts on");
		assertEquals(List.of("from a mod"), log("shipped"));
		manager.setOn("needsmod", true);
		manager.setOn("future", true);
		assertEquals("mod_missing", manager.entry("needsmod").reason().key());
		assertEquals("api_newer", manager.entry("future").reason().key());
		PackManager.Entry broken = manager.entries().stream().filter(e -> e.candidate().location().equals("broken")).findFirst().orElseThrow();
		assertEquals(PackManager.State.BROKEN, broken.state());
		assertTrue(broken.reason().english().contains("missing 'api'"), broken.reason().english());

		mods.put("cakemap", "0.2.1");
		manager.load();
		assertEquals(PackManager.State.RUNNING, manager.entry("needsmod").state());
	}

	@Test
	void newPermissionsNeedTheirOk() throws Exception {
		pack("p", "{ id: 'p', version: '1', api: 1, permissions: ['storage'] }", "");
		manager.load();
		manager.setOn("p", true);
		assertEquals(PackManager.State.RUNNING, manager.entry("p").state());
		// an update asks for more
		write(game.resolve("cakeseries/cakelua/packs/p/cakelua.json5"), "{ id: 'p', version: '2', api: 1, permissions: ['storage', 'send'] }");
		manager.load();
		assertEquals(PackManager.State.NEEDS_PERMISSION, manager.entry("p").state());
		assertNull(manager.entry("p").pack(), "it doesn't run");
		assertTrue(manager.entry("p").reason().english().contains("send"));
		manager.setOn("p", true);
		assertEquals(PackManager.State.RUNNING, manager.entry("p").state());
	}

	@Test
	void failuresStopThePackAndAreLogged() throws Exception {
		pack("loop", "{ id: 'loop', version: '1', api: 1 }", "local x = 0\nwhile true do x = x + 1 end\n");
		pack("ok", "{ id: 'ok', version: '1', api: 1 }", "print('still here')");
		manager.load();
		manager.setOn("loop", true);
		manager.setOn("ok", true);
		PackManager.Entry loop = manager.entry("loop");
		assertEquals(PackManager.State.STOPPED, loop.state());
		Failure f = loop.pack().stopReason();
		assertEquals(Failure.Kind.CPU, f.kind());
		assertEquals("scripts/main.lua", f.file());
		assertEquals(2, f.line());
		assertFalse(failures.isEmpty(), "the host is told (toast)");
		assertEquals(PackManager.State.RUNNING, manager.entry("ok").state(), "other packs keep running");
		assertTrue(manager.restart("loop"));
		assertEquals(ScriptPack.Status.STOPPED, loop.pack().status());
		manager.flush();
		String text = Files.readString(game.resolve("logs/cakelua.log"));
		assertTrue(text.contains("[loop] CPU (stopped) at scripts/main.lua:2"), text);
		assertTrue(text.contains("[ok] still here"), text);
	}
}
