package io.github.harrythecake.cakewiki;

import java.util.List;

/**
 * The {@code /cakewiki} command's shape (0.4.0): bare = the reader, {@code page <page>}, {@code reload}, {@code
 * help}. Pages go under {@code page} so a wiki page called "Help" or "Reload" can't clash with a subcommand.
 * {@code /cakewiki help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. {@code /wiki} (before 0.4.0) is gone, no alias. */
	public static final String ROOT = "cakewiki";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of("wiki");
	public static final String TITLE = "cakewiki.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakewiki", "cakewiki.command.help.open"),
			new Line("/cakewiki page <page>", "cakewiki.command.help.page"),
			new Line("/cakewiki page <site>:<page>", "cakewiki.command.help.site_page"),
			new Line("/cakewiki reload", "cakewiki.command.help.reload"),
			new Line("/cakewiki help", "cakewiki.command.help.help"));

	private CommandHelp() {
	}
}
