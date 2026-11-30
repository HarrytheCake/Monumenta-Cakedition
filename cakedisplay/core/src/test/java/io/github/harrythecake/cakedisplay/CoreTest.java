package io.github.harrythecake.cakedisplay;

import io.github.harrythecake.cakedisplay.design.Design;
import io.github.harrythecake.cakedisplay.design.Designs;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTest {
	private static BarRules.Target mob(float health, float max, float absorption) {
		return new BarRules.Target(false, BarRules.Kind.HOSTILE, false, false, false, 100, health, max, absorption);
	}

	private static BarRules.Target of(BarRules.Kind kind, double distanceSq) {
		return new BarRules.Target(false, kind, false, false, false, distanceSq, 10, 20, 0);
	}

	/** An invisible hostile mob: {@code gear} = wears armor or holds an item. */
	private static BarRules.Target invisible(boolean gear, boolean glowing) {
		return new BarRules.Target(false, BarRules.Kind.HOSTILE, true, gear, glowing, 0, 10, 20, 0);
	}

	@Test
	void whoGetsABar() {
		Config c = new Config();
		assertTrue(BarRules.show(c, mob(10, 20, 0)));
		assertTrue(BarRules.show(c, mob(20, 20, 0)));  // full health shown by default, as the pack had it
		assertFalse(BarRules.show(c, mob(0, 20, 0)));  // dead
		assertFalse(BarRules.show(c, new BarRules.Target(true, BarRules.Kind.PLAYER, false, false, false, 0, 10, 20, 0)));  // you
		assertFalse(BarRules.show(c, invisible(false, false)));  // invisible, nothing of it shows
		assertFalse(BarRules.show(c, of(BarRules.Kind.ARMOR_STAND, 0)));
		assertTrue(BarRules.show(c, of(BarRules.Kind.PLAYER, 0)));
		assertFalse(BarRules.show(c, of(BarRules.Kind.HOSTILE, 33 * 33)));  // too far
		assertTrue(BarRules.show(c, of(BarRules.Kind.HOSTILE, 32 * 32)));
		c.showOnFullHealth = false;
		assertFalse(BarRules.show(c, mob(20, 20, 0)));
		assertTrue(BarRules.show(c, mob(20, 20, 4)));  // full but with absorption: its own switch
		c.showOnFullHealthWithAbsorption = false;
		assertFalse(BarRules.show(c, mob(20, 20, 4)));
		c.enabled = false;
		assertFalse(BarRules.show(c, mob(10, 20, 0)));
	}

	@Test
	void invisibleMobsWithGearOrGlowing() {
		Config c = new Config();
		assertTrue(BarRules.show(c, invisible(true, false)));  // armor or a held item shows: on by default
		assertTrue(BarRules.show(c, invisible(false, true)));  // glowing: on by default
		assertTrue(BarRules.marked(c, invisible(true, false)));
		assertTrue(BarRules.marked(c, new BarRules.Target(false, BarRules.Kind.HOSTILE, false, false, true, 0, 10, 20, 0)));
		assertFalse(BarRules.marked(c, mob(10, 20, 0)));
		c.showInvisibleWithGear = false;
		assertFalse(BarRules.show(c, invisible(true, false)));
		assertTrue(BarRules.show(c, invisible(true, true)));
		c.showInvisibleGlowing = false;
		assertFalse(BarRules.show(c, invisible(true, true)));
		c.markSpecial = false;
		assertFalse(BarRules.marked(c, invisible(true, true)));
	}

	@Test
	void kindsAndDistances() {
		Config c = new Config();
		for (BarRules.Kind k : new BarRules.Kind[] {BarRules.Kind.HOSTILE, BarRules.Kind.NEUTRAL, BarRules.Kind.PASSIVE}) {
			assertTrue(BarRules.show(c, of(k, 0)), k.toString());
		}
		c.showOnPassive = false;
		c.showOnNeutral = false;
		assertFalse(BarRules.show(c, of(BarRules.Kind.PASSIVE, 0)));
		assertFalse(BarRules.show(c, of(BarRules.Kind.NEUTRAL, 0)));
		assertTrue(BarRules.show(c, of(BarRules.Kind.HOSTILE, 0)));
		c.showOnHostile = false;
		assertFalse(BarRules.show(c, of(BarRules.Kind.HOSTILE, 0)));
		// own distances: 0 = the same as everyone
		c = new Config();
		assertEquals(32, BarRules.maxDistance(c, BarRules.Kind.PLAYER));
		c.maxDistancePlayers = 64;
		c.maxDistanceBosses = 16;
		assertTrue(BarRules.show(c, of(BarRules.Kind.PLAYER, 60 * 60)));
		assertFalse(BarRules.show(c, of(BarRules.Kind.HOSTILE, 60 * 60)));
		assertFalse(BarRules.show(c, of(BarRules.Kind.BOSS, 20 * 20)));
		assertEquals(64, BarRules.farthest(c));
	}

	@Test
	void hideList() {
		HideList h = new HideList(List.of("villager", "minecraft:iron_golem", "Not An Id"), List.of("Elite Guard", "*Decoy", "Training*", "*spirit*", " ", "*"));
		assertTrue(h.hides("minecraft:villager", null));
		assertTrue(h.hides("minecraft:iron_golem", "Bob"));
		assertFalse(h.hides("minecraft:zombie", null));
		assertFalse(h.hides("minecraft:zombie", "Villager"), "types and names are apart now");
		assertTrue(h.hides("minecraft:zombie", "elite guard"));
		assertTrue(h.hides("minecraft:zombie", "Practice Decoy"));
		assertTrue(h.hides("minecraft:husk", "training dummy"));
		assertTrue(h.hides("minecraft:vex", "Angry Spirit Wisp"));
		assertFalse(h.hides("minecraft:zombie", "Decoy Hunter"));
		assertFalse(h.hides("minecraft:zombie", "Elite Guardian"));
		assertTrue(new HideList(List.of(), List.of()).isEmpty());
		assertTrue(new HideList(List.of(" "), List.of(" ", "*")).isEmpty());
		assertEquals("minecraft:cow", HideList.typeId(" Cow "));
		assertEquals(null, HideList.typeId("Elite Guard"));
		assertEquals(List.of(List.of("villager", "minecraft:cow"), List.of("*Decoy", "Elite Guard")),
				HideList.splitOld(List.of("villager", "*Decoy", "minecraft:cow", "Elite Guard")));
		assertEquals(List.of("a", "b c"), HideList.split(" a, ,b c ,"));
		assertEquals("a, b c", HideList.join(List.of("a", "b c")));
		// in the config file and back
		Config c = new Config();
		c.hideNames = new ArrayList<>(List.of("Practice \"Decoy\""));
		c.hideTypes = new ArrayList<>(List.of("villager"));
		c.markColor = "#FF00FF00";
		Config back = Config.parse(Config.write(c));
		assertEquals(c.hideNames, back.hideNames);
		assertEquals(c.hideTypes, back.hideTypes);
		assertTrue(back.hides().hides("minecraft:villager", null));
		Config old = Config.parse("{ \"enabled\": true, \"hideList\": [\"villager\", \"*Decoy\"] }");
		assertEquals(List.of("villager"), old.hideTypes, "the old single list is split");
		assertEquals(List.of("*Decoy"), old.hideNames);
		assertEquals("#FF00FF00", back.markColor);
		assertTrue(back.hides().hides("minecraft:husk", "practice \"decoy\""));
		assertTrue(Config.needsRewrite("{ \"enabled\": true }"));
		assertFalse(Config.needsRewrite(Config.write(new Config())));
	}

	@Test
	void fractions() {
		assertEquals(0.5f, BarRules.healthFraction(10, 20));
		assertEquals(1f, BarRules.healthFraction(30, 20));
		assertEquals(0f, BarRules.healthFraction(5, 0));
		assertEquals(1f, BarRules.absorptionFraction(40, 20));
	}

	@Test
	void textFormat() {
		assertEquals("15/20", HealthText.format(15, 20));
		assertEquals("12.5/20", HealthText.format(12.5f, 20));
		assertEquals("12.5/20", HealthText.format(12.46f, 20));
		assertEquals("10/20", HealthText.format(9.96f, 20));
		assertEquals("0.5/20", HealthText.format(0.5f, 20));
		assertEquals("1234/5000", HealthText.format(1234.4f, 5000));  // Monumenta's big numbers: no decimals
		assertEquals("1.5", HealthText.number(new StringBuilder(), 1.5f).toString());
	}

	@Test
	void textIsBuiltOnlyOnChange() {
		HealthText t = new HealthText();
		String a = t.text(1, 15, 20, 0, 1).health();
		assertSame(a, t.text(1, 15, 20, 0, 2).health());
		assertSame(a, t.text(1, 15, 20, 0, 3).health());
		assertEquals(1, t.built());
		assertEquals("14/20", t.text(1, 14, 20, 0, 4).health());
		assertEquals(null, t.text(1, 14, 20, 0, 4).absorption());
		assertEquals(2, t.built());
		assertEquals("4", t.text(3, 20, 20, 4, 4).absorption());
		t.text(2, 5, 5, 0, 4);
		t.forget(4);  // all seen at 4: kept
		assertEquals(3, t.size());
		t.text(1, 14, 20, 0, 10);
		t.forget(5);  // entities 2 and 3 last seen at 4: dropped
		assertEquals(1, t.size());
	}

	@Test
	void colours() {
		assertEquals(0xAA008000, BarColors.parse("#AA008000", 0));
		assertEquals(0xFF112233, BarColors.parse("#112233", 0));
		assertEquals(7, BarColors.parse("nope", 7));
		assertEquals(0xB4008000, BarColors.withAlpha(0xAA008000, 180));
		assertEquals(0xAA008000, BarColors.withAlpha(0xAA008000, 0));
		BarColors c = new BarColors(Look.of(new Config()));
		assertEquals(0xB4008000, c.health(1));  // full: green, alpha 180 as the pack's AsteorBar had
		assertEquals(0xB4800000, c.health(0));  // empty: red
		assertEquals(0xB4404000, c.health(0.5f));
		assertEquals(0xB4FFFF00, c.absorption);
		assertEquals(0x55606060, c.border);  // frame and empty part keep their own alpha, as the pack's AsteorBar
		assertEquals(0x33404040, c.background);
		assertEquals(0xB4007300, BarColors.shade(0xB4008000, 0.9f));
		assertEquals(0xB4008D00, BarColors.shade(0xB4008000, 1.1f));
	}

	@Test
	void configRoundTripAndUpgrade() {
		Config c = new Config();
		c.maxDistance = 24.5;
		c.showOnPlayers = false;
		c.healthColor = "#FF00FF00";
		Config back = Config.parse(Config.write(c));
		assertEquals(24.5, back.maxDistance);
		assertFalse(back.showOnPlayers);
		assertEquals("#FF00FF00", back.healthColor);
		assertEquals(0.015, back.scale);
		assertFalse(Config.needsRewrite(Config.write(c)));
		assertTrue(Config.needsRewrite("{ \"enabled\": true }"));
		Config partial = Config.parse("// old file\n{ \"enabled\": false }");
		assertFalse(partial.enabled);
		assertEquals(32, partial.maxDistance);
	}

	@Test
	void styles() {
		Config c = new Config();
		assertEquals("classic", c.style);
		assertSame(Look.TEMPLATES.get("classic"), Look.of(c));
		// classic = the custom style's defaults: a new file looks the same either way
		Look classic = Look.of(c);
		c.style = "custom";
		Look custom = Look.of(c);
		assertEquals(classic.halfWidth, custom.halfWidth);
		assertEquals(classic.textOffsetY, custom.textOffsetY);
		assertEquals(classic.healthColorFull, custom.healthColorFull);
		assertEquals(classic.alpha, custom.alpha);
		// custom follows the file, templates don't
		c.barHalfWidth = 80;
		assertEquals(80, Look.of(c).halfWidth);
		c.style = "slim";
		assertEquals(30, Look.of(c).halfWidth);
		c.style = "nonsense";  // unknown: the file's own look
		assertEquals(80, Look.of(c).halfWidth);
		// every listed style but custom is a template, and every template is listed
		for (String id : Look.STYLES) {
			assertEquals(!id.equals(Look.CUSTOM), Look.TEMPLATES.containsKey(id), id);
		}
		assertEquals(Look.STYLES.size() - 1, Look.TEMPLATES.size());
		assertFalse(Look.TEMPLATES.get("numbers").bar);
		assertEquals(10, Look.TEMPLATES.get("segmented").segments);
	}

	@Test
	void styleAndHeightAreSaved() {
		Config c = new Config();
		c.style = "bold";
		c.offsetY = -0.35;
		Config back = Config.parse(Config.write(c));
		assertEquals("bold", back.style);
		assertEquals(-0.35, back.offsetY);
		c.style = "bad\"id";  // a hand-edited odd value never breaks the file
		assertEquals("custom", Config.parse(Config.write(c)).style);
		assertTrue(Config.needsRewrite("{ \"enabled\": true, \"offsetY\": 0.2 }"));  // an 0.1.0 file gets "style" added
	}

	@Test
	void textColourByHealth() {
		assertEquals(0xFF55FF55, Look.textColor(1));
		assertEquals(0xFFFFFF55, Look.textColor(0.5f));
		assertEquals(0xFFFF5555, Look.textColor(0));
	}

	@Test
	void designFileRoundTrip() {
		Design d = Designs.fromLook(Look.TEMPLATES.get("classic"));
		String text = d.write();
		List<String> problems = new ArrayList<>();
		Design back = Design.parse(text, problems);
		assertEquals(List.of(), problems);
		assertEquals(d.elements.size(), back.elements.size());
		for (int i = 0; i < d.elements.size(); i++) {
			assertEquals(d.elements.get(i).type, back.elements.get(i).type);
			assertEquals(d.elements.get(i).props, back.elements.get(i).props);
		}
		assertEquals(text, back.write());
		assertEquals(0.015, back.scale, 1e-9);
	}

	@Test
	void designFromClassicMatchesTheBuiltInLook() {
		Design d = Designs.fromLook(Look.TEMPLATES.get("classic"));
		// frame, absorption, health (with the empty part as its background), health text, absorption text
		assertEquals(List.of("rect", "bar", "bar", "text", "text"), d.elements.stream().map(e -> e.type).toList());
		Design.Element frame = d.elements.get(0);
		assertEquals("-51", frame.get("x"));
		assertEquals("-5", frame.get("y"));  // half height 3 + frame 1 + the bar's 1-pixel raise
		assertEquals("102", frame.get("width"));
		assertEquals("mob.marked ? mob.markColor : #60606055", frame.get("color"));  // AARRGGBB 55606060 as CakeUI's RRGGBBAA
		Design.Element health = d.elements.get(2);
		assertEquals("mob.healthFraction", health.get("value"));
		assertEquals("mix(#6d0000b4, #006d00b4, mob.healthFraction)", health.get("color"));  // shaded 0.85 at the top
		assertEquals("#40404033", health.get("background"));
		assertEquals("mob.absorption > 0", d.elements.get(4).get("visible"));
		assertEquals("10", Designs.fromLook(Look.TEMPLATES.get("segmented")).elements.get(2).get("segments"));
		Design numbers = Designs.fromLook(Look.TEMPLATES.get("numbers"));
		assertEquals(1, numbers.elements.size());
		assertEquals("mob.marked ? alpha(mob.markColor, 0.53) : #00000055", numbers.elements.get(0).get("background"));
	}

	@Test
	void designProblems() {
		List<String> problems = new ArrayList<>();
		Design d = Design.parse("// mine\n{ elements: [ { type: 'rect', x: 1, colour: '#fff' }, { type: 'circle' }, 5 ] }", problems);
		assertEquals(1, d.elements.size());
		assertEquals(3, problems.size(), problems.toString());
		assertEquals("1", d.elements.get(0).get("x"));
		assertEquals("12.5", Design.num(12.5));
		assertEquals("0.015", Design.num(0.015));
		assertEquals("-2.75", Design.num(-2.75f));
	}
}
