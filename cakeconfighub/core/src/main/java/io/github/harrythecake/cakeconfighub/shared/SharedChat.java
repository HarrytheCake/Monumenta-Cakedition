package io.github.harrythecake.cakeconfighub.shared;

import static io.github.harrythecake.cakeconfighub.shared.ChatReply.line;
import static io.github.harrythecake.cakeconfighub.shared.ChatReply.name;
import static io.github.harrythecake.cakeconfighub.shared.ChatReply.tr;

import io.github.harrythecake.cakeconfighub.CommandHelp;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Click;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Color;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Line;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Part;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Text;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Shared settings from chat (author, 2026-12-09: the Shared settings page stays the main way in; chat is a complete
 * second one, with buttons so players rarely type): {@code use}, {@code put}, {@code off}, {@code favorite},
 * {@code profile new|delete}, {@code restore} and {@code confirm}, plus the answer of {@code sync}. Loader-free: each
 * command calls the same code as the page's button ({@link SharedSettings}, and the game side through {@link Client}:
 * joining and restoring reload what they change), and answers with {@link ChatReply} lines that each version renders.
 *
 * <p>Where the page asks first (Delete, Restore) the chat answer holds a <b>[Confirm]</b> button instead of acting
 * ({@code /cakeconfighub confirm <id>}: works once, for {@link #CONFIRM_TIME}; ids are random so an old button in a kept
 * chat history can't confirm something else). {@code put} with a name no profile has asks too: the page makes a new
 * profile only after "(new profile)" was picked and a name typed, chat after one more press.
 *
 * <p>Buttons follow ADR 0012 (nothing without a press) and the join offer's rules: none while {@code /cakeconfighub}
 * isn't a client command ({@link #buttons()}); a button that would change settings only puts its command into the chat
 * box (SUGGEST), except the [Confirm] of something the player already asked for; profile names are Brigadier-quoted
 * ({@link JoinOffer#command}) and a name a click can't carry gets no button; names are shown as {@link ChatReply.Name}s.
 */
public final class SharedChat {
	public static final String ROOT = "/" + CommandHelp.ROOT;
	/** The Shared settings page (the join offer's [Choose a profile…] too). */
	public static final String PAGE_COMMAND = JoinOffer.CHOOSE_COMMAND;
	public static final String STATUS_COMMAND = ROOT + " status";
	public static final String RESTORE_COMMAND = ROOT + " restore";
	public static final String OFF_COMMAND = ROOT + " off";
	public static final String CONFIRM = "confirm";
	/** How long a [Confirm] button works. */
	public static final Duration CONFIRM_TIME = Duration.ofSeconds(60);
	/** Profiles listed as buttons in a "no such profile" answer. */
	static final int PROFILES_SHOWN = 8;
	/** Backups listed by {@code /cakeconfighub restore}; the rest are on the page. */
	static final int BACKUPS_SHOWN = 5;
	/** Same as the page's Backups tab. */
	static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

	/** The game side of the commands, each version's: what the page does in the running game. */
	public interface Client {
		/** Runs on the game thread after the command that asked for it (the chat screen is still handling it now). */
		void later(Runnable r);

		/** The page's join: backup, then "use" applies the profile here (live) or "put" puts this instance's settings in. */
		SyncEngine.Result join(String profile, boolean use);

		/** The page's Restore: puts the backup back (shared settings turn off here) and reloads it; true = all live. */
		boolean restore(Backups.Backup backup) throws IOException;
	}

	private static volatile Supplier<Buttons> buttons = () -> Buttons.NONE;
	private static final Confirms confirms = new Confirms(new SecureRandom(), Instant::now);
	private static volatile SyncEngine.Result lastJoin;

	private SharedChat() {
	}

	// ---- buttons ----

	/** The loader part tells what chat buttons can do now (see {@link Buttons}). Asked each time a reply is made. */
	public static void setButtons(Supplier<Buttons> mode) {
		buttons = mode == null ? () -> Buttons.NONE : mode;
	}

	public static Buttons buttons() {
		try {
			Buttons b = buttons.get();
			return b == null ? Buttons.NONE : b;
		} catch (RuntimeException e) {
			return Buttons.NONE;
		}
	}

	/** A button as the current {@link #buttons()} allow it: null (left out) when there are none or no command. */
	public static Part button(Text label, Text hover, String command, Click wanted) {
		Buttons mode = buttons();
		if (wanted == Click.COPY) {
			// copies text, runs nothing: fine whatever the command mode
			return command == null ? null : new ChatReply.Button(label, hover, command, Click.COPY);
		}
		if (command == null || mode == Buttons.NONE) {
			return null;
		}
		if (mode == Buttons.SUGGEST || wanted == Click.SUGGEST) {
			// the hover says what the click really does: fills the chat box
			return new ChatReply.Button(label, tr("cakeconfighub.chat.suggest.hover", Color.GRAY, command), command, Click.SUGGEST);
		}
		return new ChatReply.Button(label, hover, command, Click.RUN);
	}

	static Part pageButton() {
		return button(tr("cakeconfighub.chat.page", Color.AQUA), tr("cakeconfighub.chat.page.hover", null), PAGE_COMMAND, Click.RUN);
	}

	static Part statusButton() {
		return button(tr("cakeconfighub.chat.status", Color.AQUA), tr("cakeconfighub.chat.status.hover", null), STATUS_COMMAND, Click.RUN);
	}

	static Part turnOnButton() {
		return button(tr("cakeconfighub.chat.turnOn", Color.GREEN), tr("cakeconfighub.chat.turnOn.hover", null), PAGE_COMMAND, Click.RUN);
	}

	static Part backupsButton() {
		return button(tr("cakeconfighub.chat.backups", Color.AQUA), tr("cakeconfighub.chat.backups.hover", null), RESTORE_COMMAND, Click.RUN);
	}

	static Part offButton() {
		return button(tr("cakeconfighub.chat.off", Color.GRAY), null, OFF_COMMAND, Click.SUGGEST);
	}

	/** [Confirm] for a pending action; without buttons the line says what to type instead. */
	static Part confirmButton(String id) {
		String command = ROOT + " " + CONFIRM + " " + id;
		Part b = button(tr("cakeconfighub.chat.confirm", Color.GREEN), tr("cakeconfighub.chat.confirm.hover", null), command, Click.RUN);
		return b != null ? b : tr("cakeconfighub.chat.confirm.type", Color.GRAY, command);
	}

	/**
	 * A [Confirm] for an action another part of the mod asks about (the cloud's Delete account…): the same random
	 * one-time id, {@link #CONFIRM_TIME}, and {@code /cakeconfighub confirm <id>}.
	 */
	public static Part confirmLater(Consumer<Consumer<Line>> action) {
		return confirmButton(confirms.add(action));
	}

	// ---- the commands ----

	/** {@code /cakeconfighub use <profile>}: the page's "Use the profile's settings here" (on the next frame). */
	public static int use(String typed, Client client, Consumer<Line> out) {
		return join(typed, true, client, out);
	}

	/**
	 * {@code /cakeconfighub put <profile>}: the page's "Put this instance's settings into the profile". A name no profile
	 * has asks first ([Confirm] makes it and puts the settings in, as the page does for a new name).
	 */
	public static int put(String typed, Client client, Consumer<Line> out) {
		return join(typed, false, client, out);
	}

	private static int join(String typed, boolean use, Client client, Consumer<Line> out) {
		String name = JoinOffer.profileArgument(typed);
		if (name.isEmpty()) {
			out.accept(line(tr(use ? "cakeconfighub.use.usage" : "cakeconfighub.chat.put.usage", Color.GRAY)));
			return 0;
		}
		if (SharedSettings.enabled()) {
			out.accept(alreadyOn());
			return 0;
		}
		List<String> all;
		try {
			all = SharedSettings.storage().list();
		} catch (Exception | StackOverflowError | OutOfMemoryError e) {
			out.accept(problem(e));
			return 0;
		}
		String profile = JoinOffer.findProfile(name, all);
		if (profile != null) {
			client.later(() -> joinNow(profile, use, client, out));
			return 1;
		}
		if (use) {
			notFound(name, all, "use", out);
			return 0;
		}
		String why = Storage.nameProblem(name);
		if (why != null) {
			out.accept(line(tr("cakeconfighub.shared.problem", Color.RED, why)));
			return 0;
		}
		String id = confirms.add(o -> {
			if (SharedSettings.enabled()) {
				o.accept(alreadyOn());
			} else {
				client.later(() -> joinNow(name, false, client, o));
			}
		});
		out.accept(line(tr("cakeconfighub.chat.put.new", Color.YELLOW, name), confirmButton(id)));
		if (!all.isEmpty()) {
			out.accept(profiles("put", all));
		}
		return 1;
	}

	private static void joinNow(String profile, boolean use, Client client, Consumer<Line> out) {
		SyncEngine.Result r;
		try {
			r = client.join(profile, use);
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			out.accept(problem(e));
			return;
		}
		lastJoin = r;
		Color c = r.problems.isEmpty() ? Color.GREEN : Color.RED;
		out.accept(line(tr(SharedSettings.enabled() ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined", c,
				r.profile == null ? profile : r.profile, r.summary()), restart(r, c), pageButton(), statusButton()));
	}

	/** {@code /cakeconfighub sync}'s answer: the page's Pull now summary, then [Open page] [Status]. */
	public static Line pulled(SyncEngine.Result r) {
		Color c = r.problems.isEmpty() ? Color.GREEN : Color.RED;
		return line(tr("cakeconfighub.shared.pulled", c, r.profile, r.summary()), restart(r, c), pageButton(), statusButton());
	}

	/** {@code /cakeconfighub sync} while shared settings are off here. */
	public static Line syncOff() {
		return line(tr("cakeconfighub.shared.off", Color.GRAY), pageButton());
	}

	private static Part restart(SyncEngine.Result r, Color c) {
		return r.restartNeeded ? tr("cakeconfighub.shared.restartNeeded", c) : null;
	}

	/** {@code /cakeconfighub off}: the page's Turn off (values stay). */
	public static int off(Consumer<Line> out) {
		if (!SharedSettings.enabled()) {
			out.accept(line(tr("cakeconfighub.shared.off", Color.GRAY), pageButton()));
			return 0;
		}
		SharedSettings.leave();
		out.accept(line(tr("cakeconfighub.shared.left", Color.GRAY), turnOnButton(), backupsButton()));
		return 1;
	}

	/** {@code /cakeconfighub favorite [<profile>]}: bare = which one it is; with a name, the Profiles tab's "★ Make favorite". */
	public static int favorite(String typed, Consumer<Line> out) {
		List<String> all;
		try {
			all = SharedSettings.storage().list();
		} catch (Exception | StackOverflowError | OutOfMemoryError e) {
			out.accept(problem(e));
			return 0;
		}
		String name = JoinOffer.profileArgument(typed);
		if (name.isEmpty()) {
			String favorite = SharedSettings.favorite(all);
			String stored = SharedSettings.device().favorite();
			if (favorite == null) {
				out.accept(line(tr("cakeconfighub.shared.favorite.none", Color.GOLD)));
			} else {
				boolean picked = stored != null && stored.equalsIgnoreCase(favorite);
				out.accept(line(tr(picked ? "cakeconfighub.shared.favorite" : "cakeconfighub.shared.favorite.auto", Color.GOLD, "★ " + favorite)));
			}
			out.accept(line(tr("cakeconfighub.chat.favorite.usage", Color.GRAY)));
			return 1;
		}
		String profile = JoinOffer.findProfile(name, all);
		if (profile == null) {
			notFound(name, all, "favorite", out);
			return 0;
		}
		try {
			SharedSettings.setFavorite(profile);
		} catch (ProfileException | RuntimeException e) {
			out.accept(problem(e));
			return 0;
		}
		out.accept(line(tr("cakeconfighub.shared.favorite.made", Color.GREEN, profile)));
		return 1;
	}

	/** {@code /cakeconfighub profile new <name>}: the Profiles tab's New. */
	public static int newProfile(String typed, Consumer<Line> out) {
		String name = JoinOffer.profileArgument(typed);
		if (name.isEmpty()) {
			out.accept(line(tr("cakeconfighub.chat.profile.usage", Color.GRAY)));
			return 0;
		}
		try {
			SharedSettings.createProfile(name);
		} catch (Exception | StackOverflowError | OutOfMemoryError e) {
			out.accept(problem(e));
			return 0;
		}
		Part put = SharedSettings.enabled() ? null : button(tr("cakeconfighub.chat.new.put", Color.AQUA), null,
				JoinOffer.command("put", name), Click.SUGGEST);
		out.accept(line(tr("cakeconfighub.shared.made", Color.GREEN, name), put));
		return 1;
	}

	/** {@code /cakeconfighub profile delete <name>}: the Profiles tab's Delete, which asks first. */
	public static int deleteProfile(String typed, Consumer<Line> out) {
		String name = JoinOffer.profileArgument(typed);
		if (name.isEmpty()) {
			out.accept(line(tr("cakeconfighub.chat.profile.usage", Color.GRAY)));
			return 0;
		}
		List<String> all;
		try {
			all = SharedSettings.storage().list();
		} catch (Exception | StackOverflowError | OutOfMemoryError e) {
			out.accept(problem(e));
			return 0;
		}
		String profile = JoinOffer.findProfile(name, all);
		if (profile == null) {
			notFound(name, all, "profile delete", out);
			return 0;
		}
		String id = confirms.add(o -> {
			try {
				SharedSettings.deleteProfile(profile);
			} catch (Exception | StackOverflowError | OutOfMemoryError e) {
				o.accept(problem(e));
				return;
			}
			o.accept(line(tr("cakeconfighub.shared.deleted", Color.GRAY, profile)));
		});
		out.accept(line(tr("cakeconfighub.shared.delete.confirm", Color.YELLOW, profile),
				tr("cakeconfighub.shared.delete.confirm2", Color.GRAY), confirmButton(id)));
		return 1;
	}

	/**
	 * {@code /cakeconfighub restore [<n>]}: bare = this instance's backups, newest first, each with [Restore] (which
	 * only asks); with a number, the Backups tab's Restore, which asks first ([Confirm] puts the files back, turns
	 * shared settings off here and reloads them).
	 */
	public static int restore(Integer n, Client client, Consumer<Line> out) {
		List<Backups.Backup> list = SharedSettings.backups().list();
		if (n == null) {
			if (list.isEmpty()) {
				out.accept(line(tr("cakeconfighub.chat.restore.none", Color.GRAY)));
				return 0;
			}
			out.accept(line(tr("cakeconfighub.chat.restore.title", Color.GOLD)));
			for (int i = 0; i < Math.min(BACKUPS_SHOWN, list.size()); i++) {
				Backups.Backup b = list.get(i);
				out.accept(line(tr("cakeconfighub.chat.restore.item", Color.GRAY, Integer.toString(i + 1), WHEN.format(b.made()), b.reason(),
								Integer.toString(b.files().size())),
						button(tr("cakeconfighub.chat.restore.button", Color.YELLOW), tr("cakeconfighub.chat.restore.button.hover", null),
								RESTORE_COMMAND + " " + (i + 1), Click.RUN)));
			}
			if (list.size() > BACKUPS_SHOWN) {
				out.accept(line(tr("cakeconfighub.chat.restore.more", Color.GRAY, Integer.toString(list.size() - BACKUPS_SHOWN)), pageButton()));
			}
			return list.size();
		}
		if (n < 1 || n > list.size()) {
			out.accept(line(tr("cakeconfighub.chat.restore.noSuch", Color.RED, Integer.toString(n)), backupsButton()));
			return 0;
		}
		Backups.Backup b = list.get(n - 1);
		String id = confirms.add(o -> client.later(() -> {
			boolean live;
			try {
				live = client.restore(b);
			} catch (Exception | StackOverflowError | OutOfMemoryError e) {
				o.accept(problem(e));
				return;
			}
			o.accept(line(tr("cakeconfighub.shared.restored", Color.GREEN, Integer.toString(b.files().size())),
					live ? null : tr("cakeconfighub.shared.restartNeeded", Color.GREEN), pageButton()));
		}));
		out.accept(line(tr("cakeconfighub.shared.restore.confirm", Color.YELLOW, WHEN.format(b.made())),
				tr("cakeconfighub.chat.restore.reason", Color.GRAY, b.reason()), tr("cakeconfighub.shared.restore.confirm2", Color.GRAY),
				confirmButton(id)));
		return 1;
	}

	/** {@code /cakeconfighub confirm <id>}: runs what a [Confirm] button stands for, once, within {@link #CONFIRM_TIME}. */
	public static int confirm(String id, Consumer<Line> out) {
		Consumer<Consumer<Line>> action = confirms.take(id);
		if (action == null) {
			out.accept(line(tr("cakeconfighub.chat.confirm.gone", Color.GRAY)));
			return 0;
		}
		action.accept(out);
		return 1;
	}

	/** Anything after {@code /cakeconfighub} the command doesn't know: answered here so it never reaches the server. */
	public static int unknown(String typed, Consumer<Line> out) {
		out.accept(line(tr("cakeconfighub.chat.unknown", Color.RED, typed == null ? "" : typed.strip()),
				button(tr("cakeconfighub.chat.help", Color.AQUA), tr("cakeconfighub.chat.help.hover", null), ROOT + " help", Click.RUN)));
		return 0;
	}

	// ---- answers used by several commands ----

	private static Line alreadyOn() {
		return line(tr("cakeconfighub.use.already", Color.GRAY, SharedSettings.state().profile), offButton(), pageButton());
	}

	private static Line problem(Throwable e) {
		return line(tr("cakeconfighub.shared.problem", Color.RED, Limits.errorText(e)));
	}

	/** "There is no profile named X", then the profiles as buttons that put {@code /cakeconfighub <sub> "<name>"} in the chat box. */
	private static void notFound(String typed, List<String> all, String sub, Consumer<Line> out) {
		out.accept(line(tr("cakeconfighub.chat.noProfile", Color.RED, typed)));
		out.accept(all.isEmpty() ? line(tr("cakeconfighub.chat.noProfiles", Color.GRAY), pageButton()) : profiles(sub, all));
	}

	/** "Profiles:" and a button per profile (SUGGEST {@code /cakeconfighub <sub> "<name>"}); names a click can't carry as text. */
	static Line profiles(String sub, List<String> all) {
		List<Part> parts = new java.util.ArrayList<>();
		parts.add(tr("cakeconfighub.chat.profiles", Color.GRAY));
		for (int i = 0; i < Math.min(PROFILES_SHOWN, all.size()); i++) {
			String p = all.get(i);
			Part b = button(tr("cakeconfighub.chat.profile.button", Color.WHITE, p), null, JoinOffer.command(sub, p), Click.SUGGEST);
			parts.add(b != null ? b : new ChatReply.Name(p, Color.WHITE));
		}
		if (all.size() > PROFILES_SHOWN) {
			parts.add(tr("cakeconfighub.chat.more", Color.GRAY, Integer.toString(all.size() - PROFILES_SHOWN)));
		}
		return new Line(parts);
	}

	// ---- for the self-tests ----

	/** The last join's result ({@code use}, {@code put} or a [Confirm] of one), null = none yet. */
	public static SyncEngine.Result lastJoin() {
		return lastJoin;
	}

	/** The pending confirmations (tests). */
	static Confirms confirms() {
		return confirms;
	}

	/**
	 * What [Confirm] buttons stand for: actions kept {@link #CONFIRM_TIME}, each run once. Ids are random (6 letters and
	 * digits), so a button from an earlier game start, still in a kept chat history, finds nothing.
	 */
	static final class Confirms {
		private static final String LETTERS = "abcdefghijkmnpqrstuvwxyz23456789";
		/** At most this many wait at once; the oldest goes first. */
		static final int MAX = 16;
		private final Random random;
		private final Supplier<Instant> now;
		private final Map<String, Pending> pending = new LinkedHashMap<>();

		private record Pending(Consumer<Consumer<Line>> action, Instant until) {
		}

		Confirms(Random random, Supplier<Instant> now) {
			this.random = random;
			this.now = now;
		}

		synchronized String add(Consumer<Consumer<Line>> action) {
			Instant t = now.get();
			pending.values().removeIf(p -> t.isAfter(p.until));
			while (pending.size() >= MAX) {
				Iterator<String> it = pending.keySet().iterator();
				it.next();
				it.remove();
			}
			String id;
			do {
				StringBuilder sb = new StringBuilder();
				for (int i = 0; i < 6; i++) {
					sb.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
				}
				id = sb.toString();
			} while (pending.containsKey(id));
			pending.put(id, new Pending(action, t.plus(CONFIRM_TIME)));
			return id;
		}

		/** The action for an id and forgets it; null when unknown, used or too old. */
		synchronized Consumer<Consumer<Line>> take(String id) {
			Pending p = id == null ? null : pending.remove(id.strip().toLowerCase(Locale.ROOT));
			return p == null || now.get().isAfter(p.until) ? null : p.action;
		}

		synchronized int size() {
			return pending.size();
		}
	}
}
