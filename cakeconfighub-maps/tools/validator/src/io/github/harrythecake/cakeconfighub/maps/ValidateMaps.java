// SPDX-License-Identifier: CC0-1.0
package io.github.harrythecake.cakeconfighub.maps;

import io.github.harrythecake.cakeconfighub.configmap.ConfigFile;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;
import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;
import io.github.harrythecake.cakeconfighub.shared.Convert;
import io.github.harrythecake.cakeconfighub.shared.CrossMod;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks the community config maps against real config samples with CakeConfighub's own parsers (the same checks as
 * CakeConfighub's {@code ModMapsTest}, plus the repo's safety rules). Run it with CakeConfighub's core classes on the
 * class path; see {@code tools/validator/README.md}.
 *
 * <pre>
 * java -cp &lt;core classes&gt;:&lt;this&gt; io.github.harrythecake.cakeconfighub.maps.ValidateMaps --repo . [--core &lt;CakeConfighub source folder&gt;]
 * </pre>
 *
 * With {@code --core}, the maps CakeConfighub already bundles (and its own samples) are loaded too, the way the jar
 * would hold them next to ours: ids must meet theirs, and a map id of ours must not replace one of theirs.
 */
public final class ValidateMaps {
	private static final Set<String> PARTS = Set.of("common", "fabric", "forge", "neoforge");
	private static final Set<String> TOP_FIELDS = Set.of("format", "mod", "versions", "file", "type", "reload", "hub", "title",
			"share", "shareAs", "group", "device", "gameplay", "keyAliases", "sections", "options");
	private static final Set<String> SECTION_FIELDS = Set.of("title", "options");
	private static final Set<String> OPTION_FIELDS = Set.of("key", "type", "label", "min", "max", "step", "values", "default",
			"colourAs", "colorAs", "alpha", "shareId", "share", "device", "scale", "offset", "rename", "invert", "gameplay", "format");
	private static final Set<String> CHOICE_FIELDS = Set.of("value", "label");
	/**
	 * Files that hold gameplay or world settings, not a player's preferences (author 2026-12-09): Forge/NeoForge's
	 * {@code <mod>-common.*} and {@code <mod>-server.*} (also with "_"), and anything in a {@code serverconfig} or
	 * {@code defaultconfigs} folder. Refused unless the file is in {@code allowedFiles} with a reason.
	 */
	private static final Pattern GAMEPLAY_FILE = Pattern.compile(
			"(?:.*/)?(?:serverconfig|defaultconfigs)/.*|.*[-_](?:common|server)\\.[A-Za-z0-9]+");
	/** Where a map may point: a plain relative path under config/ with a config-file extension. */
	private static final Pattern FILE = Pattern.compile("config/(?:[A-Za-z0-9_.-]+/)*[A-Za-z0-9_.-]+\\.(json|json5|toml|properties|cfg|ini|txt|conf|css)");
	/** An enum value: a short plain word or a number/bool (never a URL, command, path or name). */
	private static final Pattern CHOICE = Pattern.compile("[A-Za-z0-9_.+-]{1,64}");
	private static final Pattern PERSONAL = Pattern.compile(
			"(?i)(?<![A-Za-z])[a-z]:[\\\\/]|users[\\\\/]|/home/|appdata|@[a-z0-9-]+\\.[a-z]{2,}|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
					+ "|\\b(?!(?:0|127)\\.0\\.0\\.[01]\\b)(?:\\d{1,3}\\.){3}\\d{1,3}\\b|\\.zip\\b|https?://");

	private final Path repo;
	private final Path core;
	private final Rules rules;
	private final List<String> errors = new ArrayList<>();
	private final List<String> warnings = new ArrayList<>();
	private int mapCount;
	private int sampleCount;
	private int optionReads;
	/**
	 * Key options whose sample value is a real hotkey the shared form can't hold (EMI's action bound on two lines, a REI
	 * modifier bit CakeConfighub doesn't know): fine, counted.
	 */
	private int keyCombos;
	/** Key options whose sample value is several keys held together (MaLiLib's "M,A"): shared as a keys value since K1. */
	private int keyLists;
	/** Every mod id of a repo map → the setting namespaces its maps give (must be one, on every version and loader). */
	private final Map<String, Map<String, Set<String>>> namespacesPerMod = new TreeMap<>();
	/** Cross-mod ids (CakeConfighub's {@link CrossMod}) → how each member's map shares it ("int, shared" → where): members must agree. */
	private final Map<String, Map<String, Set<String>>> crossShapes = new TreeMap<>();
	/** Cross-mod namespaces a repo map gives an id in (their ids must meet like a mod's own). */
	private final Set<String> crossNamespaces = new TreeSet<>();

	private ValidateMaps(Path repo, Path core, Rules rules) {
		this.repo = repo;
		this.core = core;
		this.rules = rules;
	}

	public static void main(String[] args) throws IOException {
		Path repo = Path.of(".");
		Path core = null;
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--repo" -> repo = Path.of(args[++i]);
				case "--core" -> core = Path.of(args[++i]);
				default -> {
					System.err.println("usage: ValidateMaps [--repo <maps repo>] [--core <CakeConfighub source folder>]");
					System.exit(2);
				}
			}
		}
		repo = repo.toAbsolutePath().normalize();
		ValidateMaps v = new ValidateMaps(repo, core == null ? null : core.toAbsolutePath().normalize(),
				Rules.read(repo.resolve("tools/validator/rules.json5")));
		v.run();
		v.warnings.forEach(w -> System.out.println("WARN  " + w));
		v.errors.forEach(e -> System.out.println("ERROR " + e));
		if (v.keyLists > 0) {
			System.out.printf("%d hotkey value(s) in the samples are key lists (several keys held together; shared as keys values)%n", v.keyLists);
		}
		if (v.keyCombos > 0) {
			System.out.printf("%d hotkey value(s) in the samples are combos the shared form can't hold (kept per instance, fine)%n", v.keyCombos);
		}
		System.out.printf("%d map(s), %d sample(s), %d option reads; %d warning(s), %d error(s)%n", v.mapCount, v.sampleCount,
				v.optionReads, v.warnings.size(), v.errors.size());
		System.exit(v.errors.isEmpty() ? 0 : 1);
	}

	// ---------------------------------------------------------------- rules file

	/** tools/validator/rules.json5: targets, device-only ids, never-shared ids, denied key words, allowed exceptions. */
	record Rules(Map<String, Set<String>> targets, List<Pattern> deviceOnly, List<Pattern> notDevice, List<Pattern> neverShared,
			Pattern deniedKeys, Set<String> allowedKeys, Set<String> singleIds, Set<String> allowedFiles, Pattern gameplayKeys,
			List<Pattern> gameplayFiles) {
		static Rules read(Path file) throws IOException {
			JValue.JObject o = (JValue.JObject) Json5.parse(Files.readString(file, StandardCharsets.UTF_8), file.toString());
			Map<String, Set<String>> targets = new LinkedHashMap<>();
			for (Map.Entry<String, JValue> e : ((JValue.JObject) o.get("targets")).map.entrySet()) {
				targets.put(e.getKey(), new LinkedHashSet<>(strings(e.getValue())));
			}
			return new Rules(targets, globs(o.get("deviceOnly")), globs(o.get("notDeviceOnly")), globs(o.get("neverShared")),
					Pattern.compile(String.join("|", strings(o.get("deniedKeyWords"))), Pattern.CASE_INSENSITIVE),
					new TreeSet<>(strings(o.get("allowedKeys"))), new TreeSet<>(strings(o.get("singleIds"))),
					new TreeSet<>(strings(o.get("allowedFiles"), "file")),
					Pattern.compile(String.join("|", strings(o.get("gameplayKeyWords"))), Pattern.CASE_INSENSITIVE),
					globs(o.get("gameplayFiles"), "file"));
		}

		static List<String> strings(JValue v) {
			return strings(v, "id");
		}

		/** Strings, or objects' {@code field} ({ id, why } / { file, why }). */
		static List<String> strings(JValue v, String field) {
			List<String> out = new ArrayList<>();
			if (v instanceof JValue.JArray a) {
				for (JValue x : a.list) {
					if (x instanceof JValue.JString s) {
						out.add(s.value);
					} else if (x instanceof JValue.JObject xo && xo.get(field) instanceof JValue.JString s) {
						out.add(s.value);  // { id, why }
					}
				}
			}
			return out;
		}

		static List<Pattern> globs(JValue v) {
			return globs(v, "id");
		}

		static List<Pattern> globs(JValue v, String field) {
			List<Pattern> out = new ArrayList<>();
			for (String g : strings(v, field)) {
				out.add(Pattern.compile(Pattern.quote(g).replace("*", "\\E.*\\Q")));
			}
			return out;
		}

		static boolean any(List<Pattern> ps, String id) {
			return ps.stream().anyMatch(p -> p.matcher(id).matches());
		}
	}

	// ---------------------------------------------------------------- maps

	/** One map file with where it lives. */
	record MapFile(String mc, String part, String id, Path path, String origin) {
	}

	private List<MapFile> scanMaps(Path root, String origin, boolean coreLayout) throws IOException {
		List<MapFile> out = new ArrayList<>();
		if (root == null || !Files.isDirectory(root)) {
			return out;
		}
		try (Stream<Path> mcs = Files.list(root)) {
			for (Path mcDir : mcs.filter(Files::isDirectory).sorted().toList()) {
				for (String part : PARTS) {
					Path folder = coreLayout ? mcDir.resolve(part).resolve("src/main/resources/assets/cakeconfighub/configmaps") : mcDir.resolve(part);
					if (!Files.isDirectory(folder)) {
						continue;
					}
					try (Stream<Path> files = Files.list(folder)) {
						for (Path f : files.sorted().toList()) {
							String n = f.getFileName().toString();
							if (n.endsWith(".json5")) {
								out.add(new MapFile(mcDir.getFileName().toString(), part, n.substring(0, n.length() - 6), f, origin));
							} else if (!coreLayout) {
								errors.add(rel(f) + ": only <map id>.json5 files belong in maps/<mc>/<part>/");
							}
						}
					}
				}
			}
		}
		return out;
	}

	private List<MapFile> repoMaps = List.of();
	private List<MapFile> coreMaps = List.of();

	/** The maps one jar of (mc, loader) would hold: CakeConfighub's common + loader part, then ours (common + loader). */
	private Map<String, ConfigMap> mapsFor(String mc, String loader, Map<String, String> originOf) {
		List<ConfigMaps.Source> sources = new ArrayList<>();
		for (List<MapFile> set : List.of(coreMaps, repoMaps)) {
			for (String part : List.of("common", loader)) {
				for (MapFile m : set) {
					if (m.mc.equals(mc) && m.part.equals(part)) {
						try {
							sources.add(new ConfigMaps.Source(m.id, m.origin + ":" + m.mc + "/" + m.part + "/" + m.id + ".json5",
									Files.readString(m.path, StandardCharsets.UTF_8)));
							originOf.put(m.id, m.origin);
						} catch (IOException e) {
							errors.add(rel(m.path) + ": can't read it: " + e.getMessage());
						}
					}
				}
			}
		}
		ConfigMaps.Loaded loaded = ConfigMaps.load(sources);
		return loaded.maps();
	}

	private void checkMapFile(MapFile m) throws IOException {
		mapCount++;
		String where = rel(m.path);
		if (!rules.targets.containsKey(m.mc)) {
			errors.add(where + ": " + m.mc + " isn't a Minecraft version CakeConfighub targets (" + rules.targets.keySet() + ")");
		} else if (!m.part.equals("common") && !rules.targets.get(m.mc).contains(m.part)) {
			errors.add(where + ": CakeConfighub has no " + m.part + " target on " + m.mc);
		}
		if (!m.id.matches("[a-z0-9_.-]+")) {
			errors.add(where + ": a map id (file name) is lower case letters, digits, '_', '-', '.'");
		}
		String text = Files.readString(m.path, StandardCharsets.UTF_8);
		if (PERSONAL.matcher(stripComments(text)).find()) {
			errors.add(where + ": holds something that looks personal or external (a path, address, e-mail, UUID, URL or .zip name)");
		}
		JValue root;
		try {
			root = Json5.parse(text, where);
		} catch (Json5Exception e) {
			errors.add(e.getMessage());
			return;
		}
		ConfigMap.Read read = ConfigMap.read(root, where);
		read.problems().forEach(p -> errors.add("CakeConfighub: " + p));
		if (!(root instanceof JValue.JObject o)) {
			return;
		}
		unknownFields(o, TOP_FIELDS, "map");
		if (!(o.get("format") instanceof JValue.JNumber f) || f.value != 1) {
			errors.add(where + ": \"format: 1\" is required");
		}
		if (o.get("hub") instanceof JValue.JBool hb && hb.value) {
			warnings.add(where + ": hub: true lists this map on CakeConfighub's hub page; that is the maintainer's call (say why in the PR)");
		} else if (!(o.get("hub") instanceof JValue.JBool)) {
			errors.add(where + ": say \"hub: false\" (share map) or \"hub: true\" explicitly");
		}
		if (o.get("versions") == null) {
			errors.add(where + ": \"versions\" is required (the mod versions this file layout fits; \"*\" only if it never changed)");
		}
		String file = o.get("file") instanceof JValue.JString s ? s.value : "";
		if (!FILE.matcher(file).matches() || file.contains("..")) {
			errors.add(where + ": \"file\" must be a plain relative path under config/ ending in .json/.json5/.toml/.properties/.cfg/.ini/.txt/.conf/.css (got \""
					+ file + "\")");
		} else if (GAMEPLAY_FILE.matcher(file).matches() && !rules.allowedFiles.contains(file)) {
			errors.add(where + ": \"" + file + "\" holds gameplay or world settings (a -common/-server file or a serverconfig/defaultconfigs"
					+ " folder); community maps are for player preferences only (if this file really holds preferences, add it to"
					+ " allowedFiles in tools/validator/rules.json5 with a reason)");
		}
		boolean mapGameplay = o.get("gameplay") instanceof JValue.JBool gb && gb.value;
		if (o.get("gameplay") != null && !(o.get("gameplay") instanceof JValue.JBool)) {
			errors.add(where + ": \"gameplay\" is true or false");
		}
		if (Rules.any(rules.gameplayFiles, file) && !mapGameplay) {
			errors.add(where + ": \"" + file + "\" holds a modpack's balance (gameplayFiles in tools/validator/rules.json5): the map needs"
					+ " \"gameplay: true\" (shown in the hub, never shared)");
		}
		List<JValue.JObject> options = new ArrayList<>();
		if (o.get("sections") instanceof JValue.JArray secs) {
			for (JValue sv : secs.list) {
				if (sv instanceof JValue.JObject so) {
					unknownFields(so, SECTION_FIELDS, "section");
					collect(so.get("options"), options);
				}
			}
		}
		collect(o.get("options"), options);
		if (options.isEmpty()) {
			errors.add(where + ": no options");
		}
		ConfigMap map = read.map();
		String ns = map == null ? m.id : (map.shareAs != null ? map.shareAs : m.id);
		if (map != null) {
			// setting ids end up in players' profiles: the namespace is the mod's own id, the same on every version and loader
			if (!map.mods.contains(ns)) {
				errors.add(where + ": the setting namespace \"" + ns + "\" (shareAs, else the map id) must be one of the map's mod ids "
						+ map.mods + "; add \"shareAs: \\\"" + map.mod + "\\\"\"");
			}
			for (String mod : map.mods) {
				namespacesPerMod.computeIfAbsent(mod, k -> new TreeMap<>()).computeIfAbsent(ns, k -> new TreeSet<>()).add(rel(m.path));
			}
		}
		for (JValue.JObject opt : options) {
			unknownFields(opt, OPTION_FIELDS, "option");
			String key = opt.get("key") instanceof JValue.JString ks ? ks.value : String.valueOf(opt.get("key"));
			String type = opt.get("type") instanceof JValue.JString ts ? ts.value.toLowerCase(Locale.ROOT) : "";
			String shareId = opt.get("shareId") instanceof JValue.JString si ? si.value : null;
			String id = shareId != null && shareId.contains(":") ? shareId : ns + ":" + (shareId != null ? shareId : key);
			if (map != null && shareId != null && shareId.contains(":") && !id.startsWith(ns + ":")) {
				// a full id in another namespace: only a cross-mod group's id, and only from one of its members
				CrossMod.Group cross = CrossMod.of(id);
				if (cross == null || map.mods.stream().noneMatch(mod -> cross.rank(mod) != Integer.MAX_VALUE)) {
					errors.add(opt.where() + ": shareId \"" + shareId + "\" is in another namespace; a map gives ids in its own (\"" + ns
							+ "\") or, for a member mod, in a cross-mod group's (CakeConfighub's CrossMod: " + crossGroups() + ")");
				} else {
					crossNamespaces.add(cross.namespace());
				}
			}
			boolean gameplay = mapGameplay || opt.get("gameplay") instanceof JValue.JBool og && og.value;
			if (!gameplay && rules.gameplayKeys.pattern().length() > 0 && rules.gameplayKeys.matcher(key).find()) {
				warnings.add(opt.where() + ": " + key + " may change how the game plays (not a preference): mark it \"gameplay: true\""
						+ " or say in the PR why it is a player's preference");
			}
			if (type.equals("string") || type.equals("text")) {
				errors.add(opt.where() + ": " + key + ": free text options aren't allowed in community maps; use type \"enum\" with a \"values\" list");
			}
			if (!rules.allowedKeys.contains(id) && (rules.deniedKeys.matcher(key).find() || (shareId != null && rules.deniedKeys.matcher(shareId).find()))) {
				errors.add(opt.where() + ": " + key + " looks like it holds a URL, command, path, server, player, pack name or device name: never map it"
						+ " (if it is a plain switch, add " + id + " to allowedKeys in tools/validator/rules.json5 with a reason)");
			}
			if (opt.get("values") instanceof JValue.JArray vals) {
				for (JValue c : vals.list) {
					JValue cv = c;
					if (c instanceof JValue.JObject co) {
						unknownFields(co, CHOICE_FIELDS, "choice");
						cv = co.get("value");
					}
					if (cv instanceof JValue.JString cs && !CHOICE.matcher(cs.value).matches()) {
						errors.add(c.where() + ": " + key + ": enum value \"" + cs.value + "\" must be a short plain word ([A-Za-z0-9_.+-], at most 64)");
					}
				}
			}
		}
	}

	/**
	 * A key option (type key) whose sample value is there but not one the shared form holds: a real hotkey of its format
	 * (EMI's action bound on two lines) is fine and counted; anything else is an error here (wrong format for the file). False for other
	 * options and for a missing value (the caller reports those).
	 */
	private boolean keyCombo(Sample s, String id, ConfigMap.Option o, ConfigFile f) {
		KeyFormat.Status st = o.keyStatus(f.raw(o));
		if (st == KeyFormat.Status.COMBO) {
			keyCombos++;
			return true;
		}
		if (st == KeyFormat.Status.BAD) {
			errors.add(s.folder + ": " + id + " (" + o.key + ") isn't a hotkey in format " + o.keyFormat.id + " in the sample: \""
					+ f.raw(o) + "\" (wrong format, or the mod writes its keys another way)");
			return true;
		}
		return false;
	}

	private void collect(JValue v, List<JValue.JObject> out) {
		if (v instanceof JValue.JArray a) {
			for (JValue x : a.list) {
				if (x instanceof JValue.JObject xo) {
					out.add(xo);
				}
			}
		}
	}

	private void unknownFields(JValue.JObject o, Set<String> known, String what) {
		for (String k : o.map.keySet()) {
			if (!known.contains(k)) {
				errors.add(o.where() + ": unknown " + what + " field \"" + k + "\" (CakeConfighub ignores it: a typo?)");
			}
		}
	}

	// ---------------------------------------------------------------- samples

	record Sample(String folder, String mc, String loader, String mod, String version, Path dir, Set<String> missing, String origin) {
	}

	private List<Sample> scanSamples() throws IOException {
		List<Sample> out = new ArrayList<>();
		Path root = repo.resolve("samples");
		if (Files.isDirectory(root)) {
			try (Stream<Path> dirs = Files.list(root)) {
				for (Path d : dirs.filter(Files::isDirectory).sorted().toList()) {
					Path meta = d.resolve("_sample.json5");
					String where = rel(d);
					if (!Files.isRegularFile(meta)) {
						errors.add(where + ": no _sample.json5 (mc, loader, mod, version, source)");
						continue;
					}
					JValue.JObject o;
					try {
						o = (JValue.JObject) Json5.parse(Files.readString(meta, StandardCharsets.UTF_8), rel(meta));
					} catch (Json5Exception | ClassCastException e) {
						errors.add(rel(meta) + ": " + e.getMessage());
						continue;
					}
					String mc = str(o, "mc"), loader = str(o, "loader"), mod = str(o, "mod"), version = str(o, "version"), source = str(o, "source");
					if (mc == null || loader == null || mod == null || version == null || source == null || source.isBlank()) {
						errors.add(rel(meta) + ": needs mc, loader, mod, version and source");
						continue;
					}
					String expected = mc + "-" + loader + "-" + mod + "-" + version.replaceAll("\\+.*", "").replace('-', '_');
					if (!d.getFileName().toString().equals(expected)) {
						errors.add(where + ": folder should be named " + expected + " (from _sample.json5)");
					}
					if (!rules.targets.containsKey(mc) || !rules.targets.get(mc).contains(loader)) {
						errors.add(where + ": " + mc + " " + loader + " isn't a CakeConfighub target");
					}
					out.add(new Sample(d.getFileName().toString(), mc, loader, mod, version, d, new TreeSet<>(Rules.strings(o.get("missing"))), "repo"));
					checkSampleFiles(d);
				}
			}
		}
		if (core != null) {
			Path coreSamples = core.resolve("core/src/test/resources/modconfigs");
			if (Files.isDirectory(coreSamples)) {
				try (Stream<Path> dirs = Files.list(coreSamples)) {
					for (Path d : dirs.filter(Files::isDirectory).sorted().toList()) {
						String[] p = d.getFileName().toString().split("-");
						String mod = String.join("-", java.util.Arrays.copyOfRange(p, 2, p.length - 1));
						out.add(new Sample(d.getFileName().toString(), p[0], p[1], mod, p[p.length - 1], d, Set.of(), "core"));
					}
				}
			}
		}
		return out;
	}

	private void checkSampleFiles(Path d) throws IOException {
		try (Stream<Path> files = Files.walk(d)) {
			for (Path f : files.filter(Files::isRegularFile).toList()) {
				String r = d.relativize(f).toString().replace('\\', '/');
				if (r.equals("_sample.json5")) {
					continue;
				}
				if (!FILE.matcher(r).matches()) {
					errors.add(rel(f) + ": sample files sit at their place in the game folder, under config/");
					continue;
				}
				if (Files.size(f) > 256 * 1024) {
					errors.add(rel(f) + ": over 256 KiB; strip lists the maps don't read");
				}
				String text = Files.readString(f, StandardCharsets.UTF_8);
				java.util.regex.Matcher pm = PERSONAL.matcher(text);
				if (pm.find()) {
					errors.add(rel(f) + ": looks personal or external near \"" + pm.group() + "\" (paths, addresses, UUIDs, URLs, shader/resource pack names)");
				}
				String name = f.getFileName().toString();
				// comment lines: '#' or '//' (a .cfg's '#' lines are layout); in EMI's .css '#' starts a section and comments are /* */
				Pattern comment = name.endsWith(".css") ? Pattern.compile("/\\*") : Pattern.compile("(?m)^\\s*(#|//)");
				if (comment.matcher(text).find() && !name.endsWith(".cfg")) {
					warnings.add(rel(f) + ": still has comment lines (strip them unless they are part of the layout)");
				}
			}
		}
	}

	// ---------------------------------------------------------------- run

	private void run() throws IOException {
		repoMaps = scanMaps(repo.resolve("maps"), "repo", false);
		if (core != null) {
			coreMaps = scanMaps(core, "core", true);
			if (coreMaps.isEmpty()) {
				errors.add(core + ": no CakeConfighub maps found under <mc>/<part>/src/main/resources/assets/cakeconfighub/configmaps/");
			}
		}
		for (MapFile m : repoMaps) {
			checkMapFile(m);
			for (MapFile c : coreMaps) {
				if (c.mc.equals(m.mc) && c.id.equals(m.id) && (c.part.equals(m.part) || c.part.equals("common") || m.part.equals("common"))) {
					errors.add(rel(m.path) + ": CakeConfighub already bundles a map with id " + m.id + " on " + m.mc + " (" + c.part
							+ "); pick another id (and shareAs) or change that map there");
				}
			}
		}

		List<Sample> samples = scanSamples();
		Set<Path> usedMaps = new LinkedHashSet<>();
		Map<String, Map<String, Set<String>>> idsPerNs = new TreeMap<>();  // namespace -> sample -> ids
		Map<String, Set<String>> mcsPerNs = new TreeMap<>();
		for (Sample s : samples) {
			if (s.origin.equals("repo")) {
				sampleCount++;
			}
			Map<String, String> originOf = new LinkedHashMap<>();
			Map<String, ConfigMap> maps = mapsFor(s.mc, s.loader, originOf);
			List<String> problems = new ArrayList<>();
			List<MapSettings.Spec> specs = MapSettings.specs(maps, id -> id.equals(s.mod), id -> s.version, problems);
			if (s.origin.equals("core") && specs.stream().noneMatch(x -> "repo".equals(originOf.get(x.mapId())))) {
				// a CakeConfighub sample our maps don't touch: only its ids count for the meeting check below
				recordIds(s, specs, idsPerNs, mcsPerNs);
				continue;
			}
			problems.forEach(p -> errors.add(s.folder + ": " + p));
			// gameplay options are never shared (no spec), but the hub still reads them: check them against the sample too
			int gameplayReads = 0;
			for (Map.Entry<String, ConfigMap> e : maps.entrySet()) {
				ConfigMap map = e.getValue();
				if (!"repo".equals(originOf.get(e.getKey())) || map.loadedId(id -> id.equals(s.mod)) == null || !map.versions.contains(s.version)) {
					continue;
				}
				for (ConfigMap.Option o : map.options()) {
					if (!o.share.gameplay()) {
						continue;
					}
					gameplayReads++;
					for (MapFile m : repoMaps) {
						if (m.id.equals(e.getKey()) && m.mc.equals(s.mc) && (m.part.equals("common") || m.part.equals(s.loader))) {
							usedMaps.add(m.path);
						}
					}
					ConfigFile f = ConfigFile.open(map, s.dir);
					if (!f.usable()) {
						errors.add(s.folder + ": " + map.file + ": " + f.problem);
						break;
					}
					optionReads++;
					String gid = e.getKey() + ":" + o.key;
					if (!s.missing.contains(gid) && f.read(o) == null && !keyCombo(s, gid, o, f)) {
						errors.add(s.folder + ": gameplay option " + gid + " has no value in the sample (wrong key, a value outside"
								+ " \"values\", or the mod version lacks it: then add it to \"missing\" in _sample.json5)");
					}
				}
			}
			if (specs.isEmpty() && gameplayReads == 0) {
				errors.add(s.folder + ": no map covers " + s.mod + " " + s.version + " on " + s.mc + " " + s.loader);
				continue;
			}
			for (MapSettings.Spec spec : specs) {
				if ("repo".equals(originOf.get(spec.mapId()))) {
					for (MapFile m : repoMaps) {
						if (m.id.equals(spec.mapId()) && m.mc.equals(s.mc) && (m.part.equals("common") || m.part.equals(s.loader))) {
							usedMaps.add(m.path);
						}
					}
				}
				ConfigFile f = ConfigFile.open(spec.map(), s.dir);
				if (!f.usable()) {
					errors.add(s.folder + ": " + spec.map().file + ": " + f.problem);
					continue;
				}
				optionReads++;
				Object v = f.read(spec.option());
				if (s.missing.contains(spec.id())) {
					continue;
				}
				if (v == null && keyCombo(s, spec.id(), spec.option(), f)) {
					// a hotkey CakeConfighub can't share: it stays the player's own (nothing to convert)
				} else if (v == null) {
					errors.add(s.folder + ": " + spec.id() + " (" + spec.mapId() + " / " + spec.option().key + ") has no value in the sample"
							+ " (wrong key, a value outside \"values\", or the mod version lacks it: then add it to \"missing\" in _sample.json5)");
				} else if (Convert.toShared(spec.option(), v) == null) {
					errors.add(s.folder + ": " + spec.id() + " doesn't convert to a shared value");
				} else if (Convert.toShared(spec.option(), v).type() == Value.Type.KEYS) {
					keyLists++;
				}
				checkRules(s.folder, spec);
			}
			for (MapSettings.Spec spec : specs) {
				if (CrossMod.isCrossMod(spec.id())) {
					ConfigMap.Option o = spec.option();
					String shape = o.kind.name().toLowerCase(Locale.ROOT) + (o.share.device() ? ", device-only" : ", shared")
							+ (o.share.gameplay() ? ", gameplay" : "");
					crossShapes.computeIfAbsent(spec.id(), k -> new TreeMap<>()).computeIfAbsent(shape, k -> new TreeSet<>())
							.add(spec.modId() + " (" + spec.mapId() + ")");
				}
			}
			recordIds(s, specs, idsPerNs, mcsPerNs);
		}
		for (MapFile m : repoMaps) {
			if (!usedMaps.contains(m.path)) {
				errors.add(rel(m.path) + ": no sample exercises this map (add samples/<mc>-<loader>-<mod>-<version>/ with a real config file)");
			}
		}
		for (Map.Entry<String, Map<String, Set<String>>> e : namespacesPerMod.entrySet()) {
			if (e.getValue().size() > 1) {
				errors.add("mod " + e.getKey() + ": its maps give different setting namespaces " + e.getValue()
						+ "; one mod = one namespace on every version and loader (use shareAs)");
			}
		}
		Set<String> repoNamespaces = new TreeSet<>();
		for (MapFile m : repoMaps) {
			repoNamespaces.add(namespaceOf(m));
		}
		repoNamespaces.addAll(crossNamespaces);  // a cross-mod id meets across the group's members
		for (Map.Entry<String, Map<String, Set<String>>> c : crossShapes.entrySet()) {
			if (c.getValue().size() > 1) {
				errors.add(c.getKey() + ": the member mods share it differently " + c.getValue()
						+ "; a cross-mod id needs the same type and the same device-only/gameplay choice in every member's map");
			}
		}
		for (Map.Entry<String, Map<String, Set<String>>> ns : idsPerNs.entrySet()) {
			if (!repoNamespaces.contains(ns.getKey())) {
				continue;
			}
			Map<String, Integer> seen = new TreeMap<>();
			ns.getValue().values().forEach(ids -> ids.forEach(id -> seen.merge(id, 1, Integer::sum)));
			if (ns.getValue().size() > 1) {
				for (Map.Entry<String, Integer> id : seen.entrySet()) {
					if (id.getValue() < 2 && !rules.singleIds.contains(id.getKey())) {
						errors.add(id.getKey() + " meets no other sample of " + ns.getKey() + " (a typo in a key or shareId? else list it in singleIds)");
					}
				}
			}
			if (mcsPerNs.get(ns.getKey()).size() < 2) {
				warnings.add(ns.getKey() + ": samples on one Minecraft version only " + mcsPerNs.get(ns.getKey()) + " (ids meet across loaders/mod versions only)");
			}
		}
		for (String single : rules.singleIds) {
			String ns = single.substring(0, single.indexOf(':'));
			Map<String, Set<String>> per = idsPerNs.get(ns);
			if (per == null || per.values().stream().noneMatch(ids -> ids.contains(single))) {
				warnings.add("singleIds lists " + single + ", which no sample gives any more");
			}
		}
	}

	private String namespaceOf(MapFile m) {
		try {
			ConfigMap.Read r = ConfigMap.read(Json5.parse(Files.readString(m.path, StandardCharsets.UTF_8), m.id), m.id);
			return r.map() != null && r.map().shareAs != null ? r.map().shareAs : m.id;
		} catch (IOException | Json5Exception e) {
			return m.id;
		}
	}

	private void recordIds(Sample s, List<MapSettings.Spec> specs, Map<String, Map<String, Set<String>>> idsPerNs, Map<String, Set<String>> mcsPerNs) {
		for (MapSettings.Spec spec : specs) {
			String ns = spec.id().substring(0, spec.id().indexOf(':'));
			idsPerNs.computeIfAbsent(ns, k -> new TreeMap<>()).computeIfAbsent(s.folder, k -> new TreeSet<>()).add(spec.id());
			mcsPerNs.computeIfAbsent(ns, k -> new TreeSet<>()).add(s.mc);
		}
	}

	private static String crossGroups() {
		List<String> out = new ArrayList<>();
		for (CrossMod.Group g : CrossMod.GROUPS) {
			out.add(g.namespace() + " = " + g.members());
		}
		return String.join("; ", out);
	}

	private void checkRules(String sample, MapSettings.Spec spec) {
		String id = spec.id();
		if (Rules.any(rules.neverShared, id)) {
			errors.add(sample + ": " + id + " must never be shared (instance state, or a value that means nothing on another PC)");
		}
		if (Rules.any(rules.deviceOnly, id) && !spec.option().share.device()) {
			errors.add(sample + ": " + id + " must be device-only (video/performance/hardware setting)");
		}
		if (Rules.any(rules.notDevice, id) && spec.option().share.device()) {
			errors.add(sample + ": " + id + " is a preference: it must not be device-only");
		}
	}

	// ---------------------------------------------------------------- helpers

	private static String str(JValue.JObject o, String k) {
		return o.get(k) instanceof JValue.JString s ? s.value : null;
	}

	/** Map text without // and block comments (comments may name sites, like the mod's source). */
	private static String stripComments(String text) {
		return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
	}

	private String rel(Path p) {
		Path a = p.toAbsolutePath().normalize();
		if (a.startsWith(repo)) {
			return repo.relativize(a).toString().replace('\\', '/');
		}
		return a.toString().replace('\\', '/');
	}
}
