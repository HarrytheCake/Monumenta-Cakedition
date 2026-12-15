package io.github.harrythecake.cakeconfighub.configmap;

import io.github.harrythecake.cakeconfighub.json.Json5;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * EMI's emi.css ({@link CssDoc}, format css) and EMI's hotkey text (key format emi). The file below is shaped like the
 * live files EMI 1.1.22/1.1.24 wrote on this PC (CRLF, a tab before each declaration, a block comment above each, bare
 * and quoted values, a list value, one action bound twice); the comments are made up.
 */
class CssDocTest {
	static final String EMI = String.join("\r\n",
			"/** made-up header */",
			"",
			"#general {",
			"\t/**",
			"\t * two-line comment",
			"\t */",
			"\tenabled: true;",
			"",
			"\t/** cheat */",
			"\tcheat-mode: false;",
			"}",
			"",
			"#ui {",
			"\t/** a word */",
			"\trecipe-book-action: toggle-craftables;",
			"",
			"\tmaximum-recipe-screen-height: 256;",
			"",
			"\tleft-sidebar-size: 12, 100;",
			"",
			"\tright-sidebar-subpanels: lookup-history 2;",
			"}",
			"",
			"#binds {",
			"\ttoggle-visibility: \"ctrl key.keyboard.o\";",
			"",
			"\tview-recipes: \"key.keyboard.r\";",
			"\tview-recipes: \"key.mouse.left\";",
			"",
			"\tcraft-all: \"shift key.mouse.left\";",
			"",
			"\thide-stack-by-id: \"ctrl shift key.mouse.left\";",
			"",
			"\tforward: \"key.keyboard.unknown\";",
			"}",
			"");

	private static List<String> p(String section, String key) {
		return List.of(section, key);
	}

	@Test
	void readsBareQuotedAndRepeatedValues() {
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		assertEquals("true", d.get(p("general", "enabled")));
		assertEquals("false", d.get(p("general", "cheat-mode")));
		assertEquals("toggle-craftables", d.get(p("ui", "recipe-book-action")));
		assertEquals("256", d.get(p("ui", "maximum-recipe-screen-height")));
		assertEquals("12, 100", d.get(p("ui", "left-sidebar-size")));
		assertEquals("lookup-history 2", d.get(p("ui", "right-sidebar-subpanels")));
		assertEquals("ctrl key.keyboard.o", d.get(p("binds", "toggle-visibility")));
		assertEquals(new ConfigDoc.Repeated(List.of("key.keyboard.r", "key.mouse.left")), d.get(p("binds", "view-recipes")));
		assertNull(d.get(p("binds", "enabled")), "keys belong to their section");
		assertNull(d.get(p("nosuch", "enabled")));
		assertNull(d.get(List.of("enabled")), "a path is section.key");
		assertEquals(EMI, d.text(), "reading changes nothing");
	}

	@Test
	void writesOnlyTheValueAndKeepsQuotingAndLineEndings() {
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		d.set(p("general", "enabled"), "false");
		d.set(p("ui", "maximum-recipe-screen-height"), 300L);
		d.set(p("binds", "toggle-visibility"), "ctrl shift key.keyboard.e");
		d.set(p("binds", "forward"), "key.mouse.4");
		String want = EMI.replace("\tenabled: true;", "\tenabled: false;")
				.replace("maximum-recipe-screen-height: 256;", "maximum-recipe-screen-height: 300;")
				.replace("\"ctrl key.keyboard.o\"", "\"ctrl shift key.keyboard.e\"")
				.replace("forward: \"key.keyboard.unknown\"", "forward: \"key.mouse.4\"");
		assertEquals(want, d.text());
		assertEquals("ctrl shift key.keyboard.e", ConfigDoc.parse(Format.CSS, d.text()).get(p("binds", "toggle-visibility")));
	}

	@Test
	void addsMissingKeysAndSectionsInTheFilesStyle() {
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		d.set(p("general", "help-level"), "normal");
		d.set(p("binds", "back"), "key.keyboard.backspace");
		d.set(p("dev", "dev-mode"), "false");
		String t = d.text();
		assertTrue(t.contains("\tcheat-mode: false;\r\n\thelp-level: normal;\r\n}\r\n"), t);
		assertTrue(t.contains("\tforward: \"key.keyboard.unknown\";\r\n\tback: \"key.keyboard.backspace\";\r\n}\r\n"),
				"quoted like the section's other values: " + t);
		assertTrue(t.endsWith("}\r\n\r\n#dev {\r\n\tdev-mode: false;\r\n}\r\n"), t);
		ConfigDoc again = ConfigDoc.parse(Format.CSS, t);
		assertEquals("normal", again.get(p("general", "help-level")));
		assertEquals("key.keyboard.backspace", again.get(p("binds", "back")));
		assertEquals("false", again.get(p("dev", "dev-mode")));
		// a one-line block gets the key before its '}'
		ConfigDoc one = ConfigDoc.parse(Format.CSS, "#a { x: 1; }\n");
		one.set(p("a", "y"), 2L);
		assertEquals("#a { x: 1; y: 2; }\n", one.text());
	}

	@Test
	void aKeyWrittenSeveralTimesIsNeverWritten() {
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		assertThrows(ConfigDocException.class, () -> d.set(p("binds", "view-recipes"), "key.keyboard.r"));
		assertEquals(EMI, d.text());
	}

	@Test
	void valuesThatCantBeWrittenAreRefused() {
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		assertThrows(ConfigDocException.class, () -> d.set(p("general", "enabled"), "true; injected: 1"));
		assertThrows(ConfigDocException.class, () -> d.set(p("general", "enabled"), "a\nb"));
		assertThrows(ConfigDocException.class, () -> d.set(p("binds", "toggle-visibility"), "say \"hi\""));
		assertThrows(ConfigDocException.class, () -> d.set(p("general", "enabled"), "} #x {"));
		assertThrows(ConfigDocException.class, () -> d.set(p("general", "a b"), "1"));
		assertThrows(ConfigDocException.class, () -> d.set(List.of("enabled"), "1"));
		assertThrows(ConfigDocException.class, () -> d.set(p("general", "enabled"), "x".repeat(CssDoc.MAX_VALUE + 1)));
		assertEquals(EMI, d.text());
	}

	@Test
	void unknownSyntaxMakesTheFileUnreadable() {
		for (String bad : List.of("general { a: 1; }", "#general { a: 1 }", "#general { a: 1;", "#general { #inner { a: 1; } }",
				"#general { a: \"open; }", "/* never closed\n#general { a: 1; }", "#general { a 1; }", "}", "#gen eral { a: 1; }",
				"#general { a: 1; b: x\ny; }", "#general { // line comment\n a: 1; }")) {
			assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, bad), bad);
		}
		ConfigDocException e = assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "#a {\n\tx: 1;\n\ty 2;\n}\n"));
		assertEquals(3, e.line);
		// comments may sit anywhere between declarations; empty files and empty blocks are fine
		assertEquals("1", ConfigDoc.parse(Format.CSS, "/*a*/\n#a {/*c*/x: 1;/*d*/}/*e*/").get(p("a", "x")));
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "#a/*b*/{ x: 1; }"), "not inside a selector");
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "#a { x/*b*/: 1; }"), "not inside a declaration");
		assertNull(ConfigDoc.parse(Format.CSS, "").get(p("a", "x")));
		assertNull(ConfigDoc.parse(Format.CSS, "#a {\n}\n").get(p("a", "x")));
	}

	@Test
	void limits() {
		StringBuilder many = new StringBuilder("#a {\n");
		for (int i = 0; i <= CssDoc.MAX_DECLARATIONS; i++) {
			many.append("k").append(i).append(": 1;\n");
		}
		many.append("}\n");
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, many.toString()));
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "/*" + "x".repeat(CssDoc.MAX_CHARS) + "*/"));
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "#a { " + "k".repeat(CssDoc.MAX_NAME + 1) + ": 1; }"));
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.CSS, "#a { k: " + "v".repeat(CssDoc.MAX_VALUE + 3) + "; }"));
	}

	// ---- the map side: options over emi.css, key format emi ----

	static ConfigMap map(String options) {
		ConfigMap.Read r = ConfigMap.read(Json5.parse("{ format: 1, mod: 'emi', versions: '*', file: 'config/emi.css', type: 'css', options: ["
				+ options + "] }", "t"), "t");
		assertEquals(List.of(), r.problems());
		return r.map();
	}

	@Test
	void optionsReadAndWriteTheirTypes() {
		ConfigMap m = map("{ key: 'general.enabled', type: 'bool' }, { key: 'ui.maximum-recipe-screen-height', type: 'int', min: 0 },"
				+ "{ key: 'ui.recipe-book-action', type: 'enum', values: ['default', 'toggle-craftables'] },"
				+ "{ key: 'binds.toggle-visibility', type: 'key', format: 'emi' }, { key: 'binds.view-recipes', type: 'key', format: 'emi' },"
				+ "{ key: 'ui.left-sidebar-size', type: 'int' }");
		List<ConfigMap.Option> os = m.options();
		ConfigDoc d = ConfigDoc.parse(Format.CSS, EMI);
		assertEquals(Boolean.TRUE, os.get(0).read(d.get(os.get(0).path)));
		assertEquals(256L, os.get(1).read(d.get(os.get(1).path)));
		assertEquals("toggle-craftables", os.get(2).read(d.get(os.get(2).path)));
		assertEquals("control+key.keyboard.o", os.get(3).read(d.get(os.get(3).path)));
		assertNull(os.get(4).read(d.get(os.get(4).path)), "two binds: not one key");
		assertEquals(KeyFormat.Status.COMBO, os.get(4).keyStatus(d.get(os.get(4).path)));
		assertNull(os.get(5).read(d.get(os.get(5).path)), "a list isn't a number");
		d.set(os.get(0).path, os.get(0).toFile(Boolean.FALSE));
		d.set(os.get(3).path, os.get(3).toFile("shift+key.keyboard.f"));
		assertTrue(d.text().contains("\tenabled: false;\r\n"), d.text());
		assertTrue(d.text().contains("\ttoggle-visibility: \"shift key.keyboard.f\";\r\n"), d.text());
	}

	@Test
	void aCssKeyIsSectionDotKey() {
		ConfigMap.Read r = ConfigMap.read(Json5.parse("{ format: 1, mod: 'emi', file: 'config/emi.css', type: 'css', options: ["
				+ "{ key: 'enabled', type: 'bool' }, { key: 'a.b.c', type: 'bool' }, { key: 'general.enabled', type: 'bool' } ] }", "t"), "t");
		assertEquals(2, r.problems().size(), r.problems().toString());
		assertEquals(1, r.map().options().size());
	}

	@Test
	void emiKeyFormat() {
		KeyFormat f = KeyFormat.EMI;
		// every bind text in the live emi.css files on this PC (EMI 1.0.30, 1.1.22, 1.1.24)
		for (String live : List.of("ctrl key.keyboard.o", "ctrl key.keyboard.f", "key.keyboard.unknown", "key.keyboard.r", "key.mouse.left",
				"key.keyboard.u", "key.mouse.right", "key.keyboard.a", "ctrl key.mouse.left", "key.keyboard.backspace", "shift key.mouse.left",
				"key.keyboard.left.shift", "ctrl key.mouse.right", "ctrl key.mouse.middle", "key.keyboard.c", "key.mouse.4",
				"ctrl shift key.mouse.left")) {
			KeyFormat.Parsed p = f.parse(live);
			assertEquals(KeyFormat.Status.KEY, p.status(), live);
			assertEquals(live, f.write(p.combo()), "round trip: " + live);
		}
		assertEquals("control+shift+key.mouse.left", f.parse("ctrl shift key.mouse.left").combo().text());
		assertEquals("ctrl shift key.keyboard.g", f.write(KeyFormat.canonical("shift+control+key.keyboard.g")));
		assertEquals("key.keyboard.unknown", f.write(KeyFormat.Combo.UNBOUND));
		assertNull(f.write(KeyFormat.canonical("alt+key.keyboard.g")), "Alt isn't confirmed by a live file: not written");
		// real hotkeys the shared value can't hold: kept
		for (String combo : List.of("alt key.keyboard.g", "shift ctrl key.mouse.left", "ctrl ctrl key.keyboard.g", "ctrl  key.keyboard.g",
				"ctrl key.keyboard.unknown")) {
			assertEquals(KeyFormat.Status.COMBO, f.parse(combo).status(), combo);
		}
		assertEquals(KeyFormat.Status.COMBO, f.parse(new ConfigDoc.Repeated(List.of("key.keyboard.r", "key.mouse.left"))).status());
		// not EMI's format at all
		for (Object bad : List.of("", " ", "LEFT_CONTROL,O", "control+key.keyboard.o", "super key.keyboard.g", "key.keyboard.nope", 2.0,
				new ConfigDoc.Repeated(List.of("key.keyboard.r", "R")), new ConfigDoc.Repeated(List.of()))) {
			assertEquals(KeyFormat.Status.BAD, f.parse(bad).status(), String.valueOf(bad));
		}
		assertEquals(KeyFormat.Status.BAD, f.parse("ctrl " + "x".repeat(KeyFormat.MAX_TEXT)).status(), "over the length cap");
		// other formats never read several binds as one key
		assertEquals(KeyFormat.Status.BAD, KeyFormat.VANILLA.parse(new ConfigDoc.Repeated(List.of("key.keyboard.r"))).status());
	}
}
