package io.github.harrythecake.cakedisplay;

import java.util.List;

/**
 * The {@code /cakedisplay} command's shape: bare = the settings screen, {@code edit} (the design editor, with
 * CakeUI), {@code reload}, {@code help}.
 * {@code /cakedisplay help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakedisplay";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakedisplay.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakedisplay", "cakedisplay.command.help.open"),
			new Line("/cakedisplay edit", "cakedisplay.command.help.edit"),
			new Line("/cakedisplay reload", "cakedisplay.command.help.reload"),
			new Line("/cakedisplay help", "cakedisplay.command.help.help"));

	private CommandHelp() {
	}
}
