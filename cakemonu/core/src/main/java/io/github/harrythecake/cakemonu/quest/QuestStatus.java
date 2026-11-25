package io.github.harrythecake.cakemonu.quest;

/**
 * Where the player stands with a quest, from their advancements ({@link QuestMatcher}) and the prerequisite graph
 * ({@link QuestStatuses}).
 */
public enum QuestStatus {
	/** Finished (its advancement is done, or a quest that needs it is). */
	DONE("✔", 0x55FF55),
	/** Not finished, every prerequisite quest finished: the player can start it. */
	AVAILABLE("○", 0xFFFF55),
	/** A prerequisite quest isn't finished yet. */
	LOCKED("✖", 0xFF5555),
	/** CakeMonu can't tell (no advancement matched yet, or a prerequisite is unknown). */
	UNKNOWN("?", 0xAAAAAA);

	/** The sign shown before the quest's name (characters Minecraft's own font draws). */
	public final String mark;
	/** Text colour (RGB). */
	public final int color;

	QuestStatus(String mark, int color) {
		this.mark = mark;
		this.color = color;
	}

	/** Lang key of the status name, e.g. {@code cakemonu.quests.status.done}. */
	public String key() {
		return "cakemonu.quests.status." + name().toLowerCase(java.util.Locale.ROOT);
	}
}
