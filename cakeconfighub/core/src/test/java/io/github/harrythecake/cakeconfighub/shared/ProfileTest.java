package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The profile format (S1): every value type round trips; unknown parts are kept; newest wins per setting. */
class ProfileTest {
	static final Instant T1 = Instant.parse("2026-12-02T10:00:00Z");
	static final Instant T2 = Instant.parse("2026-12-02T11:00:00Z");

	@Test
	void everyValueTypeRoundTrips() throws Exception {
		Profile p = new Profile("Main");
		p.groups.put(Group.MODS, false);
		p.deviceOnly.put("minecraft:fov", true);
		p.settings.put("minecraft:key.jump", new Profile.Entry(Value.key("key.keyboard.g", List.of("shift", "alt")), T1, "Pack A (Fabric 1.20.4)"));
		p.settings.put("minecraft:fov", new Profile.Entry(Value.number(80), T1, "Pack A"));
		p.settings.put("minecraft:gamma", new Profile.Entry(Value.number(0.35), T1, null));
		p.settings.put("minecraft:autoJump", new Profile.Entry(Value.bool(false), T2, "Pack B"));
		p.settings.put("minecraft:lang", new Profile.Entry(Value.text("zh_cn \"quoted\""), T2, "Pack B"));
		p.settings.put("somemod:barColour", new Profile.Entry(Value.colour(0x80FF8800L, true), T2, "Pack B"));
		p.settings.put("somemod:textColour", new Profile.Entry(Value.colour(0x123456, false), T2, "Pack B"));
		p.device.computeIfAbsent("dev-1", d -> new java.util.TreeMap<>()).put("minecraft:renderDistance", new Profile.Entry(Value.number(12), T1, "Pack A"));
		String text = p.text();
		Profile back = Profile.read(text, "Main.json5");
		assertEquals("Main", back.name);
		assertFalse(back.group(Group.MODS));
		assertTrue(back.group(Group.KEYS));
		assertEquals(Boolean.TRUE, back.deviceOnly.get("minecraft:fov"));
		assertEquals(p.settings.keySet(), back.settings.keySet());
		for (String id : p.settings.keySet()) {
			assertTrue(p.settings.get(id).value().same(back.settings.get(id).value()), id);
			assertEquals(p.settings.get(id).changed(), back.settings.get(id).changed(), id);
			assertEquals(p.settings.get(id).by(), back.settings.get(id).by(), id);
		}
		assertEquals("alt+shift+key.keyboard.g", back.settings.get("minecraft:key.jump").value().asKey().toString());
		assertEquals(List.of("alt", "shift"), back.settings.get("minecraft:key.jump").value().asKey().modifiers());
		assertEquals("#80FF8800", back.settings.get("somemod:barColour").value().asText());
		assertEquals("#123456", back.settings.get("somemod:textColour").value().asText());
		assertTrue(Value.number(12).same(back.entry("minecraft:renderDistance", "dev-1", true).value()));
		assertNull(back.entry("minecraft:renderDistance", "dev-2", true));
		assertEquals(text, back.text(), "writing again gives the same text");
	}

	@Test
	void unknownPartsAreKept() throws Exception {
		String text = """
				{ format: 1, name: "Main", futureField: { a: [1, 2] },
				  settings: {
				    "x:new": { type: "gradient", value: ["#FFFFFF", "#000000"], changed: "2026-12-02T10:00:00Z" },
				    "x:num": { type: "number", value: 3, changed: "2026-12-02T10:00:00Z", by: "Pack A" },
				  } }
				""";
		Profile p = Profile.read(text, "Main.json5");
		assertEquals(1, p.settings.size());
		Profile back = Profile.read(p.text(), "Main.json5");
		assertTrue(back.text().contains("\"x:new\": { type: \"gradient\""));
		assertTrue(back.text().contains("futureField: { a: [1, 2] }"));
		// putting a readable value replaces the unreadable one
		back.put("x:new", new Profile.Entry(Value.text("plain"), T2, "Pack B"), "dev", false);
		assertFalse(back.text().contains("gradient"));
	}

	@Test
	void replaceWithCopiesEverythingButTheName() throws Exception {
		Profile from = Profile.read("""
				{ format: 1, name: "Cloud", futureField: 7, groups: { keys: false },
				  deviceOnly: { "x:a": true },
				  settings: {
				    "x:new": { type: "gradient", value: ["#FFFFFF"], changed: "2026-12-02T10:00:00Z" },
				    "x:num": { type: "number", value: 3, changed: "2026-12-02T10:00:00Z", by: "Pack A" },
				  } }
				""", "Cloud.json5");
		Profile here = new Profile("Main");
		here.put("x:old", new Profile.Entry(Value.bool(true), T2, "Pack B"), "dev", false);
		here.replaceWith(from);
		assertEquals("Main", here.name);
		assertEquals(from.text().replace("\"Cloud\"", "\"Main\""), here.text());
		assertFalse(here.text().contains("x:old"));
		// a copy: changing the source later doesn't change this one
		from.settings.clear();
		assertTrue(here.text().contains("x:num"));
	}

	@Test
	void newerFormatIsRefused() {
		ProfileException e = assertThrows(ProfileException.class, () -> Profile.read("{ format: 2, name: \"Main\" }", "Main.json5"));
		assertTrue(e.getMessage().contains("newer"));
		assertThrows(ProfileException.class, () -> Profile.read("{ not json", "Main.json5"));
	}

	@Test
	void newestWinsPerSetting() {
		Profile p = new Profile("Main");
		assertTrue(p.put("minecraft:fov", new Profile.Entry(Value.number(80), T2, "Pack B"), "dev", false));
		assertFalse(p.put("minecraft:fov", new Profile.Entry(Value.number(90), T1, "Pack A"), "dev", false), "older loses");
		assertTrue(p.put("minecraft:fov", new Profile.Entry(Value.number(95), T2, "Pack C"), "dev", false), "a tie goes to the newcomer");
		assertEquals(95, p.settings.get("minecraft:fov").value().asNumber());
		assertTrue(p.put("minecraft:fov", new Profile.Entry(Value.number(60), T1, "Pack A"), "dev", true), "device part is separate");
		assertEquals(95, p.settings.get("minecraft:fov").value().asNumber());
		assertEquals(T2, p.newest("dev").changed());
	}

	@Test
	void valuesCompareByMeaning() {
		assertTrue(Value.number(0.1 * 3).same(Value.number(0.3)));
		assertFalse(Value.number(1).same(Value.bool(true)));
		assertFalse(Value.text("#FF0000").same(Value.colour(0xFF0000, false)));
		assertTrue(Value.key("key.keyboard.g", List.of("shift", "control")).same(Value.key("key.keyboard.g", List.of("control", "shift"))));
		assertThrows(IllegalArgumentException.class, () -> Value.key("key.keyboard.g", List.of("super")));
		assertNull(Value.read(io.github.harrythecake.cakeconfighub.json.Json5.parse("{ key: \"key.keyboard.g\", modifiers: [\"meta\"] }", "t"), "key"));
	}
}
