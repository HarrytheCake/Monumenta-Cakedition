package io.github.harrythecake.cakemonu.quest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which advancement says a quest is finished. Two ways, the first that has an answer wins:
 * <ol>
 *   <li>the shipped override file {@code assets/cakemonu/quests/quest-advancements.json}:
 *       {@code {"format": 1, "quests": {"<quest id>": "<advancement id>" | ["<id>", …] | ""}}} ("" or [] = this
 *       quest has no advancement: no title match either);</li>
 *   <li>titles: an advancement whose title is the quest's name or page title, compared loosely ({@link #key}).</li>
 * </ol>
 * A quest counts as finished when any of its advancements is done. Plain Java.
 */
public final class QuestMatcher {
	public static final String OVERRIDES = "/assets/cakemonu/quests/quest-advancements.json";

	/** How a quest got its advancements. */
	public enum Source { OVERRIDE, TITLE, NONE }

	/** One quest's advancements and where they came from. */
	public record Match(List<String> advancements, Source source) {
		static final Match NONE = new Match(List.of(), Source.NONE);
	}

	private final Map<String, List<String>> overrides;

	public QuestMatcher(Map<String, List<String>> overrides) {
		this.overrides = Map.copyOf(overrides);
	}

	/** The override file in the jar (missing or broken = no overrides; the caller logs). */
	public static QuestMatcher builtin() throws IOException {
		try (InputStream in = QuestMatcher.class.getResourceAsStream(OVERRIDES)) {
			if (in == null) {
				return new QuestMatcher(Map.of());
			}
			return new QuestMatcher(parseOverrides(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
		}
	}

	public static Map<String, List<String>> parseOverrides(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		Map<String, List<String>> out = new LinkedHashMap<>();
		JsonElement quests = root.get("quests");
		if (quests == null || !quests.isJsonObject()) {
			return out;
		}
		for (Map.Entry<String, JsonElement> e : quests.getAsJsonObject().entrySet()) {
			if (e.getKey().startsWith("_")) {
				continue;
			}
			List<String> ids = new ArrayList<>();
			if (e.getValue().isJsonArray()) {
				for (JsonElement a : e.getValue().getAsJsonArray()) {
					if (a.isJsonPrimitive() && !a.getAsString().isBlank()) {
						ids.add(a.getAsString().strip());
					}
				}
			} else if (e.getValue().isJsonPrimitive() && !e.getValue().getAsString().isBlank()) {
				ids.add(e.getValue().getAsString().strip());
			}
			out.put(e.getKey(), List.copyOf(ids));
		}
		return out;
	}

	public Map<String, List<String>> overrides() {
		return overrides;
	}

	/**
	 * Compares names loosely: case, punctuation and spaces, a "(Quest)" suffix and "Part One/Two" vs "I/II" don't matter
	 * (as CakeMap's {@code quest_key}); "?" is kept, so "The Staff" and "The Staff?" stay apart.
	 */
	public static String key(String name) {
		String n = name.toLowerCase(Locale.ROOT).replace("(quest)", "");
		n = n.replaceAll("\\bpart one\\b", "i").replaceAll("\\bpart two\\b", "ii");
		return n.replaceAll("[^a-z0-9?]", "");
	}

	/** Every quest's match against the advancements the client knows. */
	public Map<String, Match> match(QuestData data, List<AdvancementInfo> advancements) {
		Map<String, List<String>> byTitle = new HashMap<>();
		for (AdvancementInfo a : advancements) {
			if (!a.title().isBlank()) {
				byTitle.computeIfAbsent(key(a.title()), k -> new ArrayList<>()).add(a.id());
			}
		}
		Map<String, Match> out = new LinkedHashMap<>();
		for (Quest q : data.all()) {
			List<String> override = overrides.get(q.id());
			if (override != null) {
				out.put(q.id(), override.isEmpty() ? Match.NONE : new Match(override, Source.OVERRIDE));
				continue;
			}
			List<String> ids = new ArrayList<>(byTitle.getOrDefault(key(q.name()), List.of()));
			for (String id : byTitle.getOrDefault(key(q.page()), List.of())) {
				if (!ids.contains(id)) {
					ids.add(id);
				}
			}
			ids.sort(null);
			out.put(q.id(), ids.isEmpty() ? Match.NONE : new Match(List.copyOf(ids), Source.TITLE));
		}
		return out;
	}

	/**
	 * Finished or not per quest. With no advancements at all (not on a server that sends them yet) everything is
	 * {@link Completion#UNKNOWN}. A matched advancement the client doesn't know counts as not done: servers send
	 * every finished advancement, but may hold back unfinished hidden ones.
	 */
	public Map<String, Completion> completion(QuestData data, List<AdvancementInfo> advancements) {
		Map<String, Boolean> done = new HashMap<>();
		for (AdvancementInfo a : advancements) {
			done.put(a.id(), a.done());
		}
		Map<String, Completion> out = new LinkedHashMap<>();
		for (Map.Entry<String, Match> e : match(data, advancements).entrySet()) {
			Match m = e.getValue();
			if (m.advancements().isEmpty() || advancements.isEmpty()) {
				out.put(e.getKey(), Completion.UNKNOWN);
			} else {
				boolean any = m.advancements().stream().anyMatch(id -> done.getOrDefault(id, false));
				out.put(e.getKey(), any ? Completion.DONE : Completion.NOT_DONE);
			}
		}
		return out;
	}

	/** What the advancements say about one quest. */
	public enum Completion { DONE, NOT_DONE, UNKNOWN }
}
