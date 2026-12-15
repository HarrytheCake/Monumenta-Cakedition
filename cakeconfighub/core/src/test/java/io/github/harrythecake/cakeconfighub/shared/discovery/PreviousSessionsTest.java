package io.github.harrythecake.cakeconfighub.shared.discovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static io.github.harrythecake.cakeconfighub.shared.discovery.LauncherDiscovery.Layout.*;
import static io.github.harrythecake.cakeconfighub.shared.discovery.PreviousSessions.Decision.*;
import static io.github.harrythecake.cakeconfighub.shared.discovery.PreviousSessions.Source.*;
import static org.junit.jupiter.api.Assertions.*;

class PreviousSessionsTest {
	private static final Instant START = Instant.parse("2025-03-10T12:00:00Z");
	private static final Instant LAST = Instant.parse("2025-03-09T23:30:00Z");
	@TempDir Path root;

	private Path file(String name, String text, Instant time) throws IOException {
		Path file = root.resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
		return Files.setLastModifiedTime(file, FileTime.from(time));
	}

	private LauncherDiscovery.Candidate game(String name, LauncherDiscovery.Layout layout) throws IOException {
		Path path = Files.createDirectories(root.resolve(name));
		return new LauncherDiscovery.Candidate(new GameDirectory(path, Files.isRegularFile(path.resolve("options.txt"))), layout, false);
	}

	private PreviousSessions.Ranking rank(String current, LauncherDiscovery.Candidate... games) {
		var found = new LauncherDiscovery.Result(List.of(games), false, Map.of());
		return PreviousSessions.rank(found, root.resolve(current), null, START, ZoneOffset.UTC);
	}

	private void winner(PreviousSessions.Ranking ranking, String name, PreviousSessions.Source source, Instant from) {
		assertEquals(RECOMMENDED, ranking.decision());
		var entry = ranking.recommendation().orElseThrow();
		assertEquals(root.resolve(name), entry.candidate().game().path());
		var evidence = entry.evidence().orElseThrow();
		assertEquals(source, evidence.source());
		assertEquals(from, evidence.from());
	}

	@Test void newCurrentLaunchNeverWinsOnLauncherOrActiveLogEvenWhenBrowsedManually() throws IOException {
		file("Fresh/instance.cfg", "lastLaunchTime=" + START.minusSeconds(10).toEpochMilli(), START);
		file("Fresh/.minecraft/logs/latest.log", "active", START.minusSeconds(1));
		file("Fresh/.minecraft/options.txt", "fov:0", START.plusSeconds(1));
		file("Old/logs/latest.log", "previous", LAST);
		var result = rank("Fresh/.minecraft", game("Fresh/.minecraft", PRISM), game("Old", MODRINTH));
		winner(result, "Old", GAME_LOG, LAST);
		assertTrue(result.entries().get(1).candidate().current());
		assertTrue(result.entries().get(1).evidence().isEmpty());
	}

	@Test void runningInstanceCanWinOnPriorCakeActivity() throws IOException {
		file("Active/config/cakeconfighub/shared-log.txt", "previous sync", LAST);
		file("Other/logs/latest.log", "earlier", LAST.minusSeconds(2700));
		var result = rank("Active", game("Other", UNKNOWN), game("Active", UNKNOWN));
		winner(result, "Active", CAKE_ACTIVITY, LAST);
		assertTrue(result.recommendation().orElseThrow().candidate().current());
	}

	@Test void restartSameDayKeepsEarlierSessionButNotOwnMidnightRollover() throws IOException {
		file("Active/logs/2025-03-10-1.log.gz", "earlier today, rotated at this start", START.plusSeconds(5));
		file("Old/logs/latest.log", "previous", LAST);
		var result = rank("Active", game("Active", UNKNOWN), game("Old", UNKNOWN));
		winner(result, "Active", ARCHIVE_DAY, Instant.parse("2025-03-10T00:00:00Z"));
		assertEquals(START.minusNanos(1), result.entries().get(0).evidence().orElseThrow().through());
		file("Active/logs/2025-03-10-1.log.gz", "this session, rolled at midnight", Instant.parse("2025-03-11T00:00:01Z"));
		winner(rank("Active", game("Active", UNKNOWN), game("Old", UNKNOWN)), "Old", GAME_LOG, LAST);
	}

	@Test void rotatedYesterdayCanWinButNeverUsesCompressionTime() throws IOException {
		file("Active/logs/2025-03-09-2.log.gz", "not a readable archive", START.plusSeconds(5));
		file("Old/logs/latest.log", "previous", LAST.minusSeconds(86400));
		var result = rank("Active", game("Active", UNKNOWN), game("Old", UNKNOWN));
		winner(result, "Active", ARCHIVE_DAY, Instant.parse("2025-03-09T00:00:00Z"));
		assertEquals(Instant.parse("2025-03-09T23:59:59.999999999Z"), result.entries().get(0).evidence().orElseThrow().through());
	}

	@Test void overlappingDateOnlyEvidencePreventsGuessEvenBelowTwoExactEntries() throws IOException {
		file("A/logs/2025-03-09-1.log.gz", "previous", START);
		file("B/logs/latest.log", "previous", LAST);
		file("C/logs/latest.log", "previous", LAST.minusSeconds(120));
		var result = rank("A", game("A", UNKNOWN), game("B", UNKNOWN), game("C", UNKNOWN));
		assertEquals(AMBIGUOUS, result.decision());
		assertTrue(result.recommendation().isEmpty());
	}

	@Test void archiveUsesLocalCalendarIncludingShortDstDay() throws IOException {
		file("A/logs/2025-03-09-1.log.gz", "activity", START);
		var found = new LauncherDiscovery.Result(List.of(game("A", UNKNOWN)), false, Map.of());
		var result = PreviousSessions.rank(found, root.resolve("A"), null, START, ZoneId.of("America/New_York"));
		winner(result, "A", ARCHIVE_DAY, Instant.parse("2025-03-09T05:00:00Z"));
		assertEquals(Instant.parse("2025-03-10T03:59:59.999999999Z"), result.entries().get(0).evidence().orElseThrow().through());
	}

	@Test void initialOptionsAndConfigAreHintsNotPlayHistory() throws IOException {
		file("A/options.txt", "rewritten", START.plusSeconds(3));
		file("B/config/cakeconfighub/shared.json5", "{}", START.minusSeconds(10));
		var found = new LauncherDiscovery.Result(List.of(game("A", UNKNOWN), game("B", UNKNOWN)), false, Map.of());
		var result = PreviousSessions.rank(found, root.resolve("A"), LAST, START, ZoneOffset.UTC);
		assertEquals(NO_SESSION, result.decision());
		assertEquals(CONFIG, result.entries().get(0).evidence().orElseThrow().source());
		assertEquals(OPTIONS, result.entries().get(1).evidence().orElseThrow().source());
		assertEquals(LAST, result.entries().get(1).evidence().orElseThrow().from());
		assertTrue(result.recommendation().isEmpty());
	}

	@Test void newerOptionsCannotDisplaceARealSession() throws IOException {
		file("Copied/options.txt", "copied", START.minusSeconds(120));
		file("Older/logs/latest.log", "session", LAST);
		winner(rank("New", game("Copied", UNKNOWN), game("Older", UNKNOWN)), "Older", GAME_LOG, LAST);
	}

	@Test void nearTiesDoNotRecommendABestGuess() throws IOException {
		file("A/logs/latest.log", "one", LAST);
		file("B/logs/latest.log", "two", LAST.minusSeconds(60));
		assertEquals(AMBIGUOUS, rank("New", game("B", UNKNOWN), game("A", UNKNOWN)).decision());
		file("B/logs/latest.log", "two", LAST.minusSeconds(61));
		winner(rank("New", game("B", UNKNOWN), game("A", UNKNOWN)), "A", GAME_LOG, LAST);
	}

	@Test void incompleteDiscoveryKeepsCandidatesButWithholdsSuggestion() throws IOException {
		file("A/logs/latest.log", "activity", LAST);
		var found = new LauncherDiscovery.Result(List.of(game("A", UNKNOWN)), true, Map.of());
		var result = PreviousSessions.rank(found, root.resolve("New"), null, START, ZoneOffset.UTC);
		assertEquals(INCOMPLETE, result.decision());
		assertEquals(1, result.entries().size());
		assertTrue(result.recommendation().isEmpty());
	}

	@Test void futureInvalidEmptyAndCurrentSessionEvidenceIsIgnored() throws IOException {
		file("A/logs/latest.log", "current", START);
		file("A/logs/2025-03-10-1.log.gz", "new rotation", START.plusSeconds(500));
		file("A/logs/2025-03-11-1.log.gz", "future", LAST);
		file("A/logs/2025-02-30-1.log.gz", "bad day", LAST);
		file("A/logs/2025-03-09-1.log.gz", "", LAST);
		file("A/instance.json", "{launcher:{lastPlayed:0}}", LAST);
		file("B/minecraftinstance.json", "{lastPlayed:'2030-01-01T12:00:00Z'}", LAST);
		assertEquals(NO_SESSION, rank("New", game("A", ATLAUNCHER), game("B", CURSEFORGE)).decision());
	}

	@Test void prismAndMultiMcReadLaunchMillisRatherThanSettingsMtime() throws IOException {
		file("Pack/instance.cfg", "[General]\nlastLaunchTime=" + LAST.toEpochMilli() + "\r\n", START);
		for (var type : List.of(PRISM, MULTIMC)) winner(rank("New", game("Pack/.minecraft", type)), "Pack/.minecraft", LAUNCHER, LAST);
	}

	@Test void officialProfilesKeepNewestEarlierDatePerDirectory() throws IOException {
		var loc = LauncherLocations.of("Windows 11", root, Map.of("APPDATA", root.toString()));
		file(".minecraft/options.txt", "fov:0", LAST);
		Files.createDirectory(loc.vanilla().resolve("logs"));
		file(".minecraft/launcher_profiles.json", """
				{profiles:{first:{lastUsed:'2025-03-08T10:00:00Z'},second:{lastUsed:'2025-03-09T23:30:00Z'},
				future:{lastUsed:'2999-03-09T23:30:00Z'},broken:{lastUsed:'not a timestamp'}}}
				""", LAST);
		Path active = Files.createDirectory(root.resolve("New"));
		var found = LauncherDiscovery.discover(active, loc);
		winner(PreviousSessions.rank(found, active, null, START, ZoneOffset.UTC), ".minecraft", LAUNCHER, LAST);
	}

	@Test void launcherSpecificJsonTimesAndBrokenFileFallback() throws IOException {
		file("A/instance.json", "{launcher:{lastPlayed:" + LAST.toEpochMilli() + "}}", START);
		file("B/minecraftinstance.json", "{lastPlayed:'2025-03-09T23:30:00Z'}", START);
		file("C/instance.json", "{last_played:'2025-03-09T23:30:00Z'}", START);
		winner(rank("New", game("A", ATLAUNCHER)), "A", LAUNCHER, LAST);
		winner(rank("New", game("B", CURSEFORGE)), "B", LAUNCHER, LAST);
		winner(rank("New", game("C/instance", GDLAUNCHER)), "C/instance", LAUNCHER, LAST);
		file("A/instance.json", "{broken", START);
		file("A/logs/latest.log", "activity", LAST);
		winner(rank("New", game("A", ATLAUNCHER)), "A", GAME_LOG, LAST);
	}

	@Test void aLongPlayedInstanceWithHundredsOfLogArchivesStillGetsARecommendation() throws IOException {
		// M9: Minecraft keeps every archive; the author's busiest instances hold 553-694 (the old cap of 512 made them INCOMPLETE)
		Instant day = Instant.parse("2023-01-01T12:00:00Z");
		for (int i = 0; i < 700; i++) {
			Instant d = day.plusSeconds(86_400L * (i / 3));
			String date = d.toString().substring(0, 10);
			file("Busy/logs/" + date + "-" + (i % 3 + 1) + ".log.gz", "old", d);
		}
		file("Other/logs/latest.log", "previous", LAST);
		var result = rank("Busy", game("Busy", PRISM), game("Other", PRISM));
		winner(result, "Other", GAME_LOG, LAST);
		assertTrue(700 < PreviousSessions.LOGS_PER_FOLDER);
	}
}
