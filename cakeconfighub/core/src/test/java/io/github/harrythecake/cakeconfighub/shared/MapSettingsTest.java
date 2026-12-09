package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Map extensions (shareId, share, device, scale/offset, rename, keyAliases) and file settings through maps. */
class MapSettingsTest {
	@TempDir
	Path game;
	Map<String, ConfigMap> maps;
	List<String> problems;

	static final String OPTIONS_MAP = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options", hub: false, shareAs: "minecraft",
			  keyAliases: { "key.oldName": "key.newName" },
			  options: [
			    { key: "fov", type: "float", min: -1, max: 1, scale: 40, offset: 70 },
			    { key: "renderDistance", type: "int", min: 2, max: 32, device: true },
			    { key: "graphicsMode", type: "enum", values: [0, 1, 2], rename: { "0": "fast", "1": "fancy", "2": "fabulous" } },
			    { key: "renderClouds", type: "enum", values: ['"true"', '"fast"', '"false"'], rename: { '"true"': "fancy", '"fast"': "fast", '"false"': "off" } },
			    { key: "lastServer", type: "string", share: false },
			    { key: "autoJump", type: "bool" },
			  ] }
			""";
	static final String HUB_MAP = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options",
			  options: [ { key: "chatScale", type: "float", min: 0, max: 1 }, { key: "autoJump", type: "bool" } ] }
			""";
	static final String MOD_MAP = """
			{ mod: "somemod", file: "config/somemod.json", type: "json",
			  options: [
			    { key: "zoom.initial", type: "int", min: 1, max: 10, shareId: "initialZoom" },
			    { key: "barColour", type: "colour", alpha: true },
			    { key: "mode", type: "enum", values: ["FAST", "FANCY"] },
			  ] }
			""";

	@BeforeEach
	void setUp() throws Exception {
		ConfigMaps.Loaded loaded = ConfigMaps.load(List.of(
				new ConfigMaps.Source("minecraft-shared", "minecraft-shared.json5", OPTIONS_MAP),
				new ConfigMaps.Source("minecraft", "minecraft.json5", HUB_MAP),
				new ConfigMaps.Source("somemod", "somemod.json5", MOD_MAP)));
		assertEquals(List.of(), loaded.problems());
		maps = loaded.maps();
		problems = new ArrayList<>();
		write("options.txt", "version:3700\nfov:0.25\nrenderDistance:12\ngraphicsMode:1\nrenderClouds:\"false\"\nlastServer:example\nautoJump:false\nchatScale:1.0\nkey_key.jump:key.keyboard.space\n");
		write("config/somemod.json", "{\n  \"zoom\": { \"initial\": 4 },\n  \"barColour\": \"#80FF8800\",\n  \"mode\": \"FAST\"\n}\n");
	}

	private void write(String rel, String text) throws Exception {
		Files.createDirectories(game.resolve(rel).getParent());
		Files.writeString(game.resolve(rel), text, StandardCharsets.UTF_8);
	}

	private String read(String rel) throws Exception {
		return Files.readString(game.resolve(rel), StandardCharsets.UTF_8);
	}

	private List<MapSettings.Spec> specs() {
		return MapSettings.specs(maps, id -> true, id -> id.equals("minecraft") ? "1.20.4" : "2.0.0", problems);
	}

	@Test
	void idsGroupsAndShareSwitches() {
		Map<String, MapSettings.Spec> byId = specs().stream().collect(Collectors.toMap(MapSettings.Spec::id, s -> s));
		assertTrue(byId.containsKey("minecraft:fov"));
		assertTrue(byId.containsKey("minecraft:chatScale"), "the hub's map shares too, under the same namespace");
		assertFalse(byId.containsKey("minecraft:lastServer"), "share: false");
		assertTrue(byId.containsKey("somemod:initialZoom"), "shareId");
		assertFalse(byId.containsKey("somemod:zoom.initial"));
		assertEquals(Group.VANILLA, byId.get("minecraft:fov").group());
		assertEquals(Group.MODS, byId.get("somemod:mode").group());
		assertTrue(byId.get("minecraft:renderDistance").option().share.device());
		assertEquals(List.of(), problems, "autoJump in both maps is one id, from the first map, without a problem");
		assertEquals(Map.of("key.oldName", "key.newName"), maps.get("minecraft-shared").keyAliases);
		// a mod outside the map's versions shares nothing
		assertTrue(MapSettings.specs(maps, id -> true, id -> "1.21.1", new ArrayList<>()).stream().noneMatch(s -> s.id().startsWith("minecraft:")));
	}

	@Test
	void valuesAreReadAsSharedValues() {
		MapSettings m = MapSettings.open(specs(), game, null);
		Map<String, Value> v = m.list().stream().collect(Collectors.toMap(LocalSettings.Local::id, LocalSettings.Local::value));
		assertTrue(Value.number(80).same(v.get("minecraft:fov")), "0.25 × 40 + 70");
		assertTrue(Value.text("fancy").same(v.get("minecraft:graphicsMode")));
		assertTrue(Value.text("off").same(v.get("minecraft:renderClouds")));
		assertTrue(Value.bool(false).same(v.get("minecraft:autoJump")));
		assertTrue(Value.number(4).same(v.get("somemod:initialZoom")));
		assertTrue(Value.colour(0x80FF8800L, true).same(v.get("somemod:barColour")));
		assertTrue(Value.text("FAST").same(v.get("somemod:mode")));
		assertNotNull(m.list().get(0).changedAt(), "the file's time");
	}

	@Test
	void applyingConvertsBackAndSavesEachFileOnce() throws Exception {
		MapSettings m = MapSettings.open(specs(), game, null);
		m.list();
		assertNull(m.apply("minecraft:fov", Value.number(90)));
		assertNull(m.apply("minecraft:chatScale", Value.number(0.5)), "a second map on the same file");
		assertNull(m.apply("minecraft:graphicsMode", Value.text("fabulous")));
		assertNull(m.apply("minecraft:renderClouds", Value.text("fast")));
		assertNull(m.apply("somemod:barColour", Value.colour(0x112233, false)), "no alpha in the value: opaque");
		String why = m.apply("minecraft:renderDistance", Value.number(48));
		assertTrue(why.contains("outside this version's range (2–32)"), why);
		assertTrue(m.apply("minecraft:renderDistance", Value.number(12.5)).contains("whole number"));
		assertTrue(m.apply("minecraft:graphicsMode", Value.text("ultra")).contains("isn't one of this version's choices"));
		assertTrue(m.apply("somemod:mode", Value.bool(true)).contains("isn't one of"));
		assertTrue(m.apply("minecraft:autoJump", Value.number(1)).contains("here it is true/false"));
		assertTrue(m.apply("minecraft:fov", Value.number(200)).contains("outside this version's range (30–110)"));
		LocalSettings.Finish f = m.finish();
		assertEquals(Map.of(), f.failed());
		String opts = read("options.txt");
		assertTrue(opts.contains("fov:0.5\n"), opts);
		assertTrue(opts.contains("chatScale:0.5\n"), opts);
		assertTrue(opts.contains("graphicsMode:2\n"), opts);
		assertTrue(opts.contains("renderClouds:\"fast\"\n"), opts);
		assertTrue(opts.contains("renderDistance:12\n"), "a value that doesn't fit isn't written");
		assertTrue(opts.contains("lastServer:example\n") && opts.contains("key_key.jump:key.keyboard.space\n"), "other lines stay");
		assertTrue(read("config/somemod.json").contains("\"#FF112233\""));
	}

	@Test
	void badShareFieldsAreProblems() {
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(new ConfigMaps.Source("bad", "bad.json5", """
				{ mod: "bad", file: "config/bad.json", type: "json", shareAs: "a:b", group: "other", keyAliases: { "x": 3 },
				  options: [
				    { key: "a", type: "bool", scale: 2 },
				    { key: "b", type: "int", scale: 0 },
				    { key: "c", type: "enum", values: ["X", "Y"], rename: { "Z": "zed", "X": "" } },
				    { key: "d", type: "string", rename: { "a": "b" } },
				  ] }
				""")));
		String all = String.join("\n", l.problems());
		for (String bit : new String[] {"shareAs", "\"group\"", "keyAliases", "for int and float", "other than 0", "rename \"Z\"", "rename \"X\"",
				"\"rename\" is for enum"}) {
			assertTrue(all.contains(bit), bit + " in:\n" + all);
		}
		assertNotNull(l.maps().get("bad"), "the map is still used");
	}

	@Test
	void mapLevelDeviceMakesEveryOptionDeviceOnlyUnlessTheOptionSaysOtherwise() {
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(new ConfigMaps.Source("video", "video.json5", """
				{ mod: "video", file: "config/video.json", type: "json", device: true,
				  options: [
				    { key: "a", type: "bool" },
				    { key: "b", type: "int", min: 0, max: 9, shareId: "bee" },
				    { key: "c", type: "bool", device: false },
				  ] }
				""")));
		assertEquals(List.of(), l.problems());
		Map<String, Boolean> device = l.maps().get("video").options().stream().collect(Collectors.toMap(o -> o.key, o -> o.share.device()));
		assertEquals(Map.of("a", true, "b", true, "c", false), device);
		// without "device" on the map, options are shared by default
		ConfigMap plain = maps.get("somemod");
		assertTrue(plain.options().stream().noneMatch(o -> o.share.device()));
	}

	@Test
	void packDefaultsLeaveSharedSettingsAlone() throws Exception {
		List<String> p = new ArrayList<>();
		PackDefaults d = PackDefaults.read(Json5.parse("{ \"minecraft-shared\": { autoJump: { value: true } }, somemod: { mode: { value: \"FANCY\" } } }",
				"pack-defaults.json5"), p);
		// CakeConfighub wrote FAST for the pack before, so FAST is untouched and the pack's new value goes in
		PackDefaults.Record record = PackDefaults.Record.read("{ somemod: { mode: \"FAST\" } }", p);
		InstanceState s = new InstanceState();
		s.enabled = true;
		s.synced.put("minecraft:autoJump", new InstanceState.Base(Value.bool(false), Instant.now()));
		PackDefaults.Report rep = d.apply(maps, record, game, id -> true, id -> id.equals("minecraft") ? "1.20.4" : "2.0.0",
				(id, map, option) -> s.synced.containsKey(MapSettings.idOf(id, map, option)) && !s.pins.contains(MapSettings.idOf(id, map, option)));
		assertEquals(1, rep.kept, rep.lines.toString());
		assertEquals(1, rep.written);
		assertTrue(read("options.txt").contains("autoJump:false\n"), "the shared value stays");
		assertTrue(read("config/somemod.json").contains("\"FANCY\""), "a setting without a profile value gets the pack's");
	}

	@Test
	void keyBindingsWithAliasesAndModifiers() {
		List<String[]> set = new ArrayList<>();
		KeySettings.KeyAccess access = new KeySettings.KeyAccess() {
			@Override
			public List<Binding> bindings() {
				return List.of(new Binding("key.jump", "key.keyboard.space", List.of()), new Binding("key.oldName", "key.keyboard.k", List.of()));
			}

			@Override
			public int maxModifiers() {
				return 0;
			}

			@Override
			public String set(String name, String key, List<String> modifiers) {
				if (key.equals("key.keyboard.nonsense")) {
					return "unknown key name";
				}
				set.add(new String[] {name, key});
				return null;
			}

			@Override
			public void save() {
				set.add(new String[] {"saved"});
			}
		};
		KeySettings k = new KeySettings(access, Map.of("key.oldName", "key.newName"), Instant.parse("2026-12-02T10:00:00Z"));
		List<String> ids = k.list().stream().map(LocalSettings.Local::id).toList();
		assertEquals(List.of("minecraft:key.jump", "minecraft:key.newName"), ids);
		assertTrue(k.apply("minecraft:key.jump", Value.key("key.keyboard.g", List.of("shift"))).contains("can't set (no Amecs)"),
				"never G alone for Shift+G");
		assertNull(k.apply("minecraft:key.newName", Value.key("key.keyboard.l", List.of())));
		assertEquals("unknown key name", k.apply("minecraft:key.jump", Value.key("key.keyboard.nonsense", List.of())));
		assertNotNull(k.apply("minecraft:key.missing", Value.key("key.keyboard.l", List.of())));
		k.finish();
		assertEquals("key.oldName", set.get(0)[0]);
		assertEquals("saved", set.get(1)[0]);
	}

	@Test
	void invertSharesASwitchThatMeansTheOpposite() throws Exception {
		// author 2026-12-09: e.g. Falling Leaves' old disableWind meets the new windEnabled
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(new ConfigMaps.Source("leaves", "leaves.json5", """
				{ mod: "leaves", file: "config/leaves.json", type: "json", shareAs: "leaves",
				  options: [ { key: "disableWind", type: "bool", shareId: "windEnabled", invert: true } ] }
				""")));
		assertEquals(List.of(), l.problems());
		write("config/leaves.json", "{\n  \"disableWind\": true\n}\n");
		MapSettings m = MapSettings.open(MapSettings.specs(l.maps(), id -> true, id -> "1.0.0", problems), game, null);
		Map<String, Value> v = m.list().stream().collect(Collectors.toMap(LocalSettings.Local::id, LocalSettings.Local::value));
		assertTrue(Value.bool(false).same(v.get("leaves:windEnabled")), "disableWind true = wind not enabled");
		assertNull(m.apply("leaves:windEnabled", Value.bool(true)));
		assertEquals(Map.of(), m.finish().failed());
		assertTrue(read("config/leaves.json").contains("\"disableWind\": false"), read("config/leaves.json"));

		ConfigMaps.Loaded bad = ConfigMaps.load(List.of(new ConfigMaps.Source("bad2", "bad2.json5", """
				{ mod: "bad2", file: "config/bad2.json", type: "json",
				  options: [ { key: "a", type: "int", invert: true }, { key: "b", type: "bool", invert: "yes" } ] }
				""")));
		String all = String.join("\n", bad.problems());
		assertTrue(all.contains("\"invert\" is for bool options") && all.contains("\"invert\" is true or false"), all);
	}

	@Test
	void gameplaySettingsAreNeverShared() throws Exception {
		// author 2026-12-09: e.g. a generator's energy output differs per modpack; a profile must never carry or overwrite it
		ConfigMaps.Loaded l = ConfigMaps.load(List.of(
				new ConfigMaps.Source("gen", "gen.json5", """
						{ mod: "gen", file: "config/gen.json", type: "json",
						  options: [ { key: "energyPerTick", type: "int", gameplay: true }, { key: "showParticles", type: "bool" } ] }
						"""),
				new ConfigMaps.Source("genall", "genall.json5", """
						{ mod: "genall", file: "config/genall.json", type: "json", gameplay: true,
						  options: [ { key: "fuelMultiplier", type: "float" } ] }
						"""),
				new ConfigMaps.Source("other", "other.json5", """
						{ mod: "other", file: "config/gen.json", type: "json", shareAs: "gen2",
						  options: [ { key: "energyPerTick", type: "int" } ] }
						""")));
		assertEquals(List.of(), l.problems());
		assertTrue(l.maps().get("genall").options().get(0).share.gameplay());
		assertFalse(l.maps().get("genall").share);
		List<String> p = new ArrayList<>();
		List<MapSettings.Spec> specs = MapSettings.specs(l.maps(), id -> true, id -> "1.0.0", p);
		List<String> ids = specs.stream().map(MapSettings.Spec::id).toList();
		assertEquals(List.of("gen:showParticles"), ids, "only the preference is shared");
		assertTrue(String.join("|", p).contains("marks it gameplay"), "another map can't share a gameplay key: " + p);

		ConfigMaps.Loaded bad = ConfigMaps.load(List.of(new ConfigMaps.Source("bad3", "bad3.json5", """
				{ mod: "bad3", file: "config/bad3.json", type: "json", gameplay: true,
				  options: [ { key: "a", type: "int", gameplay: false }, { key: "b", type: "bool", shareId: "x", device: true } ] }
				""")));
		String all = String.join("|", bad.problems());
		assertTrue(all.contains("can't opt out") && all.contains("\"shareId\" is ignored") && all.contains("\"device\" is ignored"), all);
		for (ConfigMap.Option o : bad.maps().get("bad3").options()) {
			assertFalse(o.share.on(), o.key);
		}
	}
}
