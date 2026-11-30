package io.github.harrythecake.cakedisplay;

/** Which entities get a bar. Plain values in, so it is unit-tested without Minecraft. */
public final class BarRules {
	/** What kind of entity it is, for the per-kind switches and distances. */
	public enum Kind {
		PLAYER, BOSS, ARMOR_STAND,
		/** Monsters ({@code Enemy}: zombies, skeletons, slimes, endermen, …): Monumenta's mobs are mostly these. */
		HOSTILE,
		/** Neutral mobs ({@code NeutralMob} that aren't monsters: wolves, iron golems, bees, polar bears, …). */
		NEUTRAL,
		/** Everything else that lives: animals, villagers, fish, … */
		PASSIVE
	}

	/**
	 * What the renderer knows about one entity this frame. {@code invisible}: invisible to you; {@code gear}: it wears
	 * armor or holds an item (vanilla draws those on an invisible mob); {@code glowing}: it has the glowing outline.
	 */
	public record Target(boolean self, Kind kind, boolean invisible, boolean gear, boolean glowing,
			double distanceSq, float health, float maxHealth, float absorption) {

		/** Invisible, or glowing: the bar gets the marked frame colour when that switch is on. */
		public boolean special() {
			return invisible || glowing;
		}
	}

	private BarRules() {
	}

	/** Everything except the wall check (cached, {@link #needsSight}) and the hide list ({@link HideList}). */
	public static boolean show(Config c, Target t) {
		if (!c.enabled || t.self || t.health <= 0 || t.maxHealth <= 0) {
			return false;
		}
		// Invisible mobs: vanilla still draws their armor and held items and the glowing outline, and on Monumenta such
		// mobs fight you, so they may get a bar when one of those shows.
		if (t.invisible && !(c.showInvisibleWithGear && t.gear || c.showInvisibleGlowing && t.glowing)) {
			return false;
		}
		if (!kindShown(c, t.kind)) {
			return false;
		}
		double max = maxDistance(c, t.kind);
		if (t.distanceSq > max * max) {
			return false;
		}
		if (t.health >= t.maxHealth) {
			return t.absorption > 0 ? c.showOnFullHealthWithAbsorption : c.showOnFullHealth;
		}
		return true;
	}

	static boolean kindShown(Config c, Kind kind) {
		return switch (kind) {
			case PLAYER -> c.showOnPlayers;
			case BOSS -> c.showOnBosses;
			case ARMOR_STAND -> c.showOnArmorStands;
			case HOSTILE -> c.showOnHostile;
			case NEUTRAL -> c.showOnNeutral;
			case PASSIVE -> c.showOnPassive;
		};
	}

	/** The distance limit for this kind: players and bosses may have their own (0 = the same as everyone). */
	public static double maxDistance(Config c, Kind kind) {
		if (kind == Kind.PLAYER && c.maxDistancePlayers > 0) {
			return c.maxDistancePlayers;
		}
		if (kind == Kind.BOSS && c.maxDistanceBosses > 0) {
			return c.maxDistanceBosses;
		}
		return c.maxDistance;
	}

	/** The farthest any bar can be: entities beyond it needn't be looked at. */
	public static double farthest(Config c) {
		return Math.max(c.maxDistance, Math.max(c.maxDistancePlayers, c.maxDistanceBosses));
	}

	/** Whether this bar gets the marked frame colour. */
	public static boolean marked(Config c, Target t) {
		return c.markSpecial && t.special();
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
