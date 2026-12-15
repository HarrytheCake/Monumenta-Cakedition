package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.configmap.PackDefaults;
import io.github.harrythecake.cakeconfighub.platform.Platform;
import io.github.harrythecake.cakeconfighub.platform.Services;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Shared settings for this instance (ADR 0018), loader-free: the state file, the storage, the file settings through
 * maps, the run points and the page's actions. The loader parts add key bindings ({@link KeySettings}) and the live
 * reloads, and call {@link #preLaunch} (files, before the game reads them), {@link #sync} (first tick, Pull now,
 * exit). Nothing here throws into the game: problems go to the log and the sync log.
 */
public final class SharedSettings {
	private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
	private static final int LOG_LINES = 400;
	private static InstanceState state;
	/** options.txt's time before this start: when key bindings last changed here at the latest. */
	private static Instant optionsTimeAtStart;
	/** Ids the start run applied to the files, checked once the game has read them ({@link #afterGameLoaded}). */
	private static final java.util.Set<String> appliedAtStart = new java.util.LinkedHashSet<>();

	private SharedSettings() {
	}

	// ---- places ----

	public static Path folder() {
		return Services.PLATFORM.configDir().resolve(CakeConfighub.MOD_ID);
	}

	public static Path stateFile() {
		return folder().resolve("shared.json5");
	}

	public static Path logFile() {
		return folder().resolve("shared-log.txt");
	}

	public static Backups backups() {
		return new Backups(Services.PLATFORM.gameDir(), folder().resolve("backups"));
	}

	// ---- state ----

	public static synchronized InstanceState state() {
		if (state == null) {
			List<String> problems = new ArrayList<>();
			state = InstanceState.read(stateFile(), problems);
			problems.forEach(p -> log(SharedText.tr("cakeconfighub.log.problem", p)));
		}
		return state;
	}

	public static synchronized boolean enabled() {
		return state().enabled;
	}

	public static synchronized void saveState() {
		try {
			state().write(stateFile());
		} catch (IOException e) {
			log(SharedText.tr("cakeconfighub.log.cantWrite", stateFile().getFileName(), e.getMessage()));
		}
	}

	/** The instance's label: the player's, else the instance folder's name (Prism names it after the instance). */
	public static synchronized String label() {
		String l = state().label;
		if (!l.isBlank()) {
			return l;
		}
		Path game = Services.PLATFORM.gameDir().toAbsolutePath().normalize();
		Path name = game.getFileName();
		if (name != null && (name.toString().equals(".minecraft") || name.toString().equals("minecraft")) && game.getParent() != null
				&& game.getParent().getFileName() != null) {
			name = game.getParent().getFileName();
		}
		return name == null ? "instance" : name.toString();
	}

	/** {@code by} in the profile: the label, loader and version ("Star Technology (Forge 1.20.1)"). */
	public static String by() {
		Platform p = Services.PLATFORM;
		String loader = p.loader();
		loader = loader.isEmpty() ? loader : Character.toUpperCase(loader.charAt(0)) + loader.substring(1);
		if (loader.equals("Neoforge")) {
			loader = "NeoForge";
		}
		String mc = p.modVersion("minecraft");
		return label() + " (" + loader + (mc == null ? "" : " " + mc) + ")";
	}

	/** The instance's storage. */
	public static Storage storage() throws ProfileException {
		InstanceState s = state();
		return Storages.open(s.storage, s.folder);
	}

	/** Where the default storage's Cake folder is and why (property, picked, default). */
	public static SharedDirs.Resolved cakeFolder() {
		return SharedDirs.resolve(state().folder);
	}

	// ---- maps ----

	/** Every shared option of the loaded maps (problems are logged). */
	public static List<MapSettings.Spec> specs() {
		List<String> problems = new ArrayList<>();
		ConfigMaps.Loaded maps = ConfigHub.loadMaps();
		problems.addAll(maps.problems());
		List<MapSettings.Spec> specs = MapSettings.specs(maps.maps(), Services.PLATFORM::isModLoaded, Services.PLATFORM::modVersion, problems);
		problems.forEach(p -> CakeConfighub.LOGGER.warn("CakeConfighub shared settings: {}", p));
		return specs;
	}

	/** The key aliases of every loaded map (bindings renamed between versions). */
	public static Map<String, String> keyAliases() {
		Map<String, String> out = new HashMap<>();
		for (ConfigMap m : ConfigHub.loadMaps().maps().values()) {
			if (m.loadedId(Services.PLATFORM::isModLoaded) != null && m.versions.contains(Services.PLATFORM.modVersion(m.loadedId(Services.PLATFORM::isModLoaded)))) {
				out.putAll(m.keyAliases);
			}
		}
		return out;
	}

	/**
	 * Cross-mod ids a viewer's map leads here (EMI or REI next to JEI): {@link KeySettings} leaves JEI's bindings for
	 * them alone ({@link CrossMod#keysLedByMaps}).
	 */
	public static Set<String> keysLedByMaps() {
		// specs() logs the maps' problems for the file side already: read them quietly here
		List<MapSettings.Spec> specs = MapSettings.specs(ConfigHub.loadMaps().maps(), Services.PLATFORM::isModLoaded,
				Services.PLATFORM::modVersion, new ArrayList<>());
		return CrossMod.keysLedByMaps(MapSettings.modsOf(specs));
	}

	/** The file side: every shared option in its file. {@code reloader} null = before the game reads its files. */
	public static MapSettings files(MapSettings.Reloader reloader) {
		return MapSettings.open(specs(), Services.PLATFORM.gameDir(), reloader);
	}

	/** Whether a setting is device-only by default (for exports). */
	public static Predicate<String> deviceByDefault() {
		Map<String, Boolean> d = new HashMap<>();
		for (MapSettings.Spec s : specs()) {
			d.put(s.id(), s.option().share.device());
		}
		return id -> d.getOrDefault(id, false);
	}

	/**
	 * For pack defaults: options whose value came from the profile stay the player's (ADR 0018). Never a gameplay option
	 * (not shared, so never synced): its pack default always wins.
	 */
	public static PackDefaults.Keep packDefaultsKeep() {
		InstanceState s = state();
		if (!s.enabled) {
			return (id, map, option) -> false;
		}
		return (id, map, option) -> {
			if (!map.share || !option.share.on() || option.share.gameplay()) {
				return false;
			}
			String sid = MapSettings.idOf(id, map, option);
			return s.synced.containsKey(sid) && !s.pins.contains(sid);
		};
	}

	// ---- run points ----

	/**
	 * The start run (core {@code EarlyStart}: Fabric preLaunch, or the Options constructor on Forge/NeoForge; after pack
	 * defaults): sync the files before the game and mods read them. Never throws.
	 */
	public static synchronized void preLaunch() {
		try {
			noteStart();
			if (!enabled()) {
				return;
			}
			SyncEngine.Result r = sync(SyncEngine.Mode.START, List.of(files(null)), "start");
			appliedAtStart.addAll(r.appliedIds);
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// a broken or hostile file never stops the game: the sync is skipped and the log says why
			log(SharedText.tr("cakeconfighub.log.startFailed", Limits.errorText(e)));
		}
	}

	/** Records options.txt's time before this start (the key bindings' change time at the first tick). */
	public static synchronized void noteStart() {
		try {
			Path options = Services.PLATFORM.gameDir().resolve("options.txt");
			optionsTimeAtStart = Files.isRegularFile(options) ? Files.getLastModifiedTime(options).toInstant() : null;
		} catch (IOException | RuntimeException e) {
			optionsTimeAtStart = null;
		}
	}

	/**
	 * The first tick, after the game read its files and saved options.txt: values the start run applied that the game
	 * turned into something else (GUI scale clamped to the window) are held, so they aren't put into the profile as
	 * this instance's change (SyncEngine.noteHeld). Never throws.
	 */
	public static synchronized void afterGameLoaded() {
		if (appliedAtStart.isEmpty() || !enabled()) {
			return;
		}
		try {
			SyncEngine.Result r = new SyncEngine.Result();
			r.profile = state().profile;
			SyncEngine.noteHeld(state(), List.of(files(null)), appliedAtStart, r);
			appliedAtStart.clear();
			if (!r.held.isEmpty()) {
				saveState();
				r.held.forEach(l -> log(SharedText.tr("cakeconfighub.log.line.held", l)));
			}
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			log(SharedText.tr("cakeconfighub.log.heldFailed", Limits.errorText(e)));
		}
	}

	public static Instant optionsTimeAtStart() {
		return optionsTimeAtStart;
	}

	/** Runs a sync with these sides, saves the state and writes the sync log. Never throws. */
	public static synchronized SyncEngine.Result sync(SyncEngine.Mode mode, List<? extends LocalSettings> sides, String why) {
		SyncEngine.Result r;
		try {
			if (!enabled() && mode != SyncEngine.Mode.JOIN_PUT && mode != SyncEngine.Mode.JOIN_USE) {
				r = new SyncEngine.Result();
				r.profile = state().profile;
				r.problems.add(SharedText.tr("cakeconfighub.log.offHere"));
				return r;
			}
			if (mode != SyncEngine.Mode.JOIN_PUT && mode != SyncEngine.Mode.JOIN_USE) {
				followFolders(sides);
			}
			r = SyncEngine.run(mode, storage(), state(), sides, Instant.now(), by());
			if (!r.appliedIds.isEmpty() && sides.stream().anyMatch(s -> s instanceof MapSettings m && m.live())) {
				// applied live: the game has them now (options.txt saved after its reload); what did it make of them?
				SyncEngine.noteHeld(state(), List.of(files(null)), r.appliedIds, r);
			}
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// the profile (or a file) couldn't be read: nothing was written to it, the sync log says why
			r = new SyncEngine.Result();
			r.profile = state().profile;
			r.problems.add(Limits.errorText(e));
		}
		saveState();
		logResult(why, r);
		return r;
	}

	// ---- joining ----

	/**
	 * Joins a profile (Q6): backs up the files shared settings touch, then "use" applies the profile here, "put" puts
	 * this instance's settings into it (making the profile when it doesn't exist).
	 */
	public static synchronized SyncEngine.Result join(String profile, boolean use, List<? extends LocalSettings> sides, List<Path> touched) {
		InstanceState s = state();
		try {
			Storage st = storage();
			if (st.read(profile) == null) {
				if (use) {
					throw new ProfileException(SharedText.tr("cakeconfighub.log.noProfile", profile));
				}
				st.create(new Profile(profile));
			}
			backups().make(touched, "join " + profile, Instant.now());
		} catch (IOException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			SyncEngine.Result r = new SyncEngine.Result();
			r.profile = profile;
			r.problems.add(SharedText.tr("cakeconfighub.log.notJoined", Limits.errorText(e)));
			logResult("join", r);
			return r;
		}
		s.enabled = true;
		s.profile = profile;
		s.joinedAs = use ? "use" : "put";
		s.joinedAt = J5.ms(Instant.now());
		s.synced.clear();
		log(SharedText.tr(use ? "cakeconfighub.log.joined.use" : "cakeconfighub.log.joined.put", profile));
		SyncEngine.Result r = sync(use ? SyncEngine.Mode.JOIN_USE : SyncEngine.Mode.JOIN_PUT, sides, "join");
		// everything listed now is seen: at a join nothing is "new", pins made earlier stay as they are
		try {
			for (LocalSettings side : sides) {
				side.list().forEach(l -> s.seen.add(l.id()));
			}
			saveState();
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// the sync above already logged the problem; the next sync notes the settings instead
		}
		if (state().enabled) {
			// the profile joined last on this PC is the one the join offer suggests elsewhere
			setFavoriteQuietly(profile);
		}
		return r;
	}

	/** Turns shared settings off here; the instance keeps its current values (Q6). */
	public static synchronized void leave() {
		state().enabled = false;
		state().synced.clear();
		saveState();
		log(SharedText.tr("cakeconfighub.log.left"));
	}

	/**
	 * Puts a backup's files back and turns shared settings off here, so the restored values aren't put into the
	 * profile at the next sync. Returns the files restored.
	 */
	public static synchronized List<Path> restore(Backups.Backup b) throws IOException {
		List<Path> done = backups().restore(b);
		if (state().enabled) {
			state().enabled = false;
			state().synced.clear();
			saveState();
		}
		log(SharedText.tr("cakeconfighub.log.restored", LOG_TIME.format(b.made()), b.reason(), done.size()));
		return done;
	}

	// ---- profiles ----

	public static synchronized void createProfile(String name) throws ProfileException {
		storage().create(new Profile(name));
		log(SharedText.tr("cakeconfighub.log.profile.made", name));
	}

	public static synchronized void renameProfile(String from, String to) throws ProfileException {
		storage().rename(from, to);
		if (state().profile.equalsIgnoreCase(from)) {
			state().profile = to;
			saveState();
		}
		log(SharedText.tr("cakeconfighub.log.profile.renamed", from, to));
		try {
			if (device().followRename(from, to)) {  // the favorite follows its profile's new name
				log(SharedText.tr("cakeconfighub.log.favorite", to));
			}
		} catch (ProfileException | RuntimeException e) {
			log(SharedText.tr("cakeconfighub.log.problem", e.getMessage()));
		}
	}

	public static synchronized void duplicateProfile(String from, String to) throws ProfileException {
		Storage st = storage();
		Profile p = st.read(from);
		if (p == null) {
			throw new ProfileException(SharedText.tr("cakeconfighub.log.noProfile", from));
		}
		Profile copy = p.copy();
		copy.name = to;
		st.create(copy);
		log(SharedText.tr("cakeconfighub.log.profile.copied", from, to));
	}

	public static synchronized void deleteProfile(String name) throws ProfileException {
		if (state().enabled && state().profile.equalsIgnoreCase(name)) {
			leave();
		}
		storage().delete(name);
		log(SharedText.tr("cakeconfighub.log.profile.deleted", name));
	}

	public static synchronized void setGroup(Group g, boolean on) throws ProfileException {
		storage().update(state().profile, p -> p.groups.put(g, on));
		log(SharedText.tr(on ? "cakeconfighub.log.group.on" : "cakeconfighub.log.group.off", g.id(), state().profile));
	}

	/** Marks a setting device-only (true), shared (false) or back to its default (null) in the profile. */
	public static synchronized void setDeviceOnly(String id, Boolean mark) throws ProfileException {
		storage().update(state().profile, p -> {
			if (mark == null) {
				p.deviceOnly.remove(id);
			} else {
				p.deviceOnly.put(id, mark);
			}
		});
	}

	public static synchronized void setPinned(String id, boolean pinned) {
		setPinned(List.of(id), pinned);
	}

	/**
	 * Pins (unticks: stays in this instance) or unpins (ticks: travels with the profile) settings, saved once (a
	 * folder's box on the page).
	 */
	public static synchronized void setPinned(java.util.Collection<String> ids, boolean pinned) {
		boolean changed = false;
		for (String id : ids) {
			changed |= pinned ? state().pins.add(id) : state().pins.remove(id);
		}
		if (changed) {
			saveState();
		}
	}

	/**
	 * Device-only marks for several settings in one profile update (a folder's This PC button): id → true (device-only),
	 * false (shared) or null (back to the setting's default).
	 */
	public static synchronized void setDeviceOnly(Map<String, Boolean> marks) throws ProfileException {
		if (marks.isEmpty()) {
			return;
		}
		storage().update(state().profile, p -> marks.forEach((id, mark) -> {
			if (mark == null) {
				p.deviceOnly.remove(id);
			} else {
				p.deviceOnly.put(id, mark);
			}
		}));
	}

	/**
	 * New settings follow their folder (UI redesign 2026-12-09, {@link SettingTree#follow}): every setting of these sides
	 * that this instance hasn't listed before starts unticked (pinned) when every setting already seen in its folder is
	 * unticked, else ticked. A side none of whose settings were seen yet (a state file from before the rule, the key
	 * bindings at their first sync) is only noted. Returns the settings it pinned (logged; the state is saved by the
	 * sync after it).
	 */
	public static synchronized List<String> followFolders(List<? extends LocalSettings> sides) {
		InstanceState s = state();
		List<String> pinned = new ArrayList<>();
		for (LocalSettings side : sides) {
			List<SettingTree.Item> items = new ArrayList<>();
			for (LocalSettings.Local l : side.list()) {
				items.add(new SettingTree.Item(l.id(), side.folders(l.id())));
			}
			boolean known = items.stream().anyMatch(i -> s.seen.contains(i.id()));
			if (known) {
				for (String id : SettingTree.follow(items, s.seen, s.pins)) {
					if (s.pins.add(id)) {
						pinned.add(id);
						log(SharedText.tr("cakeconfighub.log.followFolder", id));
					}
				}
			}
			items.forEach(i -> s.seen.add(i.id()));
		}
		return pinned;
	}

	/**
	 * Whether a cloud is on in this instance: a storage other than the folder, or this PC is signed in to a CakeCloud
	 * server (ADR 0025: shown once signed in, not merely installed; no network, it reads the stored sign-in).
	 */
	public static synchronized boolean cloudOn() {
		return !Storages.FOLDER.equals(state().storage) || io.github.harrythecake.cakeconfighub.cloud.Cloud.signedIn();
	}

	/**
	 * What the pages need to draw the check boxes and the This PC buttons: whether shared settings are on here, the
	 * profile (null = off, missing or unreadable), this PC's device id, the pins, and whether the This PC column shows
	 * ({@link SettingTree#showThisPc}). Read once per page; never throws.
	 */
	public record Marks(boolean on, Profile profile, String deviceId, java.util.Set<String> pins, boolean showThisPc) {
		public static final Marks OFF = new Marks(false, null, "", java.util.Set.of(), false);

		/** Ticked = travels with the profile (not pinned). */
		public boolean ticked(String id) {
			return !pins.contains(id);
		}

		/** Device-only here: the profile's hand mark, else the setting's default. */
		public boolean deviceOnly(String id, boolean byDefault) {
			return profile != null ? profile.isDeviceOnly(id, byDefault) : byDefault;
		}
	}

	public static synchronized Marks marks() {
		InstanceState s = state();
		if (!s.enabled) {
			return Marks.OFF;
		}
		Profile p = null;
		String dev = "";
		try {
			Storage st = storage();
			dev = st.deviceId();
			p = st.read(s.profile);
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// no profile: boxes still show this instance's pins
		}
		return new Marks(true, p, dev, java.util.Set.copyOf(s.pins), SettingTree.showThisPc(p, dev, cloudOn()));
	}

	/** Writes the profile as an export (no device-only settings, marks, labels) to the file the player picked. */
	public static synchronized void exportProfile(String name, Path to) throws IOException {
		Profile p = storage().read(name);
		if (p == null) {
			throw new ProfileException(SharedText.tr("cakeconfighub.log.noProfile", name));
		}
		J5.writeAtomically(to, ProfileTransfer.export(p, deviceByDefault()));
		log(SharedText.tr("cakeconfighub.log.profile.exported", name, p.settings.size()));
	}

	/**
	 * Imports a profile file as a new profile (a free name); returns its name. A file over {@link Limits#IMPORT_BYTES}
	 * or one that isn't a profile is refused (ProfileException) and nothing is made.
	 */
	public static synchronized String importProfile(Path from) throws IOException {
		Profile p;
		try {
			p = ProfileTransfer.importText(Limits.read(from, Limits.IMPORT_BYTES), from.getFileName().toString());
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			throw new ProfileException(Limits.errorText(e));
		}
		Storage st = storage();
		p.name = ProfileTransfer.freeName(p.name, st.list());
		st.create(p);
		log(SharedText.tr("cakeconfighub.log.profile.imported", p.name, p.settings.size()));
		return p.name;
	}

	/**
	 * Makes a new profile from another game folder's settings (first-profile import, M7; {@link
	 * io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport}): the {@code chosen} ids of the preview under
	 * {@code name}. It becomes this PC's favorite when there is none yet, so the join offer suggests it elsewhere. This
	 * instance isn't changed: using the profile here is {@link #join}.
	 */
	public static synchronized io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport.Made importInstance(
			io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport.Preview preview, java.util.Collection<String> chosen, String name)
			throws ProfileException {
		io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport.Made made;
		try {
			made = io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport.create(storage(), preview, chosen, name, Instant.now());
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			throw new ProfileException(Limits.errorText(e));
		}
		log(SharedText.tr("cakeconfighub.log.profile.fromInstance", made.name(), SafeText.clip(preview.source(), SafeText.SHOWN_CHARS), made.count()));
		if (!made.left().isEmpty()) {
			log(SharedText.tr("cakeconfighub.log.profile.fromInstanceLeft", made.left().size(), String.join(", ", made.left())));
		}
		if (device().favorite() == null) {
			setFavoriteQuietly(made.name());
		}
		markWelcomeDone();
		return made;
	}

	// ---- favorite profile and the join offer ----

	/** The Cake folder's device file (device id, favorite profile). */
	public static DeviceFile device() {
		return DeviceFile.forCake(cakeFolder());
	}

	/** The favorite profile among {@code profiles}: stored, else the most recently changed (JoinOffer.pickFavorite). */
	public static String favorite(List<String> profiles) {
		Storage st;
		try {
			st = storage();
		} catch (ProfileException e) {
			return JoinOffer.pickFavorite(device().favorite(), profiles, n -> null);
		}
		return JoinOffer.pickFavorite(device().favorite(), profiles, n -> {
			try {
				Profile p = st.read(n);
				return p == null ? null : p.lastChanged();
			} catch (ProfileException e) {
				return null;
			}
		});
	}

	/** Makes a profile the favorite on this PC (the Profiles tab's ★ button). */
	public static synchronized void setFavorite(String name) throws ProfileException {
		device().setFavorite(name);
		log(SharedText.tr("cakeconfighub.log.favorite", name));
	}

	private static void setFavoriteQuietly(String name) {
		try {
			setFavorite(name);
		} catch (ProfileException | RuntimeException e) {
			log(SharedText.tr("cakeconfighub.log.problem", e.getMessage()));
		}
	}

	/** The join offer as it would be now (JoinOffer.info; API {@code joinOffer()}). Never throws. */
	public static synchronized JoinOffer.Info joinOffer() {
		return JoinOffer.info(state(), SharedSettings::storage, device());
	}

	/** Turns the join offer on or off in this instance ("Don't show again", {@code /cakeconfighub offer on|off}). */
	public static synchronized void setJoinOffer(boolean on) {
		state().joinOffer = on;
		saveState();
		log(SharedText.tr(on ? "cakeconfighub.log.offer.on" : "cakeconfighub.log.offer.off"));
	}

	/** The welcome offer as it would be now (Welcome.info; API {@code welcomeOffer()}). Never throws. */
	public static synchronized Welcome.Info welcome() {
		return Welcome.info(state(), SharedSettings::storage, device());
	}

	/**
	 * The welcome offer on this PC: {@code off} = "Don't show again" ({@link Welcome#OFF}), {@code on} = may show again
	 * (the stored state removed; {@code /cakeconfighub welcome on}).
	 */
	public static synchronized void setWelcome(boolean on) throws ProfileException {
		device().setWelcome(on ? null : Welcome.OFF);
		log(SharedText.tr(on ? "cakeconfighub.log.welcome.on" : "cakeconfighub.log.welcome.off"));
	}

	/** Marks this PC's welcome done (a profile exists or was made here) unless it is already done or off. Never throws. */
	public static synchronized void markWelcomeDone() {
		DeviceFile d = device();
		if (d.welcome() != null) {
			return;
		}
		try {
			d.setWelcome(Welcome.DONE);
		} catch (ProfileException | RuntimeException e) {
			log(SharedText.tr("cakeconfighub.log.problem", e.getMessage()));
		}
	}

	/** The storage's spelling of a typed profile name (case ignored), or null when there is none. */
	public static String profileNamed(String typed) throws ProfileException {
		return JoinOffer.findProfile(typed, storage().list());
	}

	// ---- status and log ----

	/** The lines of {@code /cakeconfighub status} and the page's header. */
	public static synchronized List<String> status() {
		InstanceState s = state();
		List<String> out = new ArrayList<>();
		if (!s.enabled) {
			out.add(SharedText.tr("cakeconfighub.log.status.off"));
		} else {
			out.add(SharedText.tr(s.joinedAs.equals("put") ? "cakeconfighub.log.status.on.put" : "cakeconfighub.log.status.on.use", s.profile));
		}
		try {
			Storage st = storage();
			out.add(SharedText.tr("cakeconfighub.log.status.storage", st.describe()));
			if (s.enabled) {
				Profile p = st.read(s.profile);
				if (p == null) {
					out.add(SharedText.tr("cakeconfighub.log.status.missing"));
				} else {
					Profile.Entry newest = p.newest(st.deviceId());
					out.add(newest == null || newest.changed() == null ? SharedText.tr("cakeconfighub.log.status.count", p.settings.size())
							: SharedText.tr("cakeconfighub.log.status.countChanged", p.settings.size(),
									newest.by() == null ? SharedText.tr("cakeconfighub.log.anotherInstance") : SafeText.clip(newest.by(), SafeText.SHOWN_CHARS),
									ago(newest.changed())));
				}
			}
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			out.add(SharedText.tr("cakeconfighub.log.status.storageProblem", Limits.errorText(e)));
		}
		if (s.lastSync != null) {
			out.add(SharedText.tr("cakeconfighub.log.status.lastSync", ago(s.lastSync), s.lastSummary));
		}
		if (!s.pins.isEmpty()) {
			out.add(SharedText.tr("cakeconfighub.log.status.pinned", s.pins.size()));
		}
		return out;
	}

	/** "2 h ago", "5 min ago", "just now", in the game's language. */
	public static String ago(Instant t) {
		Duration d = Duration.between(t, Instant.now());
		if (d.isNegative() || d.toSeconds() < 60) {
			return SharedText.tr("cakeconfighub.log.ago.now");
		}
		if (d.toMinutes() < 60) {
			return SharedText.tr("cakeconfighub.log.ago.minutes", d.toMinutes());
		}
		if (d.toHours() < 48) {
			return SharedText.tr("cakeconfighub.log.ago.hours", d.toHours());
		}
		return SharedText.tr("cakeconfighub.log.ago.days", d.toDays());
	}

	private static void logResult(String why, SyncEngine.Result r) {
		log(SharedText.tr(r.restartNeeded ? "cakeconfighub.log.result.restart" : "cakeconfighub.log.result", SharedText.why(why), r.summary()));
		for (String l : r.applied) {
			log(SharedText.tr("cakeconfighub.log.line.applied", l));
		}
		for (String l : r.pushed) {
			log(SharedText.tr("cakeconfighub.log.line.pushed", l));
		}
		for (String l : r.notFit) {
			log(SharedText.tr("cakeconfighub.log.line.kept", l));
		}
		for (String l : r.lost) {
			log(SharedText.tr("cakeconfighub.log.line.lost", l));
		}
		for (String l : r.held) {
			log(SharedText.tr("cakeconfighub.log.line.held", l));
		}
		for (String l : r.problems) {
			log(SharedText.tr("cakeconfighub.log.line.problem", l));
		}
	}

	/**
	 * One line to the sync log ({@code shared-log.txt}, the newest {@value #LOG_LINES} lines) and the game log. Callers
	 * pass text in the game's language ({@link SharedText#tr}); the file keeps whatever language each line was written in.
	 */
	public static synchronized void log(String line) {
		line = SafeText.display(line);  // one line, no formatting codes (names and values in it may come from another PC)
		CakeConfighub.LOGGER.info("CakeConfighub shared settings: {}", line);
		try {
			Path f = logFile();
			Files.createDirectories(f.getParent());
			Files.writeString(f, LOG_TIME.format(Instant.now()) + "  " + line + System.lineSeparator(), StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			if (Files.size(f) > LOG_LINES * 160L) {
				List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
				if (lines.size() > LOG_LINES) {
					J5.writeAtomically(f, String.join(System.lineSeparator(), lines.subList(lines.size() - LOG_LINES, lines.size())) + System.lineSeparator());
				}
			}
		} catch (IOException ignored) {
			// the game log has it
		}
	}

	/** The sync log's newest lines, newest last. */
	public static List<String> logTail(int n) {
		try {
			List<String> lines = Files.readAllLines(logFile(), StandardCharsets.UTF_8);
			return lines.subList(Math.max(0, lines.size() - n), lines.size()).stream().map(SafeText::display).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	/** For the page's list: each setting here with its profile entry and its folders in the settings tree. */
	public record Row(LocalSettings.Local local, Profile.Entry entry, boolean deviceOnly, boolean pinned, List<String> folders) {
	}

	public static synchronized List<Row> rows(List<? extends LocalSettings> sides) {
		Map<String, Row> out = new LinkedHashMap<>();
		Profile p = null;
		String dev = "";
		try {
			Storage st = storage();
			dev = st.deviceId();
			p = state().profile.isBlank() ? null : st.read(state().profile);
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// list without the profile's values
		}
		for (LocalSettings side : sides) {
			for (LocalSettings.Local l : side.list()) {
				boolean device = p != null ? p.isDeviceOnly(l.id(), l.device()) : l.device();
				out.putIfAbsent(l.id(), new Row(l, p == null ? null : p.entry(l.id(), dev, device), device, state().pins.contains(l.id()),
						side.folders(l.id())));
			}
		}
		return new ArrayList<>(out.values());
	}

	private static volatile boolean pullRequested;

	/** Asks for a Pull at the next game tick (API: another mod's "Sync now" after it refreshed its storage). */
	public static void requestPull() {
		pullRequested = true;
	}

	/** Whether a Pull was asked for since the last call (the loader part checks it every tick). */
	public static boolean takePullRequest() {
		boolean r = pullRequested;
		pullRequested = false;
		return r;
	}

	/** For the self-test: forget the cached state (read the file again). */
	public static synchronized void forget() {
		state = null;
	}
}
