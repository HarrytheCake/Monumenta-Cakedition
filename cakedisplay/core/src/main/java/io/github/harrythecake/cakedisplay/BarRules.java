package io.github.harrythecake.cakedisplay;

/** Which entities get a bar. Plain values in, so it is unit-tested without Minecraft. */
public final class BarRules {
	/** What the renderer knows about one entity this frame. */
	public record Target(boolean self, boolean player, boolean armorStand, boolean boss, boolean invisible,
			double distanceSq, float health, float maxHealth, float absorption) {
	}

	private BarRules() {
	}

	/** Everything except the wall check, which is cached ({@link #needsSight}). */
	public static boolean show(Config c, Target t) {
		if (!c.enabled || t.self || t.invisible || t.health <= 0 || t.maxHealth <= 0) {
			return false;
		}
		if (t.armorStand && !c.showOnArmorStands || t.player && !c.showOnPlayers || t.boss && !c.showOnBosses) {
			return false;
		}
		if (t.distanceSq > c.maxDistance * c.maxDistance) {
			return false;
		}
		if (t.health >= t.maxHealth) {
			return t.absorption > 0 ? c.showOnFullHealthWithAbsorption : c.showOnFullHealth;
		}
		return true;
	}

	public static boolean needsSight(Config c) {
		return c.hideBehindWalls;
	}

	/** Health share of the bar, 0..1. */
	public static float healthFraction(float health, float maxHealth) {
		return maxHealth <= 0 ? 0 : Math.max(0, Math.min(1, health / maxHealth));
	}

	/** Absorption share of the bar, 0..1 (counted against max health, capped at a full bar). */
	public static float absorptionFraction(float absorption, float maxHealth) {
		return maxHealth <= 0 ? 0 : Math.max(0, Math.min(1, absorption / maxHealth));
	}
}
