package io.github.harrythecake.cakelua.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.CommandHelp;
import io.github.harrythecake.cakelua.client.CakeLuaClient;
import io.github.harrythecake.cakelua.client.PackDetailsScreen;
import io.github.harrythecake.cakelua.client.PackListScreen;
import io.github.harrythecake.cakelua.client.PackSettingsScreen;
import io.github.harrythecake.cakelua.client.PermissionScreen;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.SettingDef;
import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Dev-client check of M1, {@code -Dcakelua.selftest=packs} in a world (smoke.py {@code --world}). Before the game
 * starts it puts test packs into {@code <game>/cakeseries/cakelua/packs/}: the example pack {@code hello} (copied from the repo's
 * {@code examples/}), {@code st-plain} (no permissions), {@code st-loop} (an endless loop: CPU stop), {@code st-needs}
 * (needs a missing pack) and {@code st-broken} (a bad manifest). In the world it checks states, {@code /cakelua} and
 * its help, the list, permission, settings and details screens (screenshots {@code cakelua-packs-<n>.png}), settings
 * and storage files, {@code reload}, the toast; then removes the test packs and logs "cakelua packs self-test done".
 * Commands run through Fabric's client dispatcher (never chat, never the server).
 */
final class PacksSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger(CakeLua.MOD_ID);
	private static final String[] TEST_PACKS = {"hello", "st-plain", "st-loop", "st-needs", "st-broken"};
	private static Path game;
	private static int ticks = -1;
	private static int failures;
	private static int toastsBefore;

	private PacksSelfTest() {
	}

	// region Before the game starts

	static void prepare(Path gameDir) {
		game = gameDir;
		try {
			cleanUp();
			Path packs = Files.createDirectories(gameDir.resolve("cakeseries").resolve("cakelua").resolve("packs"));
			Path example = findExample(gameDir);
			if (example == null) {
				failures++;
				LOG.error("cakelua packs self-test: examples/hello not found above {} FAIL", gameDir);
			} else {
				copy(example, packs.resolve("hello"));
			}
			write(packs.resolve("st-plain"), "{ id: \"st-plain\", name: \"Plain test\", version: \"1.0.0\", api: 1 }",
					"print(\"plain ran\")\nevents.on(\"hello:greeted\", function(data, from) print(\"plain heard \" .. from) end)\n");
			write(packs.resolve("st-loop"), "{ id: \"st-loop\", name: \"Loop test\", version: \"1.0.0\", api: 1 }",
					"while true do end\n");
			write(packs.resolve("st-needs"), "{ id: \"st-needs\", name: \"Needs test\", version: \"1.0.0\", api: 1, requires: { packs: { \"st-missing\": \">=1.0.0\" } } }",
					"print(\"should never run\")\n");
			write(packs.resolve("st-broken"), "{ id: \"st-broken\", name: ", null);
		} catch (IOException e) {
			failures++;
			LOG.error("cakelua packs self-test: can't prepare the test packs: {} FAIL", e.toString());
		}
	}

	private static Path findExample(Path gameDir) {
		for (Path p = gameDir.toAbsolutePath().normalize(); p != null; p = p.getParent()) {
			Path hello = p.resolve("examples").resolve("hello");
			if (Files.isRegularFile(hello.resolve("cakelua.json5"))) return hello;
		}
		return null;
	}

	private static void write(Path dir, String manifest, String main) throws IOException {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("cakelua.json5"), manifest, StandardCharsets.UTF_8);
		if (main != null) Files.writeString(dir.resolve("scripts").resolve("main.lua"), main, StandardCharsets.UTF_8);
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

	/** Removes the test packs, their settings, storage and the pack config (the dev run folder only). */
	private static void cleanUp() throws IOException {
		Path packs = game.resolve("cakeseries").resolve("cakelua").resolve("packs");
		for (String id : TEST_PACKS) {
			delete(packs.resolve(id));
			delete(game.resolve("cakeseries").resolve("cakelua").resolve("storage").resolve(id));
			delete(game.resolve("config").resolve("cakelua").resolve("settings").resolve(id + ".json"));
		}
		delete(game.resolve("config").resolve("cakelua").resolve("config.json5"));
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
			if (mc.player == null || mc.getConnection() == null || mc.screen != null) return;
			ticks = 0;
		}
		ticks++;
		try {
			step(mc);
		} catch (RuntimeException e) {
			failures++;
			LOG.error("cakelua packs self-test: tick {} threw FAIL", ticks, e);
		}
	}

	private static void step(Minecraft mc) {
		PackManager m = CakeLuaClient.manager();
		switch (ticks) {
			case 20 -> {
				check(m != null, "the pack manager runs");
				if (m == null) return;
				check(state(m, "hello") == PackManager.State.OFF, "hello (dropped in) starts off: " + state(m, "hello"));
				check(state(m, "st-plain") == PackManager.State.OFF, "st-plain starts off");
				PackManager.Entry broken = m.entries().stream().filter(e -> e.candidate().location().contains("st-broken")).findFirst().orElse(null);
				check(broken != null && broken.state() == PackManager.State.BROKEN && broken.reason() != null
						&& broken.reason().key().equals("manifest_bad"), "st-broken is broken: " + (broken == null ? "missing" : broken.reason()));
				CommandDispatcher<FabricClientCommandSource> d = ClientCommandManager.getActiveDispatcher();
				check(d != null && d.getRoot().getChild(CommandHelp.ROOT) != null, "/" + CommandHelp.ROOT + " is a client command");
				boolean translated = I18n.exists(CommandHelp.TITLE);
				for (CommandHelp.Line l : CommandHelp.LINES) translated &= I18n.exists(l.key());
				for (PackManager.State s : PackManager.State.values()) translated &= I18n.exists("cakelua.state." + s.name().toLowerCase(java.util.Locale.ROOT));
				check(translated, "every help and state text has a translation");
				int lines = run(mc, CommandHelp.ROOT + " help");
				check(lines == CommandHelp.LINES.size() + 1, "/cakelua help printed " + lines + " lines");
				shot(mc, 0);
			}
			case 30 -> run(mc, CommandHelp.ROOT);
			case 40 -> {
				check(mc.screen instanceof PackListScreen, "/cakelua opened " + name(mc));
				shot(mc, 1);
			}
			case 50 -> {
				if (mc.screen instanceof PackListScreen list) list.toggle("hello");
				check(mc.screen instanceof PermissionScreen, "turning hello on shows the permissions: " + name(mc));
			}
			case 60 -> {
				shot(mc, 2);
				if (mc.screen instanceof PermissionScreen p) p.allow();
				check(state(m, "hello") == PackManager.State.RUNNING, "hello runs after Allow: " + state(m, "hello"));
				check(mc.screen instanceof PackListScreen, "Allow goes back to the list");
				toastsBefore = CakeLuaClient.toastCount();
				m.setOn("st-loop", true);
				m.setOn("st-needs", true);
				if (mc.screen instanceof PackListScreen list) list.toggle("st-plain");
				check(mc.screen instanceof PackListScreen, "a pack without permissions turns on in place");
			}
			case 70 -> {
				check(state(m, "st-plain") == PackManager.State.RUNNING, "st-plain runs: " + state(m, "st-plain"));
				check(state(m, "hello") == PackManager.State.RUNNING, "hello still runs after the list reloaded: " + state(m, "hello"));
				ScriptPack loop = m.entry("st-loop").pack();
				check(state(m, "st-loop") == PackManager.State.STOPPED && loop != null && loop.stopReason() != null
						&& loop.stopReason().kind() == Failure.Kind.CPU, "st-loop stopped for CPU: " + state(m, "st-loop"));
				PackManager.Entry needs = m.entry("st-needs");
				check(needs.state() == PackManager.State.BLOCKED && needs.reason() != null && needs.reason().key().equals("pack_missing"),
						"st-needs is blocked (pack_missing): " + needs.reason());
				check(CakeLuaClient.toastCount() > toastsBefore, "the CPU stop showed a toast");
				if (mc.screen instanceof PackListScreen list) list.refresh();
				shot(mc, 3);
			}
			case 80 -> {
				if (mc.screen instanceof PackListScreen list) list.openDetails("st-loop");
				check(mc.screen instanceof PackDetailsScreen, "☰ opens the details: " + name(mc));
			}
			case 90 -> {
				shot(mc, 4);
				mc.setScreen(new PackListScreen(null));
			}
			case 100 -> {
				if (mc.screen instanceof PackListScreen list) list.openSettings("hello");
				check(mc.screen instanceof PackSettingsScreen, "⚙ opens the settings: " + name(mc));
			}
			case 110 -> {
				shot(mc, 5);
				if (mc.screen instanceof PackSettingsScreen s) {
					SettingDef loud = m.entry("hello").manifest().settings().stream().filter(d -> d.id().equals("loud")).findFirst().orElseThrow();
					s.set(loud, true);
				}
				Path file = game.resolve("config").resolve("cakelua").resolve("settings").resolve("hello.json");
				check(read(file).contains("\"loud\": true") || read(file).contains("\"loud\":true"), "the settings file has loud = true: " + read(file).strip());
				mc.setScreen(null);
			}
			case 120 -> {
				int r = run(mc, CommandHelp.ROOT + " reload hello");
				check(r > 0, "/cakelua reload hello answered");
				ScriptPack hello = m.entry("hello").pack();
				check(hello != null && hello.log().stream().anyMatch(l -> l.contains("HELLO, WORLD! (start ")),
						"hello started again with loud = true: " + (hello == null ? "-" : hello.log()));
				ScriptPack pack = m.entry("hello").pack();
				check(pack != null && pack.runChunk("selftest", "storage.server.set(\"seen\", true)").isDone(), "storage.server works in a world");
				m.flush();
				Path storage = game.resolve("cakeseries").resolve("cakelua").resolve("storage").resolve("hello");
				check(read(storage.resolve("global.json")).contains("\"starts\""), "hello's global storage is saved");
				try (Stream<Path> s = Files.list(storage.resolve("server"))) {
					String files = s.map(p -> p.getFileName().toString()).toList().toString();
					check(files.contains("world_"), "hello's server storage is per world: " + files);
				} catch (IOException e) {
					check(false, "hello's server storage folder: " + e);
				}
			}
			case 170 -> {
				ScriptPack plain = m.entry("st-plain").pack();
				check(plain != null && plain.log().stream().anyMatch(l -> l.contains("plain heard hello")), "st-plain heard hello's pack events");
				int r = run(mc, CommandHelp.ROOT + " reload");
				check(r > 0, "/cakelua reload answered");
				check(state(m, "hello") == PackManager.State.RUNNING && state(m, "st-plain") == PackManager.State.RUNNING,
						"packs turned on stay on after reload");
				check(state(m, "st-loop") == PackManager.State.STOPPED, "st-loop stops again after reload");
				int unknown = run(mc, CommandHelp.ROOT + " reload st-nothing");
				check(unknown > 0, "/cakelua reload <unknown> answers");
			}
			case 180 -> {
				for (String id : TEST_PACKS) {
					if (m.entry(id) != null) m.setOn(id, false);
				}
				try {
					cleanUp();
				} catch (IOException | UncheckedIOException e) {
					LOG.warn("cakelua packs self-test: clean-up: {}", e.toString());
				}
				m.load();
				if (failures == 0) LOG.info("cakelua packs self-test: all PASS");
				else LOG.error("cakelua packs self-test: {} FAIL", failures);
				LOG.info("cakelua packs self-test done");
			}
			default -> {
			}
		}
	}

	private static PackManager.State state(PackManager m, String id) {
		PackManager.Entry e = m == null ? null : m.entry(id);
		return e == null ? null : e.state();
	}

	private static String name(Minecraft mc) {
		return mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName();
	}

	private static String read(Path p) {
		try {
			return Files.readString(p, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "(" + e + ")";
		}
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakelua packs self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakelua packs self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakelua packs self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, int n) {
		Screenshot.grab(mc.gameDirectory, "cakelua-packs-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
