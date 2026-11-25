package io.github.harrythecake.cakemonu.quest;

import org.jetbrains.annotations.Nullable;

/**
 * One advancement as the client knows it (the server sends the tree and the player's progress). Plain data,
 * so the quest model and its tests never touch Minecraft classes.
 *
 * @param id            the advancement's id, e.g. {@code monumenta:quests/r1/example}
 * @param title         its display title ("" when it has no display)
 * @param description   its display description ("" when none)
 * @param parent        the parent's id, or null for a root
 * @param done          every requirement met
 * @param criteriaDone  criteria the player has
 * @param criteriaTotal all its criteria
 * @param hidden        the display says hidden until done
 * @param frame         "task", "goal", "challenge", or "" without a display
 */
public record AdvancementInfo(String id, String title, String description, @Nullable String parent, boolean done, int criteriaDone,
		int criteriaTotal, boolean hidden, String frame) {
}
