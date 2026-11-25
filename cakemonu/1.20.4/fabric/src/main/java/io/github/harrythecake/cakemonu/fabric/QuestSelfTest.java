package io.github.harrythecake.cakemonu.fabric;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.platform.Services;
import io.github.harrythecake.cakemonu.quest.AdvancementDump;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import io.github.harrythecake.cakemonu.quest.Quests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;

/**
 * Dev-client self-test of the quest helper ({@code -Dcakemonu.selftest=quests}, in a world): runs
 * {@code /cakemonu advancements} through the client dispatcher and checks the file. Ends with the log line
 * "cakemonu quest self-test done: PASS|FAIL".
 */
final class QuestSelfTest {
	static final boolean ENABLED = "quests".equals(System.getProperty("cakemonu.selftest"));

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
			finish();
		}
	}

	private static void run(Minecraft mc) throws Exception {
		switch (step) {
			case 0 -> {
				if (ticks < 60) {
					return;
				}
				Path folder = Services.PLATFORM.gameDir().resolve(CakeMonu.MOD_ID);
				List<Path> before = dumps(folder);
				check(ClientCommands.run(CakeMonu.MOD_ID, "cakemonu advancements"), "/cakemonu advancements ran on the client");
				List<Path> after = dumps(folder);
				after.removeAll(before);
				check(after.size() == 1, "one new advancement file (" + after + ")");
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
				finish();
			}
			default -> {
			}
		}
	}

	private static List<Path> dumps(Path folder) throws IOException {
		return files(folder, "advancements-");
	}

	private static List<Path> files(Path folder, String prefix) throws IOException {
		if (!Files.isDirectory(folder)) {
			return new ArrayList<>();
		}
		try (Stream<Path> s = Files.list(folder)) {
			return new ArrayList<>(s.filter(p -> p.getFileName().toString().startsWith(prefix)).toList());
		}
	}

	private static void finish() {
		step = -1;
		CakeMonu.LOG.info("cakemonu quest self-test done: {}{}", failures.isEmpty() ? "PASS" : "FAIL ", failures.isEmpty() ? "" : failures);
	}

	private static void check(boolean ok, String what) {
		CakeMonu.LOG.info("cakemonu quest self-test: {} {}", ok ? "ok  " : "FAIL", what);
		if (!ok) {
			failures.add(what);
		}
	}
}
