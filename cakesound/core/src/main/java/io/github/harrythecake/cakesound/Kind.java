package io.github.harrythecake.cakesound;

/**
 * What a cue means (design Q15): event music (a fight or event started: boss, strike, dungeon) interrupts a playlist or
 * pin; place music (city, overworld, misc) follows the place rule.
 */
public enum Kind {
	EVENT, PLACE
}
