package io.github.harrythecake.cakecosmetic;

import java.util.List;

/**
 * The {@code /cakecosmetic} command's shape (0.2.0, its first command): bare = the background gallery, {@code reload}
 * (config.json5 and rules.json5 again), {@code help}.
 * {@code /cakecosmetic help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.2.0. */
	public static final String ROOT = "cakecosmetic";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakecosmetic.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakecosmetic", "cakecosmetic.command.help.open"),
			new Line("/cakecosmetic reload", "cakecosmetic.command.help.reload"),
			new Line("/cakecosmetic help", "cakecosmetic.command.help.help"));

	private CommandHelp() {
	}
}
