package io.github.harrythecake.cakeui.effects;

import org.jetbrains.annotations.Nullable;

/**
 * One status effect as the {@code effects} element shows it: a vanilla effect, or one of Monumenta's custom
 * effects (from the Unofficial Monumenta Mod, the same list {@code /effectlist} prints).
 *
 * @param name     the name to show (vanilla: translated, with its level; custom: as Monumenta names it)
 * @param icon     a vanilla effect id whose icon to draw ("minecraft:speed"), or null for a {@link #badge}
 * @param badge    one or two letters drawn instead of an icon (custom effects without a matching vanilla icon)
 * @param good     true = good for the player (green), false = bad (red)
 * @param custom   a Monumenta custom effect (not a vanilla one)
 * @param power    the custom effect's strength as text ("+10%", "-2"), or "" (vanilla effects: in the name)
 * @param millis   time left in milliseconds; negative = infinite
 * @param ambient  vanilla's beacon/conduit effects (drawn on vanilla's ambient background)
 */
public record EffectEntry(String name, @Nullable String icon, String badge, boolean good, boolean custom, String power, long millis,
		boolean ambient) {
	public boolean infinite() {
		return millis < 0;
	}

	/** The time left as "1:05", "1:02:03", or "∞". */
	public String time() {
		return CustomEffects.time(millis);
	}
}
