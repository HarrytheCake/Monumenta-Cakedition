package io.github.harrythecake.cakebook;

import java.util.List;

/**
 * The {@code /cakebook} command's shape: bare = the book, {@code open <page>}, {@code search <text>}, {@code note
 * <title>}, {@code reload}, {@code folder}, {@code help} (0.2.0). Free text always follows a subcommand, so it can't
 * clash with one.
 * {@code /cakebook help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakebook";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakebook.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakebook", "cakebook.command.help.open"),
			new Line("/cakebook open <page>", "cakebook.command.help.open_page"),
			new Line("/cakebook search <text>", "cakebook.command.help.search"),
			new Line("/cakebook note <title>", "cakebook.command.help.note"),
			new Line("/cakebook reload", "cakebook.command.help.reload"),
			new Line("/cakebook folder", "cakebook.command.help.folder"),
			new Line("/cakebook help", "cakebook.command.help.help"));

	private CommandHelp() {
	}
}
