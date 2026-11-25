package io.github.harrythecake.cakemap;

import java.util.List;

/**
 * The {@code /cakemap} command's shape (0.2.0): bare = the settings screen, {@code map}, {@code waypoints}, {@code
 * settings}, {@code import}, {@code temp x y z [name]}, {@code reload}, {@code export [server]}, {@code help}.
 * {@code /cakemap help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakemap";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakemap.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakemap", "cakemap.command.help.open"),
			new Line("/cakemap map", "cakemap.command.help.map"),
			new Line("/cakemap waypoints", "cakemap.command.help.waypoints"),
			new Line("/cakemap settings", "cakemap.command.help.settings"),
			new Line("/cakemap import", "cakemap.command.help.import"),
			new Line("/cakemap temp <x> <y> <z> [name]", "cakemap.command.help.temp"),
			new Line("/cakemap reload", "cakemap.command.help.reload"),
			new Line("/cakemap export [server]", "cakemap.command.help.export"),
			new Line("/cakemap help", "cakemap.command.help.help"));

	private CommandHelp() {
	}
}
