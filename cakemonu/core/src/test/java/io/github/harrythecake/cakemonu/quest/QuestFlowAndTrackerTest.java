package io.github.harrythecake.cakemonu.quest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The quest flowchart's layout, and the HUD tracker's state and maths. */
class QuestFlowAndTrackerTest {
	private static List<String> ids(QuestFlow.Graph g, boolean stubs) {
		return g.nodes().stream().filter(n -> n.stub() == stubs).map(QuestFlow.Node::quest).toList();
	}

	private static Set<String> edges(QuestFlow.Graph g) {
		return g.edges().stream()
				.map(e -> (g.nodes().get(e.from()).stub() ? "stub:" : "") + g.nodes().get(e.from()).quest() + ">" + g.nodes().get(e.to()).quest())
				.collect(Collectors.toSet());
	}

	@Test
	void viewsAndLayers() {
		QuestData data = QuestData.parse(QuestModelTest.SMALL);
		assertEquals(List.of("main", "Region One", "Region Two", "Region Three"), QuestFlow.views(data));

		QuestFlow.Graph one = QuestFlow.layout(data, "Region One");
		assertEquals(Set.of("a>b"), edges(one));
		QuestFlow.Node a = one.nodes().get(one.indexOf("a"));
		QuestFlow.Node b = one.nodes().get(one.indexOf("b"));
		assertTrue(b.x() > a.x(), "a quest sits right of its prerequisite");
		assertEquals(-1, one.gridTop(), "nothing unlinked");
		assertEquals("b", one.at(b.x() + 5, b.y() + 5).quest());
		assertNull(one.at(-50, -50));

		// Region Two: b comes from Region One (stubs in front of c and d), e is here
		QuestFlow.Graph two = QuestFlow.layout(data, "Region Two");
		assertEquals(List.of("b", "b"), ids(two, true));
		assertEquals(Set.of("stub:b>c", "stub:b>d", "e>d"), edges(two));
		QuestFlow.Node d = two.nodes().get(two.indexOf("d"));
		QuestFlow.Node e = two.nodes().get(two.indexOf("e"));
		assertTrue(d.x() > e.x());
		for (QuestFlow.Node n : two.nodes()) {
			if (n.stub()) {
				assertEquals(0, n.x(), "stubs in the first column");
				assertTrue(n.h() < QuestFlow.NODE_H);
			}
		}

		// Main story: a > b linked; e (a specialization trial) has no main links: in the grid under the heading
		QuestFlow.Graph main = QuestFlow.layout(data, QuestFlow.MAIN);
		assertEquals(Set.of("a>b"), edges(main));
		assertTrue(main.gridTop() >= 0);
		assertTrue(main.nodes().get(main.indexOf("e")).y() > main.gridTop());

		// a prerequisite loop doesn't hang or lose quests
		QuestFlow.Graph three = QuestFlow.layout(data, "Region Three");
		assertEquals(Set.of("f", "g"), Set.copyOf(ids(three, false)));

		assertEquals(Set.of("a", "b", "e"), QuestFlow.ancestors(data, "d"));
		assertEquals("Region Two", QuestFlow.home(data.get("e")));
	}

	@Test
	void realQuestsNeverOverlap() throws Exception {
		QuestData data = QuestData.builtin();
		int shown = 0;
		for (String view : QuestFlow.views(data)) {
			QuestFlow.Graph g = QuestFlow.layout(data, view);
			List<QuestFlow.Node> n = g.nodes();
			for (int i = 0; i < n.size(); i++) {
				QuestFlow.Node p = n.get(i);
				assertTrue(p.x() >= 0 && p.y() >= 0 && p.x() + p.w() <= g.width() && p.y() + p.h() <= g.height(),
						view + ": " + p + " inside " + g.width() + "x" + g.height());
				for (int j = i + 1; j < n.size(); j++) {
					QuestFlow.Node o = n.get(j);
					boolean overlap = p.x() < o.x() + o.w() && o.x() < p.x() + p.w() && p.y() < o.y() + o.h() && o.y() < p.y() + p.h();
					assertFalse(overlap, view + ": " + p + " overlaps " + o);
				}
			}
			for (QuestFlow.Edge e : g.edges()) {
				assertTrue(n.get(e.to()).x() > n.get(e.from()).x(), view + ": lines run left to right");
			}
			if (!view.equals(QuestFlow.MAIN)) {
				shown += ids(g, false).size();
			}
		}
		assertEquals(data.size(), shown, "every quest is in its region's tab once");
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
