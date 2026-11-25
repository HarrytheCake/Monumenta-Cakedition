package io.github.harrythecake.cakemonu.quest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The quest book's pages and the HUD tracker's state and maths. */
class QuestBookAndTrackerTest {
	/** Labels that show the key and arguments, so the tests see which text went where. */
	static final QuestBookPages.Labels KEYS = (key, args) -> args.length == 0 ? key : key + Arrays.toString(args);

	static QuestStatuses statuses(QuestData data) {
		List<AdvancementInfo> advs = List.of(QuestModelTest.adv("t:a", "Alpha Start", true), QuestModelTest.adv("t:b", "Beta", false));
		return QuestStatuses.compute(data, new QuestMatcher(Map.of()).completion(data, advs));
	}

	@Test
	void bookHasEveryPageAndLinksBetweenThem() {
		QuestData data = QuestData.parse(QuestModelTest.SMALL);
		QuestBookPages.Options all = new QuestBookPages.Options(true, true, true, "a", 0, true, 2);
		Map<String, String> files = QuestBookPages.files(data, statuses(data), KEYS, "en_us", all);
		assertTrue(files.containsKey("book.json"));
		assertTrue(files.get("book.json").contains("\"en_us\": \"cakemonu.quests.book.title\""));
		assertTrue(files.containsKey("en_us/index.md"));
		assertTrue(files.containsKey("en_us/main.md"));
		assertTrue(files.containsKey("en_us/region-one/index.md"));
		assertTrue(files.containsKey("en_us/region-three/index.md"));
		assertEquals("region-one/a", QuestBookPages.path(data.get("a")));
		assertEquals("kings-valley", QuestBookPages.regionSlug("King's Valley"));

		String a = files.get("en_us/region-one/a.md");
		assertTrue(a.startsWith("---\ntitle: \"✔ Alpha Start\"\norder: 100\n---\n"), a);
		assertTrue(a.contains("[cakemonu.quests.action.track](cakemonu:track/a)"), a);
		assertTrue(a.contains("[cakemonu.quests.action.hud](cakemonu:hud/a)"), "tracking step 0, not the giver: " + a);
		assertTrue(a.contains("[cakemonu.quests.action.wiki](cakemonu:wiki/a)"));
		assertTrue(a.contains("1. Go there `10 64 20` (Someone) [cakemonu.quests.action.map](cakemonu:track/a/0) [cakemonu.quests.action.untrack](cakemonu:untrack)"), a);
		assertTrue(a.contains("  - cakemonu.quests.or Or ask again"), a);
		assertTrue(a.contains("`1 2 3`"), "giver coordinates");
		assertTrue(a.contains("(https://example.org/wiki/Alpha_Start)"), "credit links the page");
		assertTrue(a.contains("(https://creativecommons.org/licenses/by-sa/4.0/)"), "license");
		assertTrue(a.contains("- ○ [Beta (Quest)](../region-one/b)"), "unlocks, with status: " + a);

		String c = files.get("en_us/region-two/c.md");
		assertTrue(c.contains("- ○ [Beta (Quest)](../region-one/b)"), "prerequisite link: " + c);
		assertTrue(c.contains("cakemonu.quests.wikiSays Beta; Finish a dungeon"), c);
		assertTrue(c.contains("cakemonu.quests.noSteps"));
		assertFalse(c.contains("cakemonu:track/c"), "no coordinates, no Track");

		String main = files.get("en_us/main.md");
		assertTrue(main.indexOf("[Alpha Start]") < main.indexOf("[Beta (Quest)]"), main);
		assertTrue(main.contains("cakemonu.quests.main.spec"));
		assertTrue(files.get("en_us/index.md").contains("[cakemonu.quests.action.untrack](cakemonu:untrack)"), "tracked quest on the home page");
	}

	@Test
	void withoutOtherModsOnlyCoordinatesInChat() {
		QuestData data = QuestData.parse(QuestModelTest.SMALL);
		Map<String, String> files = QuestBookPages.files(data, QuestStatuses.EMPTY, KEYS, "zh_cn",
				new QuestBookPages.Options(false, false, false, null, -1, false, 0));
		String a = files.get("zh_cn/region-one/a.md");
		assertTrue(a.startsWith("---\ntitle: \"? Alpha Start\""), "unknown status off a server");
		assertTrue(a.contains("[cakemonu.quests.action.coords](cakemonu:track/a)"), a);
		assertFalse(a.contains("cakemonu:hud/"));
		assertFalse(a.contains("cakemonu:wiki/"));
		assertTrue(files.get("zh_cn/index.md").contains("cakemonu.quests.how.noServer"));
	}

	@Test
	void wikiTextIsEscaped() {
		assertEquals("a \\*b\\* \\[c\\](d) \\<e\\> \\#f \\|g \\_h\\_", QuestBookPages.esc("a *b* [c](d) <e> #f |g _h_"));
		assertEquals("\\- not a list", QuestBookPages.esc("- not a list"));
		assertEquals("a-b c", QuestBookPages.esc("a-b\nc"));
		assertEquals("[x \\[1\\]](a/b%20c%29)", QuestBookPages.link("x [1]", "a/b c)"));
	}

	@Test
	void trackerFileAndTarget(@TempDir Path dir) throws Exception {
		QuestData data = QuestData.parse(QuestModelTest.SMALL);
		QuestTracker t = new QuestTracker();
		assertNull(t.target(data));
		t.track("a", -1);
		QuestTracker.Target target = t.target(data);
		assertNotNull(target);
		assertEquals("Made-up Giver", target.label());
		assertEquals("test:one", target.dimension());
		t.track("a", 0);
		assertEquals("Someone", t.target(data).label());
		t.track("a", 1);
		assertNull(t.target(data), "a step without coordinates leads nowhere");
		t.track("a", 0);
		t.place(new QuestTracker.Place(1, 0.5, -6, 10));
		Path file = dir.resolve("quest-tracker.json");
		t.write(file);
		QuestTracker back = QuestTracker.read(file);
		assertEquals("a", back.quest());
		assertEquals(0, back.step());
		assertEquals(new QuestTracker.Place(1, 0.5, -6, 10), back.place());
		back.track(null, 3);
		back.write(file);
		QuestTracker none = QuestTracker.read(file);
		assertNull(none.quest());
		assertEquals(-1, none.step());
		assertNull(QuestTracker.read(dir.resolve("missing.json")).quest());
	}

	@Test
	void placeKeepsItsCornerAndArrowsPointTheRightWay() {
		QuestTracker.Place p = QuestTracker.Place.fromBox(470 - 120, 260 - 30, 120, 30, 480, 270);
		assertEquals(1, p.anchorX());
		assertEquals(1, p.anchorY());
		assertArrayEquals(new double[] {350, 230, 120, 30}, p.box(480, 270, 120, 30));
		assertArrayEquals(new double[] {510, 320, 120, 30}, p.box(640, 360, 120, 30), "same distance from the corner");
		assertArrayEquals(new double[] {0, 0, 120, 30}, new QuestTracker.Place(0, 0, -50, -50).box(480, 270, 120, 30), "kept on screen");

		Quest.Place south = new Quest.Place("", 0, 64, 100);
		Quest.Place east = new Quest.Place("", 100, 64, 0);
		Quest.Place north = new Quest.Place("", 0, 64, -100);
		assertEquals(0, QuestTracker.arrow(0.5, 0.5, 0, south), "facing south, it's ahead");
		assertEquals(6, QuestTracker.arrow(0.5, 0.5, 0, east), "facing south, east is on the left");
		assertEquals(4, QuestTracker.arrow(0.5, 0.5, 0, north), "behind");
		assertEquals(0, QuestTracker.arrow(0.5, 0.5, -90, east), "facing east");
		assertEquals(2, QuestTracker.arrow(0.5, 0.5, 180, east), "facing north, east is on the right");
		assertEquals(1, QuestTracker.arrow(0.5, 0.5, 180 + 360, new Quest.Place("", 100, 64, -100)), "ahead right, any yaw turn");
		assertEquals(100, QuestTracker.distance(0.5, 0.5, south), 0.001);
		assertEquals(-90, QuestTracker.relativeAngle(0.5, 0.5, 0, east), 0.001, "a quarter turn left");
		assertEquals(45, QuestTracker.relativeAngle(0.5, 0.5, 180, new Quest.Place("", 100, 64, -100)), 0.5);
	}
}
