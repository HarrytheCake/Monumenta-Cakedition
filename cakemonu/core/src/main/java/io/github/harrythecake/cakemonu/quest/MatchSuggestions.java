package io.github.harrythecake.cakemonu.quest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * {@code /cakemonu quests match <dump>} (a dev tool): from an advancement dump ({@link AdvancementDump}), suggests which
 * advancement marks which quest, for the author to check and copy into {@code quest-advancements.json}. Writes:
 * <ul>
 *   <li>{@code matched}: quests the current rules already match (override or title), with the advancement's title;</li>
 *   <li>{@code suggested}: for every other quest, up to 3 advancements whose title, description or id look like the
 *       quest's name (score 0–1);</li>
 *   <li>{@code overrides}: a ready {@code "quests"} block: every match plus the best suggestion scoring 0.8 or more;</li>
 *   <li>{@code unmatchedQuests} and {@code questLikeAdvancements} (advancements with "quest" in the id that no quest took).</li>
 * </ul>
 * Plain Java; nothing leaves the PC.
 */
public final class MatchSuggestions {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	public static final double SURE = 0.8;
	public static final double SHOWN = 0.4;

	private MatchSuggestions() {
	}

	/** One possible advancement for a quest. */
	public record Suggestion(AdvancementInfo advancement, double score, String why) {
	}

	public static String toJson(QuestData data, QuestMatcher matcher, List<AdvancementInfo> dump, String dumpName) {
		Map<String, QuestMatcher.Match> matches = matcher.match(data, dump);
		Map<String, AdvancementInfo> byId = new java.util.HashMap<>();
		for (AdvancementInfo a : dump) {
			byId.put(a.id(), a);
		}
		Set<String> taken = new HashSet<>();
		JsonObject matched = new JsonObject();
		JsonObject suggested = new JsonObject();
		JsonObject overrides = new JsonObject();
		JsonArray unmatched = new JsonArray();
		for (Quest q : data.all()) {
			QuestMatcher.Match m = matches.get(q.id());
			if (m != null && !m.advancements().isEmpty()) {
				JsonArray list = new JsonArray();
				for (String id : m.advancements()) {
					taken.add(id);
					AdvancementInfo a = byId.get(id);
					JsonObject o = new JsonObject();
					o.addProperty("id", id);
					o.addProperty("title", a == null ? "(not in this dump)" : a.title());
					o.addProperty("done", a != null && a.done());
					o.addProperty("by", m.source().name().toLowerCase(Locale.ROOT));
					list.add(o);
				}
				matched.add(q.id(), list);
				if (m.advancements().size() == 1) {
					overrides.addProperty(q.id(), m.advancements().get(0));
				} else {
					JsonArray ids = new JsonArray();
					m.advancements().forEach(ids::add);
					overrides.add(q.id(), ids);
				}
				continue;
			}
			List<Suggestion> best = suggest(q, dump);
			if (best.isEmpty()) {
				unmatched.add(q.id());
				continue;
			}
			JsonArray list = new JsonArray();
			for (Suggestion s : best) {
				JsonObject o = new JsonObject();
				o.addProperty("id", s.advancement().id());
				o.addProperty("title", s.advancement().title());
				o.addProperty("description", s.advancement().description());
				o.addProperty("score", Math.round(s.score() * 100) / 100.0);
				o.addProperty("why", s.why());
				list.add(o);
			}
			suggested.add(q.id() + " (" + q.name() + ")", list);
			if (best.get(0).score() >= SURE) {
				overrides.addProperty(q.id(), best.get(0).advancement().id());
				taken.add(best.get(0).advancement().id());
			} else {
				unmatched.add(q.id());
			}
		}
		JsonArray questLike = new JsonArray();
		for (AdvancementInfo a : dump.stream().sorted(Comparator.comparing(AdvancementInfo::id)).toList()) {
			if (!taken.contains(a.id()) && a.id().toLowerCase(Locale.ROOT).contains("quest")) {
				questLike.add(a.id() + (a.title().isEmpty() ? "" : " (" + a.title() + ")"));
			}
		}
		JsonObject root = new JsonObject();
		root.addProperty("_about", "Suggestions from " + dumpName + ": check each one, then copy the lines you agree with into "
				+ "cakemonu/core/src/main/resources/assets/cakemonu/quests/quest-advancements.json (\"quests\"); "
				+ "\"overrides\" is that block with every current match and every suggestion scoring " + SURE + " or more.");
		root.addProperty("quests", data.size());
		root.addProperty("advancements", dump.size());
		root.addProperty("matchedNow", matched.size());
		root.add("matched", matched);
		root.add("suggested", suggested);
		root.add("overrides", overrides);
		root.add("unmatchedQuests", unmatched);
		root.add("questLikeAdvancements", questLike);
		return GSON.toJson(root) + "\n";
	}

	/** Up to three advancements that look like this quest, best first (score at least {@link #SHOWN}). */
	public static List<Suggestion> suggest(Quest q, List<AdvancementInfo> dump) {
		Set<String> name = words(q.name());
		String nameKey = QuestMatcher.key(q.name());
		String slug = nameKey.replace("?", "");
		List<Suggestion> out = new ArrayList<>();
		for (AdvancementInfo a : dump) {
			double score = 0;
			String why = "";
			double title = similarity(name, words(a.title()));
			if (title > score) {
				score = title;
				why = "title words";
			}
			String idFlat = a.id().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
			if (slug.length() >= 5 && idFlat.contains(slug) && 0.9 > score) {
				score = 0.9;
				why = "id contains the quest's name";
			}
			if (nameKey.length() >= 6 && QuestMatcher.key(a.description()).contains(nameKey) && 0.7 > score) {
				score = 0.7;
				why = "description names the quest";
			}
			if (score >= SHOWN) {
				out.add(new Suggestion(a, score, why));
			}
		}
		out.sort(Comparator.comparingDouble(Suggestion::score).reversed().thenComparing(s -> s.advancement().id()));
		return out.size() > 3 ? List.copyOf(out.subList(0, 3)) : List.copyOf(out);
	}

	/** Shared words / all words (Jaccard), ignoring "the", "a", "of" etc. */
	static double similarity(Set<String> a, Set<String> b) {
		if (a.isEmpty() || b.isEmpty()) {
			return 0;
		}
		Set<String> both = new HashSet<>(a);
		both.retainAll(b);
		Set<String> any = new HashSet<>(a);
		any.addAll(b);
		return (double) both.size() / any.size();
	}

	private static final Set<String> SMALL = Set.of("the", "a", "an", "of", "and", "in", "to", "for", "at", "on", "is");

	static Set<String> words(String s) {
		Set<String> out = new LinkedHashSet<>(Arrays.asList(s.toLowerCase(Locale.ROOT).replace("(quest)", "").split("[^a-z0-9?]+")));
		out.removeIf(w -> w.isEmpty() || SMALL.contains(w));
		return out;
	}
}
