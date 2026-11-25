package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * The "Monumenta quests" book for CakeBook, as the files of a CakeBook book folder (book-relative name → text), made
 * for one language. Plain Java: the game side passes the labels ({@link Labels}) and which other mods are there.
 * <pre>
 * book.json
 * &lt;lang&gt;/index.md                  overview: counts, tracked quest, regions, how statuses work, source
 * &lt;lang&gt;/main.md                   the main quests in the flowchart's order (+ specialization trials)
 * &lt;lang&gt;/&lt;region&gt;/index.md         a region's quests, by town
 * &lt;lang&gt;/&lt;region&gt;/&lt;quest id&gt;.md    one quest: status, actions, giver, prerequisites, steps, rewards, credit
 * </pre>
 * Quest text is the wiki's (English, CC BY-SA 4.0), credited on every quest page. Action links use the scheme
 * {@code cakemonu:} (CakeBook's API runs CakeMonu's handler on a click): {@code track/<id>[/<step>]} (CakeMap, or the
 * coordinates in chat), {@code hud/<id>[/<step>]} (CakeUI tracker), {@code wiki/<id>} (CakeWiki), {@code untrack}.
 */
public final class QuestBookPages {
	public static final String BOOK = "monumenta-quests";
	public static final String SCHEME = "cakemonu";
	static final String LICENSE = "https://creativecommons.org/licenses/by-sa/4.0/";

	/** Translated UI text (the game's I18n); quest text itself stays the wiki's English. */
	public interface Labels {
		String get(String key, Object... args);
	}

	/**
	 * What the pages can offer and show.
	 *
	 * @param map         CakeMap is installed (Track = its tracked waypoint), else Track writes coordinates to chat
	 * @param wiki        CakeWiki is installed (Wiki page action)
	 * @param hud         CakeUI is installed (Track in HUD)
	 * @param trackedId   the quest the HUD tracker follows, or null
	 * @param trackedStep its step (-1 = the giver)
	 * @param advancements the client knows advancements (on a server), so statuses can mean something
	 * @param matched     quests with an advancement on this server
	 */
	public record Options(boolean map, boolean wiki, boolean hud, @Nullable String trackedId, int trackedStep, boolean advancements,
			int matched) {
	}

	private QuestBookPages() {
	}

	/** The region's folder name: "King's Valley" → "kings-valley". */
	public static String regionSlug(String region) {
		String s = region.toLowerCase(Locale.ROOT).replace("'", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
		return s.isEmpty() ? "other" : s;
	}

	/** The page path of a quest (no language), e.g. {@code kings-valley/a-crew-to-remember}. */
	public static String path(Quest q) {
		return regionSlug(q.region().isEmpty() ? "other" : q.region()) + "/" + q.id();
	}

	public static Map<String, String> files(QuestData data, QuestStatuses statuses, Labels t, String lang, Options o) {
		Map<String, String> out = new LinkedHashMap<>();
		out.put("book.json", "{\"title\": {\"" + lang + "\": " + json(t.get("cakemonu.quests.book.title")) + "}, \"order\": 40, "
				+ "\"icon\": \"minecraft:writable_book\"}");
		out.put(lang + "/index.md", index(data, statuses, t, o));
		out.put(lang + "/main.md", main(data, statuses, t));
		List<String> regions = new ArrayList<>(data.regions());
		for (int i = 0; i < regions.size(); i++) {
			String region = regions.get(i);
			List<Quest> quests = data.inRegion(region);
			if (quests.isEmpty()) {
				continue;
			}
			out.put(lang + "/" + regionSlug(region) + "/index.md", region(region, i, quests, statuses, t));
		}
		List<Quest> all = data.all();
		for (int i = 0; i < all.size(); i++) {
			Quest q = all.get(i);
			out.put(lang + "/" + path(q) + ".md", quest(data, q, i, statuses, t, o));
		}
		return out;
	}

	// ---------------------------------------------------------------- pages

	static String index(QuestData data, QuestStatuses statuses, Labels t, Options o) {
		StringBuilder md = new StringBuilder();
		md.append(front(t.get("cakemonu.quests.book.title"), 0));
		md.append("# ").append(esc(t.get("cakemonu.quests.book.title"))).append("\n\n");
		md.append(esc(t.get("cakemonu.quests.book.intro"))).append("\n\n");
		Map<QuestStatus, Integer> counts = statuses.counts();
		List<String> parts = new ArrayList<>();
		for (QuestStatus s : QuestStatus.values()) {
			parts.add(s.mark + " " + counts.getOrDefault(s, 0) + " " + esc(t.get(s.key())));
		}
		md.append(String.join(" · ", parts)).append("\n\n");
		Quest tracked = o.trackedId() == null ? null : data.get(o.trackedId());
		if (tracked != null) {
			md.append("**").append(esc(t.get("cakemonu.quests.tracked"))).append("** ").append(link(tracked.name(), path(tracked)));
			if (o.trackedStep() >= 0) {
				md.append(" (").append(esc(t.get("cakemonu.quests.stepN", o.trackedStep() + 1))).append(")");
			}
			md.append(" · ").append(link(t.get("cakemonu.quests.action.untrack"), SCHEME + ":untrack")).append("\n\n");
		}
		md.append("## ").append(esc(t.get("cakemonu.quests.main.title"))).append("\n\n");
		md.append(link(t.get("cakemonu.quests.main.link", data.mainChain().size()), "main")).append("\n\n");
		md.append("## ").append(esc(t.get("cakemonu.quests.regions"))).append("\n\n");
		for (String region : data.regions()) {
			List<Quest> quests = data.inRegion(region);
			if (quests.isEmpty()) {
				continue;
			}
			long done = quests.stream().filter(q -> statuses.get(q.id()) == QuestStatus.DONE).count();
			long avail = quests.stream().filter(q -> statuses.get(q.id()) == QuestStatus.AVAILABLE).count();
			md.append("- ").append(link(region, regionSlug(region) + "/")).append(" · ")
					.append(esc(t.get("cakemonu.quests.regionCounts", quests.size(), done, avail))).append("\n");
		}
		md.append("\n## ").append(esc(t.get("cakemonu.quests.how.title"))).append("\n\n");
		md.append(esc(o.advancements() ? t.get("cakemonu.quests.how.matched", o.matched(), data.size()) : t.get("cakemonu.quests.how.noServer")))
				.append("\n\n");
		md.append(esc(t.get("cakemonu.quests.how.rules"))).append("\n\n");
		md.append("## ").append(esc(t.get("cakemonu.quests.source.title"))).append("\n\n");
		md.append(esc(t.get("cakemonu.quests.source.text", data.read()))).append(" ")
				.append(link("Monumenta Wiki", data.wiki().replaceAll("/wiki/?$", "/"))).append(" · ").append(link("CC BY-SA 4.0", LICENSE))
				.append("\n");
		return md.toString();
	}

	static String main(QuestData data, QuestStatuses statuses, Labels t) {
		StringBuilder md = new StringBuilder();
		md.append(front(t.get("cakemonu.quests.main.title"), 1));
		md.append("# ").append(esc(t.get("cakemonu.quests.main.title"))).append("\n\n");
		md.append(esc(t.get("cakemonu.quests.main.intro"))).append("\n\n");
		String region = null;
		int n = 0;
		for (Quest q : data.mainChain()) {
			if (!q.region().equals(region)) {
				region = q.region();
				md.append("\n## ").append(esc(region.isEmpty() ? "?" : region)).append("\n\n");
			}
			n++;
			md.append(n).append(". ").append(line(q, statuses, "")).append("\n");
		}
		List<Quest> trials = data.specializationTrials();
		if (!trials.isEmpty()) {
			md.append("\n## ").append(esc(t.get("cakemonu.quests.main.spec"))).append("\n\n");
			for (Quest q : trials) {
				md.append("- ").append(line(q, statuses, "")).append("\n");
			}
		}
		return md.toString();
	}

	static String region(String region, int order, List<Quest> quests, QuestStatuses statuses, Labels t) {
		StringBuilder md = new StringBuilder();
		md.append(front(region, 10 + order));
		md.append("# ").append(esc(region)).append("\n\n");
		Map<String, List<Quest>> byTown = new LinkedHashMap<>();
		quests.stream().map(Quest::town).filter(s -> !s.isEmpty()).sorted().distinct().forEach(town -> byTown.put(town, new ArrayList<>()));
		byTown.put("", new ArrayList<>());
		for (Quest q : quests) {
			byTown.get(q.town()).add(q);
		}
		for (Map.Entry<String, List<Quest>> e : byTown.entrySet()) {
			if (e.getValue().isEmpty()) {
				continue;
			}
			md.append("## ").append(esc(e.getKey().isEmpty() ? t.get("cakemonu.quests.noTown") : e.getKey())).append("\n\n");
			for (Quest q : e.getValue()) {
				md.append("- ").append(line(q, statuses, "../")).append("\n");
			}
			md.append("\n");
		}
		return md.toString();
	}

	static String quest(QuestData data, Quest q, int order, QuestStatuses statuses, Labels t, Options o) {
		QuestStatus status = statuses.get(q.id());
		StringBuilder md = new StringBuilder();
		md.append(front(status.mark + " " + q.name(), 100 + order));
		md.append("# ").append(esc(q.name())).append("\n\n");
		md.append("**").append(esc(t.get("cakemonu.quests.status"))).append("** ").append(status.mark).append(" ").append(esc(t.get(status.key())));
		if (q.main()) {
			md.append(" · **").append(esc(t.get(q.mainOrder() >= 0 ? "cakemonu.quests.mainQuest" : "cakemonu.quests.specTrial"))).append("**");
		}
		md.append("\n\n");
		String actions = actions(q, -1, t, o, true);
		if (!actions.isEmpty()) {
			md.append(actions).append("\n\n");
		}
		if (!q.description().isEmpty()) {
			md.append("*").append(esc(q.description())).append("*\n\n");
		}
		List<String> facts = new ArrayList<>();
		if (!q.length().isEmpty()) {
			facts.add("**" + esc(t.get("cakemonu.quests.length")) + "** " + esc(q.length()));
		}
		if (!q.difficulty().isEmpty()) {
			facts.add("**" + esc(t.get("cakemonu.quests.difficulty")) + "** " + esc(q.difficulty()));
		}
		if (!facts.isEmpty()) {
			md.append(String.join(" · ", facts)).append("\n\n");
		}

		md.append("## ").append(esc(t.get("cakemonu.quests.start"))).append("\n\n");
		List<String> where = new ArrayList<>();
		if (!q.town().isEmpty()) {
			where.add(esc(q.town()));
		}
		if (!q.region().isEmpty()) {
			where.add(link(q.region(), "../" + regionSlug(q.region()) + "/"));
		}
		md.append("- **").append(esc(t.get("cakemonu.quests.giver"))).append("** ")
				.append(esc(q.giver().isEmpty() ? t.get("cakemonu.quests.giverUnknown") : q.giver()));
		if (!where.isEmpty()) {
			md.append(" · ").append(String.join(", ", where));
		}
		md.append("\n");
		if (q.giverPlace() != null) {
			md.append("- **").append(esc(t.get("cakemonu.quests.coords"))).append("** `").append(q.giverPlace().coords()).append("`\n");
		}
		if (!q.relatedPoi().isEmpty()) {
			md.append("- **").append(esc(t.get("cakemonu.quests.poi"))).append("** ").append(esc(q.relatedPoi())).append("\n");
		}
		md.append("\n");

		md.append("## ").append(esc(t.get("cakemonu.quests.prerequisites"))).append("\n\n");
		if (q.prerequisites().isEmpty() && q.requirements().isEmpty()) {
			md.append(esc(t.get("cakemonu.quests.none"))).append("\n\n");
		} else {
			for (String id : q.prerequisites()) {
				Quest p = data.get(id);
				if (p != null) {
					md.append("- ").append(line(p, statuses, "../")).append("\n");
				}
			}
			if (!q.requirements().isEmpty()) {
				md.append("- ").append(esc(t.get("cakemonu.quests.wikiSays"))).append(" ").append(esc(q.requirements())).append("\n");
			}
			md.append("\n");
		}
		List<Quest> unlocks = data.unlockedBy(q.id());
		if (!unlocks.isEmpty()) {
			md.append("## ").append(esc(t.get("cakemonu.quests.unlocks"))).append("\n\n");
			for (Quest u : unlocks) {
				md.append("- ").append(line(u, statuses, "../")).append("\n");
			}
			md.append("\n");
		}

		md.append("## ").append(esc(t.get("cakemonu.quests.steps"))).append("\n\n");
		if (q.steps().isEmpty()) {
			md.append(esc(t.get("cakemonu.quests.noSteps"))).append("\n\n");
		} else {
			for (int i = 0; i < q.steps().size(); i++) {
				Quest.Step s = q.steps().get(i);
				md.append(i + 1).append(". ").append(esc(s.text()));
				if (s.place() != null) {
					md.append(" `").append(s.place().coords()).append("`");
					if (!s.place().name().isEmpty()) {
						md.append(" (").append(esc(s.place().name())).append(")");
					}
					String stepActions = actions(q, i, t, o, false);
					if (!stepActions.isEmpty()) {
						md.append(" ").append(stepActions);
					}
				}
				md.append("\n");
				for (String alt : s.alternatives()) {
					md.append("  - ").append(esc(t.get("cakemonu.quests.or"))).append(" ").append(esc(alt)).append("\n");
				}
			}
			md.append("\n");
		}

		md.append("## ").append(esc(t.get("cakemonu.quests.rewards"))).append("\n\n");
		if (q.rewards().isEmpty()) {
			md.append(esc(t.get("cakemonu.quests.none"))).append("\n\n");
		} else {
			for (String r : q.rewards()) {
				md.append("- ").append(esc(r)).append("\n");
			}
			md.append("\n");
		}

		md.append("---\n\n");
		md.append(esc(t.get("cakemonu.quests.credit"))).append(" ").append(link(q.page().isEmpty() ? q.name() : q.page(), data.pageUrl(q)))
				.append(" (").append(esc(t.get("cakemonu.quests.revision", q.revid(), data.read()))).append(") · ")
				.append(link("CC BY-SA 4.0", LICENSE)).append("\n");
		return md.toString();
	}

	/** One-press links for a quest (step -1) or one of its steps; "" when there is nothing to offer. */
	static String actions(Quest q, int step, Labels t, Options o, boolean full) {
		List<String> out = new ArrayList<>();
		String suffix = step < 0 ? "" : "/" + step;
		boolean place = q.place(step) != null;
		if (place) {
			out.add(link(t.get(o.map() ? (full ? "cakemonu.quests.action.track" : "cakemonu.quests.action.map")
					: (full ? "cakemonu.quests.action.coords" : "cakemonu.quests.action.chat")), SCHEME + ":track/" + q.id() + suffix));
		}
		if (o.hud() && place) {
			boolean tracked = q.id().equals(o.trackedId()) && o.trackedStep() == step;
			out.add(tracked ? link(t.get("cakemonu.quests.action.untrack"), SCHEME + ":untrack")
					: link(t.get(full ? "cakemonu.quests.action.hud" : "cakemonu.quests.action.hudShort"), SCHEME + ":hud/" + q.id() + suffix));
		}
		if (full && o.wiki()) {
			out.add(link(t.get("cakemonu.quests.action.wiki"), SCHEME + ":wiki/" + q.id()));
		}
		return String.join(full ? " · " : " ", out);
	}

	/** "✔ [Name](path) · Giver" for lists. */
	static String line(Quest q, QuestStatuses statuses, String up) {
		StringBuilder s = new StringBuilder();
		s.append(statuses.get(q.id()).mark).append(" ").append(link(q.name(), up + path(q)));
		if (!q.giver().isEmpty()) {
			s.append(" · ").append(esc(q.giver()));
		}
		return s.toString();
	}

	// ---------------------------------------------------------------- Markdown helpers

	static String front(String title, int order) {
		return "---\ntitle: \"" + title.replace("\"", "'").replace("\n", " ") + "\"\norder: " + order + "\n---\n";
	}

	static String link(String text, String target) {
		return "[" + esc(text) + "](" + target.replace(" ", "%20").replace(")", "%29") + ")";
	}

	/** Wiki text as plain text in CakeBook's Markdown: every character it could read as markup is escaped. */
	static String esc(String s) {
		StringBuilder out = new StringBuilder(s.length() + 8);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if ("\\`*_{}[]<>#|~".indexOf(c) >= 0 || (c == '-' || c == '+' || c == '!') && (i == 0 || i + 1 < s.length() && s.charAt(i + 1) == '[')) {
				out.append('\\');
			}
			if (c == '\n' || c == '\r') {
				out.append(' ');
				continue;
			}
			out.append(c);
		}
		return out.toString();
	}

	static String json(String s) {
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}
}
