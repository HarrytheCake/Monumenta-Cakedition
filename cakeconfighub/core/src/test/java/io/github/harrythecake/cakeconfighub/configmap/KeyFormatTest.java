package io.github.harrythecake.cakeconfighub.configmap;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mods' own hotkey formats ↔ the canonical key (option type key): each format both ways, round trips, rejects. */
class KeyFormatTest {
	/**
	 * Every non-empty hotkey text in the live MaLiLib-family files on the author's PC (Litematica/Forgematica, Tweakeroo,
	 * TweakerGE, MaLiLib/MaFgLib, AdvancedChat; 2026-12-10) that the canonical form holds.
	 */
	static final List<String> LIVE_MALILIB_KEYS = List.of("BUTTON_1", "BUTTON_2", "BUTTON_3", "COMMA", "F8", "I", "KP_MULTIPLY",
			"KP_SUBTRACT", "LEFT_ALT", "LEFT_CONTROL", "LEFT_CONTROL,COMMA", "LEFT_CONTROL,LEFT_ALT,S", "LEFT_CONTROL,M", "LEFT_SHIFT",
			"M", "PAGE_DOWN", "PAGE_UP", "RIGHT_CONTROL", "UP");
	/** The live ones that are several keys held together (hold the first, press the second): key lists (K1). */
	static final List<String> LIVE_MALILIB_COMBOS = List.of("A,C", "COMMA,A", "COMMA,PAGE_UP", "F3,COMMA", "F3,M", "M,A", "M,BUTTON_3",
			"X,C", "Z,1", "Z,6");

	static KeyFormat.Combo combo(String text) {
		return KeyFormat.canonical(text);
	}

	static KeyFormat.Fields rei(Object keyCode, Object modifier) {
		Map<String, Object> m = new LinkedHashMap<>();
		if (keyCode != null) {
			m.put("keyCode", keyCode);
		}
		if (modifier != null) {
			m.put("modifier", modifier);
		}
		return new KeyFormat.Fields(m);
	}

	@Test
	void canonicalText() {
		assertEquals("key.keyboard.g", combo("key.keyboard.g").text());
		assertEquals("alt+control+key.keyboard.g", combo("control+alt+key.keyboard.g").text(), "modifiers sorted");
		assertEquals("shift+key.mouse.left", combo(" Shift + key.mouse.left ").text(), "spaces and case of modifiers");
		assertTrue(combo("key.keyboard.unknown").unbound());
		assertNull(combo("control+key.keyboard.unknown"), "not bound has no modifiers");
		assertNull(combo("key.keyboard.nope"), "only Minecraft's key names");
		assertNull(combo("super+key.keyboard.g"), "modifiers are alt, control, shift");
		assertNull(combo("control+control+key.keyboard.g"), "no repeats");
		assertNull(combo("+key.keyboard.g"));
		assertNull(combo(""));
		assertNull(combo(null));
		assertNull(combo("control+".repeat(40) + "key.keyboard.g"), "over the length cap");
		assertTrue(KeyFormat.knownKey("key.keyboard.keypad.multiply") && KeyFormat.knownKey("key.mouse.8") && KeyFormat.knownKey("key.keyboard.left.win"));
		assertFalse(KeyFormat.knownKey("key.mouse.9"));
		assertEquals(KeyFormat.MALILIB, KeyFormat.of("malilib"));
		assertEquals(KeyFormat.EMI, KeyFormat.of("emi"));
		assertNull(KeyFormat.of("fzzy"));
	}

	@Test
	void vanillaFormat() {
		KeyFormat f = KeyFormat.VANILLA;
		KeyFormat.Parsed p = f.parse("key.keyboard.left.shift");
		assertEquals(KeyFormat.Status.KEY, p.status());
		assertEquals("key.keyboard.left.shift", p.combo().text());
		assertEquals("key.keyboard.left.shift", f.write(p.combo()));
		assertEquals("key.keyboard.unknown", f.write(KeyFormat.Combo.UNBOUND));
		assertNull(f.write(combo("control+key.keyboard.g")), "a plain key name has no modifiers: not written");
		assertEquals(KeyFormat.Status.BAD, f.parse("").status());
		assertEquals(KeyFormat.Status.BAD, f.parse("key.keyboard.nope").status());
		assertEquals(KeyFormat.Status.BAD, f.parse("LEFT_SHIFT").status());
		assertEquals(KeyFormat.Status.BAD, f.parse(2.0).status());
	}

	@Test
	void malilibLiveValuesRoundTrip() {
		KeyFormat f = KeyFormat.MALILIB;
		for (String s : LIVE_MALILIB_KEYS) {
			KeyFormat.Parsed p = f.parse(s);
			assertEquals(KeyFormat.Status.KEY, p.status(), s);
			assertEquals(s, f.write(p.combo()), "written back exactly as the mod wrote it: " + s);
		}
		for (String s : LIVE_MALILIB_COMBOS) {
			KeyFormat.Parsed p = f.parse(s);
			assertEquals(KeyFormat.Status.KEY, p.status(), s);
			assertTrue(p.hotkey() instanceof KeyFormat.KeyList, s);
			assertEquals(s, f.write(p.hotkey()), "a key list written back exactly: " + s);
		}
		assertEquals("key.keyboard.m,key.keyboard.a", f.parse("M,A").hotkey().text());
		assertEquals("key.keyboard.f3,key.keyboard.comma", f.parse("F3,COMMA").hotkey().text());
		assertEquals("alt+control+key.keyboard.s", f.parse("LEFT_CONTROL,LEFT_ALT,S").combo().text());
		assertEquals("control+key.keyboard.comma", f.parse("LEFT_CONTROL,COMMA").combo().text());
		assertEquals("key.mouse.right", f.parse("BUTTON_2").combo().text(), "GLFW mouse button 2 = right (Litematica's use key)");
		assertEquals("key.mouse.middle", f.parse("BUTTON_3").combo().text());
		assertEquals("key.keyboard.keypad.multiply", f.parse("KP_MULTIPLY").combo().text());
		assertEquals("key.keyboard.page.up", f.parse("PAGE_UP").combo().text());
		assertEquals("key.keyboard.right.control", f.parse("RIGHT_CONTROL").combo().text(), "a modifier key alone is the key");
		assertEquals("key.keyboard.1", f.parse("1").combo().text());
	}

	@Test
	void malilibUnboundOrderAndRejects() {
		KeyFormat f = KeyFormat.MALILIB;
		assertTrue(f.parse("").combo().unbound());
		assertEquals("", f.write(KeyFormat.Combo.UNBOUND));
		assertEquals("LEFT_CONTROL,LEFT_SHIFT,LEFT_ALT,G", f.write(combo("alt+control+shift+key.keyboard.g")), "control, shift, alt, then the key");
		assertEquals("LEFT_SHIFT,BUTTON_1", f.write(combo("shift+key.mouse.left")));
		assertEquals("control+key.keyboard.left.alt", f.parse("LEFT_CONTROL,LEFT_ALT").combo().text(), "hold Ctrl, press Alt");
		// several keys held together that aren't left modifiers (control, shift, alt order) + one key: key lists
		for (String s : List.of("RIGHT_CONTROL,G", "G,LEFT_CONTROL", "LEFT_ALT,LEFT_CONTROL,G", "LEFT_SUPER,G", "LEFT_SHIFT,LEFT_CONTROL,G")) {
			KeyFormat.Parsed p = f.parse(s);
			assertEquals(KeyFormat.Status.KEY, p.status(), s);
			assertTrue(p.hotkey() instanceof KeyFormat.KeyList, s);
			assertEquals(s, f.write(p.hotkey()), s);
		}
		// real hotkeys a key list can't hold exactly: kept, never written over
		for (String s : List.of("LEFT_CONTROL,LEFT_CONTROL,G", "LEFT_CONTROL, G", "A,B,C,D,E,F,G,H,I")) {
			assertEquals(KeyFormat.Status.COMBO, f.parse(s).status(), s);
		}
		// not MaLiLib's text at all
		for (String s : List.of("CTRL,G", "g", "LEFT_CONTROL,", ",G", "key.keyboard.g", "LEFT_CONTROL;G")) {
			assertEquals(KeyFormat.Status.BAD, f.parse(s).status(), s);
		}
		assertEquals(KeyFormat.Status.BAD, f.parse("A,".repeat(200) + "A").status(), "over the length cap");
		assertEquals(KeyFormat.Status.BAD, f.parse(true).status());
	}

	@Test
	void everyKeyNameRoundTripsThroughMalilib() {
		for (String name : List.of("key.keyboard.a", "key.keyboard.z", "key.keyboard.0", "key.keyboard.f25", "key.keyboard.keypad.enter",
				"key.keyboard.grave.accent", "key.keyboard.left.bracket", "key.keyboard.print.screen", "key.keyboard.num.lock",
				"key.keyboard.world.2", "key.keyboard.left.win", "key.keyboard.menu", "key.mouse.4", "key.mouse.8", "key.keyboard.space")) {
			KeyFormat.Combo c = combo("control+" + name);
			Object text = KeyFormat.MALILIB.write(c);
			assertTrue(text instanceof String, name);
			KeyFormat.Parsed back = KeyFormat.MALILIB.parse(text);
			assertEquals(KeyFormat.Status.KEY, back.status(), name + " → " + text);
			assertEquals(c, back.combo(), name + " → " + text);
		}
	}

	@Test
	void keyLists() {
		// a list that is left modifiers (control, shift, alt) + one key is that combo: it meets vanilla key bindings
		assertEquals(combo("control+key.keyboard.m"), KeyFormat.ofKeys(List.of("key.keyboard.left.control", "key.keyboard.m")));
		assertEquals(combo("alt+control+shift+key.keyboard.g"), KeyFormat.ofKeys(List.of("key.keyboard.left.control",
				"key.keyboard.left.shift", "key.keyboard.left.alt", "key.keyboard.g")));
		assertEquals(combo("key.keyboard.g"), KeyFormat.ofKeys(List.of("key.keyboard.g")));
		assertEquals(List.of("key.keyboard.left.control", "key.keyboard.left.alt", "key.keyboard.s"), combo("alt+control+key.keyboard.s").keys());
		assertEquals(List.of(), KeyFormat.Combo.UNBOUND.keys());
		// anything else is a key list, kept in its order
		KeyFormat.Hotkey ma = KeyFormat.ofKeys(List.of("key.keyboard.m", "key.keyboard.a"));
		assertTrue(ma instanceof KeyFormat.KeyList);
		assertEquals("key.keyboard.m,key.keyboard.a", ma.text());
		assertTrue(KeyFormat.ofKeys(List.of("key.keyboard.left.alt", "key.keyboard.left.control", "key.keyboard.s")) instanceof KeyFormat.KeyList,
				"another modifier order is another hotkey");
		assertTrue(KeyFormat.ofKeys(List.of("key.keyboard.right.control", "key.keyboard.g")) instanceof KeyFormat.KeyList);
		// canonical text both ways
		assertEquals(ma, KeyFormat.hotkey("key.keyboard.m,key.keyboard.a"));
		assertEquals(ma, KeyFormat.hotkey(" key.keyboard.m , key.keyboard.a "));
		assertEquals(combo("control+key.keyboard.m"), KeyFormat.hotkey("key.keyboard.left.control,key.keyboard.m"));
		assertEquals(combo("shift+key.keyboard.p"), KeyFormat.hotkey("shift+key.keyboard.p"));
		// rejects
		assertNull(KeyFormat.ofKeys(List.of()));
		assertNull(KeyFormat.ofKeys(List.of("key.keyboard.m", "key.keyboard.m")), "no repeats");
		assertNull(KeyFormat.ofKeys(List.of("key.keyboard.m", "key.keyboard.unknown")), "never \"not bound\" in a list");
		assertNull(KeyFormat.ofKeys(List.of("key.keyboard.m", "key.keyboard.nope")), "only Minecraft's key names");
		assertNull(KeyFormat.ofKeys(List.of("key.keyboard.a", "key.keyboard.b", "key.keyboard.c", "key.keyboard.d", "key.keyboard.e",
				"key.keyboard.f", "key.keyboard.g", "key.keyboard.h", "key.keyboard.i")), "at most " + KeyFormat.MAX_KEYS);
		assertNull(KeyFormat.hotkey("key.keyboard.m,"));
		assertNull(KeyFormat.hotkey("control+key.keyboard.m,key.keyboard.a"), "a list holds keys, not modifier words");
		assertNull(KeyFormat.hotkey(",".repeat(300)));
		// only malilib writes a key list; the others keep their own
		assertEquals("M,A", KeyFormat.MALILIB.write(ma));
		assertNull(KeyFormat.VANILLA.write(ma));
		assertNull(KeyFormat.REI.write(ma));
		assertNull(KeyFormat.EMI.write(ma));
		assertFalse(KeyFormat.EMI.expresses(ma));
		// EMI's action bound twice (two lines) is two alternatives, not keys held together: still kept per instance
		assertEquals(KeyFormat.Status.COMBO, KeyFormat.EMI.parse(new ConfigDoc.Repeated(List.of("key.keyboard.r", "key.mouse.left"))).status());
	}

	@Test
	void reiFormat() {
		KeyFormat f = KeyFormat.REI;
		assertEquals(List.of("keyCode", "modifier"), f.fields());
		// the live file: hideKeybind = O with modifier 2 (REI's Ctrl+O default)
		KeyFormat.Parsed p = f.parse(rei("key.keyboard.o", 2.0));
		assertEquals(KeyFormat.Status.KEY, p.status());
		assertEquals("control+key.keyboard.o", p.combo().text());
		assertEquals(rei("key.keyboard.o", 2L), f.write(p.combo()));
		assertEquals("key.keyboard.r", f.parse(rei("key.keyboard.r", 0.0)).combo().text());
		assertEquals("key.mouse.middle", f.parse(rei("key.mouse.middle", 0.0)).combo().text());
		assertTrue(f.parse(rei("key.keyboard.unknown", 0.0)).combo().unbound());
		assertEquals(rei("key.keyboard.unknown", 0L), f.write(KeyFormat.Combo.UNBOUND));
		// Cloth Config's Modifier bits (REI's source, author's answer K3): alt 1, control 2, shift 4
		assertEquals("alt+key.keyboard.x", f.parse(rei("key.keyboard.x", 1.0)).combo().text());
		assertEquals("shift+key.keyboard.x", f.parse(rei("key.keyboard.x", 4.0)).combo().text());
		assertEquals("control+shift+key.keyboard.x", f.parse(rei("key.keyboard.x", 6.0)).combo().text());
		assertEquals("alt+control+shift+key.mouse.left", f.parse(rei("key.mouse.left", 7.0)).combo().text());
		for (String text : List.of("alt+key.keyboard.x", "shift+key.keyboard.x", "control+shift+key.keyboard.x", "alt+control+shift+key.keyboard.x")) {
			Object written = f.write(combo(text));
			KeyFormat.Parsed back = f.parse(written);
			assertEquals(KeyFormat.Status.KEY, back.status(), text);
			assertEquals(combo(text), back.combo(), "round trip " + text + " → " + written);
		}
		assertEquals(rei("key.keyboard.x", 1L), f.write(combo("alt+key.keyboard.x")));
		assertEquals(rei("key.keyboard.x", 4L), f.write(combo("shift+key.keyboard.x")));
		assertEquals(rei("key.keyboard.x", 6L), f.write(combo("control+shift+key.keyboard.x")));
		// a bit REI doesn't have today (a newer REI): kept as the instance's own, never written over
		assertEquals(KeyFormat.Status.COMBO, f.parse(rei("key.keyboard.o", 8.0)).status());
		assertEquals(KeyFormat.Status.COMBO, f.parse(rei("key.keyboard.o", 10.0)).status());
		assertEquals(KeyFormat.Status.COMBO, f.parse(rei("key.keyboard.unknown", 2.0)).status(), "not bound with a modifier");
		// not REI's object
		assertEquals(KeyFormat.Status.BAD, f.parse(rei("key.keyboard.o", 40000.0)).status(), "over a short");
		assertEquals(KeyFormat.Status.BAD, f.parse(rei("key.keyboard.o", 2.5)).status());
		assertEquals(KeyFormat.Status.BAD, f.parse(rei("key.keyboard.o", -2.0)).status());
		assertEquals(KeyFormat.Status.BAD, f.parse(rei("key.keyboard.nope", 0.0)).status());
		assertEquals(KeyFormat.Status.BAD, f.parse(rei("key.keyboard.o", null)).status(), "no modifier field");
		assertEquals(KeyFormat.Status.BAD, f.parse(rei(null, 0.0)).status());
		assertEquals(KeyFormat.Status.BAD, f.parse("key.keyboard.o").status());
	}
}
