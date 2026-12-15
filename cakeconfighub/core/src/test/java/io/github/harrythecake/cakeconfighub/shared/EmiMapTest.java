package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** EMI's emi.css through shared settings: bools, numbers and hotkeys travel; a hotkey with two binds stays the player's. */
class EmiMapTest {
	@TempDir
	Path game;
	Map<String, ConfigMap> maps;
	List<String> problems;

	static final String MAP = """
			{ format: 1, mod: "emi", versions: "*", file: "config/emi.css", type: "css",
			  options: [
			    { key: "general.search-mod-name-by-default", type: "bool" },
			    { key: "ui.recipe-screenshot-scale", type: "int", min: 0 },
			    { key: "ui.use-batched-renderer", type: "bool", device: true },
			    { key: "binds.toggle-visibility", type: "key", format: "emi" },
			    { key: "binds.view-recipes", type: "key", format: "emi" },
			    { key: "binds.copy-recipe-id", type: "key", format: "emi" },
			  ] }
			""";
	static final String FILE = String.join("\r\n", "/** made up */", "", "#general {", "\t/** x */", "\tsearch-mod-name-by-default: false;",
			"}", "", "#ui {", "\trecipe-screenshot-scale: 0;", "", "\tuse-batched-renderer: true;", "}", "", "#binds {",
			"\ttoggle-visibility: \"ctrl key.keyboard.o\";", "", "\tview-recipes: \"key.keyboard.r\";", "\tview-recipes: \"key.mouse.left\";",
			"}", "");

	@BeforeEach
	void setUp() throws Exception {
		ConfigMaps.Loaded loaded = ConfigMaps.load(List.of(new ConfigMaps.Source("emi", "emi.json5", MAP)));
		assertEquals(List.of(), loaded.problems());
		maps = loaded.maps();
		problems = new ArrayList<>();
		Files.createDirectories(game.resolve("config"));
		Files.writeString(game.resolve("config/emi.css"), FILE, StandardCharsets.UTF_8);
	}

	private MapSettings open() {
		return MapSettings.open(MapSettings.specs(maps, id -> true, id -> "1.1.24", problems), game, null);
	}

	private static Map<String, Value> values(MapSettings m) {
		Map<String, Value> out = new LinkedHashMap<>();
		for (LocalSettings.Local l : m.list()) {
			out.put(l.id(), l.value());
		}
		return out;
	}

	@Test
	void readsAndWritesEmiCss() throws Exception {
		MapSettings m = open();
		Map<String, Value> v = values(m);
		assertTrue(Value.bool(false).same(v.get("emi:general.search-mod-name-by-default")));
		assertTrue(Value.key("key.keyboard.o", List.of("control")).same(v.get("emi:binds.toggle-visibility")));
		assertFalse(v.containsKey("emi:binds.view-recipes"), "R + left click: the player's own, " + v.keySet());
		assertTrue(v.containsKey("emi:binds.copy-recipe-id") && v.get("emi:binds.copy-recipe-id") == null, "missing: listed, added on apply");

		assertNull(m.apply("emi:general.search-mod-name-by-default", Value.bool(true)));
		assertNull(m.apply("emi:ui.recipe-screenshot-scale", Value.number(2)));
		assertNull(m.apply("emi:binds.toggle-visibility", Value.key("key.keyboard.e", List.of("control", "shift"))));
		assertNull(m.apply("emi:binds.copy-recipe-id", Value.key("key.mouse.4", List.of())));
		assertTrue(m.apply("emi:binds.view-recipes", Value.key("key.keyboard.v", List.of())).contains("can't read"));
		assertTrue(m.apply("emi:binds.toggle-visibility", Value.key("key.keyboard.e", List.of("alt"))).contains("(emi)"));
		assertEquals(Map.of(), m.finish().failed());

		String t = Files.readString(game.resolve("config/emi.css"), StandardCharsets.UTF_8);
		String want = FILE.replace("search-mod-name-by-default: false;", "search-mod-name-by-default: true;")
				.replace("recipe-screenshot-scale: 0;", "recipe-screenshot-scale: 2;")
				.replace("\"ctrl key.keyboard.o\"", "\"ctrl shift key.keyboard.e\"")
				.replace("\tview-recipes: \"key.mouse.left\";\r\n}", "\tview-recipes: \"key.mouse.left\";\r\n\tcopy-recipe-id: \"key.mouse.4\";\r\n}");
		assertEquals(want, t);
		assertEquals(List.of(), problems);
	}
}
