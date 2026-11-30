package io.github.harrythecake.cakeui.effects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EffectFilterTest {
	private static final EffectEntry SPEED = new EffectEntry("Speed II", "minecraft:speed", "Sp", true, false, "", 9000, false);
	private static final EffectEntry NIGHT = new EffectEntry("Night Vision", "minecraft:night_vision", "NV", true, false, "", -1, false);
	private static final EffectEntry DEALT = new EffectEntry("Damage Dealt", "minecraft:strength", "DD", true, true, "+10%", 9000, false);
	private static final List<EffectEntry> NOW = List.of(SPEED, NIGHT, DEALT);

	@Test
	void keysAndHiding() {
		assertEquals("minecraft:speed", EffectFilter.key(SPEED));
		assertEquals("damage dealt", EffectFilter.key(DEALT), "a custom effect by name, even with a borrowed icon");
		assertEquals(List.of(SPEED), EffectFilter.without(NOW, Set.of("minecraft:night_vision", "damage dealt")));
		assertEquals(NOW, EffectFilter.without(NOW, Set.of()));
	}

	@Test
	void whatThePlayerTyped() {
		assertEquals("minecraft:speed", EffectFilter.keyFor("speed", NOW), "a shown name without its level");
		assertEquals("minecraft:speed", EffectFilter.keyFor("Speed II", NOW));
		assertEquals("minecraft:night_vision", EffectFilter.keyFor("night vision", NOW));
		assertEquals("damage dealt", EffectFilter.keyFor("Damage Dealt", NOW));
		assertEquals("minecraft:haste", EffectFilter.keyFor("minecraft:haste", NOW), "an id as typed");
		assertEquals("stasis", EffectFilter.keyFor("Stasis", NOW), "not showing now: kept as a custom name");
		assertEquals("Speed", EffectFilter.baseName("Speed IV"));
		assertEquals("Level 12", EffectFilter.baseName("Level 12 3"));
	}

	@Test
	void fakeNameAndPower() {
		assertArrayEquals(new String[] {"Damage Dealt", "+10%"}, EffectFilter.namePower("Damage Dealt +10%"));
		assertArrayEquals(new String[] {"Vulnerability", "-5%"}, EffectFilter.namePower(" Vulnerability -5% "));
		assertArrayEquals(new String[] {"Stasis", ""}, EffectFilter.namePower("Stasis"));
		assertArrayEquals(new String[] {"Armor", "+2"}, EffectFilter.namePower("Armor +2"));
	}
}
