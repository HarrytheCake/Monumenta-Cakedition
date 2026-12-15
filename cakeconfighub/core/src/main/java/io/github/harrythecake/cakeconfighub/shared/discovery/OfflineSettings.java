package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.Convert;
import io.github.harrythecake.cakeconfighub.shared.CrossMod;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.KeySettings;
import io.github.harrythecake.cakeconfighub.shared.Limits;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * First-profile import, M5–M6: the shared settings of a game folder that isn't running, as the same
 * {@link LocalSettings.Local} entries (ids, groups, values, device-only marks) a live sync of that folder would list:
 * vanilla options and mods' files through config maps ({@link MapSettings}), key bindings through {@link KeySettings}.
 *
 * <p>Maps: this game's (CakeConfighub's bundled ones for this Minecraft, other mods', this pack's), then the ones the
 * folder carries ({@link OfflineMods}: mods' own, its pack's), later ids replacing earlier as in a running game. A map
 * counts when the folder has its mod in a version the map fits ({@link OfflineMods#scan}); the {@code minecraft} maps
 * are this game's (their ids are the same in every version). Gameplay settings are never shared, so never read.
 *
 * <p>Reads only: every file capped, no link followed; nothing is written, no value is logged. Instance state the maps
 * never share (last server, resource packs, window size) is never read into a setting. Run on the discovery worker.
 */
public final class OfflineSettings {
	/** options.txt is about 10 KiB; a bigger file than this isn't a game's. */
	static final long CAP = 1024 * 1024;
	/** A mod's config file: a bigger one is left out (with a problem). */
	static final long FILE_CAP = Limits.STATE_BYTES;
	/** Amecs's mod ids (the bundle, its API, the modifiers module). */
	static final String[] AMECS_IDS = {"amecs", "amecsapi", "amecs_key_modifiers"};

	/** Where key modifiers came from: none set, the loader's (Forge/NeoForge), Amecs's file. */
	public enum Modifiers { NONE, LOADER, AMECS }

	/** Why a key binding was left out: a key name this Minecraft doesn't know, a modifier it can't hold. */
	public enum Why { KEY, MODIFIER }

	public record Skipped(String binding, Why why) {}

	/** Why nothing (or only part) could be read; the UI translates it. */
	public enum Problem { NONE, NO_FOLDER, NO_OPTIONS, TOO_BIG, UNREADABLE }

	/**
	 * What one folder holds. {@code settings}: only entries with a value. {@code dataVersion}: options.txt's
	 * {@code version:} (the game's data version, -1 = none), for the preview to say "from another Minecraft version".
	 * {@code skippedKeys}: bindings left out (a key name this Minecraft doesn't know, a modifier it can't hold).
	 * {@code mods}: the folder's mods (null = not looked at). {@code modsWithSettings}: mod ids whose maps gave a setting.
	 * {@code amecsIgnored}: an Amecs file without Amecs installed (the game wouldn't use it either). {@code folders}:
	 * where each setting sits in the settings tree ({@link io.github.harrythecake.cakeconfighub.shared.SettingTree};
	 * key bindings without their category: the folder doesn't say it). {@code titles}: mod id → its map's title, for the
	 * tree's mod folders.
	 */
	public record Read(Path game, Problem problem, List<LocalSettings.Local> settings, int dataVersion, Instant optionsTime,
			Modifiers modifiers, List<Skipped> skippedKeys, OfflineMods.Scan mods, List<String> modsWithSettings,
			boolean amecsIgnored, List<String> mapProblems, Map<String, List<String>> folders, Map<String, String> titles,
			Map<String, String> misfits) {
		public long count(Group group) {
			return settings.stream().filter(l -> l.group() == group).count();
		}

		public boolean otherVersion(int runningDataVersion) {
			return dataVersion >= 0 && runningDataVersion >= 0 && dataVersion != runningDataVersion;
		}

		static Read failed(Path game, Problem problem) {
			return new Read(game, problem, List.of(), -1, null, Modifiers.NONE, List.of(), null, List.of(), false, List.of(), Map.of(), Map.of(), Map.of());
		}
	}

	private OfflineSettings() {
	}

	/** With this game's maps and Minecraft version. */
	public static Read read(Path game) {
		return read(game, Progress.none());
	}

	/** With a progress line (and the player's Back: a cancelled read's result is incomplete, throw it away). */
	public static Read read(Path game, Progress progress) {
		return read(game, ConfigHub.loadMaps().maps(), Services.PLATFORM.modVersion("minecraft"), progress);
	}

	/** {@code maps}: this game's maps; {@code minecraft}: this game's Minecraft version (for the minecraft maps). */
	static Read read(Path game, Map<String, ConfigMap> maps, String minecraft) {
		return read(game, maps, minecraft, Progress.none());
	}

	static Read read(Path game, Map<String, ConfigMap> maps, String minecraft, Progress progress) {
		if (!LauncherDiscovery.safeDirectory(game) || !GameDirectory.directory(game)) {
			return Read.failed(game, Problem.NO_FOLDER);
		}
		progress.stage(Progress.Stage.MODS);
		OfflineMods.Scan scan = OfflineMods.scan(game, progress);
		progress.stage(Progress.Stage.SETTINGS);
		List<String> problems = new ArrayList<>(scan.problems());
		Map<String, ConfigMap> all = new LinkedHashMap<>(maps);
		ConfigMaps.Loaded theirs = ConfigMaps.load(scan.maps());
		problems.addAll(theirs.problems());
		theirs.maps().forEach((id, map) -> {
			all.remove(id);  // keep the order of the last source, as ConfigMaps.load does
			all.put(id, map);
		});
		Predicate<String> loaded = id -> id.equals("minecraft") || scan.mods().containsKey(id);
		Function<String, String> versionOf = id -> id.equals("minecraft") ? minecraft : scan.mods().get(id);
		List<MapSettings.Spec> specs = MapSettings.specs(all, loaded, versionOf, problems);
		Map<String, String> aliases = new HashMap<>();
		for (ConfigMap m : all.values()) {
			String mod = m.loadedId(loaded);
			if (mod != null && m.versions.contains(versionOf.apply(mod))) {
				aliases.putAll(m.keyAliases);
			}
		}
		Set<String> ledByMaps = CrossMod.keysLedByMaps(MapSettings.modsOf(specs));
		boolean amecs = !scan.found() || scan.incomplete() || scan.has(AMECS_IDS);
		return read(game, specs, aliases, ledByMaps, scan, amecs, problems);
	}

	/** With the specs given (tests): Amecs's file is used whenever it is there. */
	static Read read(Path game, List<MapSettings.Spec> specs, Map<String, String> keyAliases) {
		if (!LauncherDiscovery.safeDirectory(game) || !GameDirectory.directory(game)) {
			return Read.failed(game, Problem.NO_FOLDER);
		}
		return read(game, specs, keyAliases, Set.of(), null, true, new ArrayList<>());
	}

	private static Read read(Path game, List<MapSettings.Spec> specs, Map<String, String> keyAliases, Set<String> ledByMaps,
			OfflineMods.Scan scan, boolean useAmecs, List<String> problems) {
		Path options = game.resolve("options.txt");
		String text;
		Instant time;
		try {
			BasicFileAttributes attrs = Files.readAttributes(options, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			if (!attrs.isRegularFile()) {
				return Read.failed(game, Problem.NO_OPTIONS);
			}
			time = attrs.lastModifiedTime().toInstant();
			text = Limits.read(options, CAP);
		} catch (Limits.TooBig big) {
			return Read.failed(game, Problem.TOO_BIG);
		} catch (java.nio.file.NoSuchFileException missing) {
			return Read.failed(game, Problem.NO_OPTIONS);  // a game folder that never started
		} catch (IOException | SecurityException e) {
			return Read.failed(game, Problem.UNREADABLE);
		}
		if (text.startsWith("\uFEFF")) {
			text = text.substring(1);
		}

		List<LocalSettings.Local> out = new ArrayList<>();
		Map<String, List<String>> folders = new HashMap<>();
		MapSettings files = MapSettings.open(readable(game, specs, problems), game, null);
		problems.addAll(files.problems);
		Set<String> withSettings = new TreeSet<>();
		Map<String, String> titles = new HashMap<>();
		for (MapSettings.Spec sp : files.specs().values()) {
			if (sp.modId() != null && sp.map() != null && sp.map().title != null) {
				titles.putIfAbsent(sp.modId(), sp.map().title);
			}
		}
		Map<String, String> misfits = new HashMap<>();
		for (LocalSettings.Local read : files.list()) {
			if (read.value() != null) {
				// another version's spelling in this version's form (M9), then whether this version can take it at all
				Value v = CrossVersion.normalize(read.id(), read.value());
				LocalSettings.Local l = v == read.value() ? read : new LocalSettings.Local(read.id(), read.group(), v, read.changedAt(), read.device(), read.label());
				out.add(l);
				folders.put(l.id(), files.folders(l.id()));
				MapSettings.Spec spec = files.specs().get(l.id());
				Convert.Fit fit = spec.option() == null ? null : Convert.fromShared(spec.option(), v);
				if (fit != null && fit.why() != null) {
					misfits.put(l.id(), fit.why());
				}
				String mod = spec.modId();
				if (!mod.equals("minecraft")) {
					withSettings.add(mod);
				}
			}
		}

		Problem problem = Problem.NONE;
		String amecs = null;
		boolean amecsIgnored = false;
		try {
			amecs = amecs(game);
			if (amecs != null && !useAmecs) {
				amecs = null;  // Amecs isn't installed there: the game reads no modifiers either
				amecsIgnored = true;
			}
		} catch (Limits.TooBig big) {
			problem = Problem.TOO_BIG;
		} catch (IOException | SecurityException e) {
			problem = Problem.UNREADABLE;
		}
		OfflineKeys keys = new OfflineKeys(text, amecs);
		if (problem == Problem.NONE || amecsIgnored) {
			// without a modifier file Amecs would use, Shift+G would come in as G: no key binding then
			KeySettings bindings = new KeySettings(keys, keyAliases, time, ledByMaps);
			for (LocalSettings.Local l : bindings.list()) {
				if (l.value() != null) {
					out.add(l);
					folders.put(l.id(), bindings.folders(l.id()));
				}
			}
		}
		return new Read(game, problem, List.copyOf(out), dataVersion(text), time, keys.modifiers(), keys.skipped(), scan,
				List.copyOf(withSettings), amecsIgnored, List.copyOf(problems), Map.copyOf(folders), Map.copyOf(titles), Map.copyOf(misfits));
	}

	/**
	 * The specs whose file can be read: missing is fine (nothing listed), a link, a folder or a file over
	 * {@link #FILE_CAP} is left out with a problem (options.txt was checked already).
	 */
	private static List<MapSettings.Spec> readable(Path game, List<MapSettings.Spec> specs, List<String> problems) {
		Map<String, Boolean> ok = new HashMap<>();
		List<MapSettings.Spec> out = new ArrayList<>();
		for (MapSettings.Spec s : specs) {
			boolean use = ok.computeIfAbsent(s.map().file, file -> {
				Path p = game.resolve(file).normalize();
				try {
					BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
					if (a.isRegularFile() && a.size() <= FILE_CAP) {
						return true;
					}
					problems.add(file + ": not read (" + (a.isRegularFile() ? "over " + Limits.size(FILE_CAP) : "not a plain file") + ")");
					return false;
				} catch (java.nio.file.NoSuchFileException missing) {
					return true;
				} catch (IOException | SecurityException e) {
					problems.add(file + ": not read");
					return false;
				}
			});
			if (use) {
				out.add(s);
			}
		}
		return out;
	}

	/** Amecs reads its old file first when it exists. Null = neither file. */
	private static String amecs(Path game) throws IOException {
		for (String name : List.of(OfflineKeys.AMECS_OLD, OfflineKeys.AMECS)) {
			Path file = game.resolve(name);
			if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
				if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
					throw new IOException(name + " isn't a file");
				}
				return Limits.read(file, CAP);
			}
		}
		return null;
	}

	static int dataVersion(String options) {
		for (String line : options.split("\r?\n")) {
			if (line.startsWith("version:")) {
				String v = line.substring("version:".length()).strip();
				return v.matches("\\d{1,9}") ? Integer.parseInt(v) : -1;
			}
		}
		return -1;
	}
}
