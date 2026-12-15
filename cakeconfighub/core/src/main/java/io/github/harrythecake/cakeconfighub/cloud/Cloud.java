package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.Limits;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Storages;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The cloud in CakeConfighub (ADR 0025: the CakeCloud client moved in; CakeCloud is the server only). It keeps up to a
 * server's number of this PC's profiles on a CakeCloud server so the player's other PCs can get them, <b>only when the
 * player presses</b> (ADR 0023, permanent): sign in, Sync now, Web page, sign out, delete. Nothing runs at start, on
 * join or on exit; opening the Cloud tab calls no server.
 * <ul>
 * <li><b>Pack switch</b> ({@link #enabled}): {@code config/cakeconfighub/cloud.json5} with {@code enabled: true}
 * turns the cloud on; anything else leaves it out entirely: no Cloud tab, no {@code /cakeconfighub cloud}, no network.
 * A plain install (no file, or no {@code enabled} key) is {@link #DEFAULT_ON}. A file that can't be read counts as off
 * (a pack that turned it off must not get it back by a typo). {@code -Dcakeconfighub.cloud=true|false} overrides the
 * file (tests, the author's cloud test).</li>
 * <li><b>Presses</b> run one at a time on a background thread ({@link #run}); the answer comes back on the game
 * thread through {@link Game#execute}, so the game never waits for a server.</li>
 * <li>The profiles are the <b>shared folder's</b> in this instance's Cake folder (whatever storage the instance
 * picked), through CakeConfighub's {@link Storage} (its lock, its atomic writes). After a sync that changed this PC's
 * profiles, CakeConfighub's next tick pulls the newer values in ({@link SharedSettings#requestPull}).</li>
 * </ul>
 */
public final class Cloud {
	/** The pack switch, in {@code config/cakeconfighub/}. */
	public static final String SWITCH_FILE = "cloud.json5";
	/** Overrides the pack switch (tests): {@code -Dcakeconfighub.cloud=true|false}. */
	public static final String PROPERTY = "cakeconfighub.cloud";
	/**
	 * A plain install's cloud (no switch file, or no {@code enabled} key): <b>off</b> until the author's real-instance
	 * cloud test has passed (author 2026-12-16: the published 0.2.0 ships without the cloud). Turn it on with the switch
	 * file or {@link #PROPERTY}.
	 */
	public static final boolean DEFAULT_ON = false;

	/** The game's side of a press: its thread, the player's Minecraft session, the browser. */
	public interface Game {
		/** Runs on the game thread (the screen and chat answers). */
		void execute(Runnable r);

		/** The player's Minecraft session for "Sign in with Minecraft"; null = none (offline). */
		CloudService.MojangSession session();

		/** Opens a checked web link after the game's own link warning (the account's web page). */
		void openLink(String url);
	}

	/** Without a game (unit tests): everything runs at once on the calling thread. */
	static final Game NO_GAME = new Game() {
		@Override
		public void execute(Runnable r) {
			r.run();
		}

		@Override
		public CloudService.MojangSession session() {
			return null;
		}

		@Override
		public void openLink(String url) {
		}
	};

	private static volatile Boolean enabled;
	private static volatile CloudPaths paths;
	private static volatile CloudService service;
	private static volatile Game game = NO_GAME;
	private static final AtomicBoolean BUSY = new AtomicBoolean();
	private static volatile CloudService.Message last;
	private static ExecutorService worker;

	private Cloud() {
	}

	// ---- the pack switch ----

	/** Whether this game has the cloud (the pack switch; read once). */
	public static boolean enabled() {
		Boolean e = enabled;
		if (e == null) {
			Path file;
			try {
				file = Services.PLATFORM.configDir().resolve(CakeConfighub.MOD_ID).resolve(SWITCH_FILE);
			} catch (RuntimeException | LinkageError ex) {
				file = null;
			}
			enabled = e = readSwitch(file, System.getProperty(PROPERTY));
			if (!e) {
				CakeConfighub.LOGGER.info("CakeConfighub cloud: off in this game ({}): no Cloud tab, no commands, no network",
						System.getProperty(PROPERTY) != null ? "-D" + PROPERTY : "config/cakeconfighub/" + SWITCH_FILE + " or the default");
			}
		}
		return e;
	}

	/**
	 * The switch: {@code property} ("true"/"false") wins; else the file's {@code enabled} (missing file or key =
	 * {@link #DEFAULT_ON}, unreadable file or a value that isn't true/false = off).
	 */
	static boolean readSwitch(Path file, String property) {
		if (property != null && !property.isBlank()) {
			return !property.strip().equalsIgnoreCase("false");
		}
		if (file == null || !Files.isRegularFile(file)) {
			return DEFAULT_ON;
		}
		try {
			JValue v = Json5.parse(Limits.read(file, 64 * 1024), file.getFileName().toString());
			if (!(v instanceof JValue.JObject o)) {
				throw new IOException("not an object");
			}
			JValue on = o.get("enabled");
			if (on == null) {
				return DEFAULT_ON;
			}
			if (on instanceof JValue.JBool b) {
				return b.value;
			}
			throw new IOException("enabled isn't true or false");
		} catch (IOException | RuntimeException e) {
			CakeConfighub.LOGGER.warn("CakeConfighub cloud: {} can't be read ({}); the cloud stays off", file, e.toString());
			return false;
		}
	}

	/** Tests: forget the switch and the service. */
	static synchronized void reset() {
		enabled = null;
		paths = null;
		service = null;
		last = null;
	}

	// ---- the service ----

	/**
	 * Where the cloud's files are for this game (made once; moves CakeCloud's old files out of a shared Cake folder).
	 * Lock order: CakeConfighub's {@code SharedSettings} lock may be held when this is called (the This PC column asks
	 * {@link #signedIn}), so the Cake folder is resolved before this class's lock is taken, and nothing under this
	 * class's lock waits for another lock.
	 */
	static CloudPaths paths() {
		CloudPaths p = paths;
		if (p == null) {
			CloudPaths made = CloudPaths.forGame(SharedSettings.cakeFolder());
			synchronized (Cloud.class) {
				if (paths == null) {
					// the token and sync state are per PC: out of a (maybe shared) Cake folder, where CakeCloud kept them before 2026-12-08
					made.migrateOldCloudFiles();
					paths = made;
				}
				p = paths;
			}
		}
		return p;
	}

	/** The cloud's service for this game (made at its first use; never while the cloud is off). */
	public static CloudService service() {
		if (!enabled()) {
			throw new IllegalStateException("the cloud is off in this game");
		}
		CloudService s = service;
		if (s == null) {
			CloudPaths p = paths();
			synchronized (Cloud.class) {
				if (service == null) {
					CloudService made = new CloudService(p, Clock.systemUTC(), Cloud::profiles, Cloud::favorite);
					made.onProfilesChanged(() -> game.execute(SharedSettings::requestPull));
					CakeConfighub.LOGGER.info("CakeConfighub cloud: Cake folder {}, cloud folder {}", p.cakeRoot(), p.cloudDir());
					service = made;
				}
				s = service;
			}
		}
		return s;
	}

	/** Tests: a service of their own (scratch folders, a test server). */
	static synchronized void useService(CloudService s) {
		service = s;
		paths = s == null ? null : s.paths();
		enabled = s != null;
	}

	/** Signed in to a cloud server on this PC (the cloud on and a stored token; no network, no lock). Never throws. */
	public static boolean signedIn() {
		try {
			return enabled() && CloudConfig.load(paths().cloudDir()).paired();
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** The shared folder's profiles in this instance's Cake folder (CakeConfighub's lock and writes). */
	static LocalProfiles profiles() throws IOException {
		return new StorageProfiles(folder());
	}

	private static Storage folder() throws ProfileException {
		return Storages.open(Storages.FOLDER, SharedSettings.state().folder);
	}

	/** This PC's favorite profile (ticked for the cloud by default), or null. */
	static String favorite() {
		try {
			List<String> names = folder().list();
			return SharedSettings.favorite(names);
		} catch (ProfileException | RuntimeException e) {
			return null;
		}
	}

	// ---- presses ----

	/** The game side (each version's glue sets it at client start). */
	public static void setGame(Game g) {
		game = g == null ? NO_GAME : g;
	}

	public static Game game() {
		return game;
	}

	/** A press is working. */
	public static boolean busy() {
		return BUSY.get();
	}

	/** The last press's answer this game (null before the first). */
	public static CloudService.Message last() {
		return last;
	}

	/**
	 * Runs a press on the cloud's background thread; {@code done} gets its answer on the game thread. False (and
	 * nothing runs) while another press is still working, or when the cloud is off.
	 */
	public static boolean run(Supplier<CloudService.Message> action, Consumer<CloudService.Message> done) {
		if (!enabled() || !BUSY.compareAndSet(false, true)) {
			return false;
		}
		worker().execute(() -> {
			CloudService.Message m;
			try {
				m = action.get();
			} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
				CakeConfighub.LOGGER.error("CakeConfighub cloud: a press failed", e);
				m = CloudService.Message.error(CloudService.KEYS + "error.local");
			}
			CloudService.Message answer = m;
			game.execute(() -> {
				last = answer;
				BUSY.set(false);
				if (done != null) {
					done.accept(answer);
				}
			});
		});
		return true;
	}

	private static synchronized ExecutorService worker() {
		if (worker == null) {
			worker = Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "CakeConfighub cloud");
				t.setDaemon(true);
				return t;
			});
		}
		return worker;
	}

	/** Sign in with Minecraft (a press). */
	public static boolean signIn(Consumer<CloudService.Message> done) {
		return run(() -> service().signIn(game.session()), done);
	}

	/** Sync now (a press): the Cloud tab, the Settings tab's footer, {@code /cakeconfighub cloud sync}. */
	public static boolean syncNow(Consumer<CloudService.Message> done) {
		return run(() -> service().sync(), done);
	}

	/**
	 * The Web page press: a one-time link from the server (checked to be that server's own page), opened after the
	 * game's link warning; {@code failed} gets the answer when there is no link.
	 */
	public static boolean openWebPage(Consumer<CloudService.Message> failed) {
		String[] url = {null};
		return run(() -> {
			try {
				url[0] = service().webLink();
				return CloudService.Message.ok(CloudService.KEYS + "web.opening");
			} catch (CloudException e) {
				CakeConfighub.LOGGER.warn("CakeConfighub cloud: {}", e.getMessage());
				return CloudService.Message.error(e.key());
			}
		}, m -> {
			if (url[0] == null) {
				failed.accept(m);
			} else {
				game.openLink(url[0]);
			}
		});
	}
}
