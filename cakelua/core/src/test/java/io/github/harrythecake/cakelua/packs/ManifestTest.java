package io.github.harrythecake.cakelua.packs;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code cakelua.json5}: a full manifest, defaults, and every problem naming its line. */
class ManifestTest {
	static Manifest parse(String text) throws ManifestException {
		return ManifestParser.parse(text.getBytes(StandardCharsets.UTF_8), "test/cakelua.json5");
	}

	static ManifestException problem(String text) {
		return assertThrows(ManifestException.class, () -> parse(text));
	}

	@Test
	void fullManifest() throws Exception {
		Manifest m = parse("""
				// a comment
				{
				  id: "examplepack", name: "Example", version: "1.2.0",
				  authors: ["someone", "else"], description: "Does things.", api: 1,
				  requires: { mods: { cakemap: ">=0.2.0" }, packs: { otherpack: ">=1.0 <2" } },
				  permissions: ["storage", "keys", "send"],
				  settings: [
				    { id: "volume", type: "slider", min: 0, max: 1, step: 0.25, default: 0.6 },
				    { id: "loud", type: "switch", default: true, name: "Loud" },
				    { id: "mode", type: "choice", options: ["a", "b"], default: "b" },
				    { id: "greeting", type: "text", maxLength: 8, default: "hello world" },
				  ],
				}
				""");
		assertEquals("examplepack", m.id());
		assertEquals("Example", m.name());
		assertEquals(Version.parse("1.2"), m.version());
		assertEquals(List.of("someone", "else"), m.authors());
		assertEquals(1, m.api());
		assertTrue(m.requiredMods().get("cakemap").test(Version.parse("0.2.1")));
		assertFalse(m.requiredPacks().get("otherpack").test(Version.parse("2.0")));
		assertEquals(Set.of(Permission.STORAGE, Permission.KEYS, Permission.SEND), m.permissions());
		assertEquals(0.5, m.setting("volume").defaultValue(), "snapped to the step");
		assertEquals(true, m.setting("loud").defaultValue());
		assertEquals("Loud", m.setting("loud").name());
		assertEquals("b", m.setting("mode").defaultValue());
		assertEquals("hello wo", m.setting("greeting").defaultValue(), "cut to maxLength");
		assertTrue(m.warnings().isEmpty());
	}

	@Test
	void smallestManifest() throws Exception {
		Manifest m = parse("{ id: 'tiny', version: '0.1', api: 1 }");
		assertEquals("tiny", m.name());
		assertTrue(m.permissions().isEmpty());
		assertTrue(m.settings().isEmpty());
		assertTrue(m.requiredPacks().isEmpty());
		assertEquals("", m.description());
	}

	@Test
	void unknownKeysAreWarnings() throws Exception {
		Manifest m = parse("{ id: 'a', version: '1', api: 1,\n futureThing: 3 }");
		assertEquals(1, m.warnings().size());
		assertTrue(m.warnings().get(0).contains(":2:"), m.warnings().get(0));
	}

	@Test
	void problemsNameTheLine() {
		assertEquals(3, problem("{\n id: 'a', version: '1', api: 1,\n permissions: ['storage', 'network'] }").line);
		assertTrue(problem("{ id: 'a', version: '1', api: 1, permissions: ['network'] }").problem.contains("unknown permission"));
		assertTrue(problem("{ id: 'A b', version: '1', api: 1 }").problem.contains("lowercase"));
		assertTrue(problem("{ version: '1', api: 1 }").problem.contains("missing 'id'"));
		assertTrue(problem("{ id: 'a', api: 1 }").problem.contains("missing 'version'"));
		assertTrue(problem("{ id: 'a', version: 'one', api: 1 }").problem.contains("isn't a version"));
		assertTrue(problem("{ id: 'a', version: '1' }").problem.contains("missing 'api'"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1.5 }").problem.contains("whole number"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, requires: { packs: { a: '*' } } }").problem.contains("itself"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, requires: { packs: { b: '>=x' } } }").problem.contains("version range"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, requires: { mods: { '../x': '*' } } }").problem.contains("mod id"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'dial' }] }").problem.contains("switch, slider"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'slider', min: 2, max: 1 }] }").problem.contains("max"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'choice', options: [] }] }").problem.contains("options"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'choice', options: ['x'], default: 'y' }] }").problem.contains("one of"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'switch' }, { id: 'v', type: 'switch' }] }").problem.contains("twice"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, settings: [{ id: 'v', type: 'text', maxLength: 100000 }] }").problem.contains("maxLength"));
		assertTrue(problem("[1, 2]").problem.contains("object"));
		assertTrue(problem("{ id: 'a', id: 'b' }").problem.contains("twice"));
		assertTrue(problem("{ id: 'a'").problem.contains("unclosed"));
	}

	@Test
	void hostileManifestsFailCleanly() {
		assertTrue(problem("[".repeat(60_000)).problem.contains("nested deeper"), "no stack overflow");
		byte[] huge = new byte[ManifestParser.MAX_BYTES + 1];
		assertThrows(ManifestException.class, () -> ManifestParser.parse(huge, "x"));
		assertTrue(problem("{ id: 'a', version: '1', api: 1, name: '" + "x".repeat(65) + "' }").problem.contains("longer"));
	}

	@Test
	void settingValuesAreCoerced() throws Exception {
		Manifest m = parse("""
				{ id: 'a', version: '1', api: 1, settings: [
				  { id: 's', type: 'slider', min: 0, max: 10, step: 2, default: 4 },
				  { id: 'c', type: 'choice', options: ['x', 'y'] },
				  { id: 'b', type: 'switch' },
				  { id: 't', type: 'text', maxLength: 3 } ] }
				""");
		SettingDef s = m.setting("s");
		assertEquals(10.0, s.coerce(99));
		assertEquals(6.0, s.coerce(5.2));
		assertEquals(4.0, s.coerce("five"));
		assertEquals(4.0, s.coerce(Double.NaN));
		assertEquals("x", m.setting("c").coerce("z"));
		assertEquals(false, m.setting("b").coerce(1));
		assertEquals("abc", m.setting("t").coerce("abcdef"));
		assertNull(m.setting("nope"));
	}

	@Test
	void versions() {
		assertTrue(Version.parse("1.10.0").compareTo(Version.parse("1.9")) > 0);
		assertTrue(Version.parse("1.0.0-beta.2").compareTo(Version.parse("1.0.0")) < 0);
		assertTrue(Version.parse("1.0.0-beta.2").compareTo(Version.parse("1.0.0-beta.10")) < 0);
		assertEquals(Version.parse("0.97.3"), Version.parse("0.97.3+1.20.4"));
		assertNull(Version.parse("x1"));
		assertNull(Version.parse(""));
		assertTrue(VersionRange.parse("^1.2").test(Version.parse("1.9")));
		assertFalse(VersionRange.parse("^1.2").test(Version.parse("2.0")));
		assertTrue(VersionRange.parse("~1.2").test(Version.parse("1.2.7")));
		assertFalse(VersionRange.parse("~1.2").test(Version.parse("1.3")));
		assertTrue(VersionRange.parse("1.0").test(Version.parse("1.0.0")));
		assertTrue(VersionRange.parse("*").test(null));
		assertFalse(VersionRange.parse(">=1").test(null));
		assertNull(VersionRange.parse(">=1 <x"));
	}
}
