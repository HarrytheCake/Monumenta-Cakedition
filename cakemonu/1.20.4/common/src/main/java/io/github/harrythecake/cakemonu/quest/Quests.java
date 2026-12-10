package io.github.harrythecake.cakemonu.quest;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.platform.Services;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * The quest helper's state on the game side: the built-in quest list, the advancement matching and every quest's
 * status, worked out again whenever the server sends advancements (or the player leaves the server). Render thread.
 * Nothing here sends anything to the server.
 */
public final class Quests {
	private static QuestData data = QuestData.EMPTY;
	private static QuestMatcher matcher = new QuestMatcher(Map.of());
	private static QuestStatuses statuses = QuestStatuses.EMPTY;
	private static int matched;
	private static boolean known;
	/** Dev-client self-test only: made-up advancements instead of the server's (null = the server's). */
	private static List<AdvancementInfo> testAdvancements;
	private static int seenRevision = -1;
	private static boolean seenConnected;
	private static final java.util.List<Runnable> LISTENERS = new java.util.ArrayList<>();

	private Quests() {
	}

	/** Reads the quest list and the override file from the jar. Once, at client start. */
	public static void init() {
		try {
			data = QuestData.builtin();
		} catch (IOException | RuntimeException e) {
			CakeMonu.LOG.error("CakeMonu: can't read the built-in quest list", e);
		}
		try {
			matcher = QuestMatcher.builtin();
		} catch (IOException | RuntimeException e) {
			CakeMonu.LOG.error("CakeMonu: can't read the quest advancement list", e);
		}
		CakeMonu.LOG.info("CakeMonu: {} quests from the Monumenta Wiki (read {}), {} advancement overrides", data.size(), data.read(),
				matcher.overrides().size());
	}

	public static QuestData data() {
		return data;
	}

	public static QuestStatuses statuses() {
		return statuses;
	}

	public static QuestStatus status(String id) {
		return statuses.get(id);
	}

	/** How many quests have an advancement (override or title) on this server. */
	public static int matched() {
		return matched;
	}

	/** How many quests these advancements match (override or title), e.g. in a fresh advancement dump. */
	public static int matchedIn(List<AdvancementInfo> advancements) {
		return (int) matcher.match(data, advancements).values().stream().filter(m -> !m.advancements().isEmpty()).count();
	}

	/** The client knows advancements (on a server that sends them), so statuses can mean something. */
	public static boolean knowsAdvancements() {
		return known;
	}

	/** Dev-client self-test only: works with these made-up advancements until called with null. */
	public static void useTestAdvancements(List<AdvancementInfo> list) {
		testAdvancements = list;
		recompute();
	}

	/** Called after the statuses changed (the book refreshes its pages). */
	public static void onChange(Runnable r) {
		LISTENERS.add(r);
	}

	/** Every client tick: statuses again when the server sent advancements or the player joined / left. */
	public static void tick(Minecraft mc) {
		boolean connected = mc.getConnection() != null;
		int revision = Services.PLATFORM.advancementRevision();
		if (revision != seenRevision || connected != seenConnected) {
			seenRevision = revision;
			seenConnected = connected;
			recompute();
		}
	}

	/** Matches the advancements the client knows now and works out every status; tells the listeners on a change. */
	public static void recompute() {
		List<AdvancementInfo> advancements = testAdvancements != null ? testAdvancements : Services.PLATFORM.advancements();
		boolean nowKnown = !advancements.isEmpty();
		Map<String, QuestMatcher.Match> matches = matcher.match(data, advancements);
		matched = advancements.isEmpty() ? 0 : (int) matches.values().stream().filter(m -> !m.advancements().isEmpty()).count();
		QuestStatuses next = QuestStatuses.compute(data, matcher.completion(data, advancements));
		if (!next.equals(statuses) || nowKnown != known) {
			statuses = next;
			known = nowKnown;
			changed();
		}
	}

	/** Tells the listeners (book pages, list screen) that something they show changed. */
	public static void changed() {
		for (Runnable r : LISTENERS) {
			try {
				r.run();
			} catch (RuntimeException | LinkageError e) {
				CakeMonu.LOG.warn("CakeMonu: quest listener failed: {}", e.toString());
			}
		}
	}

	/** {@code <game>/cakeseries/cakemonu} (Cakedition ADR 0026; {@code <game>/cakemonu} before 0.2.2, moved once): the advancement dumps and match suggestions. */
	public static Path folder() {
		return io.github.harrythecake.cakemonu.CakeSeriesDir.of(Services.PLATFORM.gameDir(), CakeMonu.MOD_ID,
				org.slf4j.LoggerFactory.getLogger("CakeMonu")::info);
	}

	/**
	 * {@code /cakemonu quests match <dump>}: suggestions for {@code quest-advancements.json} from an advancement dump
	 * (a file name in {@link #folder()}, or a path), written to {@code cakemonu/quest-matches-<date>_<time>.json}.
	 */
	public static Path writeMatches(String dump) throws IOException {
		Path in = folder().resolve(dump);
		if (!Files.isRegularFile(in)) {
			throw new java.nio.file.NoSuchFileException(dump);
		}
		String json = MatchSuggestions.toJson(data, matcher, AdvancementDump.read(in), in.getFileName().toString());
		Path out = folder().resolve("quest-matches-" + DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss").format(LocalDateTime.now()) + ".json");
		Files.createDirectories(out.getParent());
		Files.writeString(out, json, StandardCharsets.UTF_8);
		return out;
	}
}
