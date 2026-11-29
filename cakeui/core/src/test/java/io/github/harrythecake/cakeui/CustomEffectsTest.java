package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.effects.CustomEffects;
import io.github.harrythecake.cakeui.effects.EffectEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomEffectsTest {
	private static final Set<String> VANILLA = Set.of("minecraft:speed", "minecraft:night_vision", "minecraft:glowing");

	@Test
	void knownNamesBorrowAVanillaIconBySide() {
		assertEquals("minecraft:speed", CustomEffects.iconFor("Speed", true, VANILLA::contains));
		assertEquals("minecraft:slowness", CustomEffects.iconFor("Speed", false, VANILLA::contains));
		assertEquals("minecraft:strength", CustomEffects.iconFor("Damage Dealt", true, VANILLA::contains));
		assertEquals("minecraft:weakness", CustomEffects.iconFor("damage dealt", false, VANILLA::contains));
		assertEquals("minecraft:haste", CustomEffects.iconFor(" Attack Speed ", true, VANILLA::contains));
		assertNull(CustomEffects.iconFor("Resistance", false, VANILLA::contains), "bad resistance has no vanilla icon: badge");
	}

	@Test
	void otherNamesMatchAVanillaEffectOnlyWhenItExists() {
		assertEquals("minecraft:night_vision", CustomEffects.iconFor("Night Vision", true, VANILLA::contains));
		assertNull(CustomEffects.iconFor("Stasis", true, VANILLA::contains));
		assertNull(CustomEffects.iconFor("!!", true, id -> true), "no letters: no id");
	}

	@Test
	void badges() {
		assertEquals("KR", CustomEffects.badge("Knockback Resistance"));
		assertEquals("EG", CustomEffects.badge("Experience Gain"));
		assertEquals("St", CustomEffects.badge("stasis"));
		assertEquals("X", CustomEffects.badge("x"));
		assertEquals("?", CustomEffects.badge("  "));
		assertEquals("CD", CustomEffects.badge("Cooldown-Decrease (x2)"));
	}

	@Test
	void goodAndPowerFollowTheMarkAndTheSign() {
		assertTrue(CustomEffects.good(true, 10));
		assertFalse(CustomEffects.good(false, 10));
		assertTrue(CustomEffects.good(false, -10), "less of a bad thing is good");
		assertTrue(CustomEffects.good(true, 0));
		assertEquals("+10%", CustomEffects.power(10, true, true));
		assertEquals("-10%", CustomEffects.power(10, true, false));
		assertEquals("+2.5", CustomEffects.power(2.5, false, true));
		assertEquals("+0.33", CustomEffects.power(0.333, false, true));
		assertEquals("", CustomEffects.power(0, true, true));
	}

	@Test
	void time() {
		assertEquals("0:05", CustomEffects.time(4_200));
		assertEquals("0:01", CustomEffects.time(1), "rounds up like vanilla");
		assertEquals("0:00", CustomEffects.time(0));
		assertEquals("12:34", CustomEffects.time(754_000));
		assertEquals("1:02:03", CustomEffects.time(3_723_000));
		assertEquals("∞", CustomEffects.time(-1));
	}

	@Test
	void orderAndSource() {
		EffectEntry badCustom = new EffectEntry("Vulnerability", null, "Vu", false, true, "+10%", 1000, false);
		EffectEntry goodVanilla = new EffectEntry("Speed II", "minecraft:speed", "Sp", true, false, "", 1000, false);
		EffectEntry goodCustom = new EffectEntry("Damage Dealt", "minecraft:strength", "DD", true, true, "+5%", -1, false);
		EffectEntry badVanilla = new EffectEntry("Weakness", "minecraft:weakness", "We", false, false, "", 1000, false);
		assertEquals(List.of(goodVanilla, goodCustom, badVanilla, badCustom), CustomEffects.order(List.of(badCustom, goodVanilla, goodCustom, badVanilla)));
		assertTrue(CustomEffects.shows("all", badCustom));
		assertFalse(CustomEffects.shows("vanilla", badCustom));
		assertTrue(CustomEffects.shows("monumenta", badCustom));
		assertFalse(CustomEffects.shows("monumenta", goodVanilla));
		assertEquals("∞", goodCustom.time());
		assertTrue(goodCustom.infinite());
	}
}
