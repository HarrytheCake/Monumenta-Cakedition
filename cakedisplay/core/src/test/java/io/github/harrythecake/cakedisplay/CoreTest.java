package io.github.harrythecake.cakedisplay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTest {
	private static BarRules.Target mob(float health, float max, float absorption) {
		return new BarRules.Target(false, false, false, false, false, 100, health, max, absorption);
	}

	@Test
	void whoGetsABar() {
		Config c = new Config();
		assertTrue(BarRules.show(c, mob(10, 20, 0)));
		assertTrue(BarRules.show(c, mob(20, 20, 0)));  // full health shown by default, as the pack had it
		assertFalse(BarRules.show(c, mob(0, 20, 0)));  // dead
		assertFalse(BarRules.show(c, new BarRules.Target(true, true, false, false, false, 0, 10, 20, 0)));  // you
		assertFalse(BarRules.show(c, new BarRules.Target(false, false, false, false, true, 0, 10, 20, 0)));  // invisible
		assertFalse(BarRules.show(c, new BarRules.Target(false, false, true, false, false, 0, 10, 20, 0)));  // armor stand
		assertTrue(BarRules.show(c, new BarRules.Target(false, true, false, false, false, 0, 10, 20, 0)));  // player
		assertFalse(BarRules.show(c, new BarRules.Target(false, false, false, false, false, 33 * 33, 10, 20, 0)));  // too far
		assertTrue(BarRules.show(c, new BarRules.Target(false, false, false, false, false, 32 * 32, 10, 20, 0)));
		c.showOnFullHealth = false;
		assertFalse(BarRules.show(c, mob(20, 20, 0)));
		assertTrue(BarRules.show(c, mob(20, 20, 4)));  // full but with absorption: its own switch
		c.showOnFullHealthWithAbsorption = false;
		assertFalse(BarRules.show(c, mob(20, 20, 4)));
		c.enabled = false;
		assertFalse(BarRules.show(c, mob(10, 20, 0)));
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
}
