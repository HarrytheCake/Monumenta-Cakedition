package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Read-only ranking for the import picker. No log contents, no startup scan and no new play-history file. */
public final class PreviousSessions {
	static final Instant START = Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime());
	private static final Instant EARLIEST = Instant.parse("2009-05-01T00:00:00Z");
	private static final Pattern ARCHIVE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})-\\d+\\.log(?:\\.gz)?");
	private static final int TIE_SECONDS = 60;

	public enum Source { CAKE_ACTIVITY, LAUNCHER, GAME_LOG, ARCHIVE_DAY, OPTIONS, CONFIG }
	public enum Decision { RECOMMENDED, NO_SESSION, AMBIGUOUS, INCOMPLETE }

	/** An archive gives a local calendar day, never a precise play time. Other observations are points. */
	public record Evidence(Source source, Instant from, Instant through) {
		public boolean session() { return source != Source.OPTIONS && source != Source.CONFIG; }
	}
	public record Entry(LauncherDiscovery.Candidate candidate, Optional<Evidence> evidence) {}
	public record Ranking(List<Entry> entries, Decision decision) {
		public Optional<Entry> recommendation() {
			return decision == Decision.RECOMMENDED ? Optional.of(entries.get(0)) : Optional.empty();
		}
	}

	private final Instant start;
	private final ZoneId zone;
	private final LauncherTimes launcher = new LauncherTimes();
	/**
	 * Log folder entries listed per folder and in all (names only; a time is read only for an archive's name). Minecraft
	 * never deletes old archives: a pack played daily for two years holds 700+ (M9, 2026-12-16: three local instances
	 * had 553–694, and the old 512 per folder made every ranking from them INCOMPLETE, so it never recommended).
	 */
	static final int LOGS_PER_FOLDER = 4096, LOGS_IN_ALL = 32768;
	private int remainingLogs = LOGS_IN_ALL;
	private boolean incomplete;

	private PreviousSessions(Instant start, ZoneId zone) {
		this.start = start;
		this.zone = zone;
	}

	/** Run on the discovery worker. A manually browsed game can also be the running instance. */
	public static Ranking rank(LauncherDiscovery.Result result) {
		return rank(result, Services.PLATFORM.gameDir(), SharedSettings.optionsTimeAtStart(), START, ZoneId.systemDefault());
	}

	static Ranking rank(LauncherDiscovery.Result result, Path running, Instant initialOptions, Instant start, ZoneId zone) {
		PreviousSessions scan = new PreviousSessions(start, zone);
		Path current = running.toAbsolutePath().normalize();
		List<Entry> entries = new ArrayList<>();
		for (var candidate : result.candidates()) {
			Path path = candidate.game().path();
			if (!candidate.current() && path.equals(current)) {
				candidate = new LauncherDiscovery.Candidate(candidate.game(), candidate.layout(), true);
			}
			Evidence evidence = scan.inspect(candidate, result.officialLastUsed().get(path), initialOptions);
			entries.add(new Entry(candidate, Optional.ofNullable(evidence)));
		}
		entries.sort(Comparator.comparing((Entry e) -> e.evidence().map(Evidence::session).orElse(false)).reversed()
				.thenComparing(e -> e.evidence().map(Evidence::from).orElse(Instant.MIN), Comparator.reverseOrder())
				.thenComparing(e -> e.candidate().game().path()));
		boolean partial = result.incomplete() || scan.incomplete || scan.launcher.truncated();
		return new Ranking(List.copyOf(entries), partial ? Decision.INCOMPLETE : decide(entries));
	}

	private static Decision decide(List<Entry> entries) {
		if (entries.isEmpty() || !entries.get(0).evidence().map(Evidence::session).orElse(false)) return Decision.NO_SESSION;
		Instant first = entries.get(0).evidence().orElseThrow().from();
		// Check all ranges: a date-only entry can sort below several exact observations on that day.
		for (int i = 1; i < entries.size(); i++) {
			Evidence other = entries.get(i).evidence().orElse(null);
			if (other == null || !other.session()) break;
			if (!other.through().plusSeconds(TIE_SECONDS).isBefore(first)) return Decision.AMBIGUOUS;
		}
		return Decision.RECOMMENDED;
	}

	private Evidence inspect(LauncherDiscovery.Candidate candidate, Instant official, Instant initialOptions) {
		Path game = candidate.game().path();
		if (!LauncherDiscovery.safeDirectory(game)) return null;
		Path config = game.resolve("config");
		boolean hasConfig = GameDirectory.directory(config);
		Path cake = config.resolve("cakeconfighub");
		boolean hasCake = hasConfig && GameDirectory.directory(cake);
		Evidence best = hasCake ? point(Source.CAKE_ACTIVITY, modified(cake.resolve("shared-log.txt"))) : null;
		// Launchers can write their stamp BEFORE the JVM exists, so a cutoff alone cannot disqualify this launch.
		if (!candidate.current()) {
			best = newer(best, point(Source.LAUNCHER, official));
			best = newer(best, point(Source.LAUNCHER, launcher.read(candidate)));
		}
		Path logs = game.resolve("logs");
		if (GameDirectory.directory(logs)) {
			Evidence latest = candidate.current() ? null : point(Source.GAME_LOG, modified(logs.resolve("latest.log")));
			best = newer(best, latest != null ? latest : archive(logs, candidate.current()));
		}
		if (best != null) return best;
		// A copied pack or a launcher can write these without ever starting Minecraft. Sort only, never recommend.
		Instant options = candidate.current() && initialOptions != null ? initialOptions : modified(game.resolve("options.txt"));
		Evidence weak = point(Source.OPTIONS, options);
		if (weak == null && hasCake) weak = point(Source.CONFIG, modified(cake.resolve("shared.json5")));
		return weak;
	}

	private Evidence archive(Path logs, boolean running) {
		LocalDate today = start.atZone(zone).toLocalDate();
		Instant midnight = today.plusDays(1).atStartOfDay(zone).toInstant();
		LocalDate[] last = {null};
		if (!InstanceDiscovery.visit(logs, Math.min(LOGS_PER_FOLDER, remainingLogs), file -> {
			remainingLogs--;
			var match = ARCHIVE.matcher(file.getFileName().toString());
			if (!match.matches()) return;
			try {
				LocalDate day = LocalDate.parse(match.group(1));
				if (day.isAfter(today) || day.getYear() < 2009 || (last[0] != null && !day.isAfter(last[0]))) return;
				// Log4j names a startup rotation after the old log's day, so compression time never dates the session.
				// Today's archive in the running game: written before midnight = an earlier session rotated at this
				// start; written later = this session's own midnight rollover. Elsewhere it may come from a later launch.
				Instant written = modified(file);
				boolean earlier = running ? written != null && written.isBefore(midnight) : prior(written);
				if (written != null && (!day.equals(today) || earlier)) last[0] = day;
			} catch (DateTimeException invalid) {
				// Not a calendar date.
			}
		})) incomplete = true;
		if (last[0] == null) return null;
		Instant from = last[0].atStartOfDay(zone).toInstant();
		if (!prior(from)) return null;
		Instant end = last[0].plusDays(1).atStartOfDay(zone).toInstant();
		return new Evidence(Source.ARCHIVE_DAY, from, (end.isAfter(start) ? start : end).minusNanos(1));
	}

	private static Evidence newer(Evidence a, Evidence b) {
		return a == null || b != null && b.from().isAfter(a.from()) ? b : a;
	}

	private boolean prior(Instant time) {
		return time != null && !time.isBefore(EARLIEST) && time.isBefore(start);
	}

	private Evidence point(Source source, Instant time) {
		return prior(time) ? new Evidence(source, time, time) : null;
	}

	private static Instant modified(Path file) {
		try {
			BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			return attrs.isRegularFile() && attrs.size() > 0 ? attrs.lastModifiedTime().toInstant() : null;
		} catch (IOException | SecurityException unavailable) {
			return null;
		}
	}
}
