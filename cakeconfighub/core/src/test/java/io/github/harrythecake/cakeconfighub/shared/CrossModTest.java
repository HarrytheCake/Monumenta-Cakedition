package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cross-mod ids (author's answer E4, 2026-12-10): JEI, REI and EMI share the settings and hotkeys that mean the same. */
class CrossModTest {
	@TempDir
	Path game;

	static final String REI_MAP = """
			{ mod: "roughlyenoughitems", file: "config/rei.json5", type: "json5",
			  options: [
			    { key: "basics.keyBindings.recipeKeybind", type: "key", format: "rei", shareId: "recipeviewer:key.showRecipe" },
			    { key: "appearance.horizontalEntriesBoundariesColumns", type: "int", min: 1, shareId: "recipeviewer:ingredientList.maxColumns" },
			    { key: "advanced.tooltips.appendModNames", type: "bool", shareId: "recipeviewer:tooltips.appendModName" },
			    { key: "basics.reduceMotion", type: "bool" },
			  ] }
			""";
	static final String EMI_MAP = """
			{ mod: "emi", file: "config/emi.css", type: "css",
			  options: [
			    { key: "binds.view-recipes", type: "key", format: "emi", shareId: "recipeviewer:key.showRecipe" },
			    { key: "ui.append-mod-id", type: "bool", shareId: "recipeviewer:tooltips.appendModName" },
			  ] }
			""";
	static final String JEI_MAP = """
			{ mod: "jei", file: "config/jei.ini", type: "ini",
			  options: [ { key: "ingredientList.maxColumns", type: "int", min: 2, max: 100, shareId: "recipeviewer:ingredientList.maxColumns" } ] }
			""";
	static final String REI_FILE = """
			{
				"basics": { "keyBindings": { "recipeKeybind": { "keyCode": "key.keyboard.r", "modifier": 0 } }, "reduceMotion": false },
				"appearance": { "horizontalEntriesBoundariesColumns": 50 },
				"advanced": { "tooltips": { "appendModNames": true } }
			}
			""";
	static final String EMI_FILE = """
			#binds {
				view-recipes: key.keyboard.r;
			}
			#ui {
				append-mod-id: false;
			}
			""";

	private static Map<String, ConfigMap> maps(String... idText) {
		List<ConfigMaps.Source> sources = new ArrayList<>();
		for (int i = 0; i < idText.length; i += 2) {
			sources.add(new ConfigMaps.Source(idText[i], idText[i] + ".json5", idText[i + 1]));
		}
		ConfigMaps.Loaded loaded = ConfigMaps.load(sources);
		assertEquals(List.of(), loaded.problems());
		return loaded.maps();
	}

	private void write(String rel, String text) throws Exception {
		Files.createDirectories(game.resolve(rel).getParent());
		Files.writeString(game.resolve(rel), text, StandardCharsets.UTF_8);
	}

	/** A fake set of key bindings: JEI's (and one vanilla) as options.txt has them. */
	static final class Keys implements KeySettings.KeyAccess {
		final Map<String, String> bound = new LinkedHashMap<>();

		Keys() {
			bound.put("key.jei.showRecipe", "key.keyboard.r");
			bound.put("key.jei.showRecipe2", "key.mouse.left");
			bound.put("key.jei.bookmark", "key.keyboard.a");
			bound.put("key.jump", "key.keyboard.space");
		}

		@Override
		public List<Binding> bindings() {
			List<Binding> out = new ArrayList<>();
			bound.forEach((n, k) -> out.add(new Binding(n, k, List.of(), n.startsWith("key.jei") ? "key.categories.jei" : "key.categories.movement")));
			return out;
		}

		@Override
		public int maxModifiers() {
			return 3;
		}

		@Override
		public String set(String name, String key, List<String> modifiers) {
			bound.put(name, key);
			return null;
		}

		@Override
		public void save() {
		}
	}

	private static Map<String, LocalSettings.Local> byId(List<LocalSettings.Local> list) {
		Map<String, LocalSettings.Local> out = new LinkedHashMap<>();
		list.forEach(l -> out.put(l.id(), l));
		return out;
	}

	@Test
	void jeiBindingsMeetTheCrossModIds() {
		Keys access = new Keys();
		KeySettings keys = new KeySettings(access, Map.of(), Instant.EPOCH);
		Map<String, LocalSettings.Local> l = byId(keys.list());
		assertTrue(l.containsKey("recipeviewer:key.showRecipe"));
		assertTrue(l.containsKey("recipeviewer:key.bookmark"));
		assertTrue(l.containsKey("minecraft:key.jei.showRecipe2"), "the second binding has no counterpart: stays a vanilla key binding");
		assertTrue(l.containsKey("minecraft:key.jump"));
		assertFalse(l.containsKey("minecraft:key.jei.showRecipe"));
		assertEquals(Group.MODS, l.get("recipeviewer:key.showRecipe").group());
		assertEquals(Group.KEYS, l.get("minecraft:key.jump").group());
		assertEquals(List.of(SettingTree.MODS, "recipeviewer"), keys.folders("recipeviewer:key.showRecipe"));
		assertNull(keys.apply("recipeviewer:key.showRecipe", Value.key("key.keyboard.e", List.of())));
		assertEquals("key.keyboard.e", access.bound.get("key.jei.showRecipe"), "written to JEI's own binding");
	}

	@Test
	void aMapCanNotMoveABindingIntoAnotherNamespace() {
		ConfigMaps.Loaded loaded = ConfigMaps.load(List.of(new ConfigMaps.Source("x", "x.json5",
				"{ mod: \"x\", file: \"config/x.json\", type: \"json\", keyAliases: { \"key.x.a\": \"recipeviewer:key.back\" },"
						+ " options: [ { key: \"a\", type: \"bool\" } ] }")));
		assertTrue(loaded.problems().stream().anyMatch(p -> p.contains("without \":\"")), loaded.problems().toString());
		// and KeySettings ignores such an alias even when handed one
		KeySettings keys = new KeySettings(new Keys(), Map.of("key.jump", "recipeviewer:key.back"), Instant.EPOCH);
		assertTrue(byId(keys.list()).containsKey("minecraft:key.jump"));
	}

	@Test
	void reiHotkeyAndJeiBindingGiveTheSameValue() throws Exception {
		write("config/rei.json5", REI_FILE);
		List<String> problems = new ArrayList<>();
		MapSettings files = MapSettings.open(MapSettings.specs(maps("rei", REI_MAP), id -> true, id -> "14.1.786", problems), game, null);
		assertEquals(List.of(), problems);
		Map<String, LocalSettings.Local> rei = byId(files.list());
		Map<String, LocalSettings.Local> jei = byId(new KeySettings(new Keys(), Map.of(), Instant.EPOCH).list());
		assertTrue(rei.get("recipeviewer:key.showRecipe").value().same(jei.get("recipeviewer:key.showRecipe").value()));
		assertEquals(List.of(SettingTree.MODS, "recipeviewer"), files.folders("recipeviewer:key.showRecipe"));
		assertEquals(List.of(SettingTree.MODS, "roughlyenoughitems"), files.folders("rei:basics.reduceMotion").subList(0, 2),
				"a member's own settings stay in its folder");
	}

	@Test
	void emiLeadsWhenTwoViewersRunTogether() throws Exception {
		write("config/rei.json5", REI_FILE);
		write("config/emi.css", EMI_FILE);
		List<String> problems = new ArrayList<>();
		// REI first in the map list: the rank still decides, not the order
		List<MapSettings.Spec> specs = MapSettings.specs(maps("rei", REI_MAP, "emi", EMI_MAP), id -> true, id -> "1.0", problems);
		assertEquals(List.of(), problems, "two members giving one id is the rule, not a mistake");
		Map<String, String> modOf = MapSettings.modsOf(specs);
		assertEquals("emi", modOf.get("recipeviewer:key.showRecipe"));
		assertEquals("emi", modOf.get("recipeviewer:tooltips.appendModName"));
		assertEquals("roughlyenoughitems", modOf.get("recipeviewer:ingredientList.maxColumns"), "only REI gives it");
		Map<String, LocalSettings.Local> l = byId(MapSettings.open(specs, game, null).list());
		assertTrue(Value.bool(false).same(l.get("recipeviewer:tooltips.appendModName").value()), "EMI's value, not REI's true");
	}

	@Test
	void jeiBindingsStayTheInstancesOwnWhereEmiLeads() {
		List<MapSettings.Spec> specs = MapSettings.specs(maps("emi", EMI_MAP), id -> true, id -> "1.1.24", new ArrayList<>());
		Set<String> led = CrossMod.keysLedByMaps(MapSettings.modsOf(specs));
		assertEquals(Set.of("recipeviewer:key.showRecipe"), led);
		Map<String, LocalSettings.Local> l = byId(new KeySettings(new Keys(), Map.of(), Instant.EPOCH, led).list());
		assertFalse(l.containsKey("recipeviewer:key.showRecipe"), "EMI's map gives it here");
		assertFalse(l.containsKey("minecraft:key.jei.showRecipe"), "and JEI's binding isn't shared under its own name either");
		assertTrue(l.containsKey("recipeviewer:key.bookmark"), "EMI's map doesn't give this one: JEI's binding still shares it");
		// JEI's own map never leads a key binding away (JEI is last)
		List<MapSettings.Spec> jei = MapSettings.specs(maps("jei", JEI_MAP), id -> true, id -> "15.20", new ArrayList<>());
		assertEquals(Set.of(), CrossMod.keysLedByMaps(MapSettings.modsOf(jei)));
	}

	@Test
	void onlyAMemberMayGiveACrossModId() {
		List<String> problems = new ArrayList<>();
		List<MapSettings.Spec> specs = MapSettings.specs(maps("other", """
				{ mod: "other", file: "config/other.json", type: "json",
				  options: [ { key: "a", type: "bool", shareId: "recipeviewer:tooltips.appendModName" }, { key: "b", type: "bool" } ] }
				"""), id -> true, id -> "1.0", problems);
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("belongs to the mods"), problems.toString());
		assertEquals(Set.of("other:b"), MapSettings.modsOf(specs).keySet());
	}

	@Test
	void aValueOutsideOneMembersRangeStaysThatMembersOwn() throws Exception {
		write("config/jei.ini", "[ingredientList]\nmaxColumns = 9\n");
		List<MapSettings.Spec> specs = MapSettings.specs(maps("jei", JEI_MAP), id -> true, id -> "15.20", new ArrayList<>());
		MapSettings jei = MapSettings.open(specs, game, null);
		jei.list();
		// REI allows 1 column, JEI at least 2
		assertNotNull(jei.apply("recipeviewer:ingredientList.maxColumns", Value.number(1)));
		assertNull(jei.apply("recipeviewer:ingredientList.maxColumns", Value.number(12)));
	}

	@Test
	void groupsAndRanks() {
		assertEquals(CrossMod.RECIPE_VIEWERS, CrossMod.of("recipeviewer:key.back"));
		assertNull(CrossMod.of("jei:ingredientList.maxRows"));
		assertNull(CrossMod.of("recipeviewer"));
		assertTrue(CrossMod.RECIPE_VIEWERS.rank("emi") < CrossMod.RECIPE_VIEWERS.rank("roughlyenoughitems"));
		assertTrue(CrossMod.RECIPE_VIEWERS.rank("roughlyenoughitems") < CrossMod.RECIPE_VIEWERS.rank("jei"));
		assertEquals(Integer.MAX_VALUE, CrossMod.RECIPE_VIEWERS.rank("sodium"));
		for (String id : CrossMod.KEY_ALIASES.values()) {
			assertEquals(CrossMod.RECIPE_VIEWERS, CrossMod.of(id), id);
			assertFalse(id.contains("cheat") || id.contains("give") || id.contains("delete"), "never pair item-changing hotkeys: " + id);
		}
	}
}
