package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigFile;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Shared settings that live in files, through config maps (Q11, Q12): the built-in {@code minecraft} maps for
 * {@code options.txt} (group vanilla) and mods' maps (group mods). Setting id = {@code <shareAs or map id>:<shareId or
 * key>}. Maps that point at the same file share one open copy of it, so their changes are saved together.
 */
public final class MapSettings implements LocalSettings {
	/** One shareable option: its setting id, group, map and option. */
	public record Spec(String id, Group group, String mapId, String modId, ConfigMap map, ConfigMap.Option option) {
	}

	/**
	 * Reloads a mod's file after a live apply; returns false when the change takes effect only after a restart. Null
	 * = before the game reads its files (Fabric preLaunch): nothing to reload.
	 */
	public interface Reloader {
		boolean reload(Spec anyOfTheFile);
	}

	private final Path gameDir;
	private final Map<String, Spec> specs = new LinkedHashMap<>();
	private final Map<Path, ConfigFile> files = new HashMap<>();
	private final Map<Path, Instant> times = new HashMap<>();
	private final Map<Path, Set<String>> applied = new LinkedHashMap<>();
	private final Reloader reloader;
	public final List<String> problems = new ArrayList<>();

	private MapSettings(Path gameDir, List<Spec> specs, Reloader reloader) {
		this.gameDir = gameDir;
		this.reloader = reloader;
		for (Spec s : specs) {
			this.specs.put(s.id, s);
		}
	}

	/** The setting id of a map's option. */
	public static String idOf(String mapId, ConfigMap map, ConfigMap.Option o) {
		String sid = o.share.id();
		if (sid != null && sid.contains(":")) {
			return sid;
		}
		return (map.shareAs != null ? map.shareAs : mapId) + ":" + (sid != null ? sid : o.key);
	}

	public static Group groupOf(ConfigMap map) {
		if ("vanilla".equals(map.group)) {
			return Group.VANILLA;
		}
		if ("mods".equals(map.group)) {
			return Group.MODS;
		}
		return map.mods.contains("minecraft") ? Group.VANILLA : Group.MODS;
	}

	/**
	 * Every shared option of the maps whose mod is loaded in a version the map fits; an id two maps give is kept from
	 * the first (with a problem). A file key that any map marks {@code gameplay} is shared by none (another map that
	 * would share it gets a problem), so a profile can never carry or overwrite a gameplay value.
	 *
	 * <p>Cross-mod ids ({@link CrossMod}, e.g. {@code recipeviewer:key.showRecipe}): only a member mod's map may give one
	 * (else a problem, not shared); when two members' maps give it here (EMI and REI in one instance), the member ranked
	 * first leads and the other's option isn't shared at all (no problem: the rule, not a mistake).
	 */
	public static List<Spec> specs(Map<String, ConfigMap> maps, Predicate<String> loaded, Function<String, String> versionOf,
			List<String> problems) {
		Map<String, String> gameplay = new LinkedHashMap<>();  // file + key -> the map that marks it
		for (Map.Entry<String, ConfigMap> e : maps.entrySet()) {
			for (ConfigMap.Option o : e.getValue().options()) {
				if (o.share.gameplay()) {
					gameplay.putIfAbsent(e.getValue().file + "\u0000" + o.key, e.getKey());
				}
			}
		}
		Map<String, Spec> out = new LinkedHashMap<>();
		for (Map.Entry<String, ConfigMap> e : maps.entrySet()) {
			ConfigMap map = e.getValue();
			String modId = map.loadedId(loaded);
			if (!map.share || modId == null || !map.versions.contains(versionOf.apply(modId))) {
				continue;
			}
			for (ConfigMap.Option o : map.options()) {
				if (!o.share.on()) {
					continue;
				}
				String marked = gameplay.get(map.file + "\u0000" + o.key);
				if (marked != null) {
					problems.add(e.getKey() + " / " + o.key + " isn't shared: " + marked + " marks it gameplay");
					continue;
				}
				String id = idOf(e.getKey(), map, o);
				CrossMod.Group cross = CrossMod.of(id);
				if (cross != null && cross.rank(modId) == Integer.MAX_VALUE) {
					problems.add(e.getKey() + " / " + o.key + " isn't shared: " + id + " belongs to the mods " + cross.members());
					continue;
				}
				Spec there = out.get(id);
				if (there != null && cross != null && !there.modId.equals(modId)) {
					// two recipe viewers in one instance: the one ranked first leads, the other keeps its own copy
					if (cross.rank(modId) < cross.rank(there.modId)) {
						out.put(id, new Spec(id, groupOf(map), e.getKey(), modId, map, o));
					}
					continue;
				}
				if (there != null) {
					// the same option of the same file in two maps (the hub's map and the share map) is one setting
					if (!there.map.file.equals(map.file) || !there.option.key.equals(o.key)) {
						problems.add("setting id " + id + " is given by " + there.mapId + " / " + there.option.key + " and " + e.getKey()
								+ " / " + o.key + "; the first is used");
					}
					continue;
				}
				out.put(id, new Spec(id, groupOf(map), e.getKey(), modId, map, o));
			}
		}
		return List.copyOf(out.values());
	}

	/** Opens the specs' files (each once). {@code reloader} null = no reloads (before the game reads its files). */
	public static MapSettings open(List<Spec> specs, Path gameDir, Reloader reloader) {
		MapSettings m = new MapSettings(gameDir, specs, reloader);
		for (Spec s : specs) {
			m.file(s);
		}
		return m;
	}

	/** Whether applied values are reloaded into the running game (false = before the game reads its files). */
	public boolean live() {
		return reloader != null;
	}

	public Map<String, Spec> specs() {
		return specs;
	}

	/**
	 * Minecraft → its vanilla folder, or Mods → the mod → the option's section ({@link SettingTree#folders}); a cross-mod
	 * id: Mods → its namespace (the same folder in every instance, whichever member leads there).
	 */
	@Override
	public List<String> folders(String id) {
		Spec s = specs.get(id);
		if (s != null && CrossMod.isCrossMod(id)) {
			return SettingTree.crossModFolders(id);
		}
		return s == null ? List.of() : SettingTree.folders(s.group(), s.modId(), s.map(), s.option());
	}

	/** Setting id → the mod whose map gives it here (for {@link CrossMod#keysLedByMaps}). */
	public static Map<String, String> modsOf(List<Spec> specs) {
		Map<String, String> out = new LinkedHashMap<>();
		for (Spec s : specs) {
			out.put(s.id(), s.modId());
		}
		return out;
	}

	/** The file of a spec (opened once per path; a second map on the same file must have the same type). */
	private ConfigFile file(Spec s) {
		Path p = gameDir.resolve(s.map.file).normalize();
		ConfigFile f = files.get(p);
		if (f == null) {
			f = ConfigFile.open(s.map, gameDir);
			files.put(p, f);
			try {
				if (Files.isRegularFile(p)) {
					times.put(p, Files.getLastModifiedTime(p).toInstant());
				}
			} catch (IOException ignored) {
				// no time: the profile's change wins a conflict
			}
		} else if (f.map.type != s.map.type) {
			problems.add(s.mapId + ": " + s.map.file + " is read as " + f.map.type.id + " by another map; " + s.mapId + " is skipped");
			return null;
		}
		return f;
	}

	private Path path(Spec s) {
		return gameDir.resolve(s.map.file).normalize();
	}

	/** Every file the specs touch that exists (for backups). */
	public List<Path> existingFiles() {
		List<Path> out = new ArrayList<>();
		for (Map.Entry<Path, ConfigFile> e : files.entrySet()) {
			if (e.getValue().usable()) {
				out.add(e.getKey());
			}
		}
		out.sort(null);
		return out;
	}

	@Override
	public List<Local> list() {
		List<Local> out = new ArrayList<>();
		for (Spec s : specs.values()) {
			ConfigFile f = file(s);
			if (f == null || !f.usable() || unreadableKey(s, f)) {
				continue;
			}
			out.add(new Local(s.id, s.group, Convert.toShared(s.option, f.read(s.option)), times.get(path(s)), s.option.share.device(),
					s.option.label));
		}
		return out;
	}

	/**
	 * A mod's own hotkey (option type key) whose file value is there but isn't one CakeConfighub can share (MaLiLib's
	 * "M,A": two keys together; not the mod's format at all): it stays the player's own, so the setting isn't listed
	 * (nothing put into the profile, nothing applied over it, nothing logged each sync) until the player sets a key that
	 * can be shared. A missing value is listed like any other option's (the profile's value is written in).
	 */
	private static boolean unreadableKey(Spec s, ConfigFile f) {
		return s.option.kind == ConfigMap.Kind.KEY && f.has(s.option) && f.read(s.option) == null;
	}

	@Override
	public String apply(String id, Value value) {
		Spec s = specs.get(id);
		if (s == null) {
			return SharedText.tr("cakeconfighub.log.fit.noSetting");
		}
		ConfigFile f = file(s);
		if (f == null || !f.usable()) {
			return f == null ? SharedText.tr("cakeconfighub.log.fit.otherMap") : f.problem;
		}
		if (unreadableKey(s, f)) {
			return SharedText.tr("cakeconfighub.log.fit.keyKept");
		}
		Convert.Fit fit = Convert.fromShared(s.option, value);
		if (fit.why() != null) {
			return fit.why();
		}
		try {
			f.write(s.option, fit.typed());
		} catch (RuntimeException e) {
			return SharedText.tr("cakeconfighub.log.fit.cantWrite", e.getMessage());
		}
		applied.computeIfAbsent(path(s), p -> new LinkedHashSet<>()).add(id);
		return null;
	}

	@Override
	public Finish finish() {
		Map<String, String> failed = new LinkedHashMap<>();
		List<String> problems = new ArrayList<>(this.problems);
		boolean restart = false;
		for (Map.Entry<Path, Set<String>> e : applied.entrySet()) {
			ConfigFile f = files.get(e.getKey());
			boolean changed = f.changed();
			if (!f.save()) {
				for (String id : e.getValue()) {
					failed.put(id, f.problem);
				}
				problems.add(f.problem);
				continue;
			}
			if (changed && reloader != null && !reloader.reload(specs.get(e.getValue().iterator().next()))) {
				restart = true;
			}
		}
		applied.clear();
		return new Finish(failed, problems, restart);
	}
}
