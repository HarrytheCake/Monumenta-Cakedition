package io.github.harrythecake.cakeupdater;

import java.util.List;

/**
 * The {@code /cakeupdater} command's shape (1.9.0): bare = the pack update choices in chat (what it always did), the
 * subcommands the chat buttons run, {@code reload}, {@code help}.
 * {@code /cakeupdater help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. {@code /cakeupdate} (before 1.9.0) is gone, no alias. */
	public static final String ROOT = "cakeupdater";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of("cakeupdate");
	public static final String TITLE = "cakeupdater.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakeupdater", "cakeupdater.command.help.open"),
			new Line("/cakeupdater onclose", "cakeupdater.command.help.onclose"),
			new Line("/cakeupdater now", "cakeupdater.command.help.now"),
			new Line("/cakeupdater cancel", "cakeupdater.command.help.cancel"),
			new Line("/cakeupdater changelog", "cakeupdater.command.help.changelog"),
			new Line("/cakeupdater backups", "cakeupdater.command.help.backups"),
			new Line("/cakeupdater restore servers|configs <backup>", "cakeupdater.command.help.restore"),
			new Line("/cakeupdater restore cancel", "cakeupdater.command.help.restore_cancel"),
			new Line("/cakeupdater resourcepacks", "cakeupdater.command.help.resourcepacks"),
			new Line("/cakeupdater import", "cakeupdater.command.help.import"),
			new Line("/cakeupdater import confirm|cancel|toggle <n>", "cakeupdater.command.help.import_steps"),
			new Line("/cakeupdater import off", "cakeupdater.command.help.import_off"),
			new Line("/cakeupdater folder", "cakeupdater.command.help.folder"),
			new Line("/cakeupdater quit", "cakeupdater.command.help.quit"),
			new Line("/cakeupdater reload", "cakeupdater.command.help.reload"),
			new Line("/cakeupdater help", "cakeupdater.command.help.help"));

	/** The music pack's commands (1.9.0, Fabric 1.20.4 only: the other targets don't register them). */
	public static final List<Line> MUSIC_LINES = List.of(
			new Line("/cakeupdater music", "cakeupdater.command.help.music"),
			new Line("/cakeupdater music off", "cakeupdater.command.help.music_off"));

	/** {@link #LINES} with {@link #MUSIC_LINES} after the resource packs line: the help of the targets that have them. */
	public static List<Line> linesWithMusic() {
		List<Line> lines = new java.util.ArrayList<>(LINES);
		int at = 0;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).usage().equals("/cakeupdater resourcepacks")) {
				at = i + 1;
			}
		}
		lines.addAll(at, MUSIC_LINES);
		return List.copyOf(lines);
	}

	private CommandHelp() {
	}
}
