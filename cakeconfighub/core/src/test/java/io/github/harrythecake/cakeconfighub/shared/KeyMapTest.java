package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigFile;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;
import io.github.harrythecake.cakeconfighub.configmap.PackDefaults;
import io.github.harrythecake.cakeconfighub.json.Json5;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mods' own hotkeys as shared key values (option type key, map field format). */
class KeyMapTest {
	@TempDir
	Path game;
	@TempDir
	Path cake;
	Map<String, ConfigMap> maps;
	List<String> problems;

	static final String LITE_MAP = """
			{ mod: "litematica", file: "config/litematica.json", type: "json",
			  options: [
			    { key: "Hotkeys.addSelectionBox.keys", type: "key", format: "malilib" },
			    { key: "Hotkeys.openGuiMainMenu.keys", type: "key", format: "malilib" },
			    { key: "Hotkeys.pickBlockLast.keys", type: "key", format: "malilib" },
			    { key: "Hotkeys.toolSelect.keys", type: "key", format: "malilib" },
			    { key: "Generic.pickBlockEnabled", type: "bool" },
			  ] }
			""";
	static final String REI_MAP = """
			{ mod: "rei", file: "config/rei.json5", type: "json5",
			  options: [
			    { key: "basics.keyBindings.hideKeybind", type: "key", format: "rei" },
			    { key: "basics.keyBindings.recipeKeybind", type: "key", format: "rei" },
			  ] }
			""";
	static final String SBT_MAP = """
			{ mod: "sbt", file: "config/sbt.json5", type: "json5",
			  options: [ { key: "controls.previewKey.code", type: "key", format: "vanilla", default: "key.keyboard.left.shift" } ] }
			""";
	static final String LITE_FILE = """
			{
			  "Generic": {
			    "pickBlockEnabled": true
			  },
			  "Hotkeys": {
			    "addSelectionBox": {
			      "keys": "M,A"
			    },
			    "openGuiMainMenu": {
			      "keys": "LEFT_CONTROL,M"
			    },
			    "pickBlockLast": {
			      "keys": ""
			    },
			    "toolSelect": {
			      "keys": "BUTTON_3"
			    }
			  }
			}
			""";
	static final String REI_FILE = """
			{
				"basics": {
					"keyBindings": {
						// a comment the write keeps
						"hideKeybind": {
							"keyCode": "key.keyboard.o",
							"modifier": 2
						},
						"recipeKeybind": {
							"keyCode": "key.keyboard.r",
							"modifier": 0
						}
					}
				}
			}
			""";

	@BeforeEach
	void setUp() throws Exception {
		ConfigMaps.Loaded loaded = ConfigMaps.load(List.of(new ConfigMaps.Source("litematica", "litematica.json5", LITE_MAP),
				new ConfigMaps.Source("rei", "rei.json5", REI_MAP), new ConfigMaps.Source("sbt", "sbt.json5", SBT_MAP)));
		assertEquals(List.of(), loaded.problems());
		maps = loaded.maps();
		problems = new ArrayList<>();
		write("config/litematica.json", LITE_FILE);
		write("config/rei.json5", REI_FILE);
		write("config/sbt.json5", "{\n\t\"controls\": {\n\t\t\"previewKey\": {\n\t\t\t\"code\": \"key.keyboard.left.alt\"\n\t\t}\n\t}\n}\n");
	}

	private void write(String rel, String text) throws Exception {
		Files.createDirectories(game.resolve(rel).getParent());
		Files.writeString(game.resolve(rel), text, StandardCharsets.UTF_8);
	}

	private String read(String rel) throws Exception {
		return Files.readString(game.resolve(rel), StandardCharsets.UTF_8);
	}

	private MapSettings open(Path dir) {
		return MapSettings.open(MapSettings.specs(maps, id -> true, id -> "1.0.0", problems), dir, null);
	}

	private static Map<String, Value> values(MapSettings m) {
		Map<String, Value> out = new java.util.LinkedHashMap<>();
		for (LocalSettings.Local l : m.list()) {
			out.put(l.id(), l.value());
		}
		return out;
	}

	@Test
	void hotkeysAreReadAsKeyValues() {
		Map<String, Value> v = values(open(game));
		assertTrue(Value.key("key.keyboard.m", List.of("control")).same(v.get("litematica:Hotkeys.openGuiMainMenu.keys")));
		assertTrue(Value.key("key.keyboard.unknown", List.of()).same(v.get("litematica:Hotkeys.pickBlockLast.keys")), "\"\" = not bound");
		assertTrue(Value.key("key.mouse.middle", List.of()).same(v.get("litematica:Hotkeys.toolSelect.keys")));
		assertTrue(Value.key("key.keyboard.o", List.of("control")).same(v.get("rei:basics.keyBindings.hideKeybind")));
		assertTrue(Value.key("key.keyboard.r", List.of()).same(v.get("rei:basics.keyBindings.recipeKeybind")));
		assertTrue(Value.key("key.keyboard.left.alt", List.of()).same(v.get("sbt:controls.previewKey.code")));
		assertTrue(Value.bool(true).same(v.get("litematica:Generic.pickBlockEnabled")));
		// "M,A" (hold M, press A): a key list (author's answer K1), shared as a keys value
		assertTrue(Value.keys(List.of("key.keyboard.m", "key.keyboard.a")).same(v.get("litematica:Hotkeys.addSelectionBox.keys")),
				String.valueOf(v.get("litematica:Hotkeys.addSelectionBox.keys")));
		assertEquals(List.of(), problems);
	}

	@Test
	void profileValuesAreWrittenInEachModsFormat() throws Exception {
		MapSettings m = open(game);
		m.list();
		assertNull(m.apply("litematica:Hotkeys.openGuiMainMenu.keys", Value.key("key.keyboard.s", List.of("alt", "control"))));
		assertNull(m.apply("litematica:Hotkeys.pickBlockLast.keys", Value.key("key.mouse.right", List.of("shift"))));
		assertNull(m.apply("litematica:Hotkeys.toolSelect.keys", Value.key("key.keyboard.unknown", List.of())));
		assertNull(m.apply("rei:basics.keyBindings.recipeKeybind", Value.key("key.keyboard.y", List.of("control"))));
		// REI's Alt (1) and Shift (4) bits: Cloth Config's Modifier (author's answer K3)
		assertNull(m.apply("rei:basics.keyBindings.hideKeybind", Value.key("key.keyboard.h", List.of("alt", "shift"))));
		assertNull(m.apply("sbt:controls.previewKey.code", Value.key("key.keyboard.left.control", List.of())));
		// what doesn't fit is never written and says why
		assertTrue(m.apply("sbt:controls.previewKey.code", Value.key("key.keyboard.g", List.of("shift"))).contains("(vanilla)"));
		assertTrue(m.apply("litematica:Hotkeys.toolSelect.keys", Value.key("key.keyboard.nope", List.of())).contains("there is no key"));
		assertTrue(m.apply("litematica:Hotkeys.toolSelect.keys", Value.text("BUTTON_3")).contains("here it is a key"));
		// a key list: written in MaLiLib's format; formats that hold one key keep their own
		assertNull(m.apply("litematica:Hotkeys.addSelectionBox.keys", Value.keys(List.of("key.keyboard.z", "key.keyboard.right.control", "key.keyboard.6"))));
		assertTrue(m.apply("rei:basics.keyBindings.recipeKeybind", Value.keys(List.of("key.keyboard.m", "key.keyboard.a")))
				.contains("can't be written in this mod's own hotkey format (rei)"));
		assertTrue(m.apply("sbt:controls.previewKey.code", Value.keys(List.of("key.keyboard.m", "key.keyboard.nope"))).contains("there is no key"));
		assertTrue(m.apply("litematica:Hotkeys.toolSelect.keys", Value.keys(List.of("key.keyboard.a", "key.keyboard.b", "key.keyboard.c",
				"key.keyboard.d", "key.keyboard.e", "key.keyboard.f", "key.keyboard.g", "key.keyboard.h", "key.keyboard.i"))).contains("there is no key"),
				"more than KeyFormat.MAX_KEYS (the sync engine's Limits check says so first)");
		assertEquals(Map.of(), m.finish().failed());

		String lite = read("config/litematica.json");
		assertTrue(lite.contains("\"keys\": \"LEFT_CONTROL,LEFT_ALT,S\""), lite);
		assertTrue(lite.contains("\"keys\": \"LEFT_SHIFT,BUTTON_2\""), lite);
		assertTrue(lite.contains("\"toolSelect\": {\n      \"keys\": \"\"\n"), lite);
		assertTrue(lite.contains("\"keys\": \"Z,RIGHT_CONTROL,6\""), lite);
		String rei = read("config/rei.json5");
		assertTrue(rei.matches("(?s).*\"keyCode\": \"key\\.keyboard\\.y\",\\s*\"modifier\": 2\\s.*"), rei);
		assertTrue(rei.matches("(?s).*\"keyCode\": \"key\\.keyboard\\.h\",\\s*\"modifier\": 5\\s.*"), rei);
		assertTrue(rei.contains("// a comment the write keeps"), "value-only writes");
		assertTrue(read("config/sbt.json5").contains("\"code\": \"key.keyboard.left.control\""));

		// read back: the same values
		Map<String, Value> v = values(open(game));
		assertTrue(Value.key("key.keyboard.s", List.of("alt", "control")).same(v.get("litematica:Hotkeys.openGuiMainMenu.keys")));
		assertTrue(Value.key("key.keyboard.y", List.of("control")).same(v.get("rei:basics.keyBindings.recipeKeybind")));
	}

	@Test
	void aMissingHotkeyIsAddedLikeAnyOtherOption() throws Exception {
		write("config/rei.json5", "{\n\t\"basics\": {\n\t\t\"keyBindings\": {}\n\t}\n}\n");
		MapSettings m = open(game);
		Map<String, Value> v = values(m);
		assertTrue(v.containsKey("rei:basics.keyBindings.hideKeybind") && v.get("rei:basics.keyBindings.hideKeybind") == null);
		assertNull(m.apply("rei:basics.keyBindings.hideKeybind", Value.key("key.keyboard.o", List.of("control"))));
		m.finish();
		assertTrue(Value.key("key.keyboard.o", List.of("control")).same(values(open(game)).get("rei:basics.keyBindings.hideKeybind")),
				read("config/rei.json5"));
	}

	@Test
	void aHotkeyTravelsBetweenInstancesThroughAProfile() throws Exception {
		Path other = Files.createTempDirectory(cake, "other");
		Files.createDirectories(other.resolve("config"));
		// this instance: the player held Z, then 6 for "add selection box"; the other: Litematica's defaults ("M,A"), the
		// main-menu key not set yet
		write("config/litematica.json", LITE_FILE.replace("\"M,A\"", "\"Z,6\""));
		Files.writeString(other.resolve("config/litematica.json"), LITE_FILE.replace("LEFT_CONTROL,M", "M"), StandardCharsets.UTF_8);
		Files.writeString(other.resolve("config/rei.json5"), REI_FILE, StandardCharsets.UTF_8);
		Files.writeString(other.resolve("config/sbt.json5"), read("config/sbt.json5"), StandardCharsets.UTF_8);
		FolderStorage storage = new FolderStorage(cake.resolve("store"));
		storage.create(new Profile("Main"));
		InstanceState a = new InstanceState(), b = new InstanceState();
		for (InstanceState s : List.of(a, b)) {
			s.enabled = true;
			s.profile = "Main";
		}
		Instant t0 = Instant.parse("2026-12-10T09:00:00Z");
		SyncEngine.run(SyncEngine.Mode.JOIN_PUT, storage, a, List.of(open(game)), t0, "Pack A");
		Profile p = storage.read("Main");
		assertTrue(Value.key("key.keyboard.m", List.of("control")).same(p.settings.get("litematica:Hotkeys.openGuiMainMenu.keys").value()));
		assertTrue(Value.keys(List.of("key.keyboard.z", "key.keyboard.6")).same(p.settings.get("litematica:Hotkeys.addSelectionBox.keys").value()));
		assertTrue(p.text().contains("\"litematica:Hotkeys.addSelectionBox.keys\": { type: \"keys\", value: [\"key.keyboard.z\", \"key.keyboard.6\"]"),
				p.text());
		SyncEngine.Result r = SyncEngine.run(SyncEngine.Mode.JOIN_USE, storage, b, List.of(open(other)), t0.plusSeconds(10), "Pack B");
		assertTrue(r.appliedIds.contains("litematica:Hotkeys.openGuiMainMenu.keys"), r.applied.toString());
		String lite = Files.readString(other.resolve("config/litematica.json"), StandardCharsets.UTF_8);
		assertTrue(lite.contains("\"keys\": \"LEFT_CONTROL,M\""), lite);
		assertTrue(r.appliedIds.contains("litematica:Hotkeys.addSelectionBox.keys"), r.applied.toString());
		assertTrue(lite.contains("\"keys\": \"Z,6\""), "the key list reached the other instance: " + lite);
	}

	@Test
	void keyListsInProfilesAndKeyBindings() throws Exception {
		// a profile entry of type "keys" reads back; a hand-made list that is one key + modifiers reads as that key value
		Profile p = Profile.read("""
				{ format: 1, name: "Main", settings: {
				  "litematica:a": { type: "keys", value: ["key.keyboard.m", "key.keyboard.a"] },
				  "litematica:b": { type: "keys", value: ["key.keyboard.left.control", "key.keyboard.m"] },
				  "litematica:c": { type: "keys", value: "key.keyboard.m" },
				  "litematica:d": { type: "keys", value: [] },
				} }
				""", "test");
		assertTrue(Value.keys(List.of("key.keyboard.m", "key.keyboard.a")).same(p.settings.get("litematica:a").value()));
		assertTrue(Value.key("key.keyboard.m", List.of("control")).same(p.settings.get("litematica:b").value()),
				"a list that is a key + modifiers meets vanilla key bindings");
		assertFalse(p.settings.containsKey("litematica:c"));
		assertFalse(p.settings.containsKey("litematica:d"));
		String text = p.text();
		assertTrue(text.contains("\"litematica:c\""), "an entry this version can't read is kept as it is: " + text);
		assertTrue(Value.keys(List.of("key.keyboard.m", "key.keyboard.a")).same(Profile.read(text, "again").settings.get("litematica:a").value()));
		// over the caps: doesn't fit (never handed to a side)
		List<String> nine = List.of("key.keyboard.a", "key.keyboard.b", "key.keyboard.c", "key.keyboard.d", "key.keyboard.e", "key.keyboard.f",
				"key.keyboard.g", "key.keyboard.h", "key.keyboard.i");
		assertTrue(Limits.valueProblem(Value.keys(nine)).contains("9 keys"));
		assertTrue(Limits.valueProblem(Value.keys(List.of("key.keyboard." + "x".repeat(80), "key.keyboard.a"))).contains("characters"));
		assertNull(Limits.valueProblem(Value.keys(List.of("key.keyboard.m", "key.keyboard.a"))));
		// a vanilla key binding holds one key + modifiers: a key list doesn't fit it
		KeySettings keys = new KeySettings(new KeySettings.KeyAccess() {
			@Override
			public List<Binding> bindings() {
				return List.of(new Binding("key.litematica.x", "key.keyboard.g", List.of()));
			}

			@Override
			public int maxModifiers() {
				return 3;
			}

			@Override
			public String set(String name, String key, List<String> modifiers) {
				return null;
			}

			@Override
			public void save() {
			}
		}, Map.of(), Instant.EPOCH);
		keys.list();
		assertTrue(keys.apply("minecraft:key.litematica.x", Value.keys(List.of("key.keyboard.m", "key.keyboard.a"))).contains("several keys"));
	}

	@Test
	void hubAndPackDefaultsUseTheCanonicalText() throws Exception {
		ConfigMap.Option lite = maps.get("litematica").option("Hotkeys.openGuiMainMenu.keys");
		assertEquals("control+key.keyboard.m", lite.read("LEFT_CONTROL,M"), "the file's text");
		assertEquals("control+key.keyboard.m", lite.read("control+key.keyboard.m"), "typed on the hub / a pack default");
		assertEquals("key.keyboard.m,key.keyboard.a", lite.read("M,A"), "a key list's canonical text");
		assertEquals("key.keyboard.m,key.keyboard.a", lite.read("key.keyboard.m,key.keyboard.a"), "typed on the hub");
		assertEquals("control+key.keyboard.m", lite.read("key.keyboard.left.control,key.keyboard.m"), "a list that is a key + modifiers");
		assertTrue(lite.allows("key.keyboard.m,key.keyboard.a"));
		assertEquals("M,A", lite.toFile("key.keyboard.m,key.keyboard.a"));
		assertNull(lite.read("control+key.keyboard.nope"));
		assertTrue(lite.allows("alt+control+shift+key.keyboard.g"));
		assertEquals("LEFT_CONTROL,LEFT_SHIFT,LEFT_ALT,G", lite.toFile("alt+control+shift+key.keyboard.g"));
		ConfigMap.Option sbt = maps.get("sbt").option("controls.previewKey.code");
		assertEquals("key.keyboard.left.shift", sbt.fallback, "a map's default in canonical text");
		assertNull(sbt.read("shift+key.keyboard.g"), "the vanilla format has no modifiers");
		assertFalse(sbt.allows("shift+key.keyboard.g"));
		assertFalse(sbt.allows("key.keyboard.m,key.keyboard.a"), "the vanilla format holds one key");
		ConfigMap.Option rei = maps.get("rei").option("basics.keyBindings.hideKeybind");
		assertEquals("control+key.keyboard.o", rei.read("control+key.keyboard.o"), "typed text for a format kept in fields");
		assertNull(rei.read("key.keyboard.m,key.keyboard.a"), "REI holds one key + modifier bits");
		assertEquals(KeyFormat.Status.KEY, maps.get("litematica").option("Hotkeys.addSelectionBox.keys").keyStatus("M,A"));
		assertEquals(KeyFormat.Status.COMBO, lite.keyStatus("M, A"), "not written back exactly: kept");
		assertEquals(KeyFormat.Status.BAD, lite.keyStatus("CTRL,M"));
		assertEquals(KeyFormat.Status.KEY, lite.keyStatus(""));

		// a pack default for a hotkey: written in the mod's format while untouched
		write("config/litematica.json", LITE_FILE.replace("""
				    "pickBlockLast": {
				      "keys": ""
				    },
				""", "").replace("\"M,A\"", "\"M, A\""));
		List<String> p = new ArrayList<>();
		PackDefaults d = PackDefaults.read(Json5.parse("""
				{ format: 1, litematica: { "Hotkeys.pickBlockLast.keys": "shift+key.keyboard.p", "Hotkeys.addSelectionBox.keys": "key.keyboard.g" } }
				""", "pack-defaults.json5"), p);
		assertEquals(List.of(), p);
		PackDefaults.Report rep = d.apply(maps, PackDefaults.Record.read("{}", p), game, id -> true, id -> "1.0.0");
		String text = read("config/litematica.json");
		assertTrue(text.contains("LEFT_SHIFT,P"), "a missing key is untouched: " + text + rep.problems);
		assertTrue(text.contains("\"keys\": \"M, A\""), "a hotkey that can't be read is the player's: left alone; " + rep.problems);
		ConfigFile f = ConfigFile.open(maps.get("litematica"), game);
		assertEquals("shift+key.keyboard.p", f.read(maps.get("litematica").option("Hotkeys.pickBlockLast.keys")));
	}

	@Test
	void badKeyOptionsAreProblems() {
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(new ConfigMaps.Source("bad", "bad.json5", """
				{ mod: "bad", file: "config/bad.properties", type: "properties",
				  options: [
				    { key: "a", type: "key" },
				    { key: "b", type: "key", format: "fzzy" },
				    { key: "c", type: "bool", format: "malilib" },
				    { key: "d", type: "key", format: "rei" },
				    { key: "e", type: "key", format: "malilib", scale: 2 },
				    { key: "f", type: "key", format: "malilib" },
				  ] }
				""")));
		String all = String.join("\n", l.problems());
		assertTrue(all.contains("option a: a key needs \"format\": vanilla, malilib, rei, emi"), all);
		assertTrue(all.contains("option b: a key needs \"format\""), all);
		assertTrue(all.contains("option c: \"format\" is for key options"), all);
		assertTrue(all.contains("option d: format rei keeps a key in several fields of an object; a properties file has none"), all);
		assertTrue(all.contains("option e: \"scale\"/\"offset\" are for int and float options"), all);
		List<String> keys = l.maps().get("bad").options().stream().map(o -> o.key).collect(Collectors.toList());
		assertEquals(List.of("c", "e", "f"), keys, "options without a usable format are left out");
	}

	@Test
	void aGameplayHotkeyIsNeverShared() {
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(new ConfigMaps.Source("g", "g.json5", """
				{ mod: "g", file: "config/g.json", type: "json", options: [ { key: "k", type: "key", format: "malilib", gameplay: true } ] }
				""")));
		assertEquals(List.of(), l.problems());
		assertTrue(MapSettings.specs(l.maps(), id -> true, id -> "1", new ArrayList<>()).isEmpty());
	}
}
