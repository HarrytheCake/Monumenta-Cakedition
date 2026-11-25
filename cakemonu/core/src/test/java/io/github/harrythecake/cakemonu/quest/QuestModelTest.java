package io.github.harrythecake.cakemonu.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The quest list, advancement matching and the statuses. Advancements here are made up. */
class QuestModelTest {
	/** A made-up chain: a → b → c, d needs b and e, e alone; f has a loop with itself through g. */
	static final String SMALL = """
			{ "format": 1, "wiki": "https://example.org/wiki/", "read": "2026-11-25",
			  "regions": [ {"name": "Region One", "dimension": "test:one"}, {"name": "Region Two", "dimension": "test:two"} ],
			  "quests": [
			    {"id": "a", "name": "Alpha Start", "page": "Alpha Start", "revid": 1, "region": "Region One", "dimension": "test:one",
			     "giver": {"name": "Made-up Giver", "x": 1, "y": 2, "z": 3, "cakemap": "wiki:quest/Made-up Giver/1,3"},
			     "main": true, "mainOrder": 0,
			     "steps": [ {"text": "Go there", "place": {"x": 10, "y": 64, "z": 20, "name": "Someone"}}, {"text": "Come back", "alternatives": ["Or ask again"]} ],
			     "rewards": ["24 Concentrated Experience"]},
			    {"id": "b", "name": "Beta (Quest)", "page": "Beta (Quest)", "region": "Region One", "prerequisites": ["a"], "main": true, "mainOrder": 1},
			    {"id": "c", "name": "Gamma Part One", "page": "Gamma Part One", "region": "Region Two", "prerequisites": ["b"], "requirements": "Beta; Finish a dungeon"},
			    {"id": "d", "name": "Delta", "page": "Delta", "region": "Region Two", "prerequisites": ["b", "e"]},
			    {"id": "e", "name": "Epsilon", "page": "Epsilon", "region": "Region Two", "spec": true, "main": true},
			    {"id": "f", "name": "Loop F", "page": "Loop F", "region": "Region Three", "prerequisites": ["g"]},
			    {"id": "g", "name": "Loop G", "page": "Loop G", "region": "Region Three", "prerequisites": ["f"]}
			  ] }
			""";

	static AdvancementInfo adv(String id, String title, boolean done) {
		return new AdvancementInfo(id, title, "", null, done, done ? 1 : 0, 1, false, "task");
	}

	@Test
	void builtinListLoads() throws Exception {
		QuestData data = QuestData.builtin();
		assertTrue(data.size() >= 150, "quests: " + data.size());
		assertEquals(List.of("King's Valley", "Celsian Isles", "Architect's Ring"), data.regions().subList(0, 3));
		Quest crew = data.get("a-crew-to-remember");
		assertNotNull(crew);
		assertEquals("Levyn", crew.giver());
		assertEquals("monumenta:valley", crew.dimension());
		assertNotNull(crew.giverPlace());
		assertEquals("wiki:quest/Levyn/" + crew.giverPlace().x() + "," + crew.giverPlace().z(), crew.cakemapId());
		assertTrue(crew.main());
		assertFalse(crew.steps().isEmpty());
		List<Quest> chain = data.mainChain();
		for (int i = 1; i < chain.size(); i++) {
			assertTrue(chain.get(i - 1).mainOrder() <= chain.get(i).mainOrder());
		}
		for (Quest q : data.all()) {
			for (String p : q.prerequisites()) {
				assertNotNull(data.get(p), q.id() + " needs unknown " + p);
			}
		}
		assertEquals("https://monumenta.wiki.gg/wiki/Sons_of_the_Forest_%28Quest%29", data.pageUrl(data.get("sons-of-the-forest")));
	}

	@Test
	void smallListParses() {
		QuestData data = QuestData.parse(SMALL);
		assertEquals(7, data.size());
		assertEquals(List.of("Region One", "Region Two", "Region Three"), data.regions());
		Quest a = data.get("a");
		assertEquals(new Quest.Place("Made-up Giver", 1, 2, 3), a.place(-1));
		assertEquals(new Quest.Place("Someone", 10, 64, 20), a.place(0));
		assertEquals(null, a.place(1));
		assertEquals(List.of("Or ask again"), a.steps().get(1).alternatives());
		assertEquals(List.of("a", "b"), data.mainChain().stream().map(Quest::id).toList());
		assertEquals(List.of("e"), data.specializationTrials().stream().map(Quest::id).toList());
		assertEquals(List.of("d", "c"), data.unlockedBy("b").stream().map(Quest::id).toList(), "by name");
		assertEquals("test:two", data.regionDimension("Region Two"));
	}

	@Test
	void titlesMatchLoosely() {
		assertEquals(QuestMatcher.key("Beta (Quest)"), QuestMatcher.key("beta"));
		assertEquals(QuestMatcher.key("Gamma Part One"), QuestMatcher.key("Gamma I"));
		assertFalse(QuestMatcher.key("The Staff").equals(QuestMatcher.key("The Staff?")));
		QuestData data = QuestData.parse(SMALL);
		List<AdvancementInfo> advs = List.of(adv("test:q/alpha", "ALPHA START!", true), adv("test:q/beta", "Beta", false),
				adv("test:q/gamma", "Gamma I", false), adv("test:other", "", true));
		Map<String, QuestMatcher.Match> m = new QuestMatcher(Map.of()).match(data, advs);
		assertEquals(List.of("test:q/alpha"), m.get("a").advancements());
		assertEquals(QuestMatcher.Source.TITLE, m.get("a").source());
		assertEquals(List.of("test:q/beta"), m.get("b").advancements());
		assertEquals(List.of("test:q/gamma"), m.get("c").advancements());
		assertEquals(QuestMatcher.Source.NONE, m.get("d").source());
	}

	@Test
	void overridesWinAndEmptyOverrideBlocksTitles() {
		Map<String, List<String>> o = QuestMatcher.parseOverrides("""
				{"format": 1, "quests": {"_note": "x", "a": "", "d": ["test:q/d1", "test:q/d2"], "e": "test:q/e"}}""");
		assertEquals(List.of(), o.get("a"));
		assertFalse(o.containsKey("_note"));
		QuestData data = QuestData.parse(SMALL);
		List<AdvancementInfo> advs = List.of(adv("test:q/alpha", "Alpha Start", true), adv("test:q/d2", "Something", true));
		Map<String, QuestMatcher.Match> m = new QuestMatcher(o).match(data, advs);
		assertEquals(QuestMatcher.Source.NONE, m.get("a").source(), "\"\" = no advancement, title ignored");
		assertEquals(QuestMatcher.Source.OVERRIDE, m.get("d").source());
		Map<String, QuestMatcher.Completion> c = new QuestMatcher(o).completion(data, advs);
		assertEquals(QuestMatcher.Completion.UNKNOWN, c.get("a"));
		assertEquals(QuestMatcher.Completion.DONE, c.get("d"), "any of the list done");
		assertEquals(QuestMatcher.Completion.NOT_DONE, c.get("e"), "matched but not sent = not done");
	}

	@Test
	void noAdvancementsMeansUnknown() {
		QuestData data = QuestData.parse(SMALL);
		Map<String, QuestMatcher.Completion> c = new QuestMatcher(Map.of("a", List.of("test:q/alpha"))).completion(data, List.of());
		assertEquals(QuestMatcher.Completion.UNKNOWN, c.get("a"));
		QuestStatuses s = QuestStatuses.compute(data, c);
		for (QuestStatus st : s.all().values()) {
			assertEquals(QuestStatus.UNKNOWN, st);
		}
	}

	@Test
	void statusesFollowThePrerequisites() {
		QuestData data = QuestData.parse(SMALL);
		// a done, b not done, c/d/e not done, loop quests not matched
		List<AdvancementInfo> advs = new ArrayList<>(List.of(adv("t:a", "Alpha Start", true), adv("t:b", "Beta", false),
				adv("t:c", "Gamma I", false), adv("t:d", "Delta", false), adv("t:e", "Epsilon", false)));
		QuestMatcher matcher = new QuestMatcher(Map.of());
		QuestStatuses s = QuestStatuses.compute(data, matcher.completion(data, advs));
		assertEquals(QuestStatus.DONE, s.get("a"));
		assertEquals(QuestStatus.AVAILABLE, s.get("b"));
		assertEquals(QuestStatus.LOCKED, s.get("c"));
		assertEquals(QuestStatus.LOCKED, s.get("d"));
		assertEquals(QuestStatus.AVAILABLE, s.get("e"), "no prerequisites, known not done");
		assertEquals(QuestStatus.UNKNOWN, s.get("f"), "a loop stays unknown");
		assertEquals(QuestStatus.UNKNOWN, s.get("g"));
		assertEquals(1, s.counts().get(QuestStatus.DONE));

		// c done (b's advancement still says no): finishing c proves a and b were finished
		advs.set(2, adv("t:c", "Gamma I", true));
		s = QuestStatuses.compute(data, matcher.completion(data, advs));
		assertEquals(QuestStatus.DONE, s.get("b"));
		assertEquals(QuestStatus.DONE, s.get("c"));
		assertEquals(QuestStatus.LOCKED, s.get("d"), "b done (inferred), but d still needs e");
	}

	@Test
	void unknownPrerequisiteMakesUnknown() {
		QuestData data = QuestData.parse(SMALL);
		// only b's advancement known (not done); a unknown
		QuestStatuses s = QuestStatuses.compute(data, new QuestMatcher(Map.of()).completion(data, List.of(adv("t:b", "Beta", false))));
		assertEquals(QuestStatus.UNKNOWN, s.get("a"));
		assertEquals(QuestStatus.UNKNOWN, s.get("b"), "known not done, but its prerequisite is unknown");
		assertEquals(QuestStatus.LOCKED, s.get("c"), "b isn't done");
	}

	@Test
	void suggestionsForAuthor() {
		QuestData data = QuestData.parse(SMALL);
		List<AdvancementInfo> dump = List.of(adv("test:quests/alpha", "Alpha Start", true), adv("test:quests/delta_done", "Finished!", true),
				new AdvancementInfo("test:x/eps", "Wanderer", "You helped with the Epsilon request", null, false, 0, 1, false, "task"),
				adv("test:quests/unrelated", "Fishing", false));
		String json = MatchSuggestions.toJson(data, new QuestMatcher(Map.of()), dump, "advancements-test.json");
		assertTrue(json.contains("\"matchedNow\": 1"), json);
		assertTrue(json.contains("\"d\": \"test:quests/delta_done\""), "id names the quest → sure enough for overrides: " + json);
		assertTrue(json.contains("\"e (Epsilon)\""), json);
		assertTrue(json.contains("test:quests/unrelated"), "quest-like advancement nobody took");
		List<MatchSuggestions.Suggestion> best = MatchSuggestions.suggest(data.get("e"), dump);
		assertEquals("test:x/eps", best.get(0).advancement().id());
	}
}
