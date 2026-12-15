package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;
import io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport;
import io.github.harrythecake.cakeconfighub.shared.discovery.PreviousSessions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * First-profile import walk-through (M7; {@code -Dcakeconfighub.selftest=import}, title screen of the dev client, needs
 * {@code -Dcakeconfighub.sharedDir=<scratch folder>}): makes a made-up instance "Import Test 测试" in the scratch folder
 * (a Prism-style {@code instance.cfg}, options.txt with FOV, auto-jump, a last server and two key bindings, a Fabric jar
 * "othermod" carrying its own config map, and its config with a gameplay value), then drives the real screens: the
 * review (counts, the tree, what isn't here, gameplay and instance state never read), unticks a setting, makes a
 * profile and answers Not now; makes a second one under the suggested name and answers Use it here (joined, FOV and
 * Jump arrived live); the picker lists this instance; Browse… (M8) of the made-up launcher folder opens its one
 * instance's review straight away, and of an empty folder lists nothing; Back stops a read. The made-up instance is byte-identical at the
 * end. Screenshots {@code screenshots/cakeconfighub-import-<language>-<step>.png}; ends with "CakeConfighub import
 * self-test done".
 */
final class ImportSelfTest {
	private static final String SOURCE = "Import Test 测试";
	private static final String FIRST = "Import 测试";
	private static boolean started;
	private static boolean finished;
	private static int waited;
	private static int phase;
	private static int ticksInPhase;
	private static int failures;
	private static Path game;
	private static Map<String, String> before;
	private static SharedSettingsScreen page;
	private static ImportScreens.ReviewScreen review;
	private static ImportScreens.PickScreen picker;

	private ImportSelfTest() {
	}

	private static void check(String what, boolean ok, Object detail) {
		if (!ok) {
			failures++;
		}
		CakeConfighub.LOGGER.info("CakeConfighub import self-test: {} {} ({})", what, detail, ok ? "PASS" : "FAIL");
	}

	private static void shot(Minecraft mc, String step) {
		String name = "cakeconfighub-import-" + mc.options.languageCode + "-" + step + ".png";
		Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), t -> {
		});
		CakeConfighub.LOGGER.info("CakeConfighub import self-test: screenshot {}", name);
	}

	static void tick(Minecraft mc) {
		if (!CakeConfighub.IMPORT_SELF_TEST || finished) {
			return;
		}
		if (!started) {
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen) || ++waited < 60) {
				return;
			}
			started = true;
			SharedDirs.Resolved where = SharedSettings.cakeFolder();
			if (where.source() != SharedDirs.Source.PROPERTY) {
				check("a scratch Cake folder (-D" + SharedDirs.PROPERTY + ")", false, where.root());
				finish(mc);
				return;
			}
		}
		ticksInPhase++;
		try {
			step(mc);
		} catch (Exception | AssertionError e) {
			check("no exception", false, e.toString());
			CakeConfighub.LOGGER.error("CakeConfighub import self-test", e);
			finish(mc);
		}
	}

	private static void next() {
		phase++;
		ticksInPhase = 0;
	}

	/** Waits for the review's read; false while it runs (fails after 30 s). */
	private static boolean reviewReady() {
		if (review.preview() != null) {
			return true;
		}
		if (ticksInPhase > 600) {
			check("the read finished within 30 s", false, review.progress().stage());
			throw new AssertionError("no preview");
		}
		return false;
	}

	private static void step(Minecraft mc) throws Exception {
		switch (phase) {
			case 0 -> {
				game = makeSource(SharedSettings.cakeFolder().root().resolve("import-source"));
				before = snapshot(game.getParent());
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
				review = ImportScreens.review(page, game);
				mc.setScreen(review);
				next();
			}
			case 1 -> {
				if (!reviewReady()) {
					return;
				}
				FirstImport.Preview p = review.preview();
				Map<String, FirstImport.Item> items = p.byId();
				check("source name from instance.cfg", p.source().equals(SOURCE), p.source());
				check("by names the loader", p.by().equals(SOURCE + " (Fabric)"), p.by());
				check("FOV read in degrees, here", items.containsKey("minecraft:fov") && items.get("minecraft:fov").here()
						&& items.get("minecraft:fov").local().value().same(Value.number(90)), items.get("minecraft:fov"));
				check("Jump read, in this game's Movement folder", items.containsKey("minecraft:key.jump")
						&& items.get("minecraft:key.jump").folders().equals(List.of(SettingTree.MINECRAFT, SettingTree.KEYS, "key.categories.movement")),
						items.get("minecraft:key.jump"));
				check("othermod's setting through the map in its jar, not here", items.containsKey("othermod:glow") && !items.get("othermod:glow").here(),
						items.get("othermod:glow"));
				check("othermod's binding, not here", items.containsKey("minecraft:key.othermod.boost") && !items.get("minecraft:key.othermod.boost").here(), "");
				check("gameplay value never read", !items.containsKey("othermod:power"), "");
				check("last server never read", items.keySet().stream().noneMatch(id -> id.toLowerCase(java.util.Locale.ROOT).contains("server")), "");
				check("GUI scale 9 is a misfit here (M9), unticked", items.containsKey("minecraft:guiScale") && items.get("minecraft:guiScale").misfit() != null
						&& !review.chosen().contains("minecraft:guiScale"), items.get("minecraft:guiScale"));
				check("everything else ticked at first", review.chosen().size() == p.count() - 1, review.chosen().size() + " of " + p.count());
				check("the tree lists Minecraft and Mods", review.tree() != null && review.tree().row(SettingTree.MINECRAFT) != null
						&& review.tree().row(SettingTree.MODS) != null, "");
				check("suggested name = the source's", nameOf(review).equals(SOURCE), nameOf(review));
				next();
			}
			case 2 -> {
				if (ticksInPhase < 10) {
					return;
				}
				shot(mc, "1-review");
				review.setTicked(List.of("minecraft:autoJump"), false);
				review.setName(FIRST);
				review.make();
				check("Make profile asks about using it here", mc.screen instanceof ConfirmScreen, mc.screen);
				next();
			}
			case 3 -> {
				if (ticksInPhase < 10) {
					return;
				}
				shot(mc, "2-use-here");
				press(mc.screen, Component.translatable("cakeconfighub.ui.join.notNow"));
				Profile made = SharedSettings.storage().read(FIRST);
				check("profile made", made != null, FIRST);
				if (made != null) {
					check("FOV in it", made.settings.containsKey("minecraft:fov") && made.settings.get("minecraft:fov").value().same(Value.number(90)), "");
					check("othermod's setting kept for instances that have it", made.settings.containsKey("othermod:glow"), "");
					check("unticked auto-jump left out", !made.settings.containsKey("minecraft:autoJump"), "");
					check("the misfit left out (unticked)", !made.settings.containsKey("minecraft:guiScale"), "");
					check("entries say where they came from", SOURCE.concat(" (Fabric)").equals(made.settings.get("minecraft:fov").by()), "");
				}
				check("Not now: sharing stays off here", !SharedSettings.enabled(), "");
				check("back on the page", mc.screen == page, mc.screen);
				check("the first profile is this PC's favorite", FIRST.equals(SharedSettings.device().favorite()), SharedSettings.device().favorite());
				check("making it marked the welcome done on this PC", io.github.harrythecake.cakeconfighub.shared.Welcome.DONE.equals(SharedSettings.device().welcome()),
						SharedSettings.device().welcome());
				review = ImportScreens.review(page, game);
				mc.setScreen(review);
				next();
			}
			case 4 -> {
				if (!reviewReady() || ticksInPhase < 5) {
					return;
				}
				check("a taken name isn't suggested", nameOf(review).equals(SOURCE), nameOf(review));
				review.make();
				press(mc.screen, Component.translatable("cakeconfighub.import.use.yes"));
				check("Use it here: joined", SharedSettings.enabled() && SharedSettings.state().profile.equals(SOURCE), SharedSettings.state().profile);
				check("FOV 90 arrived live", mc.options.fov().get() == 90, mc.options.fov().get());
				check("Jump = J arrived live", mc.options.keyJump.saveString().equals("key.keyboard.j"), mc.options.keyJump.saveString());
				check("a join backup was made", !SharedSettings.backups().list().isEmpty(), SharedSettings.backups().list().size());
				check("back on the page", mc.screen == page, mc.screen);
				next();
			}
			case 5 -> {
				if (ticksInPhase < 10) {
					return;
				}
				shot(mc, "3-joined");
				picker = new ImportScreens.PickScreen(page);
				mc.setScreen(picker);
				next();
			}
			case 6 -> {
				PreviousSessions.Ranking r = picker.ranking();
				if (r == null) {
					if (ticksInPhase > 1200) {
						check("the search finished within 60 s", false, "");
						throw new AssertionError("no ranking");
					}
					return;
				}
				check("the picker lists this instance", r.entries().stream().anyMatch(e -> e.candidate().current()), r.entries().size() + " folder(s)");
				long rows = picker.children().stream().filter(c -> c instanceof Button).count() - 2;  // less Back and Browse…
				check("a row per folder (as many as fit)", rows > 0, rows);
				next();
			}
			case 7 -> {
				if (ticksInPhase < 10) {
					return;
				}
				shot(mc, "4-picker");
				// Browse for another folder…: the made-up launcher folder holds one instance, so its review opens
				picker.browse(game.getParent().getParent().getParent());
				next();
			}
			case 8 -> {
				if (!(mc.screen instanceof ImportScreens.ReviewScreen r)) {
					if (ticksInPhase > 600) {
						check("Browse… opened the one instance's review", false, mc.screen);
						throw new AssertionError("no review");
					}
					return;
				}
				check("Browse… found the one instance and opened its review", picker.ranking() != null && picker.ranking().entries().size() == 1,
						picker.ranking() == null ? "-" : picker.ranking().entries().size());
				r.onClose();
				check("its Back comes back to the picker", mc.screen == picker, mc.screen);
				Path empty = SharedSettings.cakeFolder().root().resolve("import-empty");
				Files.createDirectories(empty);
				picker.browse(empty);
				next();
			}
			case 9 -> {
				if (picker.ranking() == null) {
					if (ticksInPhase > 600) {
						check("Browse… of an empty folder finished", false, "");
						throw new AssertionError("no ranking");
					}
					return;
				}
				if (ticksInPhase < 10) {
					return;
				}
				check("Browse… of a folder without a game lists nothing", picker.ranking().entries().isEmpty() && mc.screen == picker,
						picker.ranking().entries().size());
				shot(mc, "5-browse-none");
				next();
			}
			case 10 -> {
				review = ImportScreens.review(page, game);
				mc.setScreen(review);
				review.onClose();
				check("Back stops the read", review.progress().cancelled(), review.progress().stage());
				check("the source instance is unchanged", before.equals(snapshot(game.getParent())), "");
				SharedSettings.leave();
				finish(mc);
			}
			default -> finish(mc);
		}
	}

	private static String nameOf(ImportScreens.ReviewScreen r) {
		for (GuiEventListener l : r.children()) {
			if (l instanceof net.minecraft.client.gui.components.EditBox b) {
				return b.getValue();
			}
		}
		return "";
	}

	private static void press(Screen s, Component label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof Button b && b.getMessage().getString().equals(label.getString())) {
				b.onPress();
				return;
			}
		}
		throw new AssertionError("no button " + label.getString() + " on " + s);
	}

	/** The made-up instance: Prism-style, its game folder returned. */
	private static Path makeSource(Path root) throws IOException {
		Path instance = root.resolve("instances/import-test");
		Path g = instance.resolve(".minecraft");
		Files.createDirectories(g.resolve("mods"));
		Files.createDirectories(g.resolve("config"));
		Files.writeString(instance.resolve("instance.cfg"), "InstanceType=OneSix\nname=" + SOURCE + "\n", StandardCharsets.UTF_8);
		Files.writeString(g.resolve("options.txt"), "version:3700\nfov:0.5\nautoJump:false\nguiScale:9\nlastServer:play.example.net\n"
				+ "key_key.jump:key.keyboard.j\nkey_key.othermod.boost:key.keyboard.b\n", StandardCharsets.UTF_8);
		Files.writeString(g.resolve("config/othermod.json"), "{ \"glow\": true, \"power\": 7 }", StandardCharsets.UTF_8);
		try (OutputStream out = Files.newOutputStream(g.resolve("mods/othermod-1.0.0.jar")); ZipOutputStream zip = new ZipOutputStream(out)) {
			entry(zip, "fabric.mod.json", "{ \"schemaVersion\": 1, \"id\": \"othermod\", \"version\": \"1.0.0\" }");
			entry(zip, "assets/othermod/configmaps/othermod.json5", """
					{ format: 1, mod: "othermod", title: "Other Mod", file: "config/othermod.json", type: "json",
					  options: [ { key: "glow", type: "bool", label: "Glow" }, { key: "power", type: "int", gameplay: true } ] }
					""");
		}
		return g;
	}

	private static void entry(ZipOutputStream zip, String name, String text) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(text.getBytes(StandardCharsets.UTF_8));
		zip.closeEntry();
	}

	private static Map<String, String> snapshot(Path dir) throws IOException {
		Map<String, String> out = new TreeMap<>();
		try (Stream<Path> s = Files.walk(dir)) {
			for (Path p : s.filter(Files::isRegularFile).toList()) {
				out.put(dir.relativize(p).toString(), java.util.Arrays.hashCode(Files.readAllBytes(p)) + "@" + Files.getLastModifiedTime(p));
			}
		}
		return out;
	}

	private static void finish(Minecraft mc) {
		finished = true;
		mc.setScreen(new TitleScreen());
		if (failures == 0) {
			CakeConfighub.LOGGER.info("CakeConfighub import self-test: all PASS");
		} else {
			CakeConfighub.LOGGER.error("CakeConfighub import self-test: {} FAIL", failures);
		}
		CakeConfighub.LOGGER.info("CakeConfighub import self-test done");
	}
}
