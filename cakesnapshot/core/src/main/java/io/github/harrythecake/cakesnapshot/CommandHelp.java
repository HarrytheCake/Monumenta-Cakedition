package io.github.harrythecake.cakesnapshot;

import java.util.List;

/**
 * The {@code /cakesnapshot} command's shape: bare = the groups screen, {@code reload}, {@code help}.
 * {@code /cakesnapshot help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakesnapshot";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakesnapshot.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakesnapshot", "cakesnapshot.command.help.open"),
			new Line("/cakesnapshot reload", "cakesnapshot.command.help.reload"),
			new Line("/cakesnapshot help", "cakesnapshot.command.help.help"));

	private CommandHelp() {
	}
}
