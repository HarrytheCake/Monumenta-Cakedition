package io.github.harrythecake.cakeconfighub;

import java.util.List;

/**
 * The {@code /cakeconfighub} command's shape (0.1.1): bare = the hub, {@code reload} (the config maps again), {@code
 * help}.
 * {@code /cakeconfighub help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakeconfighub";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakeconfighub.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakeconfighub", "cakeconfighub.command.help.open"),
			new Line("/cakeconfighub reload", "cakeconfighub.command.help.reload"),
			new Line("/cakeconfighub help", "cakeconfighub.command.help.help"));

	private CommandHelp() {
	}
}
