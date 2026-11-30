package io.github.harrythecake.cakemap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.harrythecake.cakemap.core.Waypoint;
import io.github.harrythecake.cakemap.core.WaypointKind;
import io.github.harrythecake.cakemap.core.WaypointStore;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** CakeMapApi.track: a built-in waypoint when the server has it, else one temporary waypoint. */
class ApiTest {
	@AfterEach
	void disconnect() {
		CakeMapApi.connect(() -> null);
	}

	@Test
	void tracksBuiltinOrOneTemporary(@TempDir Path dir) {
		assertEquals("", CakeMapApi.track("test:one", 1, 2, 3, "Somewhere", ""), "no map open");
		WaypointStore store = new WaypointStore(dir.resolve("waypoints.json"));
		Waypoint giver = new Waypoint("Made-up Giver: Made-up Quest", WaypointKind.QUEST, "test:one", 10, 64, 20);
		giver.id = "wiki:quest/Made-up Giver/10,20";
		store.setBuiltin(List.of(giver));
		CakeMapApi.connect(() -> store);

		assertEquals("builtin", CakeMapApi.track("test:one", 10, 64, 20, "Made-up Giver", "wiki:quest/Made-up Giver/10,20"));
		assertEquals("wiki:quest/Made-up Giver/10,20", store.tracked().id);
		assertTrue(store.temporary().isEmpty());

		assertEquals("temporary", CakeMapApi.track("test:two", -5, 70, 8, "Step 2", "wiki:quest/Nobody/0,0"));
		assertEquals("Step 2", store.tracked().name);
		assertEquals("test:two", store.tracked().dimension);
		assertEquals(WaypointKind.QUEST_OBJECTIVE, store.tracked().kind());
		assertEquals("temporary", CakeMapApi.track("test:two", 7, 70, 8, "Step 3", ""));
		assertEquals(1, store.temporary().size(), "a new one replaces the API's earlier one");
		assertEquals("Step 3", store.tracked().name);

		// untrack: the API's temporary waypoint goes, tracking stops
		assertTrue(CakeMapApi.untrack());
		assertEquals(null, store.tracked());
		assertTrue(store.temporary().isEmpty());
		assertEquals(false, CakeMapApi.untrack(), "nothing of the API's left");

		// a built-in tracked by the API is untracked; one the player tracked afterwards is left alone
		CakeMapApi.track("test:one", 10, 64, 20, "Made-up Giver", "wiki:quest/Made-up Giver/10,20");
		Waypoint mine = new Waypoint("My spot", WaypointKind.PLAYER, "test:one", 1, 64, 1);
		store.add(mine);
		store.track(mine);
		assertEquals(false, CakeMapApi.untrack());
		assertEquals("My spot", store.tracked().name);
	}
}
