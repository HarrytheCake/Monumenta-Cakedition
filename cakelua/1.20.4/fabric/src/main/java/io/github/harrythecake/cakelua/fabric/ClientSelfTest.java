package io.github.harrythecake.cakelua.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.CommandHelp;
import io.github.harrythecake.cakelua.client.CakeLuaClient;
import io.github.harrythecake.cakelua.client.LuaScreen;
import io.github.harrythecake.cakelua.client.McGameView;
import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Dev-client check of M2's client API, {@code -Dcakelua.selftest=client} in a single-player world (smoke.py
 * {@code --world}). Before the game starts it puts the example pack {@code demo}, {@code st-client} (records events,
 * key {@code go} on F7) and {@code list} (a command name the server gives every player) into {@code <game>/cakelua/packs/}. In the
 * world it builds a test scene high up (floor, a wall, four pigs: visible, behind the wall, invisible, invisible but
 * glowing) and checks: pack keys in Controls with readable names; strict mode reads (blocks and entities only in line
 * of sight, invisible only when glowing) against open mode; the send gate (one send per key press, none outside a
 * press); the demo menu (press, typing, Enter sends, onClose); chat/title/death/respawn/screen events;
 * {@code /cakelua run}, {@code /<pack>} only when the server lacks the name; dev mode, eval and reload on save;
 * the memory count. Screenshots {@code cakelua-client-<n>.png}; then removes the test packs and logs
 * "cakelua client self-test done". Everything stays in this single-player world.
 */
final class ClientSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger(CakeLua.MOD_ID);
	private static final String[] TEST_PACKS = {"demo", "st-client", "list", "terminal"};
	private static Path game;
	private static int ticks = -1;
	private static int failures;

	private ClientSelfTest() {
	}

	// region Before the game starts

	static void prepare(Path gameDir) {
		game = gameDir;
		try {
			cleanUp();
			Path packs = Files.createDirectories(gameDir.resolve("cakeseries").resolve("cakelua").resolve("packs"));
			Path demo = findExample(gameDir, "demo");
			if (demo == null) {
				failures++;
				LOG.error("cakelua client self-test: examples/demo not found above {} FAIL", gameDir);
			} else {
				copy(demo, packs.resolve("demo"));
			}
			Path terminal = findExample(gameDir, "terminal");
			if (terminal == null) {
				failures++;
				LOG.error("cakelua client self-test: examples/terminal not found above {} FAIL", gameDir);
			} else {
				copy(terminal, packs.resolve("terminal"));
			}
			write(packs.resolve("st-client"), """
					{ id: "st-client", name: "Client test", version: "1.0.0", api: 1,
					  permissions: ["keys", "send", "chat.read", "screens"],
					  keys: [{ id: "go", name: "Self-test key", default: "f7" }] }""", """
					seen = {}
					local function note(name, v) if v == nil then v = true end seen[name] = v end
					events.on("chat", function(m) if m.text:find("cl%-chat") then note("chat", m.text) end end)
					events.on("title", function(m) note("title_" .. m.kind, m.text) end)
					events.on("death", function(m) note("death", m.message) end)
					events.on("respawn", function() note("respawn") end)
					events.on("screen_open", function(d) note("screen_open", d.kind) end)
					events.on("key", function(id)
					  note("key", id)
					  note("send1", (pcall(client.send.command, "time query daytime")))
					  note("send2", (pcall(client.send.chat, "second line")))
					end)
					events.on("command", function(words, raw) note("command", raw) end)
					print("st-client started")
					""");
			write(packs.resolve("list"), "{ id: \"list\", name: \"Name clash test\", version: \"1.0.0\", api: 1 }",
					"events.on(\"command\", function() print(\"should not be reachable as /list\") end)\n");
		} catch (IOException e) {
			failures++;
			LOG.error("cakelua client self-test: can't prepare the test packs: {} FAIL", e.toString());
		}
	}

	private static Path findExample(Path gameDir, String name) {
		for (Path p = gameDir.toAbsolutePath().normalize(); p != null; p = p.getParent()) {
			Path ex = p.resolve("examples").resolve(name);
			if (Files.isRegularFile(ex.resolve("cakelua.json5"))) return ex;
		}
		return null;
	}

	private static void write(Path dir, String manifest, String main) throws IOException {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("cakelua.json5"), manifest, StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("scripts").resolve("main.lua"), main, StandardCharsets.UTF_8);
	}

	private static void copy(Path from, Path to) throws IOException {
		try (Stream<Path> s = Files.walk(from)) {
			for (Path p : (Iterable<Path>) s::iterator) {
				Path t = to.resolve(from.relativize(p).toString());
				if (Files.isDirectory(p)) Files.createDirectories(t);
				else Files.copy(p, t);
			}
		}
	}

	private static void cleanUp() throws IOException {
		Path packs = game.resolve("cakeseries").resolve("cakelua").resolve("packs");
		for (String id : TEST_PACKS) {
			delete(packs.resolve(id));
			delete(game.resolve("config").resolve("cakelua").resolve("settings").resolve(id + ".json"));
		}
		delete(game.resolve("config").resolve("cakelua").resolve("config.json5"));
		delete(game.resolve("config").resolve("cakelua").resolve("dev.json5"));
	}

	private static void delete(Path p) throws IOException {
		if (!Files.exists(p)) return;
		try (Stream<Path> s = Files.walk(p)) {
			s.sorted(Comparator.reverseOrder()).forEach(x -> {
				try {
					Files.delete(x);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
		}
	}

	// endregion

	static void tick(Minecraft mc) {
		if (ticks < 0) {
			if (mc.player == null || mc.getConnection() == null || mc.screen != null || mc.getSingleplayerServer() == null) return;
			ticks = 0;
		}
		ticks++;
		try {
			step(mc);
		} catch (RuntimeException e) {
			failures++;
			LOG.error("cakelua client self-test: tick {} threw FAIL", ticks, e);
		}
	}

	private static void step(Minecraft mc) {
		PackManager m = CakeLuaClient.manager();
		McGameView g = CakeLuaClient.GAME;
		switch (ticks) {
			case 10 -> {
				check(m != null, "the pack manager runs");
				if (m == null) return;
				KeyMapping menu = key("cakelua.key.demo.menu");
				KeyMapping go = key("cakelua.key.st-client.go");
				check(menu != null && go != null, "the packs' keys are in Controls");
				check(go != null && go.getDefaultKey().getName().equals("key.keyboard.f7"), "st-client's key defaults to F7");
				check("Open the demo menu".equals(I18n.get("cakelua.key.demo.menu")), "a key's name comes from the pack's lang file: " + I18n.get("cakelua.key.demo.menu"));
				check(I18n.get("cakelua.category.demo").contains("Demo"), "the key category is the pack's name: " + I18n.get("cakelua.category.demo"));
				m.setOn("demo", true);
				m.setOn("st-client", true);
				m.setOn("list", true);
				check(state(m, "demo") == PackManager.State.RUNNING && state(m, "st-client") == PackManager.State.RUNNING,
						"demo and st-client run: " + state(m, "demo") + ", " + state(m, "st-client"));
				// the scene: a floor high up, a wall at x = 5, four pigs
				server(mc, "gamemode creative @p");
				server(mc, "fill -6 200 -6 12 210 6 air");
				server(mc, "fill -6 200 -6 12 200 6 stone");
				server(mc, "fill 5 201 -3 5 204 3 stone");
				server(mc, "kill @e[type=pig]");
				server(mc, "summon pig 3 201 2 {NoAI:1b,NoGravity:1b}");
				server(mc, "summon pig 8 201 0 {NoAI:1b,NoGravity:1b}");
				server(mc, "summon pig 3 201 -2 {NoAI:1b,NoGravity:1b,Tags:[\"cl_inv\"]}");
				server(mc, "summon pig 2 201 -4 {NoAI:1b,NoGravity:1b,Glowing:1b,Tags:[\"cl_inv\"]}");
				server(mc, "effect give @e[tag=cl_inv] invisibility infinite 0 true");
				server(mc, "tp @p 0.5 201 0.5 -90 0");
				server(mc, "time set day");
			}
			case 50 -> {
				McGameView.forced = Mode.OPEN;
				List<Map<String, Object>> open = g.entities(16, "minecraft:pig");
				check(open.size() == 4, "open mode sees all 4 pigs: " + open.size());
				check(g.block(8, 200, 0) != null, "open mode reads the floor behind the wall");
				McGameView.forced = Mode.STRICT;
				List<Map<String, Object>> strict = g.entities(16, "minecraft:pig");
				List<Object> xs = strict.stream().map(e -> (Object) (Math.round((double) e.get("x") * 2) / 2.0)).toList();
				check(strict.size() == 2, "strict mode sees 2 pigs (the visible one and the glowing invisible one): " + xs);
				check(g.block(0, 200, 0) != null, "strict mode reads the block under the player");
				check(g.block(8, 200, 0) == null, "strict mode doesn't read the floor behind the wall");
				check(g.block(0, 200, 100) == null, "strict mode doesn't read a block 100 blocks away");
				ScriptPack st = pack(m, "st-client");
				check("2".equals(lua(st, "#client.world.entities(16, 'minecraft:pig')")), "Lua gets the same 2 pigs in strict mode");
				check("strict".equals(lua(st, "client.mode()")), "client.mode() says strict");
				McGameView.forced = null;
				check("open".equals(lua(st, "client.mode()")), "client.mode() says open in single player");
				check("false".equals(lua(st, "(pcall(client.send.chat, 'outside a press'))")), "sending outside a press is refused");
				server(mc, "tellraw @a \"cl-chat line\"");
				server(mc, "title @a subtitle \"cl-sub\"");
				server(mc, "title @a title \"cl-title\"");
			}
			case 60 -> {
				ScriptPack st = pack(m, "st-client");
				check(lua(st, "seen.chat") != null && lua(st, "seen.chat").contains("cl-chat"), "the chat event arrived: " + lua(st, "seen.chat"));
				check("cl-title".equals(lua(st, "seen.title_title")) && "cl-sub".equals(lua(st, "seen.title_subtitle")),
						"title and subtitle events arrived: " + lua(st, "seen.title_title") + " / " + lua(st, "seen.title_subtitle"));
				check(pack(m, "demo").memoryBytes() > 0, "demo's memory was counted: " + pack(m, "demo").memoryBytes() + " bytes");
				var root = ClientCommandManager.getActiveDispatcher().getRoot();
				var src = (FabricClientCommandSource) mc.getConnection().getSuggestionsProvider();
				check(root.getChild("demo") != null && root.getChild("demo").canUse(src), "/demo is a client command (the server has none)");
				check(run(mc, "demo ding") == 1, "/demo ding reached demo's command handler");
				check(root.getChild("list") == null || !root.getChild("list").canUse(src), "/list stays the server's command (every player has it)");
				KeyMapping.click(InputConstants.getKey("key.keyboard.f7"));
			}
			case 62 -> {
				ScriptPack st = pack(m, "st-client");
				check("go".equals(lua(st, "seen.key")), "pressing F7 reached st-client's key handler: " + lua(st, "seen.key"));
				check("true".equals(lua(st, "seen.send1")), "the first send of the press was allowed");
				check("false".equals(lua(st, "seen.send2")), "the second send of the same press was refused");
				check(run(mc, CommandHelp.ROOT + " run st-client a b") == 1 && "a b".equals(lua(st, "seen.command")),
						"/cakelua run st-client a b reached the command handler: " + lua(st, "seen.command"));
				check(run(mc, CommandHelp.ROOT + " run nothing") == 0, "/cakelua run <unknown> answers 0");
				check(m.press("demo", GameEvent.KEY, "menu"), "demo's menu key handler ran");
			}
			case 80 -> {
				check(mc.screen instanceof LuaScreen, "the demo menu opened: " + name(mc));
				check("cakelua".equals(lua(pack(m, "st-client"), "seen.screen_open")), "st-client heard screen_open (cakelua)");
				shot(mc, 0);
			}
			case 84 -> {
				if (mc.screen instanceof LuaScreen s) {
					PackScreen model = s.model();
					m.screenPress(model, "ding", false);
					m.screenTyped(model, "say", "hello from the demo");
					check("hello from the demo".equals(model.widgets().stream().filter(w -> w.id.equals("say")).findFirst().map(w -> w.value).orElse(null)),
							"typing reaches the input's value");
					m.screenPress(model, "say", true);
				}
			}
			case 90 -> {
				check(mc.screen == null, "Enter sent the line and closed the menu: " + name(mc));
				ScriptPack demo = pack(m, "demo");
				check(demo.log().stream().anyMatch(l -> l.contains("menu closed")), "the menu's onClose ran");
				check(demo.failures().isEmpty(), "demo had no script errors: " + demo.failures());
				shot(mc, 1);
				check(run(mc, CommandHelp.ROOT + " eval st-client 1 + 1") == 0, "eval is refused while dev mode is off");
				run(mc, CommandHelp.ROOT + " dev on");
				check(run(mc, CommandHelp.ROOT + " eval st-client marker = 41 + 1") == 1 && "42".equals(lua(pack(m, "st-client"), "marker")),
						"eval runs in the pack with dev mode on");
				McGameView.forced = Mode.STRICT;
				check(run(mc, CommandHelp.ROOT + " eval st-client 1") == 0, "eval is refused in strict mode");
				shot(mc, 2);
				McGameView.forced = null;
			}
			case 120 -> {
				check("42".equals(lua(pack(m, "st-client"), "marker")), "st-client still has eval's marker before the change");
				Path main = game.resolve("cakeseries").resolve("cakelua").resolve("packs").resolve("st-client").resolve("scripts").resolve("main.lua");
				try {
					Files.writeString(main, Files.readString(main) + "-- changed\n");
					Files.setLastModifiedTime(main, FileTime.fromMillis(System.currentTimeMillis() + 5000));
				} catch (IOException e) {
					check(false, "can't change st-client's file: " + e);
				}
			}
			case 170 -> {
				check(lua(pack(m, "st-client"), "marker") == null && state(m, "st-client") == PackManager.State.RUNNING,
						"dev mode started st-client again after its file changed (fresh Lua state)");
				run(mc, CommandHelp.ROOT + " dev off");
				server(mc, "kill @p");
			}
			case 190 -> {
				check(lua(pack(m, "st-client"), "seen.death") != null, "the death event arrived: " + lua(pack(m, "st-client"), "seen.death"));
				if (mc.player != null) mc.player.respawn();
			}
			case 220 -> {
				check("true".equals(lua(pack(m, "st-client"), "seen.respawn")), "the respawn event arrived");
				// turned on after joining, then typed the way the chat screen sends it (Fabric's hook on sendCommand)
				m.setOn("terminal", true);
				check(state(m, "terminal") == PackManager.State.RUNNING, "terminal runs: " + state(m, "terminal"));
				if (mc.player != null) mc.player.connection.sendCommand("terminal");
			}
			case 226 -> {
				// typed through the screen's own input methods, as the keyboard handler would
				if (!(mc.screen instanceof LuaScreen ls) || !ls.model().pack.equals("terminal")) {
					check(false, "the terminal screen opened: " + name(mc));
					return;
				}
				PackScreen.Widget w = ls.model().widgets().get(0);
				check(w.term != null && w.term.line(1).startsWith("CakeLua Terminal"), "the terminal shows its welcome line: " + (w.term == null ? null : w.term.line(1).strip()));
				typeInto(ls, "1 + 2");
				check("> 1 + 2".equals(w.term.line(3).strip()) && "3".equals(w.term.line(4).strip()), "Enter ran 1 + 2: " + w.term.line(4).strip());
				typeInto(ls, "print(('ab'):rep(3))");
				check("ababab".equals(w.term.line(6).strip()), "print wrote to the terminal: " + w.term.line(6).strip());
				typeInto(ls, "colors"); // 16 lines: the grid scrolls up 5
				check(w.term.line(3).strip().startsWith("white") && w.term.bgLine(3).startsWith("0")
						&& w.term.line(18).strip().startsWith("black") && w.term.bgLine(18).startsWith("f"),
						"colors drew the palette with blit, the grid scrolled: " + w.term.line(3).strip() + " / " + w.term.line(18).strip());
				ls.charTyped('x', 0);
				ls.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0, 0);
				ls.keyReleased(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0, 0);
				ls.charTyped('y', 0);
				check("> yx".equals(w.term.line(19).strip()) && w.term.cursorY() == 19, "left arrow, then typing inserts before the cursor: " + w.term.line(19).strip());
			}
			case 236 -> {
				shot(mc, 3);
				check(pack(m, "terminal").failures().isEmpty(), "the terminal pack had no script errors: " + pack(m, "terminal").failures());
				// a server with its own /terminal (as if its command list had it): the server's wins, CakeLua says so once
				io.github.harrythecake.cakelua.client.CakeLuaCommand.serverCommands(java.util.Set.of("terminal"));
				check(!io.github.harrythecake.cakelua.client.CakeLuaCommand.packCommandAvailable("terminal"), "a server /terminal hides the pack's");
				int first = io.github.harrythecake.cakelua.client.CakeLuaCommand.hintServerNames(mc);
				int second = io.github.harrythecake.cakelua.client.CakeLuaCommand.hintServerNames(mc);
				check(first == 1 && second == 0, "the chat says once to use /cakelua run terminal: " + first + ", " + second);
				check(run(mc, CommandHelp.ROOT + " run terminal") == 1 && mc.screen instanceof LuaScreen ls && ls.model().pack.equals("terminal"),
						"/cakelua run terminal still opens it: " + name(mc));
				io.github.harrythecake.cakelua.client.CakeLuaCommand.serverCommands(java.util.Set.of());
				String rv = lua(pack(m, "st-client"), "(function() local c = riscv.new(64) c:writeWords(0, { 0x02A00093, 0x73 }) local stop, n = c:run(10) return stop .. ' ' .. n .. ' ' .. c:getReg(1) end)()");
				check("ecall 2 42".equals(rv), "a riscv machine runs in the game (addi x1, x0, 42; ecall): " + rv);
			}
			case 246 -> {
				if (mc.screen != null) mc.setScreen(null);
				for (String id : TEST_PACKS) {
					if (m.entry(id) != null) m.setOn(id, false);
				}
				try {
					cleanUp();
				} catch (IOException | UncheckedIOException e) {
					LOG.warn("cakelua client self-test: clean-up: {}", e.toString());
				}
				m.load();
				if (failures == 0) LOG.info("cakelua client self-test: all PASS");
				else LOG.error("cakelua client self-test: {} FAIL", failures);
				LOG.info("cakelua client self-test done");
			}
			default -> {
			}
		}
	}

	private static void typeInto(LuaScreen ls, String text) {
		for (char c : text.toCharArray()) ls.charTyped(c, 0);
		ls.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
		ls.keyReleased(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
	}

	private static KeyMapping key(String name) {
		return Arrays.stream(Minecraft.getInstance().options.keyMappings).filter(k -> k.getName().equals(name)).findFirst().orElse(null);
	}

	/** A server command in the single-player world (as the server, permission level 4). */
	private static void server(Minecraft mc, String command) {
		MinecraftServer s = mc.getSingleplayerServer();
		if (s == null) return;
		s.execute(() -> {
	s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command);
		});
	}

	/** The value of a Lua expression in the pack, as text (null for nil or an error). */
	private static String lua(ScriptPack p, String expr) {
		if (p == null) return null;
		Outcome o = p.runChunk("selftest", "return " + expr);
		if (o.status() != Outcome.Status.DONE || o.values().count() == 0 || o.values().first().isNil()) return null;
		return o.values().first().toString();
	}

	private static ScriptPack pack(PackManager m, String id) {
		PackManager.Entry e = m == null ? null : m.entry(id);
		return e == null ? null : e.pack();
	}

	private static PackManager.State state(PackManager m, String id) {
		PackManager.Entry e = m == null ? null : m.entry(id);
		return e == null ? null : e.state();
	}

	private static String name(Minecraft mc) {
		return mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName();
	}

	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakelua client self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakelua client self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakelua client self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, int n) {
		Screenshot.grab(mc.gameDirectory, "cakelua-client-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
