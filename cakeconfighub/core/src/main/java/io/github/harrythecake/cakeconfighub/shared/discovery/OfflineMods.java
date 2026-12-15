package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.configmap.VersionRange;
import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * First-profile import, M6: which mods a game folder that isn't running has, and the config maps it carries, read from
 * the jars' metadata only: no class is loaded, nothing is written. What the loaders would report there:
 * <ul>
 *   <li>Fabric {@code fabric.mod.json} (id, version, {@code provides}), Quilt {@code quilt.mod.json}, Forge
 *       {@code META-INF/mods.toml} and NeoForge {@code META-INF/neoforge.mods.toml} ({@code [[mods]]} modId and version;
 *       {@code ${file.jarVersion}} = the manifest's Implementation-Version).</li>
 *   <li>Jars inside jars that the jar declares, as the loaders load them (Fabric/Quilt {@code jars}, Forge/NeoForge
 *       {@code META-INF/jarjar/metadata.json}): Fabric API's modules, Amecs's parts. An undeclared one (a multi-loader
 *       jar's Forge copy) isn't loaded, so it isn't read. A jar in the mods folder wins over a bundled copy.</li>
 *   <li>Maps a mod ships for itself ({@code assets/<ns>/configmaps/*.json5}, not CakeConfighub's own: its bundled maps
 *       may predate shared settings) and the pack's {@code config/cakeconfighub/configmaps/}.</li>
 * </ul>
 * {@code .jar.disabled} (Prism) and other files are skipped. Every read has a cap; going past one sets {@code incomplete}.
 */
public final class OfflineMods {
	static final int MAX_JARS = 2048;
	/** Fabric has no limit; real packs go 4 deep (a mod bundling a library bundling its parts). */
	static final int MAX_DEPTH = 6;
	/** A jar two or more levels down is read into memory: at most this, and {@link #NESTED_BUDGET} in all. */
	static final long MAX_NESTED = 32L * 1024 * 1024;
	static final long NESTED_BUDGET = 512L * 1024 * 1024;
	static final int MAX_METADATA = 256 * 1024;
	/** A signed jar's manifest lists every file: only {@code ${file.jarVersion}} needs it. */
	static final int MAX_MANIFEST = 4 * 1024 * 1024;
	static final int MAX_MAPS = 512;
	private static final String JARJAR = "META-INF/jarjar/metadata.json";
	private static final Pattern MAP_ENTRY = Pattern.compile("assets/([a-z0-9_.-]+)/configmaps/([^/]+)\\.json5");
	private static final Pattern TOML_KEY = Pattern.compile("^\\s*(modId|version)\\s*=\\s*(\"([^\"\\\\]*)\"|'([^']*)')\\s*(#.*)?$");

	/** The loader whose metadata more than half the jars carry (for the preview only; maps match mod ids). */
	public enum Loader { UNKNOWN, FABRIC, QUILT, FORGE, NEOFORGE }

	/**
	 * {@code mods}: mod id → version (null = none given; the newest of several copies). {@code found}: whether there is a mods
	 * folder at all. {@code maps}: map sources from the folder, in the order they replace the game's own.
	 */
	public record Scan(boolean found, Map<String, String> mods, Loader loader, int jars, List<ConfigMaps.Source> maps,
			boolean incomplete, List<String> problems) {
		public boolean has(String... ids) {
			for (String id : ids) {
				if (mods.containsKey(id)) {
					return true;
				}
			}
			return false;
		}
	}

	private final Map<String, String> mods = new LinkedHashMap<>();
	private final java.util.Set<String> topIds = new java.util.HashSet<>();
	private final Map<Loader, Integer> loaders = new EnumMap<>(Loader.class);
	private final Map<String, ConfigMaps.Source> jarMaps = new TreeMap<>();
	private final List<String> problems = new ArrayList<>();
	private long nestedBudget = NESTED_BUDGET;
	private boolean incomplete;

	private OfflineMods() {
	}

	/** A cap was reached or something couldn't be read: the scan is incomplete, and why goes to the problems. */
	private void cut(String why) {
		incomplete = true;
		if (problems.size() < 32) {
			problems.add(why);
		}
	}

	/** Run on the discovery worker. */
	public static Scan scan(Path game) {
		return scan(game, Progress.none());
	}

	/** With a progress line: one step per jar; cancelled = the scan stops (incomplete). */
	public static Scan scan(Path game, Progress progress) {
		OfflineMods s = new OfflineMods();
		Path folder = game.resolve("mods");
		if (!LauncherDiscovery.safeDirectory(game) || !GameDirectory.directory(folder)) {
			return new Scan(false, Map.of(), Loader.UNKNOWN, 0, s.configMaps(game), false, List.of());
		}
		int jars = 0;
		List<Path> files = new ArrayList<>();
		try (DirectoryStream<Path> dir = Files.newDirectoryStream(folder)) {
			for (Path p : dir) {
				if (files.size() >= MAX_JARS) {
					s.cut("more than " + MAX_JARS + " jars");
					break;
				}
				if (p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
					files.add(p);
				}
			}
		} catch (IOException | SecurityException | java.nio.file.DirectoryIteratorException e) {
			s.cut("mods folder: not fully listed");
		}
		files.sort(null);
		progress.total(files.size());
		for (Path jar : files) {
			if (progress.cancelled()) {
				s.cut("cancelled");
				break;
			}
			if (s.top(jar)) {
				jars++;
			}
			progress.step();
		}
		List<ConfigMaps.Source> maps = new ArrayList<>(s.jarMaps.values());
		maps.addAll(s.configMaps(game));
		// more than half the jars: one Fabric library in a 1.7.10 pack doesn't make it a Fabric pack
		int all = jars;
		Loader loader = s.loaders.entrySet().stream().filter(e -> e.getValue() * 2 > all).map(Map.Entry::getKey).findFirst()
				.orElse(Loader.UNKNOWN);
		return new Scan(true, java.util.Collections.unmodifiableMap(new LinkedHashMap<>(s.mods)),  // versions may be null
				 loader, jars, List.copyOf(maps), s.incomplete, List.copyOf(s.problems));
	}

	/** One jar in the mods folder: its metadata, then the jars it declares. False when it isn't a readable jar. */
	private boolean top(Path jar) {
		try {
			BasicFileAttributes a = Files.readAttributes(jar, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			if (!a.isRegularFile()) {
				return false;
			}
		} catch (IOException | SecurityException e) {
			cut(jar.getFileName() + ": not readable");
			return false;
		}
		try (JarFile zip = new JarFile(jar.toFile(), false)) {  // no signature checks: nothing is run
			Map<String, byte[]> meta = new LinkedHashMap<>();
			var entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry e = entries.nextElement();
				String name = e.getName();
				if (isMetadata(name)) {
					meta.put(name, read(zip.getInputStream(e)));
				} else {
					Matcher m = MAP_ENTRY.matcher(name);
					if (m.matches() && !m.group(1).equals("cakeconfighub")) {
						if (jarMaps.size() >= MAX_MAPS) {
							cut("more than " + MAX_MAPS + " maps");
						} else {
							byte[] text = read(zip.getInputStream(e));
							if (text != null) {
								// sorted by namespace then name, as the game sorts mods' map folders
								jarMaps.put(m.group(1) + "/" + m.group(2), new ConfigMaps.Source(m.group(2),
										jar.getFileName() + "!" + name, new String(text, StandardCharsets.UTF_8)));
							}
						}
					}
				}
			}
			Info info = metadata(meta, () -> {
				try {
					return zip.getManifest();
				} catch (IOException e) {
					return null;
				}
			}, true);
			if (info.loader() != Loader.UNKNOWN) {
				loaders.merge(info.loader(), 1, Integer::sum);
			}
			for (String name : info.nested()) {
				ZipEntry e = zip.getEntry(name);
				if (e == null) {
					continue;  // declared but not there: the loader skips it too
				}
				// read straight from the file, twice at most: no copy in memory, whatever its size
				nested(() -> zip.getInputStream(e), 1);
			}
			return true;
		} catch (IOException | RuntimeException e) {
			// not a zip, or a broken one: the loader wouldn't load it either
			problems.add(jar.getFileName() + ": " + e.getClass().getSimpleName());
			return false;
		}
	}

	/** Opens a jar inside a jar again (from the outer file, or from memory). */
	private interface Source {
		InputStream open() throws IOException;
	}

	/** A jar inside a jar: its metadata in one pass, the jars it declares in a second (those are read into memory). */
	private void nested(Source bytes, int depth) {
		Map<String, byte[]> meta = new LinkedHashMap<>();
		byte[][] manifest = {null};
		if (!stream(bytes, (name, in) -> {
			if (isMetadata(name)) {
				meta.put(name, read(in));
			} else if (name.equals("META-INF/MANIFEST.MF")) {
				byte[] b = in.readNBytes(MAX_MANIFEST + 1);
				manifest[0] = b.length > MAX_MANIFEST ? null : b;  // too big: only a ${file.jarVersion} misses it
			}
		})) {
			return;
		}
		Info info = metadata(meta, () -> {
			try {
				return manifest[0] == null ? null : new Manifest(new ByteArrayInputStream(manifest[0]));
			} catch (IOException e) {
				return null;
			}
		}, false);
		if (info.nested().isEmpty()) {
			return;
		}
		if (depth >= MAX_DEPTH) {
			cut("a jar inside a jar " + (depth + 1) + " deep: more than " + MAX_DEPTH);
			return;
		}
		List<byte[]> inner = new ArrayList<>();
		stream(bytes, (name, in) -> {
			if (info.nested().contains(name)) {
				if (nestedBudget <= 0) {
					cut("nested jars over " + (NESTED_BUDGET >> 20) + " MiB in all");
				} else {
					byte[] b = readNested(in);
					if (b != null) {
						inner.add(b);
					}
				}
			}
		});
		for (byte[] b : inner) {
			nested(() -> new ByteArrayInputStream(b), depth + 1);
		}
	}

	private interface EntryReader {
		void entry(String name, InputStream in) throws IOException;
	}

	private boolean stream(Source bytes, EntryReader reader) {
		try (ZipInputStream in = new ZipInputStream(bytes.open())) {
			ZipEntry e;
			while ((e = in.getNextEntry()) != null) {
				reader.entry(e.getName(), in);
			}
			return true;
		} catch (IOException | RuntimeException e) {
			cut("a jar inside a jar: not a readable zip");
			return false;
		}
	}

	private static boolean isMetadata(String name) {
		return name.equals("fabric.mod.json") || name.equals("quilt.mod.json") || name.equals("META-INF/mods.toml")
				|| name.equals("META-INF/neoforge.mods.toml") || name.equals(JARJAR);
	}

	/** What a jar's metadata says: its loader (top-level jars only) and the jars inside it that the loader loads. */
	private record Info(Loader loader, List<String> nested) {
	}

	/** Adds the mods a jar's metadata names. */
	private Info metadata(Map<String, byte[]> meta, java.util.function.Supplier<Manifest> manifest, boolean top) {
		Loader loader = Loader.UNKNOWN;
		List<String> nested = new ArrayList<>();
		for (Map.Entry<String, byte[]> e : meta.entrySet()) {
			if (e.getValue() == null) {
				cut(e.getKey() + ": over " + (MAX_METADATA >> 10) + " KiB");
				continue;
			}
			String text = new String(e.getValue(), StandardCharsets.UTF_8);
			try {
				switch (e.getKey()) {
					case "fabric.mod.json" -> {
						if (json(text, e.getKey(), null, top, nested)) {
							loader = Loader.FABRIC;
						}
					}
					case "quilt.mod.json" -> {
						if (json(text, e.getKey(), "quilt_loader", top, nested)) {
							loader = loader == Loader.UNKNOWN ? Loader.QUILT : loader;
						}
					}
					case JARJAR -> jarJar(text, nested);
					default -> {
						if (toml(text, manifest, top)) {
							boolean neo = e.getKey().startsWith("META-INF/neoforge") || text.contains("\"neoforge\"");
							loader = neo ? Loader.NEOFORGE : Loader.FORGE;
						}
					}
				}
			} catch (RuntimeException bad) {  // Json5Exception too
				problems.add(e.getKey() + ": not readable");
			}
		}
		return new Info(top ? loader : Loader.UNKNOWN, nested);
	}

	/** Fabric's {@code jars: [{ file }]} and Quilt's {@code jars: ["path"]}: only these are loaded from inside a jar. */
	private boolean json(String text, String file, String section, boolean top, List<String> nested) {
		JValue root = Json5.parse(lenient(text), file);
		if (section != null && root instanceof JValue.JObject o) {
			root = o.get(section);
		}
		if (!(root instanceof JValue.JObject o) || !(o.get("id") instanceof JValue.JString id) || !validId(id.value)) {
			return false;
		}
		String version = o.get("version") instanceof JValue.JString v ? v.value : null;
		add(id.value, version, top);
		if (o.get("provides") instanceof JValue.JArray provides) {
			for (JValue p : provides.list) {
				String alias = p instanceof JValue.JString s ? s.value
						: p instanceof JValue.JObject po && po.get("id") instanceof JValue.JString s ? s.value : null;
				if (validId(alias)) {
					add(alias, version, top);
				}
			}
		}
		if (o.get("jars") instanceof JValue.JArray jars) {
			for (JValue j : jars.list) {
				String path = j instanceof JValue.JString s ? s.value
						: j instanceof JValue.JObject jo && jo.get("file") instanceof JValue.JString s ? s.value : null;
				addNested(path, nested);
			}
		}
		return true;
	}

	/** Forge/NeoForge's {@code META-INF/jarjar/metadata.json}: {@code jars: [{ path }]}. */
	private static void jarJar(String text, List<String> nested) {
		if (Json5.parse(lenient(text), JARJAR) instanceof JValue.JObject o && o.get("jars") instanceof JValue.JArray jars) {
			for (JValue j : jars.list) {
				if (j instanceof JValue.JObject jo && jo.get("path") instanceof JValue.JString s) {
					addNested(s.value, nested);
				}
			}
		}
	}

	private static void addNested(String path, List<String> nested) {
		if (path != null && path.endsWith(".jar") && path.length() <= 256 && !path.contains("..") && !path.startsWith("/")
				&& !nested.contains(path)) {
			nested.add(path);
		}
	}

	/**
	 * Fabric reads its metadata with a lenient JSON reader: a line break or tab inside a string (a long description)
	 * is accepted there, so it is escaped here before the strict reader sees it.
	 */
	static String lenient(String text) {
		StringBuilder out = new StringBuilder(text.length());
		boolean inString = false;
		boolean escaped = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (inString) {
				if (escaped) {
					escaped = false;
				} else if (c == '\\') {
					escaped = true;
				} else if (c == '"') {
					inString = false;
				} else if (c < 0x20) {
					out.append(String.format("\\u%04x", (int) c));
					continue;
				}
			} else if (c == '"') {
				inString = true;
			}
			out.append(c);
		}
		return out.toString();
	}

	/** {@code [[mods]]} tables: modId and version, each a one-line string (what every mods.toml seen uses). */
	private boolean toml(String text, java.util.function.Supplier<Manifest> manifest, boolean top) {
		boolean any = false;
		boolean inMods = false;
		String id = null;
		String version = null;
		for (String raw : (text + "\n[end]").split("\r?\n")) {
			String line = raw.strip();
			if (line.startsWith("[")) {
				if (inMods && validId(id)) {
					add(id, jarVersion(version, manifest), top);
					any = true;
				}
				inMods = line.replaceFirst("#.*$", "").replace(" ", "").equals("[[mods]]");  // "[[mods]] #mandatory" (the MDK's)
				id = null;
				version = null;
				continue;
			}
			Matcher m = TOML_KEY.matcher(line);
			if (inMods && m.matches()) {
				String value = m.group(3) != null ? m.group(3) : m.group(4);
				if (m.group(1).equals("modId")) {
					id = value;
				} else {
					version = value;
				}
			}
		}
		return any;
	}

	private static String jarVersion(String version, java.util.function.Supplier<Manifest> manifest) {
		if (version == null || !version.equals("${file.jarVersion}")) {
			return version;
		}
		Manifest m = manifest.get();
		return m == null ? null : m.getMainAttributes().getValue("Implementation-Version");  // null: the map can't match it
	}

	private static boolean validId(String id) {
		return id != null && id.matches("[a-z][a-z0-9_.-]{0,63}");
	}

	/**
	 * Several copies of one mod id: a jar in the mods folder wins over copies bundled inside other jars (the bundled
	 * one is often for another Minecraft version, which the loaders reject); among bundled copies the newest.
	 */
	private void add(String id, String version, boolean top) {
		boolean thereTop = topIds.contains(id);
		String there = mods.get(id);
		boolean replace = !mods.containsKey(id) || top && !thereTop
				|| top == thereTop && version != null && (there == null || VersionRange.compare(version, there) > 0);
		if (replace) {
			mods.put(id, version);
		}
		if (top) {
			topIds.add(id);
		}
	}

	/** The pack's maps ({@code config/cakeconfighub/configmaps/*.json5}), each capped, no link followed. */
	private List<ConfigMaps.Source> configMaps(Path game) {
		List<ConfigMaps.Source> out = new ArrayList<>();
		Path folder = game.resolve("config").resolve("cakeconfighub").resolve("configmaps");
		if (!GameDirectory.directory(folder)) {
			return out;
		}
		List<Path> files = new ArrayList<>();
		if (!InstanceDiscovery.visit(folder, MAX_MAPS, files::add)) {
			cut("config/cakeconfighub/configmaps: not fully listed");
		}
		files.sort(null);
		for (Path f : files) {
			String name = f.getFileName().toString();
			if (!name.endsWith(".json5")) {
				continue;
			}
			try {
				BasicFileAttributes a = Files.readAttributes(f, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
				if (!a.isRegularFile() || a.size() > MAX_METADATA) {
					cut("config/cakeconfighub/configmaps/" + name + ": a link, a folder or over " + (MAX_METADATA >> 10) + " KiB");
					continue;
				}
				out.add(new ConfigMaps.Source(name.substring(0, name.length() - ".json5".length()),
						"config/cakeconfighub/configmaps/" + name, Files.readString(f, StandardCharsets.UTF_8)));
			} catch (IOException | SecurityException e) {
				cut("config/cakeconfighub/configmaps/" + name + ": not readable");
			}
		}
		return out;
	}

	/** An entry of at most {@link #MAX_METADATA} bytes; null (and incomplete) for a bigger one. */
	private byte[] read(InputStream in) throws IOException {
		byte[] b = in.readNBytes(MAX_METADATA + 1);
		if (b.length > MAX_METADATA) {
			cut("an entry over " + (MAX_METADATA >> 10) + " KiB");
			return null;
		}
		return b;
	}

	private byte[] readNested(InputStream in) throws IOException {
		byte[] b = in.readNBytes((int) Math.min(MAX_NESTED, nestedBudget) + 1);
		if (b.length > Math.min(MAX_NESTED, nestedBudget)) {
			cut("a jar inside a jar over " + (MAX_NESTED >> 20) + " MiB");
			return null;
		}
		nestedBudget -= b.length;
		return b;
	}
}
