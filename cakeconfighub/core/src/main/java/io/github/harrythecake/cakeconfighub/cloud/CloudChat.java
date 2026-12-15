package io.github.harrythecake.cakeconfighub.cloud;

import static io.github.harrythecake.cakeconfighub.shared.ChatReply.line;
import static io.github.harrythecake.cakeconfighub.shared.ChatReply.tr;

import io.github.harrythecake.cakeconfighub.CommandHelp;
import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Click;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Color;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Line;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Part;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SharedChat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * {@code /cakeconfighub cloud …} (ADR 0025): everything the Cloud tab does, from chat, on every version with client
 * commands. Loader-free like {@link SharedChat}: answers are {@link ChatReply} lines, presses go through {@link Cloud}
 * (one at a time, in the background; the answer comes as a second line when the server answered). Buttons follow
 * {@link SharedChat}'s rules: a button that changes something or calls the server only puts its command into the chat
 * box (SUGGEST); {@code status} and {@code slots} run (RUN); Delete account… asks with a [Confirm]. Never registered
 * while the cloud is off ({@link Cloud#enabled}).
 */
public final class CloudChat {
	public static final String SUB = "cloud";
	public static final String ROOT = SharedChat.ROOT + " " + SUB;
	static final String K = CloudService.KEYS;

	private CloudChat() {
	}

	// ---- buttons ----

	private static Part button(String key, Color color, String command, Click click) {
		return SharedChat.button(tr(K + "chat." + key, color), tr(K + "chat." + key + ".hover", null), command, click);
	}

	private static Part syncButton() {
		return button("sync", Color.GREEN, ROOT + " sync", Click.SUGGEST);
	}

	private static Part slotsButton() {
		return button("slots", Color.AQUA, ROOT + " slots", Click.RUN);
	}

	private static Part statusButton() {
		return button("status", Color.AQUA, ROOT + " status", Click.RUN);
	}

	/**
	 * A press's answer as a chat line: green when it went well, red when not; its arguments as untrusted names; a
	 * [Copy key] / [Copy link] button when it has something to copy (never printed: chat goes into the game log).
	 */
	static Line message(CloudService.Message m, Part... more) {
		List<Part> parts = new ArrayList<>();
		parts.add(text(m, m.ok() ? Color.GREEN : Color.RED));
		if (m.copy() != null) {
			parts.add(copyButton(m.copy()));
		}
		for (Part p : more) {
			if (p != null) {
				parts.add(p);
			}
		}
		return new Line(parts);
	}

	static ChatReply.Text text(CloudService.Message m, Color color) {
		return tr(m.key(), color, m.args().stream().map(a -> (Object) Api.cleanText(a, Api.MAX_SHOWN)).toArray());
	}

	/** Runs a press; "working" when another is still running. The answer comes later, on the game thread. */
	private static int press(Supplier<CloudService.Message> action, Consumer<Line> out, Supplier<Part[]> after) {
		return started(Cloud.run(action, m -> out.accept(message(m, after.get()))), out);
	}

	/** "Working…" for a press that started (its answer follows), "another press is still working" otherwise. */
	private static int started(boolean started, Consumer<Line> out) {
		out.accept(line(tr(K + (started ? "working" : "chat.busy"), Color.GRAY)));
		return started ? 1 : 0;
	}

	/** [Copy key] for an account key, [Copy link] for anything else: copies, runs nothing. */
	static Part copyButton(String text) {
		boolean key = Api.normalizeKey(text, Api.KEY_PREFIX) != null && !text.contains("#");
		return button(key ? "copyKey" : "copyLink", Color.AQUA, text, Click.COPY);
	}

	// ---- the commands ----

	/** {@code /cakeconfighub cloud} and {@code cloud status}: signed in or not, the server, slots, the last sync, buttons. */
	public static int status(Consumer<Line> out) {
		CloudService s = Cloud.service();
		CloudConfig c = s.config();
		out.accept(line(text(s.status(), Color.GOLD)));
		if (c.paired()) {
			CloudService.Message last = s.lastResult();
			if (last != null) {
				out.accept(message(last));
			}
			out.accept(line(syncButton(), slotsButton(), button("web", Color.AQUA, ROOT + " web", Click.SUGGEST),
					button("signout", Color.GRAY, ROOT + " signout", Click.SUGGEST)));
			out.accept(line(button("showKey", Color.AQUA, ROOT + " key", Click.RUN), button("shares", Color.AQUA, ROOT + " shares", Click.SUGGEST),
					button("sharedList", Color.AQUA, ROOT + " shared", Click.RUN)));
		} else {
			boolean server = Api.parseServer(c.server) != null;
			out.accept(line(server ? button("create", Color.GREEN, ROOT + " create", Click.SUGGEST) : null,
					button("key", Color.GREEN, ROOT + " key ", Click.SUGGEST),
					server ? button("signin", Color.GRAY, ROOT + " signin", Click.SUGGEST) : null,
					button("pair", Color.GRAY, ROOT + " pair ", Click.SUGGEST),
					button("server", Color.AQUA, ROOT + " server ", Click.SUGGEST)));
		}
		return 1;
	}

	// ---- account keys ----

	/** {@code cloud create}: a new account with an account key; this PC signs in and keeps a copy of the key. */
	public static int create(Consumer<Line> out) {
		return press(() -> Cloud.service().createAccount(), out, () -> new Part[] {slotsButton()});
	}

	/** {@code cloud key}: this PC's copy of the account key, as [Copy key] / [Copy link] buttons (no network). */
	public static int key(Consumer<Line> out) {
		CloudService s = Cloud.service();
		CloudService.Message m = s.key();
		String link = s.keyLink();
		out.accept(message(m, link == null ? null : copyButton(link),
				s.config().paired() ? button("newKey", Color.YELLOW, ROOT + " key new", Click.RUN) : null));
		return m.ok() ? 1 : 0;
	}

	/** {@code cloud key <key or key link>}: signs this PC in with an account key. */
	public static int keyIn(String typed, Consumer<Line> out) {
		if (typed == null || typed.isBlank()) {
			return key(out);
		}
		String t = typed.strip();
		if (Api.normalizeKey(t, Api.KEY_PREFIX) == null) {
			out.accept(message(CloudService.Message.error(K + "error.bad_key")));
			out.accept(line(tr(K + "chat.key.usage", Color.GRAY)));
			return 0;
		}
		return press(() -> Cloud.service().signInWithKey(t), out, () -> new Part[] {slotsButton()});
	}

	/** {@code cloud key new}: asks first; [Confirm] makes a new account key (the old one stops). */
	public static int keyNew(Consumer<Line> out) {
		if (!Cloud.service().config().paired()) {
			out.accept(message(CloudService.Message.error(K + "error.not_paired")));
			return 0;
		}
		Part confirm = SharedChat.confirmLater(o -> press(() -> Cloud.service().newKey(), o, () -> new Part[0]));
		out.accept(line(tr(K + "chat.newKey.title", Color.YELLOW), tr(K + "chat.newKey.text", Color.GRAY), confirm));
		return 1;
	}

	// ---- share links: the owner's side ----

	/** {@code cloud share <profile>}: a read-only link of a synced profile, as a [Copy link] button. */
	public static int share(String typed, Consumer<Line> out) {
		String name = profile(typed, out, K + "chat.share.usage");
		return name == null ? 0 : press(() -> Cloud.service().share(name), out, () -> new Part[] {sharesButton()});
	}

	/** {@code cloud unshare <profile>}: the profile's link stops at once. */
	public static int unshare(String typed, Consumer<Line> out) {
		String name = profile(typed, out, K + "chat.share.usage");
		return name == null ? 0 : press(() -> Cloud.service().stopSharing(name), out, () -> new Part[0]);
	}

	private static Part sharesButton() {
		return button("shares", Color.AQUA, ROOT + " shares", Click.SUGGEST);
	}

	/** {@code cloud shares}: the account's share links (asks the server), each with [Copy link] and [Stop sharing]. */
	public static int shares(Consumer<Line> out) {
		List<HttpCloud.Share>[] got = new List[] {List.of()};
		boolean started = Cloud.run(() -> {
			CloudService.SharesAnswer a = Cloud.service().shares();
			got[0] = a.shares();
			return a.error() != null ? a.error() : CloudService.Message.ok(K + "chat.shares.title");
		}, m -> {
			if (!m.ok()) {
				out.accept(message(m));
				return;
			}
			if (got[0].isEmpty()) {
				out.accept(line(tr(K + "chat.shares.none", Color.GRAY)));
				return;
			}
			out.accept(line(tr(K + "chat.shares.title", Color.GOLD)));
			for (HttpCloud.Share sh : got[0]) {
				out.accept(line(new ChatReply.Name(sh.name(), Color.WHITE), tr(K + "chat.slots.synced", Color.GREEN, Integer.toString(sh.slot())),
						copyButton(sh.url()), button("unshare", Color.RED, JoinOffer.command(SUB + " unshare", sh.name()), Click.SUGGEST)));
			}
		});
		return started(started, out);
	}

	// ---- share links: the friend's side ----

	/** {@code cloud shared}: profiles this PC got from share links, each with [Update] and [Forget link] (no network). */
	public static int shared(Consumer<Line> out) {
		var copies = Cloud.service().sharedCopies();
		if (copies.isEmpty()) {
			out.accept(line(tr(K + "chat.shared.none", Color.GRAY)));
			return 0;
		}
		out.accept(line(tr(K + "chat.shared.title", Color.GOLD)));
		copies.forEach((name, link) -> out.accept(line(new ChatReply.Name(name, Color.WHITE), tr(K + "chat.shared.row", Color.GRAY, link.from()),
				button("update", Color.GREEN, JoinOffer.command(SUB + " shared update", name), Click.SUGGEST),
				button("forget", Color.GRAY, JoinOffer.command(SUB + " shared forget", name), Click.SUGGEST))));
		return copies.size();
	}

	/** {@code cloud shared add <link>}: saves a friend's shared profile on this PC (no account needed). */
	public static int sharedAdd(String typed, Consumer<Line> out) {
		String t = typed == null ? "" : typed.strip();
		if (Api.normalizeKey(t, Api.SHARE_PREFIX) == null || Api.linkServer(t, "share") == null) {
			out.accept(message(CloudService.Message.error(K + "error.bad_share")));
			out.accept(line(tr(K + "chat.shared.usage", Color.GRAY)));
			return 0;
		}
		return press(() -> Cloud.service().addShared(t), out, () -> new Part[0]);
	}

	/** {@code cloud shared update <profile>}: merges the owner's newest version into this PC's copy. */
	public static int sharedUpdate(String typed, Consumer<Line> out) {
		String name = sharedProfile(typed, out);
		return name == null ? 0 : press(() -> Cloud.service().updateShared(name), out, () -> new Part[0]);
	}

	/** {@code cloud shared forget <profile>}: forgets a copy's link; the profile stays. */
	public static int sharedForget(String typed, Consumer<Line> out) {
		String name = sharedProfile(typed, out);
		if (name == null) {
			return 0;
		}
		CloudService.Message m = Cloud.service().forgetShared(name);
		out.accept(message(m));
		return m.ok() ? 1 : 0;
	}

	private static String sharedProfile(String typed, Consumer<Line> out) {
		String name = JoinOffer.profileArgument(typed == null ? "" : typed);
		if (name.isEmpty()) {
			out.accept(line(tr(K + "chat.shared.usage", Color.GRAY)));
			return null;
		}
		String found = JoinOffer.findProfile(name, List.copyOf(Cloud.service().sharedCopies().keySet()));
		if (found == null) {
			out.accept(message(CloudService.Message.error(K + "shared.not_shared", name)));
		}
		return found;
	}

	/** {@code cloud server <address>}: the server to sign in to (another one signs this PC out of the old one). */
	public static int server(String typed, Consumer<Line> out) {
		if (typed == null || typed.isBlank()) {
			out.accept(line(tr(K + "chat.server.usage", Color.GRAY)));
			return 0;
		}
		CloudService.Message m = Cloud.service().setServer(typed.strip());
		out.accept(message(m, m.ok() ? button("signin", Color.GREEN, ROOT + " signin", Click.SUGGEST) : null));
		return m.ok() ? 1 : 0;
	}

	/** {@code cloud signin}: Sign in with Minecraft. */
	public static int signIn(Consumer<Line> out) {
		return started(Cloud.signIn(m -> out.accept(message(m, m.ok() ? slotsButton() : null))), out);
	}

	/** {@code cloud pair <code>}: a pairing code from a self-hosted server's owner. */
	public static int pair(String code, Consumer<Line> out) {
		if (code == null || code.isBlank()) {
			out.accept(line(tr(K + "chat.pair.usage", Color.GRAY)));
			return 0;
		}
		String typed = code.strip();
		return press(() -> Cloud.service().pair(typed), out, () -> new Part[] {slotsButton()});
	}

	/** {@code cloud sync}: Sync now. */
	public static int sync(Consumer<Line> out) {
		return press(() -> Cloud.service().sync(), out, () -> new Part[] {slotsButton()});
	}

	/** {@code cloud signout}: this PC forgets its sign-in (the server is told when it answers). */
	public static int signOut(Consumer<Line> out) {
		return press(() -> Cloud.service().unpair(), out, () -> new Part[0]);
	}

	/** {@code cloud web}: the account's web page, after the game's link warning. */
	public static int web(Consumer<Line> out) {
		return started(Cloud.openWebPage(m -> out.accept(message(m))), out);
	}

	/** {@code cloud delete}: asks first; [Confirm] deletes the account on the server (this PC's profiles stay). */
	public static int delete(Consumer<Line> out) {
		if (!Cloud.service().config().paired()) {
			out.accept(message(CloudService.Message.error(K + "error.not_paired")));
			return 0;
		}
		Part confirm = SharedChat.confirmLater(o -> press(() -> Cloud.service().deleteAccount(), o, () -> new Part[0]));
		out.accept(line(tr(K + "screen.delete.title", Color.YELLOW), tr(K + "screen.delete.text", Color.GRAY), confirm));
		return 1;
	}

	/**
	 * {@code cloud slots}: this PC's profiles and the server's at the last press: synced (slot), this PC only, waiting
	 * for a free slot (with a [Replace n] per slot), on the server only; a [Sync it] / [This PC only] button each.
	 */
	public static int slots(Consumer<Line> out) {
		CloudService s = Cloud.service();
		if (!s.config().paired()) {
			out.accept(message(CloudService.Message.error(K + "error.not_paired"), statusButton()));
			return 0;
		}
		CloudService.Overview o = s.overview();
		out.accept(line(tr(K + "chat.slots.title", Color.GOLD, o.used() < 0 ? "?" : Integer.toString(o.used()),
				o.max() < 0 ? "?" : Integer.toString(o.max()), CloudService.shownDay(o.keptUntil()))));
		if (o.profiles().isEmpty()) {
			out.accept(line(tr(K + "screen.no_profiles", Color.GRAY)));
			return 0;
		}
		for (CloudService.ProfileView p : o.profiles()) {
			List<Part> parts = new ArrayList<>();
			parts.add(new ChatReply.Name(p.name(), Color.WHITE));
			boolean waiting = p.ticked() && p.slot() == 0 && o.noRoom().stream().anyMatch(n -> n.equalsIgnoreCase(p.name()));
			parts.add(state(p, waiting));
			parts.add(SharedChat.button(tr(K + (p.ticked() ? "chat.untick" : "chat.tick"), p.ticked() ? Color.GRAY : Color.GREEN),
					tr(K + (p.ticked() ? "screen.tick.on.tip" : "screen.tick.off.tip"), null),
					JoinOffer.command(SUB + (p.ticked() ? " untick" : " tick"), p.name()), Click.SUGGEST));
			if (waiting && o.max() > 0) {
				for (int slot = 1; slot <= Math.min(o.max(), 10); slot++) {
					String there = slotName(o, slot);
					parts.add(SharedChat.button(tr(K + "chat.replace", Color.YELLOW, Integer.toString(slot)),
							tr(K + "chat.replace.hover", null, there), JoinOffer.command(SUB + " replace " + slot, p.name()), Click.SUGGEST));
				}
			}
			out.accept(new Line(parts));
		}
		out.accept(line(syncButton()));
		return o.profiles().size();
	}

	private static Part state(CloudService.ProfileView p, boolean waiting) {
		if (!p.local()) {
			return tr(K + "chat.slots.serverOnly", Color.AQUA, Integer.toString(p.slot()));
		}
		if (!p.ticked()) {
			return tr(K + "chat.slots.local", Color.GRAY);
		}
		if (p.slot() > 0) {
			return tr(K + "chat.slots.synced", Color.GREEN, Integer.toString(p.slot()));
		}
		if (waiting) {
			return p.replace() > 0 ? tr(K + "chat.slots.replacing", Color.YELLOW, Integer.toString(p.replace()))
					: tr(K + "chat.slots.waiting", Color.YELLOW);
		}
		return tr(K + "chat.slots.next", Color.GREEN);
	}

	/** The profile in that slot at the last press, or "?". */
	static String slotName(CloudService.Overview o, int slot) {
		return o.profiles().stream().filter(v -> v.slot() == slot).map(CloudService.ProfileView::name).findFirst().orElse("?");
	}

	/** {@code cloud tick|untick <profile>}: ticked = kept on the server; unticked = this PC only (removed from the server at the next Sync now). */
	public static int tick(String typed, boolean on, Consumer<Line> out) {
		String name = profile(typed, out);
		if (name == null) {
			return 0;
		}
		CloudService.Message m = Cloud.service().setTick(name, on);
		out.accept(message(m, m.ok() ? syncButton() : null));
		return m.ok() ? 1 : 0;
	}

	/** {@code cloud replace <slot> <profile>}: at the next Sync now the profile takes that slot (0 = no choice). */
	public static int replace(int slot, String typed, Consumer<Line> out) {
		String name = profile(typed, out);
		if (name == null) {
			return 0;
		}
		CloudService.Overview o = Cloud.service().overview();
		if (slot < 0 || (o.max() > 0 && slot > o.max())) {
			out.accept(line(tr(K + "chat.replace.noSuch", Color.RED, Integer.toString(slot)), slotsButton()));
			return 0;
		}
		CloudService.Message m = Cloud.service().setReplace(name, slot);
		out.accept(message(m, m.ok() ? syncButton() : null));
		return m.ok() ? 1 : 0;
	}

	/** The profile a player typed, among the ones the Cloud lists (this PC's and the server's), or null (answered). */
	private static String profile(String typed, Consumer<Line> out) {
		return profile(typed, out, K + "chat.profile.usage");
	}

	private static String profile(String typed, Consumer<Line> out, String usage) {
		String name = JoinOffer.profileArgument(typed == null ? "" : typed);
		if (name.isEmpty()) {
			out.accept(line(tr(usage, Color.GRAY)));
			return null;
		}
		List<String> all = Cloud.service().overview().profiles().stream().map(CloudService.ProfileView::name).toList();
		String found = JoinOffer.findProfile(name, all);
		if (found == null) {
			out.accept(line(tr("cakeconfighub.chat.noProfile", Color.RED, name), slotsButton()));
		}
		return found;
	}

	/** The help lines' commands, for the tests (each must be a real subcommand). */
	static List<String> commands() {
		List<String> out = new ArrayList<>();
		for (CommandHelp.Line l : CommandHelp.CLOUD_LINES) {
			out.add(l.usage());
		}
		return out;
	}
}
