package io.github.harrythecake.cakeui;

import java.util.List;

/**
 * The {@code /cakeui} command's shape (0.5.0, its first command): bare = the settings screen, {@code reload} (the
 * config and the layout again, as the reload key), {@code help}.
 * {@code /cakeui help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.5.0. */
	public static final String ROOT = "cakeui";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakeui.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakeui", "cakeui.command.help.open"),
			new Line("/cakeui reload", "cakeui.command.help.reload"),
			new Line("/cakeui help", "cakeui.command.help.help"));

	/** Only 1.20.4 has these (the effects display is 1.20.4 only). */
	public static final List<Line> LINES_1_20_4 = List.of(
			new Line("/cakeui effects", "cakeui.command.help.effects"),
			new Line("/cakeui effects hide|show <effect>", "cakeui.command.help.effects_hide"),
			new Line("/cakeui effects fake <good|bad> <seconds> <name> [+10%]", "cakeui.command.help.effects_fake"),
			new Line("/cakeui effects fake vanilla <id> <seconds> [level]", "cakeui.command.help.effects_fake_vanilla"),
			new Line("/cakeui effects fake sample|clear", "cakeui.command.help.effects_fake_sample"));

	private CommandHelp() {
	}
}
