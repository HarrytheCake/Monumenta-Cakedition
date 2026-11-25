package io.github.harrythecake.cakemonu;

import java.util.List;

/**
 * The {@code /cakemonu} command's shape: bare = the ability icon settings, {@code reload}, {@code quests …}, {@code
 * advancements}, {@code help}.
 * {@code /cakemonu help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakemonu";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakemonu.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakemonu", "cakemonu.command.help.open"),
			new Line("/cakemonu reload", "cakemonu.command.help.reload"),
			new Line("/cakemonu quests", "cakemonu.command.help.quests"),
			new Line("/cakemonu quests list", "cakemonu.command.help.quests_list"),
			new Line("/cakemonu quests untrack", "cakemonu.command.help.quests_untrack"),
			new Line("/cakemonu quests match <dump>", "cakemonu.command.help.quests_match"),
			new Line("/cakemonu advancements", "cakemonu.command.help.advancements"),
			new Line("/cakemonu help", "cakemonu.command.help.help"));

	private CommandHelp() {
	}
}
