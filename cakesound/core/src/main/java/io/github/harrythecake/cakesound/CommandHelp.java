package io.github.harrythecake.cakesound;

import java.util.List;

/** {@code /cakesound help} (the Cake command standard, ADR 0015): usage + the lang key of what it does. */
public final class CommandHelp {
	public static final String ROOT = "cakesound";
	public static final String TITLE = "cakesound.command.help.title";

	public record Line(String usage, String key) {
	}

	public static final List<Line> LINES = List.of(
			new Line("/cakesound", "cakesound.command.help.open"),
			new Line("/cakesound pause", "cakesound.command.help.pause"),
			new Line("/cakesound next", "cakesound.command.help.next"),
			new Line("/cakesound pin <playlist>", "cakesound.command.help.pin"),
			new Line("/cakesound unpin", "cakesound.command.help.unpin"),
			new Line("/cakesound reload", "cakesound.command.help.reload"),
			new Line("/cakesound help", "cakesound.command.help.help"));

	private CommandHelp() {
	}
}
