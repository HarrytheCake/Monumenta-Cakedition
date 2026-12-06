package io.github.harrythecake.cakechat;

import java.util.List;

/**
 * The {@code /cakechat} command's shape: bare = the settings screen, {@code edit}, {@code reload}, {@code tablist},
 * {@code help} (0.5.0).
 * {@code /cakechat help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 * {@link #EDIT_LINES} are the edit commands ({@code get}, {@code set}, {@code window …}, {@code tab …}, {@code confirm}),
 * so far only on 1.20.4: that version's help prints them after {@link #LINES}, the other versions' help doesn't.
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

	/** The edit commands (0.5.0, 1.20.4): settings, windows and tabs from chat. */
	public static final List<Line> EDIT_LINES = List.of(
			new Line("/cakechat get [<setting>]", "cakechat.command.help.get"),
			new Line("/cakechat set <setting> <value>", "cakechat.command.help.set"),
			new Line("/cakechat window list|add", "cakechat.command.help.window"),
			new Line("/cakechat window <window> get|set|remove", "cakechat.command.help.windowEdit"),
			new Line("/cakechat tab <window> list|add <name>", "cakechat.command.help.tab"),
			new Line("/cakechat tab <window> <tab> get|set|move|remove", "cakechat.command.help.tabEdit"));

	/** A command (without the slash) for this mod's root, e.g. a chat button's {@code cakechat confirm 3}. */
	public static boolean isOurs(String command) {
		return command != null && (command.equals(ROOT) || command.startsWith(ROOT + " "));
	}

	private CommandHelp() {
	}
}
