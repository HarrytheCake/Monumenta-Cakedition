package io.github.harrythecake.cakemonu.quest;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * One Monumenta quest, as the wiki describes it ({@code assets/cakemonu/quests/quests.json}, built by
 * {@code tools/wiki_quests.py}; CC BY-SA 4.0). Empty strings for what the wiki doesn't say.
 *
 * @param id            stable id (the page title as a slug), used in files, links and commands
 * @param page          the wiki page title
 * @param revid         the page revision the data was read from
 * @param dimension     the region's shard ({@code monumenta:valley} …), or null when the region isn't known
 * @param giver         the starting NPC's name ("" when the wiki names none)
 * @param giverPlace    where the starting NPC stands, or null
 * @param cakemapId     CakeMap's built-in waypoint for the giver ({@code wiki:quest/<npc>/<x>,<z>}), or ""
 * @param prerequisites ids of quests to finish first
 * @param requirements  the wiki's prerequisite text (quests, dungeons, …), "" for none
 * @param main          a main quest (the Quest Flowchart's coloured boxes, or a specialization trial)
 * @param mainOrder     place in the flowchart order (0 first), -1 when not in it
 */
public record Quest(String id, String name, String page, long revid, String region, @Nullable String dimension, String town,
		String giver, @Nullable Place giverPlace, String cakemapId, String relatedPoi, List<String> prerequisites, String requirements,
		String length, String difficulty, String description, boolean main, int mainOrder, boolean spec, List<Step> steps,
		List<String> rewards) {

	/** A spot in the quest's world; {@code name} is the NPC or "" when the wiki gives only coordinates. */
	public record Place(String name, int x, int y, int z) {
		public String coords() {
			return x + " " + y + " " + z;
		}
	}

	/**
	 * One quest-compass line.
	 *
	 * @param alternatives other compass lines shown for the same step (e.g. "if you lost the item, …")
	 * @param place        the step's coordinates from the wiki, or null
	 */
	public record Step(String text, List<String> alternatives, @Nullable Place place) {
	}

	/** The place to go for step {@code index}, -1 = the giver; null when unknown. */
	public @Nullable Place place(int index) {
		if (index < 0) {
			return giverPlace;
		}
		return index < steps.size() ? steps.get(index).place() : null;
	}
}
