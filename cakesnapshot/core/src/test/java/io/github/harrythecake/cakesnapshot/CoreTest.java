package io.github.harrythecake.cakesnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.harrythecake.cakesnapshot.Boxes.Box;
import io.github.harrythecake.cakesnapshot.Planner.Live;
import io.github.harrythecake.cakesnapshot.Planner.Op;
import io.github.harrythecake.cakesnapshot.Planner.Plan;
import io.github.harrythecake.cakesnapshot.Planner.Target;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreTest {
	@TempDir
	Path dir;

	private static final List<Box> PARENT = List.of(
			new Box(3, "minecraft:red_shulker_box", "Potions", "Potions", ""),
			new Box(1, "minecraft:blue_shulker_box", "Potions", "Potions", ""),
			new Box(5, "minecraft:shulker_box", null, "Shulker Box", ""),
			new Box(7, "minecraft:purple_shulker_box", null, "C.H.A.R.M. 2000", "CharmLockBox"));

	@Test
	void findByNameGivesEveryBoxWithThatNameInSlotOrder() {
		Member m = Member.shulker(Member.Parent.ENDER_CHEST, 3, "minecraft:red_shulker_box", "Potions");
		assertEquals(Member.FindBy.NAME, m.findBy);
		Boxes.Found f = Boxes.find(m, PARENT);
		assertEquals(2, f.boxes().size());
		assertEquals(1, f.boxes().get(0).slot());
		assertEquals(3, f.boxes().get(1).slot());
	}

	@Test
	void findBySlotChecksTheItemKind() {
		Member m = Member.shulker(Member.Parent.INVENTORY, 5, "minecraft:shulker_box", null);
		assertEquals(Member.FindBy.SLOT, m.findBy);
		assertEquals(1, Boxes.find(m, PARENT).boxes().size());
		m.itemId = "minecraft:green_shulker_box";
		Boxes.Found f = Boxes.find(m, PARENT);
		assertTrue(f.moved());
		assertTrue(f.boxes().isEmpty());
		m.slot = 20;
		assertTrue(Boxes.find(m, PARENT).moved());
	}

	@Test
	void neverClickBoxes() {
		assertTrue(Boxes.neverClick(PARENT.get(3), false));
		assertFalse(Boxes.neverClick(PARENT.get(0), false));
		assertTrue(Boxes.neverClick(new Box(0, "x", null, "Carrier of Emotion", ""), true));
		assertTrue(Boxes.neverClick(new Box(0, "x", null, "Ender Chest Expansion", ""), false));
		assertFalse(Boxes.neverClick(new Box(0, "x", null, "Ender Chest Expansion", ""), true));
		assertTrue(Boxes.neverClick(new Box(0, "x", null, "Lockbox", ""), true));
	}

	@Test
	void enderChestItemByName() {
		assertTrue(Boxes.isEnderChestItem("Remnant of the Rose", List.of("Remnant of the Rose")));
		assertTrue(Boxes.isEnderChestItem("remnant of the rose", List.of("Remnant of the Rose")));
		assertFalse(Boxes.isEnderChestItem("Rose", List.of("Remnant of the Rose")));
		assertFalse(Boxes.isEnderChestItem("Anything", List.of(" ")));
	}

	@Test
	void groupsRoundTripAndBrokenFile() throws Exception {
		Path f = dir.resolve("groups.json5");
		Groups g = new Groups();
		Group gr = new Group(g.freshName("Group"));
		gr.showOnOpen = true;
		assertTrue(gr.add(Member.shulker(Member.Parent.ENDER_CHEST, 3, "minecraft:red_shulker_box", "Potions")));
		assertFalse(gr.add(Member.shulker(Member.Parent.ENDER_CHEST, 9, "minecraft:red_shulker_box", "Potions")));
		assertTrue(gr.add(Member.command("/ps ", "Player Stats Calculator")));
		assertFalse(gr.add(Member.command("ps", "x")));
		assertTrue(gr.add(Member.of(Member.Kind.INVENTORY)));
		g.groups.add(gr);
		g.save(f);
		assertTrue(Files.readString(f).startsWith("//"));
		Groups back = Groups.load(f);
		assertEquals(1, back.groups.size());
		assertEquals("Group 1", back.groups.get(0).name);
		assertEquals(3, back.groups.get(0).members.size());
		assertEquals("ps", back.groups.get(0).members.get(1).command);
		assertEquals("cmd:ps", back.groups.get(0).members.get(1).snapshotKey());
		assertEquals("Group 2", back.freshName("Group"));
		assertTrue(back.groups.get(0).triggeredBy(Member.Kind.ENDER_CHEST));
		assertTrue(back.groups.get(0).triggeredBy(Member.Kind.COMMAND));

		Files.writeString(f, "{ groups: [ nope", StandardCharsets.UTF_8);
		assertTrue(Groups.load(f).groups.isEmpty());
		assertTrue(Files.exists(dir.resolve("groups.json5.broken")));

		Files.writeString(f, "{ format: 99, groups: [] }", StandardCharsets.UTF_8);
		assertTrue(Groups.load(f).groups.isEmpty());
	}

	@Test
	void settingsDefaultsAndClamping() throws Exception {
		Path f = dir.resolve("config.json5");
		Settings s = Settings.load(f);
		assertTrue(Files.exists(f));
		assertEquals(List.of("right", "left", "below"), s.sides());
		Files.writeString(f, "// c\n{ minScale: 0.1, tileOrder: \"below, nope, right\", lockoutTicks: 5 }", StandardCharsets.UTF_8);
		s = Settings.load(f);
		assertEquals(0.3, s.minScale, 1e-9);
		assertEquals(List.of("below", "right"), s.sides());
		assertEquals(5, s.lockoutTicks);
		assertEquals(List.of("Remnant of the Rose"), s.enderChestItems);
	}

	@Test
	void snapshotsRoundTripOnlyWhenChanged() throws Exception {
		Path f = dir.resolve("s/snapshots.json");
		Snapshots s = new Snapshots();
		s.put("cmd:ps", new Snapshots.Snapshot("{\"text\":\"t\"}", 6, List.of("", "{id:\"minecraft:stone\",Count:1b}"), 1000));
		s.saveIfChanged(f);
		Snapshots back = Snapshots.load(f);
		assertEquals(6, back.get("cmd:ps").rows);
		assertEquals(2, back.get("cmd:ps").items.size());
		Files.delete(f);
		back.put("cmd:ps", new Snapshots.Snapshot("{\"text\":\"t\"}", 6, List.of("", "{id:\"minecraft:stone\",Count:1b}"), 5000));
		back.saveIfChanged(f);
		assertFalse(Files.exists(f), "same contents: no write");
		assertEquals(5000, back.get("cmd:ps").time);
		assertEquals("play.example.com_25565", Snapshots.folderName("Play.Example.com:25565"));
	}

	@Test
	void plansFollowTheReachabilityTable() {
		Target invBox = new Target(Member.Kind.SHULKER, Member.Parent.INVENTORY, 12, null);
		Target ecBox = new Target(Member.Kind.SHULKER, Member.Parent.ENDER_CHEST, 4, null);
		Target ps = new Target(Member.Kind.COMMAND, null, -1, "ps");
		Target inv = new Target(Member.Kind.INVENTORY, null, -1, null);
		Target ec = new Target(Member.Kind.ENDER_CHEST, null, -1, null);

		assertEquals(ops(Op.CLICK_INVENTORY, Op.WAIT_SCREEN), ops(Planner.plan(Live.ENDER_CHEST, invBox, -1)));
		assertEquals(ops(Op.CLICK_INVENTORY, Op.WAIT_SCREEN), ops(Planner.plan(Live.SHULKER, invBox, -1)));
		assertEquals(ops(Op.CLOSE, Op.OPEN_INVENTORY, Op.CLICK_INVENTORY, Op.WAIT_SCREEN), ops(Planner.plan(Live.COMMAND, invBox, -1)),
				"/ps takes inventory clicks for itself: go through the inventory");
		assertEquals(ops(Op.OPEN_INVENTORY, Op.CLICK_INVENTORY, Op.WAIT_SCREEN), ops(Planner.plan(Live.NONE, invBox, -1)));

		assertEquals(ops(Op.CLICK_TOP, Op.WAIT_SCREEN), ops(Planner.plan(Live.ENDER_CHEST, ecBox, -1)));
		Plan p = Planner.plan(Live.SHULKER, ecBox, -1);
		assertNotNull(p.unreachable());
		assertTrue(p.steps().isEmpty());
		p = Planner.plan(Live.SHULKER, ecBox, 30);
		assertEquals(ops(Op.CLOSE, Op.OPEN_INVENTORY, Op.CLICK_INVENTORY, Op.WAIT_SCREEN, Op.CLICK_TOP, Op.WAIT_SCREEN), ops(p));
		assertEquals(30, p.steps().get(2).arg());
		assertEquals(4, p.steps().get(4).arg());
		assertEquals(2, Planner.clicks(p));

		assertEquals(ops(Op.CLOSE, Op.COMMAND, Op.WAIT_SCREEN), ops(Planner.plan(Live.ENDER_CHEST, ps, -1)));
		assertEquals(ops(Op.COMMAND, Op.WAIT_SCREEN), ops(Planner.plan(Live.INVENTORY, ps, -1)));
		assertEquals("ps", Planner.plan(Live.NONE, ps, -1).steps().get(0).text());

		assertTrue(Planner.plan(Live.INVENTORY, inv, -1).alreadyLive());
		assertEquals(ops(Op.CLOSE, Op.OPEN_INVENTORY), ops(Planner.plan(Live.COMMAND, inv, -1)));
		assertTrue(Planner.plan(Live.ENDER_CHEST, ec, -1).alreadyLive());
		assertNotNull(Planner.plan(Live.INVENTORY, ec, -1).unreachable());
		assertEquals(ops(Op.CLICK_INVENTORY, Op.WAIT_SCREEN), ops(Planner.plan(Live.INVENTORY, ec, 7)));
		assertNull(Planner.plan(Live.INVENTORY, ec, 7).unreachable());
	}

	@Test
	void layoutShrinksThenPages() {
		TileLayout.Rect screen = new TileLayout.Rect(0, 14, 480, 256);
		TileLayout.Rect panel = new TileLayout.Rect(152, 45, 176, 166);
		List<String> sides = List.of("right", "left", "below");
		List<int[]> sizes = new ArrayList<>();
		sizes.add(new int[] {176, 90});
		TileLayout.Result r = TileLayout.layout(sizes, screen, panel, sides, 0.5, 0);
		assertEquals(1, r.places().size());
		assertTrue(r.places().get(0).x() >= panel.x() + panel.w(), "first tile right of the panel");
		for (int i = 0; i < 5; i++) {
			sizes.add(new int[] {176, 90});
		}
		r = TileLayout.layout(sizes, screen, panel, sides, 0.5, 0);
		assertEquals(6, r.places().size());
		assertTrue(r.scale() < 1);
		for (TileLayout.Place p : r.places()) { // nothing overlaps the panel
			double w = 176 * r.scale(), h = 90 * r.scale();
			boolean overlaps = p.x() < panel.x() + panel.w() && p.x() + w > panel.x() && p.y() < panel.y() + panel.h() && p.y() + h > panel.y();
			assertFalse(overlaps);
		}
		for (int i = 0; i < 30; i++) {
			sizes.add(new int[] {176, 90});
		}
		r = TileLayout.layout(sizes, screen, panel, sides, 0.5, 0);
		assertEquals(0.5, r.scale(), 1e-9);
		assertTrue(r.pages() > 1);
		TileLayout.Result last = TileLayout.layout(sizes, screen, panel, sides, 0.5, 99);
		assertFalse(last.places().isEmpty());
	}

	@Test
	void ages() {
		assertEquals("cakesnapshot.age.now", Age.of(0, 30_000).key());
		assertEquals(3, Age.of(0, 180_000).amount());
		assertEquals("cakesnapshot.age.hours", Age.of(0, 7_200_000).key());
	}

	private static List<Op> ops(Op... ops) {
		return List.of(ops);
	}

	private static List<Op> ops(Plan p) {
		return p.steps().stream().map(Planner.Step::op).toList();
	}
}
