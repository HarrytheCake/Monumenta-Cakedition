package io.github.harrythecake.cakecloud;

import java.util.List;

/**
 * {@code /cakecloud help}: one translated line per subcommand (ADR 0015). The loader side prints them; this list is
 * also what {@code CommandHelpTest} checks against the lang files.
 */
public final class CommandHelp {
	public static final String ROOT = "cakecloud";
	/** Older roots that must not come back (none: CakeCloud started with the standard). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakecloud.help.title";

	public record Line(String usage, String key) {
	}

	public static final List<Line> LINES = List.of(
			new Line("/cakecloud", "cakecloud.help.open"),
			new Line("/cakecloud sync", "cakecloud.help.sync"),
			new Line("/cakecloud status", "cakecloud.help.status"),
			new Line("/cakecloud help", "cakecloud.help.help"));

	private CommandHelp() {
	}
}
