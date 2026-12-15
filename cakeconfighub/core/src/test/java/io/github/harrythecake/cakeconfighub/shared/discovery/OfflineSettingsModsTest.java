package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** M6: mods' files through the maps, matched against the mods the folder has. */
class OfflineSettingsModsTest {
	private static final String VANILLA = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options", hub: false, shareAs: "minecraft",
			  options: [ { key: "autoJump", type: "bool" } ] }
			""";
	private static final String ZOOM = """
			{ mod: "zoommod", versions: ">=2 <3", file: "config/zoommod.json", type: "json",
			  options: [ { key: "zoom", type: "int" }, { key: "energy", type: "int", gameplay: true },
			             { key: "fps", type: "int", device: true } ] }
			""";
	private static final String EMI = """
			{ mod: "emi", file: "config/emi.css", type: "css",
			  options: [ { key: "binds.view-recipes", type: "key", format: "emi", shareId: "recipeviewer:key.showRecipe" } ] }
			""";
	private static final String ALIASES = """
			{ mod: "renamer", file: "config/renamer.json", type: "json", keyAliases: { "key.renamer.old": "key.renamer.new" },
			  options: [ { key: "x", type: "bool" } ] }
			""";

	@TempDir Path game;

	private static Map<String, ConfigMap> maps(String... idText) {
		List<ConfigMaps.Source> sources = new ArrayList<>();
		for (int i = 0; i < idText.length; i += 2) {
			sources.add(new ConfigMaps.Source(idText[i], idText[i] + ".json5", idText[i + 1]));
		}
		var loaded = ConfigMaps.load(sources);
		assertEquals(List.of(), loaded.problems());
		return loaded.maps();
	}

	private void file(String rel, String text) throws IOException {
		Files.createDirectories(game.resolve(rel).getParent());
		Files.writeString(game.resolve(rel), text);
	}

	private OfflineSettings.Read read(Map<String, ConfigMap> maps) {
		return OfflineSettings.read(game, maps, "1.20.4");
	}

	private static Map<String, LocalSettings.Local> byId(OfflineSettings.Read r) {
		return r.settings().stream().collect(Collectors.toMap(LocalSettings.Local::id, l -> l));
	}

	@Test void aModsSettingsComeOnlyWhenItIsInstalledInAFittingVersion() throws IOException {
		file("options.txt", "autoJump:false\n");
		file("config/zoommod.json", "{ \"zoom\": 4, \"energy\": 9000, \"fps\": 60 }");
		var maps = maps("minecraft-shared", VANILLA, "zoommod", ZOOM);

		var absent = read(maps);
		assertFalse(byId(absent).containsKey("zoommod:zoom"), "a leftover config of a removed mod");
		assertEquals(List.of(), absent.modsWithSettings());

		Jars.fabric("zoommod", "3.0").write(game.resolve("mods/zoommod.jar"));
		assertFalse(byId(read(maps)).containsKey("zoommod:zoom"), "the map was written for 2.x");

		Jars.fabric("zoommod", "2.4+mc1.20.4").write(game.resolve("mods/zoommod.jar"));
		var r = read(maps);
		var ids = byId(r);
		assertEquals(4.0, ids.get("zoommod:zoom").value().asNumber(), 1e-9);
		assertEquals(Group.MODS, ids.get("zoommod:zoom").group());
		assertTrue(ids.get("zoommod:fps").device());
		assertFalse(ids.containsKey("zoommod:energy"), "gameplay settings are never shared, so never imported");
		assertTrue(ids.containsKey("minecraft:autoJump"), "vanilla maps are this game's");
		assertEquals(List.of("zoommod"), r.modsWithSettings());
		assertEquals(OfflineMods.Loader.FABRIC, r.mods().loader());
	}

	@Test void theFoldersOwnMapReplacesTheGamesAndAModsJarCanBringOne() throws IOException {
		file("options.txt", "");
		file("config/zoommod.json", "{ \"zoom\": 4, \"level\": 7 }");
		Jars.fabric("zoommod", "2.0").write(game.resolve("mods/zoommod.jar"));
		file("config/cakeconfighub/configmaps/zoommod.json5",
				"{ mod: \"zoommod\", file: \"config/zoommod.json\", type: \"json\", options: [ { key: \"level\", type: \"int\" } ] }");
		var ids = byId(read(maps("zoommod", ZOOM)));
		assertTrue(ids.containsKey("zoommod:level"), "the pack's map, as the game there would use it");
		assertFalse(ids.containsKey("zoommod:zoom"));

		Files.delete(game.resolve("config/cakeconfighub/configmaps/zoommod.json5"));
		Jars.fabric("jarmod", "1.0").text("assets/jarmod/configmaps/jarmod.json5",
				"{ mod: \"jarmod\", file: \"config/jarmod.json\", type: \"json\", options: [ { key: \"on\", type: \"bool\" } ] }")
				.write(game.resolve("mods/jarmod.jar"));
		file("config/jarmod.json", "{ \"on\": true }");
		assertTrue(byId(read(maps("zoommod", ZOOM))).get("jarmod:on").value().asBool());
	}

	@Test void jeiBindingStaysTheInstancesOwnWhereEmiLeadsThere() throws IOException {
		file("options.txt", "key_key.jei.showRecipe:key.keyboard.u\nkey_key.jei.bookmark:key.keyboard.a\n");
		file("config/emi.css", "#binds {\n\tview-recipes: key.keyboard.r;\n}\n");
		var maps = maps("emi", EMI);
		var jeiOnly = byId(read(maps));
		assertEquals(Value.key("key.keyboard.u", List.of()), jeiOnly.get("recipeviewer:key.showRecipe").value(), "no EMI: JEI's binding");

		Jars.fabric("emi", "1.1.24").write(game.resolve("mods/emi.jar"));
		var both = byId(read(maps));
		assertEquals(Value.key("key.keyboard.r", List.of()), both.get("recipeviewer:key.showRecipe").value(), "EMI leads: its hotkey");
		assertEquals(Value.key("key.keyboard.a", List.of()), both.get("recipeviewer:key.bookmark").value(), "EMI's map doesn't give this");
	}

	@Test void keyAliasesOfTheFoldersMods() throws IOException {
		file("options.txt", "key_key.renamer.old:key.keyboard.g\n");
		var maps = maps("renamer", ALIASES);
		assertTrue(byId(read(maps)).containsKey("minecraft:key.renamer.old"), "mod not there: no alias");
		Jars.fabric("renamer", "1.0").write(game.resolve("mods/renamer.jar"));
		assertTrue(byId(read(maps)).containsKey("minecraft:key.renamer.new"));
	}

	@Test void amecsFileCountsOnlyWhereAmecsIsInstalled() throws IOException {
		file("options.txt", "key_key.drop:key.keyboard.q\n");
		file(OfflineKeys.AMECS, "key_modifiers_key.drop: control\n");
		Jars.fabric("sodium", "0.5.8").write(game.resolve("mods/sodium.jar"));
		var without = read(Map.of());
		assertTrue(without.amecsIgnored());
		assertEquals(Value.key("key.keyboard.q", List.of()), byId(without).get("minecraft:key.drop").value(), "the game reads Q alone");

		Jars.fabric("amecs", "1.6.3", "META-INF/jars/api.jar").jar("META-INF/jars/api.jar", Jars.fabric("amecsapi", "1.8.2")).write(game.resolve("mods/amecs.jar"));
		var with = read(Map.of());
		assertFalse(with.amecsIgnored());
		assertEquals(Value.key("key.keyboard.q", List.of("control")), byId(with).get("minecraft:key.drop").value());

		Files.delete(game.resolve("mods/amecs.jar"));
		Files.delete(game.resolve("mods/sodium.jar"));
		Files.delete(game.resolve("mods"));
		assertFalse(read(Map.of()).amecsIgnored(), "no mods folder: can't tell, the file is used");
	}

	@Test void aConfigOverTheCapIsLeftOutTheRestStill() throws IOException {
		file("options.txt", "autoJump:true\n");
		file("config/zoommod.json", "{ \"zoom\": 4, \"pad\": \"" + "x".repeat((int) OfflineSettings.FILE_CAP) + "\" }");
		Jars.fabric("zoommod", "2.0").write(game.resolve("mods/zoommod.jar"));
		var r = read(maps("minecraft-shared", VANILLA, "zoommod", ZOOM));
		assertFalse(byId(r).containsKey("zoommod:zoom"));
		assertTrue(byId(r).containsKey("minecraft:autoJump"));
		assertTrue(r.mapProblems().stream().anyMatch(p -> p.startsWith("config/zoommod.json: not read")));
	}
}
