package io.github.harrythecake.cakeconfighub;

import java.util.List;

/**
 * The {@code /cakeconfighub} command's shape (0.2.0): bare = the hub, {@code reload} (the config maps again),
 * {@code sync} and {@code status} (shared settings), {@code use}, {@code offer}, {@code shared} (the join offer),
 * {@code help}.
 * {@code /cakeconfighub help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. Its name since 0.1.0. */
	public static final String ROOT = "cakeconfighub";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of();
	public static final String TITLE = "cakeconfighub.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/cakeconfighub", "cakeconfighub.command.help.open"),
			new Line("/cakeconfighub reload", "cakeconfighub.command.help.reload"),
			new Line("/cakeconfighub help", "cakeconfighub.command.help.help"));

	/**
	 * Shared settings' subcommands (0.2.0, ADR 0018): {@code sync} = Pull now, {@code status}. Only where shared
	 * settings are built (Fabric 1.20.4 so far; the other versions get them in S3).
	 */
	public static final List<Line> SHARED_LINES = List.of(
			new Line("/cakeconfighub sync", "cakeconfighub.command.help.sync"),
			new Line("/cakeconfighub status", "cakeconfighub.command.help.status"));

	/**
	 * The join offer's subcommands (0.2.0, author 2026-12-08; the chat buttons run them): {@code use <profile>} (join
	 * with "use the profile's settings here"), {@code offer off|on}, {@code shared} (the Shared settings page). Only
	 * where the join offer is built (Fabric 1.20.4), like CakeChat's {@code EDIT_LINES} (ADR 0015).
	 */
	public static final List<Line> OFFER_LINES = List.of(
			new Line("/cakeconfighub use <profile>", "cakeconfighub.command.help.use"),
			new Line("/cakeconfighub offer off|on|test", "cakeconfighub.command.help.offer"),
			new Line("/cakeconfighub shared", "cakeconfighub.command.help.shared"));

	/** {@link #LINES} with {@link #SHARED_LINES} before {@code help}: the help of a version with shared settings. */
	public static List<Line> withShared() {
		List<Line> out = new java.util.ArrayList<>(LINES.subList(0, LINES.size() - 1));
		out.addAll(SHARED_LINES);
		out.add(LINES.get(LINES.size() - 1));
		return List.copyOf(out);
	}

	/** {@link #withShared()} with {@link #OFFER_LINES} before {@code help}: the help of a version with the join offer. */
	public static List<Line> withOffer() {
		List<Line> out = new java.util.ArrayList<>(withShared());
		out.addAll(out.size() - 1, OFFER_LINES);
		return List.copyOf(out);
	}

	private CommandHelp() {
	}
}
