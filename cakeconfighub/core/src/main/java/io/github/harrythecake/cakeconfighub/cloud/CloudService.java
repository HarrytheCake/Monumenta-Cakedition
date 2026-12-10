package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.CakeConfighub;


import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Everything a press does (sign in, pair, Sync now, ticks, web page, sign out, delete), without Minecraft: the screen
 * and the commands call this off the render thread and show the returned {@link Message}. Nothing here runs by itself
 * (ADR 0023: no network call without a press).
 */
public final class CloudService {
	/** One line for the player: a lang key and its arguments. */
	public record Message(boolean ok, String key, List<String> args) {
		public static Message ok(String key, Object... args) {
			return new Message(true, key, strings(args));
		}

		public static Message error(String key, Object... args) {
			return new Message(false, key, strings(args));
		}

		private static List<String> strings(Object[] args) {
			return java.util.Arrays.stream(args).map(String::valueOf).toList();
		}
	}

	/** Opens this PC's profiles (CakeConfighub's storage in the game; a scratch folder in tests). */
	@FunctionalInterface
	public interface ProfilesSource {
		LocalProfiles open() throws IOException;
	}

	/**
	 * The game's Minecraft session, for "Sign in with Minecraft": the player's name and Mojang's joinServer with the
	 * server's serverId (the access token never leaves the game: it goes to Mojang only, as when joining a server).
	 */
	public interface MojangSession {
		/** The signed-in player's name, or null for an offline account. */
		String username();

		/** Tells Mojang's session server this player is joining {@code serverId}. */
		void joinServer(String serverId) throws Exception;
	}

	/**
	 * One profile as the screen shows it, from this PC's files and the last press (no network call).
	 *
	 * @param name    the profile's name
	 * @param local   it exists on this PC
	 * @param ticked  it syncs (the player's tick, or the default)
	 * @param slot    its slot on the server at the last press, 0 = none
	 * @param replace the slot it will take on the next press, 0 = none
	 */
	public record ProfileView(String name, boolean local, boolean ticked, int slot, int replace) {
	}

	/** The screen's view: profiles, slots used/max (-1 = unknown), kept-until, the favorite, no-room names. */
	public record Overview(List<ProfileView> profiles, int used, int max, String keptUntil, String favorite, List<String> noRoom) {
	}

	/** The cloud's lang keys; {@link #OLD_KEYS} = the standalone CakeCloud mod's, still in an older sync state. */
	static final String KEYS = "cakeconfighub.cloud.";
	static final String OLD_KEYS = "cakecloud.";

	private final CloudPaths paths;
	private final Clock clock;
	private final ProfilesSource profiles;
	private final Supplier<String> favorite;
	/** Runs after a sync changed this PC's profiles (CakeConfighub's "pull now", when it offers one). */
	private volatile Runnable onProfilesChanged = () -> {
	};
	/** Ticked profiles that didn't fit at the last press (for the replace picker). */
	private volatile List<String> noRoom = List.of();

	public CloudService(CloudPaths paths, Clock clock, ProfilesSource profiles, Supplier<String> favorite) {
		this.paths = paths;
		this.clock = clock;
		this.profiles = profiles;
		this.favorite = favorite;
	}

	/** This PC's device id (CakeConfighub's {@code device.json5}, per PC). */
	private String deviceId() throws IOException {
		return profiles.open().deviceId();
	}

	public CloudPaths paths() {
		return paths;
	}

	public void onProfilesChanged(Runnable r) {
		onProfilesChanged = r == null ? () -> {
		} : r;
	}

	/**
	 * This PC's cloud settings, read from the file now. The read-only methods ({@code config}, {@code overview},
	 * {@code status}, {@code lastResult}) take no lock: a press holds the service's lock for the whole call (up to the
	 * network's time limit), and the screen must never wait for it; the files are written atomically.
	 */
	public CloudConfig config() {
		return CloudConfig.load(paths.cloudDir());
	}

	private SyncState state(CloudConfig c) {
		return SyncState.load(paths.cloudDir(), String.valueOf(Api.parseServer(c.server)), c.account);
	}

	/** When this PC last synced with its server (the Cloud tab's "Last sync"), or null: never, not signed in, unreadable. */
	public java.time.Instant lastSync() {
		CloudConfig c = config();
		if (!c.paired()) {
			return null;
		}
		String t = state(c).lastSync;
		try {
			return t == null ? null : java.time.Instant.parse(t);
		} catch (java.time.format.DateTimeParseException e) {
			return null;
		}
	}

	/** Saves a new server address; another server than before signs this PC out (its token is for the old one). */
	public synchronized Message setServer(String text) {
		URI u = Api.parseServer(text);
		if (u == null) {
			return Message.error("cakeconfighub.cloud.error.bad_address");
		}
		CloudConfig c = config();
		URI was = Api.parseServer(c.server);
		if (!u.equals(was)) {
			c.server = u.toString();
			c.forget();
			try {
				c.save(paths.cloudDir());
			} catch (IOException e) {
				return local(e);
			}
		}
		return Message.ok("cakeconfighub.cloud.server.saved", u.toString());
	}

	/** Asks the server what it offers (sign-in methods, limits): for the screen after the player pressed Check / Sign in. */
	public synchronized HttpCloud.Hello hello() throws CloudException {
		return new HttpCloud(config().server, null).hello();
	}

	/** Sign in with Minecraft: challenge → Mojang's joinServer → the server checks with Mojang → this PC's token. */
	public synchronized Message signIn(MojangSession session) {
		CloudConfig c = config();
		String user = session == null ? null : session.username();
		if (user == null || !user.matches("[A-Za-z0-9_]{1,16}")) {
			return Message.error("cakeconfighub.cloud.error.no_session");
		}
		try {
			HttpCloud cloud = new HttpCloud(c.server, null);
			HttpCloud.Hello h = cloud.hello();
			if (!h.mojang()) {
				return Message.error("cakeconfighub.cloud.error.signin_off");
			}
			String device = deviceId();
			HttpCloud.Challenge ch = cloud.challenge(device);
			try {
				session.joinServer(ch.serverId());
			} catch (Exception e) {
				CakeConfighub.LOGGER.warn("CakeConfighub cloud: Mojang's joinServer failed: {}", e.toString());
				return Message.error("cakeconfighub.cloud.error.no_session");
			}
			return signedIn(c, cloud, cloud.signinMojang(ch.challenge(), user, device));
		} catch (CloudException e) {
			return fail(e);
		} catch (IOException e) {
			return local(e);
		}
	}

	/** Exchanges a pairing code (self-hosted servers with pairing on) for this PC's token. */
	public synchronized Message pair(String code) {
		CloudConfig c = config();
		if (Api.normalizeCode(code).length() != 8) {
			return Message.error("cakeconfighub.cloud.error.bad_code");
		}
		try {
			HttpCloud cloud = new HttpCloud(c.server, null);
			if (!cloud.hello().pairing()) {
				return Message.error("cakeconfighub.cloud.error.signin_off");
			}
			return signedIn(c, cloud, cloud.pair(code, deviceId()));
		} catch (CloudException e) {
			return fail(e);
		} catch (IOException e) {
			return local(e);
		}
	}

	private Message signedIn(CloudConfig c, HttpCloud cloud, HttpCloud.SignedIn s) throws IOException {
		c.token = s.token();
		c.account = s.account();
		c.label = Api.cleanText(s.label(), Api.MAX_SHOWN);
		c.paired = clock.instant().toString();
		c.save(paths.cloudDir());
		CakeConfighub.LOGGER.info("CakeConfighub cloud: signed in to {} (account \"{}\")", cloud.base(), c.label);
		return Message.ok("cakeconfighub.cloud.signin.done", c.label.isEmpty() ? "?" : c.label);
	}

	/** Signs this PC out: tells the server (if it answers) and forgets the token either way. */
	public synchronized Message unpair() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakeconfighub.cloud.error.not_paired");
		}
		boolean told = true;
		try {
			new HttpCloud(c.server, c.token).unpair();
		} catch (CloudException e) {
			told = e.reason == CloudException.Reason.UNAUTHORIZED;
		}
		c.forget();
		try {
			c.save(paths.cloudDir());
		} catch (IOException e) {
			return local(e);
		}
		return Message.ok(told ? "cakeconfighub.cloud.unpair.done" : "cakeconfighub.cloud.unpair.local");
	}

	/** A one-time link to the account's web page (the caller opens it after the game's link warning). */
	public synchronized String webLink() throws CloudException {
		CloudConfig c = config();
		if (!c.paired()) {
			throw new CloudException(CloudException.Reason.NOT_PAIRED, "not signed in");
		}
		try {
			return new HttpCloud(c.server, c.token).webLink();
		} catch (CloudException e) {
			forgetIfRefused(e);
			throw e;
		}
	}

	/** Deletes the whole account on the server (every slot, every PC's sign-in); this PC's profiles stay. */
	public synchronized Message deleteAccount() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakeconfighub.cloud.error.not_paired");
		}
		try {
			new HttpCloud(c.server, c.token).deleteAccount();
		} catch (CloudException e) {
			return fail(e);
		}
		c.forget();
		try {
			c.save(paths.cloudDir());
		} catch (IOException e) {
			return local(e);
		}
		return Message.ok("cakeconfighub.cloud.account.deleted");
	}

	/** Tick (sync) or untick (this PC only; removed from the server at the next press) a profile. */
	public synchronized Message setTick(String name, boolean sync) {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakeconfighub.cloud.error.not_paired");
		}
		SyncState s = state(c);
		s.setTick(name, sync);
		return save(s, Message.ok(sync ? "cakeconfighub.cloud.tick.on" : "cakeconfighub.cloud.tick.off", name));
	}

	/** On the next press, {@code name} takes {@code slot} (overwriting the profile there); 0 = no choice. */
	public synchronized Message setReplace(String name, int slot) {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakeconfighub.cloud.error.not_paired");
		}
		SyncState s = state(c);
		s.setReplace(name, slot);
		return save(s, slot > 0 ? Message.ok("cakeconfighub.cloud.replace.set", name, slot) : Message.ok("cakeconfighub.cloud.replace.cleared", name));
	}

	private Message save(SyncState s, Message ok) {
		try {
			s.save(paths.cloudDir());
			return ok;
		} catch (IOException e) {
			return local(e);
		}
	}

	/** What the screen shows: this PC's profiles and the last press's slots (no network call). */
	public Overview overview() {
		CloudConfig c = config();
		SyncState s = c.paired() ? state(c) : null;
		String fav = favorite.get();
		Map<String, ProfileView> out = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		List<String> names = List.of();
		try {
			names = profiles.open().names();
		} catch (IOException e) {
			// no CakeConfighub or no folder: only the server's side shows
		}
		Map<String, SyncState.Entry> known = s == null ? Map.of() : s.known();
		for (String n : names) {
			SyncState.Entry e = find(known, n);
			Boolean t = s == null ? null : s.tick(n);
			boolean ticked = t != null ? t : (fav != null && fav.equalsIgnoreCase(n)) || e != null;
			out.put(n, new ProfileView(n, true, ticked, e == null ? 0 : e.slot(), s == null ? 0 : s.replaceSlot(n)));
		}
		known.forEach((n, e) -> out.putIfAbsent(n, new ProfileView(n, false, true, e.slot(), 0)));
		return new Overview(new ArrayList<>(out.values()), s == null ? -1 : s.used, s == null ? -1 : s.max, s == null ? null : s.keptUntil, fav,
				noRoom);
	}

	private static SyncState.Entry find(Map<String, SyncState.Entry> known, String name) {
		return known.entrySet().stream().filter(x -> x.getKey().equalsIgnoreCase(name)).map(Map.Entry::getValue).findFirst().orElse(null);
	}

	/** Sync now: deletes unticked profiles from the server, sends this PC's changes, gets newer ones. */
	public synchronized Message sync() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakeconfighub.cloud.error.not_paired");
		}
		SyncState state = state(c);
		Message msg;
		boolean changed = false;
		LocalProfiles local;
		try {
			local = profiles.open();
		} catch (IOException e) {
			return local(e);
		}
		try {
			HttpCloud cloud = new HttpCloud(c.server, c.token);
			Api.Limits limits = cloud.hello().limits();
			Sync.Report r = Sync.run(cloud, limits, local, state, clock, favorite.get());
			changed = r.changedHere();
			noRoom = List.copyOf(r.noRoom());
			if (!r.noRoom().isEmpty()) {
				msg = Message.error("cakeconfighub.cloud.sync.no_room", String.join(", ", r.noRoom()), r.max());
			} else if (r.profiles().isEmpty()) {
				msg = Message.ok("cakeconfighub.cloud.sync.none");
			} else if (r.pushed() == 0 && r.pulled() == 0 && r.profiles().stream().noneMatch(p -> p.newHere() || p.newThere())) {
				msg = Message.ok("cakeconfighub.cloud.sync.same", r.profiles().size());
			} else {
				msg = Message.ok("cakeconfighub.cloud.sync.done", r.profiles().size(), r.pushed(), r.pulled());
			}
			CakeConfighub.LOGGER.info("CakeConfighub cloud: sync: {} deleted {} gone elsewhere {} no room {}", r.profiles(), r.deleted(), r.goneElsewhere(), r.noRoom());
		} catch (CloudException e) {
			msg = fail(e);
		}
		state.lastResult = msg.key() + (msg.args().isEmpty() ? "" : "|" + String.join("|", msg.args()));
		try {
			state.save(paths.cloudDir());
		} catch (IOException e) {
			CakeConfighub.LOGGER.warn("CakeConfighub cloud: can't save the sync state: {}", e.toString());
		}
		if (changed) {
			try {
				onProfilesChanged.run();
			} catch (RuntimeException e) {
				CakeConfighub.LOGGER.warn("CakeConfighub cloud: applying the new profile values failed: {}", e.toString());
			}
		}
		return msg;
	}

	/** Signed in or not, the server, the account, the last sync, slots and kept-until. */
	public Message status() {
		CloudConfig c = config();
		String server = c.server == null || c.server.isBlank() ? "-" : Api.cleanText(c.server, Api.MAX_SHOWN);
		if (!c.paired()) {
			return Message.ok("cakeconfighub.cloud.status.not_paired", server);
		}
		SyncState state = state(c);
		String label = Api.cleanText(c.label, Api.MAX_SHOWN);
		return Message.ok("cakeconfighub.cloud.status.paired", label.isEmpty() ? "?" : label, server,
				state.lastSync == null ? "-" : shownTime(state.lastSync),
				state.used < 0 ? "?" : state.used, state.max < 0 ? "?" : state.max, shownDay(state.keptUntil));
	}

	/** A time this PC wrote (ISO instant) as "5 minutes ago" (CakeConfighub's wording), else the cleaned text. */
	public static String shownTime(String iso) {
		try {
			return io.github.harrythecake.cakeconfighub.shared.SharedSettings.ago(java.time.Instant.parse(iso));
		} catch (RuntimeException e) {
			return Api.cleanText(iso, Api.MAX_SHOWN);
		}
	}

	/** The server's kept-until (an ISO time) as its day ("2027-12-10"); "-" when there is none; anything else cleaned. */
	public static String shownDay(String iso) {
		if (iso == null || iso.isBlank()) {
			return "-";
		}
		String t = Api.cleanText(iso, Api.MAX_SHOWN);
		return t.matches("\\d{4}-\\d{2}-\\d{2}([T ].*)?") ? t.substring(0, 10) : t;
	}

	/** The last sync's result as a message, or null. */
	public Message lastResult() {
		CloudConfig c = config();
		if (!c.paired()) {
			return null;
		}
		SyncState state = state(c);
		if (state.lastResult == null) {
			return null;
		}
		String[] p = state.lastResult.split("\\|", -1);
		if (p[0].startsWith(OLD_KEYS)) {
			p[0] = KEYS + p[0].substring(OLD_KEYS.length());  // written by the standalone CakeCloud mod (same file)
		}
		if (!p[0].startsWith(KEYS) || !p[0].substring(KEYS.length()).matches("[a-z_.]{1,48}")) {
			return null;  // not one of the cloud's own lang keys
		}
		return new Message(!p[0].startsWith(KEYS + "error.") && !p[0].equals(KEYS + "sync.no_room"), p[0],
				List.of(p).subList(1, p.length).stream().map(a -> Api.cleanText(a, Api.MAX_SHOWN)).toList());
	}

	private void forgetIfRefused(CloudException e) {
		if (e.reason == CloudException.Reason.UNAUTHORIZED) {
			CloudConfig c = config();
			c.forget();
			try {
				c.save(paths.cloudDir());
			} catch (IOException ignored) {
				// the message says to sign in again anyway
			}
		}
	}

	private Message fail(CloudException e) {
		CakeConfighub.LOGGER.warn("CakeConfighub cloud: {}", e.getMessage());
		forgetIfRefused(e);
		return Message.error(e.key());
	}

	private static Message local(IOException e) {
		CakeConfighub.LOGGER.warn("CakeConfighub cloud: {}", e.toString());
		return Message.error("cakeconfighub.cloud.error.local");
	}
}
