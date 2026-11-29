package io.github.harrythecake.cakemap;

import io.github.harrythecake.cakemap.core.BuiltinEdits;
import io.github.harrythecake.cakemap.core.RegionData;
import io.github.harrythecake.cakemap.core.StaticCuts;
import io.github.harrythecake.cakemap.core.Waypoint;
import io.github.harrythecake.cakemap.core.WaypointKind;
import io.github.harrythecake.cakemap.core.WaypointStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Dev mode's static-map cuts and built-in waypoint edits. */
class DevEditsTest {
	private static final String ISLES = "monumenta:isles";

	@TempDir
	Path dir;

	@Test
	void cutErasesInsideCropKeepsOnlyInside() {
		StaticCuts c = new StaticCuts();
		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CUT, 20, 20, 10, 10)); // corners in any order
		assertTrue(c.removed(ISLES, 10, 10));
		assertTrue(c.removed(ISLES, 20, 20), "both corners count");
		assertFalse(c.removed(ISLES, 21, 15));
		assertFalse(c.removed("monumenta:valley", 15, 15), "other dimensions untouched");

		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CROP, 0, 0, 100, 100));
		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CROP, 50, 50, 200, 200));
		assertTrue(c.removed(ISLES, 40, 60), "outside the second crop");
		assertTrue(c.removed(ISLES, 150, 150), "outside the first crop");
		assertFalse(c.removed(ISLES, 75, 75), "what both crops keep");
		assertThrows(IllegalArgumentException.class, () -> StaticCuts.Cut.of(ISLES, "blur", 0, 0, 1, 1));
	}

	@Test
	void undoTakesTheNewestOfThatDimension() {
		StaticCuts c = new StaticCuts();
		StaticCuts.Cut a = StaticCuts.Cut.of(ISLES, StaticCuts.CUT, 0, 0, 5, 5);
		StaticCuts.Cut b = StaticCuts.Cut.of("monumenta:valley", StaticCuts.CUT, 0, 0, 5, 5);
		c.add(a);
		c.add(b);
		int rev = c.revision();
		assertEquals(a, c.undo(ISLES));
		assertTrue(c.revision() > rev);
		assertNull(c.undo(ISLES));
		assertEquals(List.of(b), c.of("monumenta:valley"));
	}

	@Test
	void regionPixelsAndSamples() {
		StaticCuts c = new StaticCuts();
		// region (1, 0) is blocks 512..1023; cut its first 10 columns
		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CUT, 512, 0, 521, 511));
		assertTrue(c.touches(ISLES, 1, 0));
		assertFalse(c.touches(ISLES, 2, 0));
		int[] argb = new int[RegionData.AREA];
		Arrays.fill(argb, 0xFF336699);
		assertEquals(RegionData.AREA - 10 * 512, c.apply(ISLES, 1, 0, argb));
		assertEquals(0, argb[9]);
		assertEquals(0xFF336699, argb[10]);
		short[] samples = new short[64 * 64];
		Arrays.fill(samples, (short) 70);
		c.applySamples(ISLES, 1, 0, samples);
		assertEquals(Short.MIN_VALUE, samples[0], "sample at x=516 is cut");
		assertEquals(70, samples[1], "x=524 is outside the cut");
	}

	@Test
	void cropTouchesRegionsItDoesNotCover() {
		StaticCuts c = new StaticCuts();
		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CROP, 0, 0, 511, 511));
		assertFalse(c.touches(ISLES, 0, 0), "covered whole: unchanged");
		assertTrue(c.touches(ISLES, 3, 3), "outside: all gone");
		int[] argb = new int[RegionData.AREA];
		Arrays.fill(argb, 0xFF000000);
		assertEquals(0, c.apply(ISLES, 3, 3, argb));
	}

	@Test
	void cutsFileRoundTrip() throws Exception {
		StaticCuts c = new StaticCuts();
		c.add(StaticCuts.Cut.of(ISLES, StaticCuts.CROP, -100, -200, 300, 400));
		Path f = dir.resolve("monumenta/static-cuts.json");
		c.save(f);
		StaticCuts back = StaticCuts.load(f);
		assertEquals(c.of(ISLES), back.of(ISLES));
		assertTrue(StaticCuts.load(dir.resolve("missing.json")).isEmpty());
	}

	private static Waypoint wp(String id, String name, int x) {
		Waypoint w = new Waypoint(name, WaypointKind.POI, ISLES, x, 64, 0);
		w.id = id;
		w.builtin = true;
		return w;
	}

	@Test
	void builtinEditsAddFixRemove() {
		List<Waypoint> wiki = List.of(wp("wiki:npc/A", "A", 1), wp("wiki:npc/B", "B", 2), wp("wiki:npc/C", "C", 3));
		BuiltinEdits e = new BuiltinEdits();
		Waypoint n = e.addNew(new Waypoint("New shop", WaypointKind.POI, ISLES, 10, 70, 20));
		assertTrue(n.id.startsWith(BuiltinEdits.MANUAL));
		Waypoint fixed = wp("ignored", "B (moved)", 99);
		e.update("wiki:npc/B", fixed);
		e.remove("wiki:npc/C");
		List<Waypoint> out = e.apply(wiki);
		assertEquals(3, out.size());
		assertEquals("A", out.get(0).name);
		assertEquals("B (moved)", out.get(1).name);
		assertEquals("wiki:npc/B", out.get(1).id, "a fix keeps the wiki id (bookmarks still match)");
		assertEquals(99, out.get(1).x);
		assertEquals("New shop", out.get(2).name);
		assertTrue(out.stream().allMatch(w -> w.builtin));
		assertTrue(e.isFixed("wiki:npc/B"));
		assertTrue(e.isNew(n.id));

		e.update(n.id, new Waypoint("Renamed shop", WaypointKind.POI, ISLES, 11, 70, 20));
		assertEquals(1, e.newCount(), "editing a new one replaces it");
		e.remove(n.id);
		assertEquals(0, e.newCount());
		assertEquals(0, e.removedCount() - 1, "only C is listed as removed");
		e.resetFix("wiki:npc/B");
		assertEquals(1, e.restoreRemoved());
		assertTrue(e.isEmpty());
	}

	@Test
	void builtinEditsFileIsABuiltinWaypointFile() throws Exception {
		BuiltinEdits e = new BuiltinEdits();
		e.addNew(new Waypoint("New shop", WaypointKind.POI, ISLES, 10, 70, 20));
		e.update("wiki:npc/B", wp("x", "B (moved)", 99));
		e.remove("wiki:npc/C");
		Path f = dir.resolve("dev/monumenta.json");
		e.save(f, "test");
		String json = java.nio.file.Files.readString(f);
		// older CakeMap versions: only the new waypoint, "_" keys ignored
		List<Waypoint> plain = WaypointStore.parseBuiltin(json);
		assertEquals(1, plain.size());
		assertEquals("New shop", plain.get(0).name);
		BuiltinEdits back = BuiltinEdits.load(f);
		assertEquals(1, back.newCount());
		assertEquals(1, back.fixedCount());
		assertEquals(1, back.removedCount());
		// a pack's fixes apply to everything collected so far; its new ones are already in that list
		List<Waypoint> all = new java.util.ArrayList<>(List.of(wp("wiki:npc/B", "B", 2), wp("wiki:npc/C", "C", 3)));
		all.addAll(plain);
		List<Waypoint> fixedAll = back.applyFixes(all);
		assertEquals(2, fixedAll.size());
		assertNotNull(fixedAll.stream().filter(w -> w.name.equals("B (moved)") && w.dimension.equals(ISLES)).findFirst().orElse(null));
	}
}
