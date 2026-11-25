package io.github.harrythecake.cakechat;

import java.util.List;

/**
 * The {@code /cakechat} command's shape: bare = the settings screen, {@code edit}, {@code reload}, {@code tablist},
 * {@code help} (0.5.0).
 * {@code /cakechat help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakechat";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakechat.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakechat", "cakechat.command.help.open"),
			new Line("/cakechat edit", "cakechat.command.help.edit"),
			new Line("/cakechat reload", "cakechat.command.help.reload"),
			new Line("/cakechat tablist", "cakechat.command.help.tablist"),
			new Line("/cakechat help", "cakechat.command.help.help"));

	private CommandHelp() {
	}
}
