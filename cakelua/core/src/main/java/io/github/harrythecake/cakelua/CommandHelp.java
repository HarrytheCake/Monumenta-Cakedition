package io.github.harrythecake.cakelua;

import java.util.List;

/**
 * The {@code /cakelua} command's shape (Cakedition ADR 0015, Q21): bare = the pack list, {@code reload} (every
 * script pack again, re-reading the packs folder and config), {@code reload <pack>} (one pack started again),
 * {@code help}. {@code /cakelua help} prints {@link #TITLE} and one line per {@link #LINES} entry. Plain Java, so a
 * unit test checks every key is translated.
 */
public final class CommandHelp {
	public static final String ROOT = "cakelua";
	/** Roots this mod no longer registers. */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakelua.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {
	}

	public static final List<Line> LINES = List.of(
			new Line("/cakelua", "cakelua.command.help.open"),
			new Line("/cakelua reload", "cakelua.command.help.reload"),
			new Line("/cakelua reload <pack>", "cakelua.command.help.reload_pack"),
			new Line("/cakelua run <pack> [words]", "cakelua.command.help.run"),
			new Line("/cakelua dev on|off", "cakelua.command.help.dev"),
			new Line("/cakelua eval <pack> <lua>", "cakelua.command.help.eval"),
			new Line("/cakelua help", "cakelua.command.help.help"));

	private CommandHelp() {
	}
}
