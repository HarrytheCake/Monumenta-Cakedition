package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.game.GameView;
import io.github.harrythecake.cakelua.game.HudElement;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackClient;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.game.Terminal;
import io.github.harrythecake.cakelua.game.WorldElement;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M2's client API and helpers on a fake game (fake clock: only instruction counts stop work): helpers, game events,
 * the send gate, HUD and world drawings, screens, reads and their allowances, keys, commands and the per-pack memory
 * count. Every check that can hurt a pack also runs a bystander pack that must keep working.
 */
class ClientApiTest {
	@TempDir
	Path game;
	final FakeGame fake = new FakeGame();
	final List<Failure> failures = new ArrayList<>();
	Limits limits = Limits.DEFAULT.toBuilder().errorsToStop(1000).build();
	PackManager manager;

	@BeforeEach
	void setUp() {
		start();
	}

	void start() {
		PackManager.Host host = new PackManager.Host() {
			public Path gameDir() { return game; }
			public Path configDir() { return game.resolve("config/cakelua"); }
			public List<PackDiscovery.ModPacks> modPacks() { return List.of(); }
			public String modVersion(String modId) { return modId.equals("cakelua") ? "0.1.0" : null; }
			public String serverKey() { return fake.inWorld ? "server_test" : null; }
			public void onFailure(PackManager.Entry entry, Failure failure) { failures.add(failure); }
			public GameView game() { return fake; }
		};
		manager = new PackManager(host, limits, new CakeLuaLog(null), b -> b.clock(() -> 0L));
	}

	@AfterEach
	void tearDown() {
		manager.close();
	}

	void pack(String id, String permissions, String extra, String main) throws IOException {
		Path dir = game.resolve("cakelua/packs/" + id);
		write(dir.resolve("cakelua.json5"), "{ id: '" + id + "', version: '1.0.0', api: 1, permissions: [" + permissions + "]" + extra + " }");
		write(dir.resolve("scripts/main.lua"), main);
	}

	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

	void load(String... on) {
		manager.load();
		for (String id : on) manager.setOn(id, true);
	}

	Outcome run(String id, String lua) {
		ScriptPack p = manager.entry(id).pack();
		assertNotNull(p, id + ": " + manager.entry(id).state() + " " + manager.entry(id).reason());
		return p.runChunk("scripts/test.lua", lua);
	}

	Object value(String id, String lua) {
		Outcome o = run(id, lua);
		assertTrue(o.isDone(), lua + " -> " + o);
		if (o.first().isNil()) return null;
		return o.first() instanceof io.github.harrythecake.cakelua.shadow.cobalt.LuaString ls
				? io.github.harrythecake.cakelua.lib.LuaData.string(ls) : o.first().toString();
	}

	String error(String id, String lua) {
		Outcome o = run(id, lua);
		assertEquals(Outcome.Status.FAILED, o.status(), lua + " should fail");
		return o.failure().message();
	}

	List<String> log(String id) {
		return manager.entry(id).pack().log();
	}

	// region helpers

	/** Every pack in examples/ loads, turns on and runs a few seconds with no failure (bench once had a bad setting id). */
	@Test
	void everyExamplePackRuns() throws IOException {
		Path examples = PackManagerTest.examples();
		List<String> ids;
		try (var dirs = Files.list(examples)) {
			ids = dirs.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted().toList();
		}
		assertTrue(ids.containsAll(List.of("bench", "demo", "hello")), ids.toString());
		for (String id : ids) PackManagerTest.copy(examples.resolve(id), game.resolve("cakelua/packs/" + id));
		load(ids.toArray(String[]::new));
		for (int i = 0; i < 100; i++) manager.tick();
		for (String id : ids) {
			PackManager.Entry e = manager.entry(id);
			assertNotNull(e, id);
			assertEquals(PackManager.State.RUNNING, e.state(), id + ": " + e.reason());
		}
		assertTrue(failures.isEmpty(), failures.toString());
	}

	/** The terminal example pack's shell, typed into like a player would. */
	@Test
	void terminalExampleRunsLua() throws IOException {
		PackManagerTest.copy(PackManagerTest.examples().resolve("terminal"), game.resolve("cakelua/packs/terminal"));
		load("terminal");
		assertTrue(manager.press("terminal", GameEvent.COMMAND, List.of(), ""));
		PackScreen screen = fake.screen;
		assertNotNull(screen, String.valueOf(failures));
		Terminal t = screen.widgets().get(0).term;
		assertEquals(51, t.cols());
		assertTrue(t.line(1).startsWith("CakeLua Terminal 0.1.0  (strict mode)"), t.line(1));
		assertEquals(">", t.line(3).strip());

		Map<String, Object> none = Map.of("ctrl", false, "shift", false, "alt", false);
		java.util.function.Consumer<String> type = text -> {
			text.codePoints().forEach(cp -> manager.terminalEvent(screen, "term", "char", false, Character.toString(cp)));
			manager.terminalEvent(screen, "term", "key", true, "enter", false, none);
		};
		type.accept("1 + 2");
		assertEquals("> 1 + 2", t.line(3).strip());
		assertEquals("3", t.line(4).strip());
		type.accept("print('hi', 7) return 'x', {a = 1}");
		assertEquals("hi  7", t.line(6).strip());
		assertEquals("\"x\", { a = 1 }", t.line(7).strip());
		type.accept("nope(");
		assertTrue(t.line(9).contains("lua:1:"), t.line(9));
		assertEquals('e', t.fgLine(9).charAt(0), "errors in red");

		manager.terminalEvent(screen, "term", "key", false, "up", false, none);
		assertEquals("> nope(", t.line(10).strip(), "history");
		manager.terminalEvent(screen, "term", "key", false, "l", false, Map.of("ctrl", true, "shift", false, "alt", false));
		assertEquals("> nope(", t.line(1).strip(), "Ctrl+L clears, the line stays");
		for (int i = 0; i < 30; i++) type.accept("'line " + i + "'");
		assertEquals("\"line 29\"", t.line(18).strip(), "scrolls at the bottom");
		assertEquals(">", t.line(19).strip());
		assertTrue(failures.isEmpty(), failures.toString());

		type.accept("exit");
		assertTrue(screen.closed());
	}

	@Test
	void riscvMachinesRunInJava() throws IOException {
		pack("p", "", "", "");
		load("p");
		value("p", "m = riscv.new(4096) m:writeWords(0, { 0x93, 0x113, 0x1001b7, 0x10000313, 0x110133, 0x5514213, 0x321293, 0x532023, 0x32383, 0x13e433, 0x108093, 0xfe30c2e3, 0x100073 })");
		assertEquals("steps 8004", value("p", "local stop, n = m:run(8004) return stop .. ' ' .. n"));
		assertEquals("1000", value("p", "return m:getReg(1)"));
		assertEquals("16", value("p", "return m:getPc()"), "back at the loop's start (instruction 4)");

		value("p", "e = riscv.new(64) e.writeWords(0, { 0x73 })");
		assertEquals("ecall 1 4", value("p", "local stop, n = e:run(10) return stop .. ' ' .. n .. ' ' .. e:getPc()"));
		value("p", "f = riscv.new(64) f:writeWords(0, { 0xFFFFFFFF })");
		assertTrue(String.valueOf(value("p", "local stop, n, why = f:run(10) return stop .. ' ' .. n .. ' ' .. why")).startsWith("fault 0 unknown instruction"));

		assertEquals("4294967295 0", value("p", "e:setReg(5, -1) e:setReg(0, 5) return e:getReg(5) .. ' ' .. e:getReg(0)"));
		assertEquals("hi", value("p", "e:write(10, 'hi') return e:read(10, 2)"));
		assertTrue(error("p", "e:write(63, 'hi')").contains("don't fit"));
		assertTrue(error("p", "e:read(60, 8)").contains("outside memory"));
		assertTrue(error("p", "riscv.new(6)").contains("multiple of 4"));
		assertTrue(error("p", "e:setReg(32, 1)").contains("0-31"));
		assertTrue(error("p", "e:setPc(1.5)").contains("32-bit whole number"));

		// caps per pack: 16 MiB of memory, 16 machines
		assertTrue(error("p", "riscv.new(riscv.maxMemory)").contains("16 MiB"), "4096 + 64 + 64 bytes are already used");
		assertTrue(error("p", "for i = 1, 20 do riscv.new(4) end").contains("at most 16 machines"));

		String documented = io.github.harrythecake.cakelua.api.ApiDocs.LIBS.stream().filter(l -> l.className().equals("cakelua.RiscvMachine"))
				.flatMap(l -> l.fns().stream()).map(f -> f.name()).sorted().collect(java.util.stream.Collectors.joining(","));
		assertEquals(documented, value("p", "local n = {} for k in pairs(e) do n[#n + 1] = k end table.sort(n) return table.concat(n, ',')"));
	}

	@Test
	void jsonTextAndVec() throws IOException {
		pack("p", "", "", "");
		load("p");
		assertEquals("{\"a\":[1,2,3],\"b\":\"x\"}", value("p", "return json.encode({a = {1, 2, 3}, b = 'x'})"));
		assertEquals("3", value("p", "return json.decode('{\"a\": [1, 2, 3]}').a[3]"));
		assertTrue(error("p", "return json.decode('{oops')").startsWith("scripts/test.lua:1: json.decode"));

		assertEquals("gold", value("p", "return text.of('hi', {color = 'gold', bold = true}).color"));
		assertEquals("ab", value("p", "return text.plain(text.join('a', {text = 'b', color = '#ff8800'}))"));
		assertTrue(error("p", "return text.of('x', {click = 'run'})").contains("click"));
		assertTrue(error("p", "return text.of('x', {color = 'mauve'})").contains("unknown colour"));

		assertEquals("vec(5, 7, 9)", value("p", "return tostring(vec.new(1, 2, 3) + vec.new(4, 5, 6))"));
		assertEquals("vec(2, 4, 6)", value("p", "return tostring(vec.new(1, 2, 3) * 2)"));
		assertEquals("5", value("p", "return vec.new(3, 4, 0):length()"));
		assertEquals("true", value("p", "return tostring(vec.new(1, 2, 3) == vec.from({1, 2, 3}))"));
		assertEquals("0", value("p", "return vec.dot(vec.new(1, 0, 0), {x = 0, y = 1, z = 0})"));
		assertEquals("false", value("p", "return tostring(getmetatable(vec.new(0, 0, 0)))"));
	}

	@Test
	void i18nUsesThePacksLangWithFallback() throws IOException {
		pack("p", "", "", "");
		write(game.resolve("cakelua/packs/p/assets/lang/en_us.json"), "{ \"hello\": \"Hello %s, 100%%\", \"only_en\": \"EN\" }");
		write(game.resolve("cakelua/packs/p/assets/lang/zh_cn.json"), "{ \"hello\": \"你好 %s\" }");
		load("p");
		assertEquals("Hello Bob, 100%", value("p", "return i18n.t('hello', 'Bob')"));
		fake.language = "zh_cn";
		assertEquals("你好 Bob", value("p", "return i18n.t('hello', 'Bob')"));
		assertEquals("EN", value("p", "return i18n.t('only_en')"));
		assertEquals("missing.key", value("p", "return i18n.t('missing.key')"));
		assertEquals("false", value("p", "return tostring(i18n.has('missing.key'))"));
	}

	@Test
	void timersRunAsTasks() throws IOException {
		pack("p", "", "", """
				n = 0
				once = false
				id = time.every(2, function() n = n + 1 end)
				time.after(3, function() once = true end)
				""");
		load("p");
		for (int i = 0; i < 6; i++) manager.tick();
		assertEquals("3", value("p", "return n"));
		assertEquals("true", value("p", "return tostring(once)"));
		value("p", "time.cancel(id)");
		for (int i = 0; i < 4; i++) manager.tick();
		assertEquals("3", value("p", "return n"));
	}

	// endregion
	// region events

	@Test
	void gameEventsReachListeners() throws IOException {
		pack("p", "'chat.read'", "", """
				ticks, joined, lines = 0, nil, {}
				events.on('tick', function(t) ticks = ticks + 1 end)
				events.on('join', function(d) joined = d.mode end)
				events.on('chat', function(d) lines[#lines + 1] = d.text end)
				""");
		pack("q", "", "", "");
		load("p", "q");
		manager.tick();
		manager.tick();
		manager.fire(GameEvent.JOIN, Map.of("mode", "strict"));
		manager.fire(GameEvent.CHAT, Map.of("text", "hello"));
		manager.tick();
		assertEquals("3", value("p", "return ticks"));
		assertEquals("strict", value("p", "return joined"));
		assertEquals("hello", value("p", "return lines[1]"));
		assertTrue(manager.listens(GameEvent.CHAT));

		assertTrue(error("q", "events.on('chat', print)").contains("needs the permission \"chat.read\""));
		assertTrue(error("q", "events.on('tik', print)").contains("one of the game's events"));
	}

	// endregion
	// region the send gate

	@Test
	void sendOnlyOncePerPressAndOnlyInAPress() throws IOException {
		pack("p", "'send', 'keys'", ", keys: [{ id: 'go', name: 'Go', default: 'g' }]", """
				events.on('key', function(id)
				  client.send.command('/spawn')
				  ok, err = pcall(client.send.chat, 'second')
				  wait(1)
				  ok2, err2 = pcall(client.send.chat, 'after wait')
				end)
				""");
		pack("nosend", "'keys'", ", keys: [{ id: 'go' }]", "events.on('key', function() ok, err = pcall(client.send.chat, 'x') end)");
		load("p", "nosend");

		assertTrue(error("p", "client.send.chat('hi')").contains("works only while the player presses"));
		assertTrue(fake.sends().isEmpty());

		assertTrue(manager.press("p", GameEvent.KEY, "go"));
		assertEquals(List.of("SEND command spawn"), fake.sends());
		assertTrue(((String) value("p", "return err")).contains("only one command or chat line per press"));
		manager.tick();
		manager.tick();
		assertTrue(((String) value("p", "return err2")).contains("works only while the player presses"));
		assertEquals(1, fake.sends().size());

		manager.press("nosend", GameEvent.KEY, "go");
		assertTrue(((String) value("nosend", "return err")).contains("needs the permission \"send\""));
		assertEquals(1, fake.sends().size());

		// a press for one pack doesn't open the gate for another
		assertFalse(manager.press("p", GameEvent.TICK, 1L));
		assertTrue(error("p", "client.send.command('x')").contains("works only while"));
	}

	@Test
	void sendRefusesLineBreaksAndLongLines() throws IOException {
		pack("p", "'send'", "", """
				events.on('command', function(args, raw)
				  a = select(2, pcall(client.send.chat, 'one\\ntwo'))
				  b = select(2, pcall(client.send.chat, string.rep('x', 300)))
				  client.send.chat(raw)
				end)
				""");
		load("p");
		manager.press("p", GameEvent.COMMAND, List.of("hi", "there"), "hi there");
		assertTrue(((String) value("p", "return a")).contains("no line breaks"));
		assertTrue(((String) value("p", "return b")).contains("at most 256"));
		assertEquals(List.of("SEND chat hi there"), fake.sends());
	}

	// endregion
	// region drawing

	@Test
	void hudElementsAreKeptAndChanged() throws IOException {
		pack("p", "", "", """
				h = client.hud.add{ kind = 'text', x = 4, y = 6, anchor = 'top_right', text = {text = 'hi', color = 'gold'} }
				b = client.hud.add{ kind = 'bar', width = 50, height = 4, value = 0.5, color = '#80ff0000' }
				""");
		load("p");
		PackClient pc = manager.entry("p").client();
		assertEquals(2, pc.hud().size());
		HudElement text = pc.hud().iterator().next();
		assertEquals("hi", text.text.plainText());
		assertEquals(0x80FF0000, new ArrayList<>(pc.hud()).get(1).color);
		assertEquals(286, text.place(300, 200, 10, 9)[0], "top_right: x counts from the right edge");
		assertEquals(6, text.place(300, 200, 10, 9)[1]);

		value("p", "h:set{ text = 'changed', visible = false }");
		assertEquals("changed", text.text.plainText());
		assertFalse(text.visible);
		assertTrue(error("p", "h:set{ colour = 'red' }").contains("unknown property 'colour'"));
		assertTrue(error("p", "h:set{ kind = 'rect' }").contains("kind can't change"));
		assertTrue(error("p", "client.hud.add{ kind = 'image', image = '../x.png' }").contains(".png path"));
		assertEquals("true", value("p", "return tostring(b.remove())"));
		assertEquals("1", value("p", "return client.hud.count()"));

		assertTrue(error("p", "for i = 1, 300 do client.hud.add{ kind = 'rect' } end").contains("too many HUD elements"));
		// the documented handle members are exactly what a handle has
		assertEquals("id,remove,set", value("p", "local n = {} for k in pairs(h) do n[#n + 1] = k end table.sort(n) return table.concat(n, ',')"));

		// a fresh start leaves nothing behind
		manager.restart("p");
		assertEquals(2, manager.entry("p").client().hud().size());
	}

	@Test
	void worldDrawingsKeepThroughWallsForTheRenderer() throws IOException {
		pack("p", "", "", """
				box = client.draw3d.box{ x1 = 0, y1 = 0, z1 = 0, x2 = 1, y2 = 1, z2 = 1, color = 'aqua', throughWalls = true }
				label = client.draw3d.text{ x = 0.5, y = 2, z = 0.5, text = 'here' }
				""");
		load("p");
		List<WorldElement> els = new ArrayList<>(manager.entry("p").client().world());
		assertEquals(WorldElement.Kind.BOX, els.get(0).kind);
		assertTrue(els.get(0).throughWalls, "kept; the renderer honours it only in open mode");
		assertEquals("here", els.get(1).text.plainText());
		assertTrue(error("p", "client.draw3d.line{ x = 1 }").contains("unknown property 'x'"));
	}

	// endregion
	// region screens

	@Test
	void screensCallBackAsPresses() throws IOException {
		pack("p", "'screens', 'send'", "", """
				pressed, typed, closed = 0, nil, false
				s = client.screen.open{
				  title = 'Hello', width = 120, height = 80,
				  widgets = {
				    { id = 'go', kind = 'button', x = 10, y = 10, text = 'Go', onPress = function(id) pressed = pressed + 1; client.send.command('warp') end },
				    { id = 'name', kind = 'input', x = 10, y = 40, onChange = function(id, v) typed = v end, onSubmit = function(id, v) client.send.chat(v) end },
				  },
				  onClose = function() closed = true end,
				}
				""");
		pack("noscreens", "", "", "");
		load("p", "noscreens");
		PackScreen screen = fake.screen;
		assertNotNull(screen);
		assertEquals(2, screen.widgets().size());

		manager.screenPress(screen, "go", false);
		manager.screenTyped(screen, "name", "Steve");
		manager.tick();
		manager.screenPress(screen, "name", true);
		assertEquals("1", value("p", "return pressed"));
		assertEquals("Steve", value("p", "return typed"));
		assertEquals("Steve", value("p", "return s:get('name')"));
		assertEquals(List.of("SEND command warp", "SEND chat Steve"), fake.sends());

		value("p", "s:set('go', { text = 'Again', active = false })");
		assertFalse(screen.widgets().get(0).active);

		manager.screenClosed(screen);
		manager.tick();
		assertEquals("true", value("p", "return tostring(closed)"));
		assertEquals("false", value("p", "return tostring(client.screen.isOpen())"));

		assertTrue(error("noscreens", "client.screen.open{ title = 'x' }").contains("needs the permission \"screens\""));
	}

	@Test
	void terminalsDrawLikeCcAndHandTheScriptKeys() throws IOException {
		pack("p", "'screens', 'send'", "", """
				got = {}
				s = client.screen.open{
				  title = 'Term', width = 60, height = 40,
				  widgets = {
				    { id = 't', kind = 'terminal', cols = 10, rows = 3,
				      onKey = function(id, key, held, mods)
				        got[#got + 1] = 'key ' .. key .. (mods.ctrl and '+ctrl' or '')
				        if key == 'enter' then client.send.chat('ran') end
				      end,
				      onChar = function(id, ch) got[#got + 1] = 'char ' .. ch; client.send.chat('no') end,
				      onPaste = function(id, text) got[#got + 1] = 'paste ' .. text end,
				      onClick = function(id, button, x, y) got[#got + 1] = 'click ' .. button .. ' ' .. x .. ',' .. y end,
				      onScroll = function(id, dir, x, y) got[#got + 1] = 'scroll ' .. dir end },
				  },
				}
				term = s:term('t')
				local c = client.screen.colors
				term.setBackgroundColor(c.blue)
				term:clear()
				term.setCursorPos(2, 1)
				term:setTextColour('yellow')
				term.write('hi ' .. 42)
				term.setCursorPos(1, 3)
				term.blit('xyz', '012', 'fff')
				""");
		load("p");
		PackScreen screen = fake.screen;
		assertNotNull(screen, manager.entry("p").state() + " " + manager.entry("p").reason() + " " + failures);
		PackScreen.Widget w = screen.widgets().get(0);
		assertEquals(60, w.width, "10 cells of 6 pixels");
		assertEquals(27, w.height, "3 cells of 9 pixels");
		assertEquals(" hi 42    ", w.term.line(1));
		assertEquals("0444440000", w.term.fgLine(1), "yellow text from column 2 (clear used the white text colour)");
		assertEquals("bbbbbbbbbb", w.term.bgLine(1));
		assertEquals("xyz       ", w.term.line(3));
		assertEquals("012", w.term.fgLine(3).substring(0, 3));
		assertEquals("6", value("p", "local x, y = term.getCursorPos() return x + y - 1"), "after 3 characters at (1, 3): x = 4");
		assertEquals("10x3", value("p", "local w, h = term.getSize() return w .. 'x' .. h"));
		String documented = io.github.harrythecake.cakelua.api.ApiDocs.LIBS.stream().filter(l -> l.className().equals("cakelua.Terminal"))
				.flatMap(l -> l.fns().stream()).map(f -> f.name()).sorted().collect(java.util.stream.Collectors.joining(","));
		assertEquals(documented, value("p", "local n = {} for k in pairs(term) do n[#n + 1] = k end table.sort(n) return table.concat(n, ',')"),
				"the term functions are the documented ones");
		assertEquals("16", value("p", "return term.getTextColor()"));
		assertEquals("2048", value("p", "return term.getBackgroundColour()"));
		assertTrue(error("p", "term.setTextColor(3)").contains("isn't a colour"));
		assertTrue(error("p", "s:term('nope')").contains("no terminal 'nope'"));
		assertTrue(error("p", "client.screen.open{ widgets = { { kind = 'label', cols = 3 } } }").contains("for terminal widgets"));

		manager.terminalEvent(screen, "t", "char", false, "a");
		manager.terminalEvent(screen, "t", "key", false, "left", false, Map.of("ctrl", true, "shift", false, "alt", false));
		manager.terminalEvent(screen, "t", "paste", false, "pasted");
		manager.terminalEvent(screen, "t", "click", true, 1, 3, 2);
		manager.terminalEvent(screen, "t", "scroll", false, -1, 1, 1);
		manager.terminalEvent(screen, "t", "key", true, "enter", false, Map.of("ctrl", false, "shift", false, "alt", false));
		assertEquals("char a|key left+ctrl|paste pasted|click 1 3,2|scroll -1|key enter", value("p", "return table.concat(got, '|')"),
				"handlers run at once, in order");
		assertEquals(List.of("SEND chat ran"), fake.sends(), "Enter is a press; a typed character isn't");
	}

	// endregion
	// region reads

	@Test
	void readsAreCopiesAndCapped() throws IOException {
		pack("p", "", "", "");
		load("p");
		assertEquals("Tester", value("p", "return client.player.get().name"));
		assertEquals("minecraft:diamond", value("p", "return client.player.held().id"));
		assertEquals("minecraft:shield", value("p", "return client.player.held('offhand').id"));
		assertEquals("minecraft:stone", value("p", "return client.world.block(1.7, 2, -3.2).id"));
		assertEquals("-4", value("p", "return client.world.block(1.7, 2, -3.2).z"));
		assertEquals("strict", value("p", "return client.mode()"));

		fake.entities.add(Map.of("type", "minecraft:zombie", "id", 7));
		fake.entities.add(Map.of("type", "minecraft:cow", "id", 8));
		assertEquals("1", value("p", "return #client.world.entities(500, 'zombie')"));
		assertEquals(64.0, fake.lastRadius, "strict caps the radius at 64");
		fake.mode = Mode.OPEN;
		value("p", "client.world.entities(500)");
		assertEquals(128.0, fake.lastRadius, "open caps it at 128");

		// a script changing what it got changes nothing in the game's data
		value("p", "local p = client.player.get(); p.name = 'x'");
		assertEquals("Tester", value("p", "return client.player.get().name"));

		assertTrue(error("p", "for i = 1, 2000 do client.world.block(i, 0, 0) end").contains("too many block reads"));
		manager.tick();
		value("p", "client.world.block(0, 0, 0)");

		fake.inWorld = false;
		assertNull(value("p", "return client.player.get()"));
		assertEquals("false", value("p", "return tostring(client.inWorld())"));
	}

	@Test
	void localEffectsGoToTheGame() throws IOException {
		pack("p", "", "", """
				client.sound.play('block.note_block.bell', 0.5)
				client.particles.spawn{ id = 'heart', x = 0, y = 64, z = 0, count = 5 }
				client.toast('Hi', 'there')
				client.chat.show({ text = 'only you', color = 'green' })
				client.title.show('Big', 'small', { stay = 40 })
				client.title.actionbar('bar')
				""");
		load("p");
		assertEquals(List.of("sound minecraft:block.note_block.bell", "particle minecraft:heart 5", "toast Hi", "chat.show only you",
				"title Big", "actionbar bar"), fake.calls);
		assertTrue(error("p", "for i = 1, 20 do client.chat.show('x') end").contains("too many messages"));
		assertTrue(fake.sends().isEmpty());
	}

	// endregion
	// region keys

	@Test
	void keysNeedThePermissionAndADeclaration() throws IOException {
		pack("p", "'keys'", ", keys: [{ id: 'jump_twice', name: 'Jump twice', default: 'key.keyboard.j' }]", "");
		pack("bad", "", ", keys: [{ id: 'x' }]", "");
		load("p", "bad");
		Manifest m = manager.entry("p").manifest();
		assertEquals("j", m.key("jump_twice").defaultKey());
		assertTrue(manager.entries().stream().anyMatch(e -> e.reason() != null && e.reason().english().contains("keys need the permission")),
				"a manifest with keys but no keys permission is refused");

		fake.keysDown.add("p:jump_twice");
		assertEquals("true", value("p", "return tostring(client.keys.isDown('jump_twice'))"));
		assertTrue(error("p", "client.keys.isDown('nope')").contains("no key 'nope'"));
		assertEquals("jump_twice", value("p", "return client.keys.list()[1]"));
	}

	// endregion
	// region memory

	@Test
	void theMemoryCountStopsOnlyThePackAtFault() throws IOException {
		limits = limits.toBuilder().packMemoryMax(2L * 1024 * 1024).memoryEveryTicks(1).memoryStepValues(1_000_000).build();
		manager.close();
		start();
		pack("hog", "", "", """
				big = {}
				events.on('tick', function()
				  for i = 1, 2000 do big[#big + 1] = { i, tostring(i) .. 'xxxxxxxxxxxxxxxx' } end
				end)
				""");
		pack("bystander", "", "", "n = 0 events.on('tick', function() n = n + 1 end)");
		load("hog", "bystander");
		for (int i = 0; i < 40 && manager.entry("hog").state() == PackManager.State.RUNNING; i++) manager.tick();
		assertEquals(PackManager.State.STOPPED, manager.entry("hog").state());
		assertEquals(Failure.Kind.MEMORY, manager.entry("hog").pack().stopReason().kind());
		assertTrue(manager.entry("hog").pack().stopReason().message().contains("MB of Lua data"));
		assertEquals(PackManager.State.RUNNING, manager.entry("bystander").state());
		long before = Long.parseLong((String) value("bystander", "return n"));
		manager.tick();
		assertEquals(before + 1, Long.parseLong((String) value("bystander", "return n")));
		assertTrue(manager.entry("bystander").pack().memoryBytes() > 0, "the bystander was counted too");
	}

	// endregion
}
