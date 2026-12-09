package io.github.harrythecake.cakeprobe;

import java.util.List;

/** {@code /cakeprobe help} (the Cake command standard, ADR 0015): usage + the lang key of what it does. */
public final class CommandHelp {
	public static final String ROOT = "cakeprobe";
	public static final String TITLE = "cakeprobe.command.help.title";

	public record Line(String usage, String key) {
	}

	public static final List<Line> LINES = List.of(
			new Line("/cakeprobe", "cakeprobe.command.help.open"),
			new Line("/cakeprobe item hand", "cakeprobe.command.help.hand"),
			new Line("/cakeprobe item inventory", "cakeprobe.command.help.inventory"),
			new Line("/cakeprobe item container", "cakeprobe.command.help.container"),
			new Line("/cakeprobe record start", "cakeprobe.command.help.start"),
			new Line("/cakeprobe record stop", "cakeprobe.command.help.stop"),
			new Line("/cakeprobe record status", "cakeprobe.command.help.status"),
			new Line("/cakeprobe open", "cakeprobe.command.help.folder"),
			new Line("/cakeprobe reload", "cakeprobe.command.help.reload"),
			new Line("/cakeprobe help", "cakeprobe.command.help.help"));

	private CommandHelp() {
	}
}
