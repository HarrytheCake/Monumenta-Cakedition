package io.github.harrythecake.cakecloud;

import io.github.harrythecake.cakecloud.client.CloudException;
import io.github.harrythecake.cakecloud.client.HttpCloud;
import io.github.harrythecake.cakecloud.local.CakePaths;
import io.github.harrythecake.cakecloud.local.CloudConfig;
import io.github.harrythecake.cakecloud.local.SyncState;
import io.github.harrythecake.cakecloud.protocol.Api;
import io.github.harrythecake.cakecloud.confighub.Confighub;
import io.github.harrythecake.cakecloud.sync.LocalProfiles;
import io.github.harrythecake.cakecloud.sync.Sync;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.List;

/**
 * Everything a press does (pair, Sync now, status, sign out), without Minecraft: the screen and the commands call this
 * off the render thread and show the returned {@link Message}. Nothing here runs by itself.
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

	private final CakePaths paths;
	private final Clock clock;
	private final ProfilesSource profiles;
	/** Runs after a sync changed this PC's profiles (CakeConfighub's "pull now", when it offers one). */
	private volatile Runnable onProfilesChanged = () -> {
	};

	/** The game's service: profiles through CakeConfighub's storage API. */
	public CloudService(CakePaths paths, Clock clock) {
		this(paths, clock, Confighub::profiles);
	}

	public CloudService(CakePaths paths, Clock clock, ProfilesSource profiles) {
		this.paths = paths;
		this.clock = clock;
		this.profiles = profiles;
	}

	/** This PC's device id: CakeConfighub's when it's there, else read (or made) the same way. */
	private String deviceId() throws IOException {
		try {
			return profiles.open().deviceId();
		} catch (Confighub.NoConfighub e) {
			return paths.deviceId();
		}
	}

	public CakePaths paths() {
		return paths;
	}

	public void onProfilesChanged(Runnable r) {
		onProfilesChanged = r == null ? () -> {
		} : r;
	}

	public synchronized CloudConfig config() {
		return CloudConfig.load(paths.cloudDir());
	}

	/** Saves a new server address; another server than before signs this PC out (its token is for the old one). */
	public synchronized Message setServer(String text) {
		URI u = Api.parseServer(text);
		if (u == null) {
			return Message.error("cakecloud.error.bad_address");
		}
		CloudConfig c = config();
		String old = Api.parseServer(c.server) == null ? c.server : Api.parseServer(c.server).toString();
		if (!u.toString().equals(old)) {
			c.server = u.toString();
			c.forget();
			try {
				c.save(paths.cloudDir());
			} catch (IOException e) {
				return local(e);
			}
		}
		return Message.ok("cakecloud.server.saved", u.toString());
	}

	/** Exchanges a pairing code (from the server's {@code pair} command) for this PC's token. */
	public synchronized Message pair(String code) {
		CloudConfig c = config();
		if (Api.normalizeCode(code).length() != 8) {
			return Message.error("cakecloud.error.bad_code");
		}
		try {
			HttpCloud cloud = new HttpCloud(c.server, null);
			cloud.hello();
			HttpCloud.Pairing p = cloud.pair(code, deviceId());
			c.token = p.token();
			c.account = p.account();
			c.label = Api.cleanText(p.label(), Api.MAX_SHOWN);  // HttpCloud cleaned it already; kept clean here too
			c.paired = clock.instant().toString();
			c.save(paths.cloudDir());
			CakeCloud.LOG.info("[CakeCloud] paired with {} (account \"{}\")", cloud.base(), c.label);
			return Message.ok("cakecloud.pair.done", c.label);
		} catch (CloudException e) {
			return fail(e);
		} catch (IOException e) {
			return local(e);
		}
	}

	/** Signs this PC out: tells the server (if it answers) and forgets the token either way. */
	public synchronized Message unpair() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakecloud.error.not_paired");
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
		return Message.ok(told ? "cakecloud.unpair.done" : "cakecloud.unpair.local");
	}

	/** Sync now: pushes this PC's profile changes, pulls newer ones. */
	public synchronized Message sync() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.error("cakecloud.error.not_paired");
		}
		SyncState state = SyncState.load(paths.cloudDir(), String.valueOf(Api.parseServer(c.server)), c.account);
		Message msg;
		boolean changed = false;
		LocalProfiles local;
		try {
			local = profiles.open();
		} catch (Confighub.NoConfighub e) {
			CakeCloud.LOG.warn("[CakeCloud] {}", e.getMessage());
			return Message.error("cakecloud.error.no_confighub");
		} catch (IOException e) {
			return local(e);
		}
		try {
			HttpCloud cloud = new HttpCloud(c.server, c.token);
			Sync.Report r = Sync.run(cloud, local, state, clock);
			changed = r.changedHere();
			if (r.profiles().isEmpty()) {
				msg = Message.ok("cakecloud.sync.none");
			} else if (r.pushed() == 0 && r.pulled() == 0 && r.profiles().stream().noneMatch(p -> p.newHere() || p.newThere())) {
				msg = Message.ok("cakecloud.sync.same", r.profiles().size());
			} else {
				msg = Message.ok("cakecloud.sync.done", r.profiles().size(), r.pushed(), r.pulled());
			}
			CakeCloud.LOG.info("[CakeCloud] sync: {}", r.profiles());
		} catch (CloudException e) {
			msg = fail(e);
		}
		state.lastResult = msg.key() + (msg.args().isEmpty() ? "" : "|" + String.join("|", msg.args()));
		try {
			state.save(paths.cloudDir());
		} catch (IOException e) {
			CakeCloud.LOG.warn("[CakeCloud] can't save the sync state: {}", e.toString());
		}
		if (changed) {
			try {
				onProfilesChanged.run();
			} catch (RuntimeException e) {
				CakeCloud.LOG.warn("[CakeCloud] applying the new profile values failed: {}", e.toString());
			}
		}
		return msg;
	}

	/** Paired or not, the server, the account and the last sync's result. */
	public synchronized Message status() {
		CloudConfig c = config();
		if (!c.paired()) {
			return Message.ok("cakecloud.status.not_paired", Api.cleanText(c.server, Api.MAX_SHOWN));
		}
		SyncState state = SyncState.load(paths.cloudDir(), String.valueOf(Api.parseServer(c.server)), c.account);
		String label = Api.cleanText(c.label, Api.MAX_SHOWN);
		return Message.ok("cakecloud.status.paired", label.isEmpty() ? "?" : label, Api.cleanText(c.server, Api.MAX_SHOWN),
				state.lastSync == null ? "-" : Api.cleanText(state.lastSync, Api.MAX_SHOWN));
	}

	/** The last sync's result as a message, or null. */
	public synchronized Message lastResult() {
		CloudConfig c = config();
		if (!c.paired()) {
			return null;
		}
		SyncState state = SyncState.load(paths.cloudDir(), String.valueOf(Api.parseServer(c.server)), c.account);
		if (state.lastResult == null) {
			return null;
		}
		String[] p = state.lastResult.split("\\|", -1);
		if (!p[0].matches("cakecloud\\.[a-z_.]{1,64}")) {
			return null;  // not one of CakeCloud's own lang keys
		}
		return new Message(!p[0].startsWith("cakecloud.error."), p[0],
				List.of(p).subList(1, p.length).stream().map(a -> Api.cleanText(a, Api.MAX_SHOWN)).toList());
	}

	private Message fail(CloudException e) {
		CakeCloud.LOG.warn("[CakeCloud] {}", e.getMessage());
		if (e.reason == CloudException.Reason.UNAUTHORIZED) {
			CloudConfig c = config();
			c.forget();
			try {
				c.save(paths.cloudDir());
			} catch (IOException ignored) {
				// the message below says to pair again anyway
			}
		}
		return Message.error(e.key());
	}

	private static Message local(IOException e) {
		CakeCloud.LOG.warn("[CakeCloud] {}", e.toString());
		return Message.error("cakecloud.error.local");
	}
}
