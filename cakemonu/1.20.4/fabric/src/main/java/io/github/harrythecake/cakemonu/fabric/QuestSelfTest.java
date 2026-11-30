package io.github.harrythecake.cakemonu.fabric;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.CakeMonuPlugin;
import io.github.harrythecake.cakemonu.CakeUIBridge;
import io.github.harrythecake.cakemonu.platform.Services;
import io.github.harrythecake.cakemonu.quest.AdvancementDump;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import io.github.harrythecake.cakemonu.quest.Bridges;
import io.github.harrythecake.cakemonu.quest.Quest;
import io.github.harrythecake.cakemonu.quest.QuestActions;
import io.github.harrythecake.cakemonu.quest.QuestFlow;
import io.github.harrythecake.cakemonu.quest.QuestFlowScreen;
import io.github.harrythecake.cakemonu.quest.QuestHud;
import io.github.harrythecake.cakemonu.quest.QuestListScreen;
import io.github.harrythecake.cakemonu.quest.QuestStatus;
import io.github.harrythecake.cakemonu.quest.QuestTracker;
import io.github.harrythecake.cakemonu.quest.Quests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Dev-client self-test of the quest helper ({@code -Dcakemonu.selftest=quests -Dcakemonu.quests.anyWorld=true}, in a
 * world; CakeBook 0.2.0+, CakeMap 0.2.0+, CakeWiki and CakeUI in {@code 1.20.4/fabric/run/mods} for the bridges):
 * {@code /cakemonu advancements} and {@code quests match} through the client dispatcher, statuses from made-up
 * advancements, the CakeBook quest book (page + a link action), the HUD tracker (+ moved like CakeUI's editor),
 * CakeMap tracking, the wiki page in CakeWiki, the fallback list screen. Screenshots {@code cakemonu-quests-*.png}.
 * Ends with the log line "cakemonu quest self-test done: PASS|FAIL"; puts the tracker and statuses back.
 */
final class QuestSelfTest {
	static final boolean ENABLED = "quests".equals(System.getProperty("cakemonu.selftest"));
	private static final String CREW = "a-crew-to-remember";

	private static int ticks;
	private static int step;
	private static final List<String> failures = new ArrayList<>();

	private QuestSelfTest() {
	}

	static void tick(Minecraft mc) {
		if (step < 0 || mc.player == null || mc.level == null) {
			return;
		}
		ticks++;
		try {
			run(mc);
		} catch (Exception | LinkageError e) {
			CakeMonu.LOG.error("cakemonu quest self-test crashed", e);
			failures.add("crashed: " + e);
			finish(mc);
		}
	}

	private static void run(Minecraft mc) throws Exception {
		Quest crew = Quests.data().get(CREW);
		switch (step) {
			case 0 -> {
				if (ticks < 60) {
					return;
				}
				Path folder = Services.PLATFORM.gameDir().resolve(CakeMonu.MOD_ID);
				List<Path> before = files(folder, "advancements-");
				List<Path> autoBefore = files(folder, "quest-matches-");
				check(ClientCommands.run(CakeMonu.MOD_ID, "cakemonu advancements"), "/cakemonu advancements ran on the client");
				List<Path> after = files(folder, "advancements-");
				after.removeAll(before);
				check(after.size() == 1, "one new advancement file (" + after + ")");
				List<Path> auto = files(folder, "quest-matches-");
				auto.removeAll(autoBefore);
				check(auto.size() == 1, "/cakemonu advancements also wrote the match suggestions (" + auto + ")");
				Thread.sleep(1100); // the suggestion file name has seconds: quests match below must make a new one
				if (after.size() == 1) {
					List<AdvancementInfo> list = AdvancementDump.read(after.get(0));
					check(!list.isEmpty(), "the file lists advancements (" + list.size() + ", "
							+ list.stream().filter(AdvancementInfo::done).count() + " done)");
					List<Path> matchesBefore = files(folder, "quest-matches-");
					check(ClientCommands.run(CakeMonu.MOD_ID, "cakemonu quests match " + after.get(0).getFileName()), "/cakemonu quests match ran");
					List<Path> matches = files(folder, "quest-matches-");
					matches.removeAll(matchesBefore);
					check(matches.size() == 1 && Files.readString(matches.get(0)).contains("\"unmatchedQuests\""), "match suggestions written " + matches);
				}
				check(Quests.data().size() >= 150, "quest list loaded (" + Quests.data().size() + ")");
				check(crew != null, "A Crew to Remember is in the list");
				// made-up advancements, titled like three quests (the titles are the wiki's public quest names)
				Quests.useTestAdvancements(List.of(
						adv("test:quests/crew", "A Crew to Remember", true),
						adv("test:quests/mage", "Mage's Legacy", true),
						adv("test:quests/staff", "The Staff", false),
						adv("test:other/fishing", "Made-up Fishing", false)));
				check(Quests.status(CREW) == QuestStatus.DONE, "crew done");
				check(Quests.status("the-staff") == QuestStatus.AVAILABLE, "the staff available (" + Quests.status("the-staff") + ")");
				check(Quests.status("the-staff-2") == QuestStatus.LOCKED, "the staff? locked (" + Quests.status("the-staff-2") + ")");
				check(Bridges.mapAvailable(), "CakeMap's track API found");
				check(Bridges.wikiAvailable(), "CakeWiki installed");
				check(Bridges.hudAvailable(), "CakeUI installed");
				QuestActions.stopAll();
				QuestActions.openQuests(crew);
				next();
			}
			case 1 -> {
				if (ticks == 20) {
					shot(mc, "flow");
				}
				if (ticks < 30) {
					return;
				}
				QuestFlowScreen flow = mc.screen instanceof QuestFlowScreen f ? f : null;
				check(flow != null, "quest flowchart open (" + (mc.screen == null ? null : mc.screen.getClass().getName()) + ")");
				if (flow == null) {
					finish(mc);
					return;
				}
				check(flow.chosen() == crew && flow.shownGraph().indexOf(CREW) >= 0, "opened at the quest, in tab " + flow.view());
				// a click on another quest's box, as a player would: it becomes the chosen one
				check(flow.clickNode("the-staff-2") || flow.clickNode("the-staff"), "a click on a box chooses that quest");
				QuestActions.handle("hud/" + CREW); // what "Track in HUD" runs
				check(CREW.equals(QuestActions.tracker().quest()) && QuestActions.tracker().step() == -1, "tracker follows the giver");
				next();
			}
			case 2 -> {
				if (ticks == 20) {
					shot(mc, "flow-chosen");
				}
				if (ticks == 25 && mc.screen instanceof QuestFlowScreen f) {
					f.showView("King's Valley");
				}
				if (ticks == 40) {
					shot(mc, "flow-valley");
				}
				if (ticks == 45 && mc.screen instanceof QuestFlowScreen f) {
					f.showView(QuestFlow.MAIN);
				}
				if (ticks == 60) {
					shot(mc, "flow-main");
				}
				if (ticks < 65) {
					return;
				}
				check(mc.screen instanceof QuestFlowScreen f && f.view().equals(QuestFlow.MAIN), "tabs switch");
				mc.setScreen(null);
				next();
			}
			case 3 -> {
				if (ticks == 20) {
					shot(mc, "hud");
				}
				if (ticks < 30) {
					return;
				}
				QuestHud.State s = QuestHud.state();
				check(s != null && s.sameWorld() && s.distance() > 0 && s.arrow() >= 0, "HUD tracker shows distance and arrow ("
						+ (s == null ? null : s.distance() + " m, arrow " + s.arrow()) + ")");
				int sw = mc.getWindow().getGuiScaledWidth();
				int sh = mc.getWindow().getGuiScaledHeight();
				double[] box = QuestHud.box(sw, sh);
				check(box != null && box[0] + box[2] > sw - 10 && box[1] >= 50, "default place top right under the effects ("
						+ (box == null ? null : box[0] + "," + box[1]) + ")");
				if (CakeUIBridge.editorAvailable()) {
					double[] moved = CakeMonuPlugin.testMoveTracker(10, sh - 80, sw, sh);
					QuestTracker saved = QuestTracker.read(QuestActions.trackerFile());
					check(moved != null && Math.abs(moved[0] - 10) < 1 && saved.place().anchorX() == 0 && saved.place().anchorY() == 1,
							"HUD editor movable moved and saved the tracker (" + saved.place() + ")");
				}
				// CakeMap: single player has none of Monumenta's built-in waypoints, so a temporary one is tracked
				check("temporary".equals(Bridges.mapTrack("minecraft:overworld", 10, 70, 10, "Made-up place", crew.cakemapId())),
						"CakeMap tracked a temporary waypoint");
				QuestActions.track(crew, -1);
				check(QuestActions.openWiki(crew), (ClientCommands.registered("cakewiki") ? "/cakewiki page" : "/wiki (CakeWiki 0.3.0 or older)") + " ran on the client");
				next();
			}
			case 4 -> {
				if (ticks == 25) {
					shot(mc, "wiki");
				}
				if (ticks < 30) {
					return;
				}
				check(mc.screen != null && mc.screen.getClass().getSimpleName().equals("WikiScreen"), "CakeWiki open ("
						+ (mc.screen == null ? null : mc.screen.getClass().getName()) + ")");
				mc.setScreen(new QuestListScreen(null, crew));
				next();
			}
			case 5 -> {
				if (ticks == 20) {
					shot(mc, "list");
				}
				if (ticks < 30) {
					return;
				}
				check(mc.screen instanceof QuestListScreen, "quest list screen open");
				mc.setScreen(null);
				check(QuestActions.anythingTracked(), "something tracked before Stop all");
				QuestActions.stopAll(); // what "Stop all tracking" runs
				next();
			}
			case 6 -> {
				if (ticks < 5) {
					return;
				}
				check(QuestHud.state() == null, "Stop all: HUD tracker stopped");
				check(!QuestActions.anythingTracked() && !Bridges.mapUntrack(), "Stop all: nothing of the quests left on CakeMap");
				finish(mc);
			}
			default -> {
			}
		}
	}

	private static String lang(Minecraft mc) {
		return mc.getLanguageManager().getSelected();
	}

	private static AdvancementInfo adv(String id, String title, boolean done) {
		return new AdvancementInfo(id, title, "", null, done, done ? 1 : 0, 1, false, "task");
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "cakemonu-quests-" + name + ".png", mc.getMainRenderTarget(), m -> {
		});
	}

	private static List<Path> files(Path folder, String prefix) throws IOException {
		if (!Files.isDirectory(folder)) {
			return new ArrayList<>();
		}
		try (Stream<Path> s = Files.list(folder)) {
			return new ArrayList<>(s.filter(p -> p.getFileName().toString().startsWith(prefix)).toList());
		}
	}

	private static void finish(Minecraft mc) {
		try {
			Quests.useTestAdvancements(null);
			Files.deleteIfExists(QuestActions.trackerFile());
			QuestActions.loadTracker();
		} catch (IOException | RuntimeException e) {
			failures.add("clean-up: " + e);
		}
		step = -1;
		CakeMonu.LOG.info("cakemonu quest self-test done: {}{}", failures.isEmpty() ? "PASS" : "FAIL ", failures.isEmpty() ? "" : failures);
	}

	private static void next() {
		step++;
		ticks = 0;
	}

	private static void check(boolean ok, String what) {
		CakeMonu.LOG.info("cakemonu quest self-test: {} {}", ok ? "ok  " : "FAIL", what);
		if (!ok) {
			failures.add(what);
		}
	}
}
