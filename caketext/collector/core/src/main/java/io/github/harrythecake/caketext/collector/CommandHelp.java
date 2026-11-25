package io.github.harrythecake.caketext.collector;

import java.util.List;

/**
 * The {@code /cakecollector} command's shape (0.4.0): bare = the settings screen, {@code settings}, {@code status},
 * {@code save}, {@code export}, {@code exchange}, {@code on}/{@code off}, {@code reload}, {@code help}.
 * {@code /cakecollector help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. {@code /ctcollect} (before 0.4.0) is gone, no alias. */
	public static final String ROOT = "cakecollector";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of("ctcollect");
	public static final String TITLE = "caketext_collector.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakecollector", "caketext_collector.command.help.open"),
			new Line("/cakecollector settings", "caketext_collector.command.help.settings"),
			new Line("/cakecollector status", "caketext_collector.command.help.status"),
			new Line("/cakecollector save", "caketext_collector.command.help.save"),
			new Line("/cakecollector export", "caketext_collector.command.help.export"),
			new Line("/cakecollector exchange", "caketext_collector.command.help.exchange"),
			new Line("/cakecollector on|off", "caketext_collector.command.help.onoff"),
			new Line("/cakecollector reload", "caketext_collector.command.help.reload"),
			new Line("/cakecollector help", "caketext_collector.command.help.help"));

	private CommandHelp() {
	}
}
