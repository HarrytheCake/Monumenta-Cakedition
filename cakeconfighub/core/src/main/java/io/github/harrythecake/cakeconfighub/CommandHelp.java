package io.github.harrythecake.cakeconfighub;

import java.util.List;

/**
 * The {@code /cakeconfighub} command's shape (0.2.0): bare = the hub, {@code reload} (the config maps again),
 * {@code sync}, {@code status}, {@code use}, {@code put}, {@code off}, {@code favorite}, {@code profile},
 * {@code restore}, {@code shared} (shared settings), {@code offer} (the join offer, Fabric 1.20.4), {@code cloud}
 * (the cloud, while it is on), {@code help}.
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
	 * Shared settings' subcommands (0.2.0, ADR 0018), on every version with shared settings (not NeoForge 1.20.4, which
	 * has no client commands): {@code sync} = Pull now, {@code status}, and the page's join/leave actions from chat
	 * (author 2026-12-09: the page stays the main way in, chat is a complete second one): {@code use}, {@code put},
	 * {@code off}, {@code favorite}, {@code profile new|delete}, {@code restore}, {@code shared} (the page). The
	 * [Confirm] buttons' {@code confirm <id>} isn't listed (as CakeChat's).
	 */
	public static final List<Line> SHARED_LINES = List.of(
			new Line("/cakeconfighub sync", "cakeconfighub.command.help.sync"),
			new Line("/cakeconfighub status", "cakeconfighub.command.help.status"),
			new Line("/cakeconfighub use <profile>", "cakeconfighub.command.help.use"),
			new Line("/cakeconfighub put <profile>", "cakeconfighub.command.help.put"),
			new Line("/cakeconfighub off", "cakeconfighub.command.help.off"),
			new Line("/cakeconfighub favorite [<profile>]", "cakeconfighub.command.help.favorite"),
			new Line("/cakeconfighub profile new|delete <profile>", "cakeconfighub.command.help.profile"),
			new Line("/cakeconfighub restore [<number>]", "cakeconfighub.command.help.restore"),
			new Line("/cakeconfighub shared", "cakeconfighub.command.help.shared"));

	/**
	 * The join offer's own subcommand (0.2.0, author 2026-12-08): {@code offer off|on|test}, and the welcome offer's
	 * {@code welcome [off|on|test]} (M8, 2026-12-16). Only where the join offer is
	 * built (Fabric 1.20.4), like CakeChat's {@code EDIT_LINES} (ADR 0015).
	 */
	public static final List<Line> OFFER_LINES = List.of(
			new Line("/cakeconfighub offer off|on|test", "cakeconfighub.command.help.offer"),
			new Line("/cakeconfighub welcome [off|on|test]", "cakeconfighub.command.help.welcome"));

	/**
	 * The cloud's subcommands (ADR 0025: the CakeCloud client lives in CakeConfighub), on every version with client
	 * commands, only while the cloud is on in this game (the pack switch, {@code Cloud.enabled()}).
	 */
	public static final List<Line> CLOUD_LINES = List.of(
			new Line("/cakeconfighub cloud [status]", "cakeconfighub.command.help.cloud"),
			new Line("/cakeconfighub cloud server <address>", "cakeconfighub.command.help.cloudServer"),
			new Line("/cakeconfighub cloud create|key [<key>|new]", "cakeconfighub.command.help.cloudKey"),
			new Line("/cakeconfighub cloud signin|pair <code>", "cakeconfighub.command.help.cloudSignin"),
			new Line("/cakeconfighub cloud sync", "cakeconfighub.command.help.cloudSync"),
			new Line("/cakeconfighub cloud slots|tick|untick <profile>|replace <slot> <profile>", "cakeconfighub.command.help.cloudSlots"),
			new Line("/cakeconfighub cloud share|unshare <profile>|shares", "cakeconfighub.command.help.cloudShare"),
			new Line("/cakeconfighub cloud shared [add <link>|update <profile>|forget <profile>]", "cakeconfighub.command.help.cloudShared"),
			new Line("/cakeconfighub cloud web", "cakeconfighub.command.help.cloudWeb"),
			new Line("/cakeconfighub cloud signout|delete", "cakeconfighub.command.help.cloudSignout"));

	/** {@code lines} with {@link #CLOUD_LINES} before {@code help} (its last line): the help while the cloud is on. */
	public static List<Line> withCloud(List<Line> lines) {
		List<Line> out = new java.util.ArrayList<>(lines);
		out.addAll(out.size() - 1, CLOUD_LINES);
		return List.copyOf(out);
	}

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
