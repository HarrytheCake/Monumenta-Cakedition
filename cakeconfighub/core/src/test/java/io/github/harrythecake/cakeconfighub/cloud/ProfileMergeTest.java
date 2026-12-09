package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileMergeTest {
	static Map<String, Object> p(String json5) {
		return Json.parseObject(json5, "test");
	}

	static Object value(Map<String, Object> profile, String id) {
		return Json.obj(Json.obj(profile.get("settings")).get(id)).get("value");
	}

	@Test
	void newestChangePerSettingWins() {
		Map<String, Object> local = p("{ format: 1, name: 'Main', settings: {"
				+ " 'minecraft:fov': { type: 'number', value: 90, changed: '2026-12-02T10:00:00Z', by: 'A' },"
				+ " 'minecraft:guiScale': { type: 'number', value: 2, changed: '2026-12-02T12:00:00Z', by: 'A' } } }");
		Map<String, Object> remote = p("{ format: 1, name: 'Main', settings: {"
				+ " 'minecraft:fov': { type: 'number', value: 100, changed: '2026-12-02T11:00:00Z', by: 'B' },"
				+ " 'minecraft:guiScale': { type: 'number', value: 4, changed: '2026-12-02T09:00:00Z', by: 'B' },"
				+ " 'zoomify:initialZoom': { type: 'number', value: 4, changed: '2026-12-01T09:00:00Z', by: 'B' } } }");
		ProfileMerge.Result r = ProfileMerge.merge(local, remote, null);
		assertEquals(100L, value(r.shared(), "minecraft:fov"));
		assertEquals(2L, value(r.shared(), "minecraft:guiScale"));
		assertEquals(4L, value(r.shared(), "zoomify:initialZoom"), "an id only one side has is kept");
		assertEquals(1, r.pushed());
		assertEquals(2, r.pulled());
	}

	@Test
	void equalTimesPickTheSameWinnerOnBothSides() {
		Map<String, Object> a = p("{ format: 1, settings: { x: { type: 'number', value: 1, changed: '2026-12-02T10:00:00Z', by: 'A' } } }");
		Map<String, Object> b = p("{ format: 1, settings: { x: { type: 'number', value: 2, changed: '2026-12-02T10:00:00.000Z', by: 'B' } } }");
		assertEquals(Json.canonical(ProfileMerge.merge(a, b, null).shared()), Json.canonical(ProfileMerge.merge(b, a, null).shared()));
	}

	@Test
	void deviceOnlyValuesNeverTravelAndStayHere() {
		Map<String, Object> local = p("{ format: 1, settings: {}, device: { 'dev-a': { 'minecraft:renderDistance': { type: 'number', value: 10 } } } }");
		Map<String, Object> remote = p("{ format: 1, settings: {}, device: { 'dev-b': { 'minecraft:renderDistance': { type: 'number', value: 6 } } } }");
		ProfileMerge.Result r = ProfileMerge.merge(local, remote, null);
		assertFalse(r.shared().containsKey("device"), "the server never gets device-only values");
		Map<String, Object> here = ProfileMerge.local(r.shared(), local);
		assertEquals(Json.canonical(local.get("device")), Json.canonical(here.get("device")), "this PC's section is kept, no other PC's comes in");
		assertFalse(Json.canonical(here).contains("dev-b"));
		assertFalse(ProfileMerge.local(r.shared(), null).containsKey("device"));
	}

	@Test
	void untimedPartsGoToTheSideThatChangedThem() {
		Map<String, Object> base = p("{ format: 1, name: 'Main', groups: { keys: true, vanilla: true, mods: true }, settings: {} }");
		ProfileMerge.Result first = ProfileMerge.merge(base, base, null);

		Map<String, Object> localChanged = p("{ format: 1, name: 'Main', groups: { keys: true, vanilla: true, mods: false }, settings: {} }");
		ProfileMerge.Result r1 = ProfileMerge.merge(localChanged, base, first.parts());
		assertEquals(false, Json.obj(r1.shared().get("groups")).get("mods"), "only this PC changed it: this PC's goes up");

		Map<String, Object> remoteChanged = p("{ format: 1, name: 'Main', groups: { keys: false, vanilla: true, mods: true }, settings: {} }");
		ProfileMerge.Result r2 = ProfileMerge.merge(base, remoteChanged, first.parts());
		assertEquals(false, Json.obj(r2.shared().get("groups")).get("keys"), "only the server's changed: it comes down");

		ProfileMerge.Result r3 = ProfileMerge.merge(localChanged, remoteChanged, first.parts());
		assertEquals(Json.canonical(remoteChanged.get("groups")), Json.canonical(r3.shared().get("groups")), "both changed: the server's wins");

		ProfileMerge.Result r4 = ProfileMerge.merge(localChanged, remoteChanged, null);
		assertEquals(Json.canonical(remoteChanged.get("groups")), Json.canonical(r4.shared().get("groups")), "never synced before: the server's");
	}

	@Test
	void unknownPartsAndEntriesTravelUnchanged() {
		Map<String, Object> local = p("{ format: 1, settings: { 'new:thing': { type: 'gradient', value: ['#fff', '#000'], changed: '2026-12-02T10:00:00Z' } },"
				+ " deviceOnly: { 'minecraft:fov': true }, futureField: { a: 1 } }");
		ProfileMerge.Result r = ProfileMerge.merge(local, null, null);
		String text = Json.canonical(r.shared());
		assertTrue(text.contains("gradient"));
		assertTrue(text.contains("futureField"));
		assertTrue(text.contains("deviceOnly"), "hand marks travel: other PCs should know the setting is device-only");
	}

	@Test
	void aNewerFormatIsRefused() {
		Map<String, Object> newer = p("{ format: 2, settings: {} }");
		assertThrows(ProfileMerge.NewerFormat.class, () -> ProfileMerge.merge(null, newer, null));
		assertThrows(ProfileMerge.NewerFormat.class, () -> ProfileMerge.merge(newer, null, null));
	}
}
