package io.github.harrythecake.cakeui.model;

import io.github.harrythecake.cakeui.json.JValue;
import io.github.harrythecake.cakeui.json.Json5;
import io.github.harrythecake.cakeui.json.Json5Exception;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * What the settings screen's layout list shows about one layout folder: its name, description and author
 * (optional keys of its window.json5, plain text or one text per language), its {@code preview.png} and,
 * when it can't be a layout, why. Read without loading the layout, so listing stays cheap.
 *
 * @param path    what goes into the config's layoutPath ("cakeseries/cakeui/layouts/window_x", or the configured path as written)
 * @param folder  the folder on disk
 * @param name    the layout's own name, else the folder's name
 * @param description one line or two, "" when the layout has none
 * @param author  "" when the layout names none
 * @param preview the folder's preview.png, or null when it has none
 * @param problem null when the folder looks like a layout; else why not, one of {@link #NOT_FOUND}, {@link #NO_WINDOW},
 *                {@link #UNREADABLE}, {@link #NEWER} (the list shows it translated: cakeui.config.layouts.problem.&lt;code&gt;)
 * @param detail  the English detail of a problem (the parser's message, the format number), "" for none
 */
public record LayoutInfo(String path, Path folder, String name, String description, String author, Path preview, String problem, String detail) {
	public static final String NOT_FOUND = "notFound";
	public static final String NO_WINDOW = "noWindow";
	public static final String UNREADABLE = "unreadable";
	public static final String NEWER = "newer";
	/** The picture the list shows for a layout, at the root of its folder. */
	public static final String PREVIEW = "preview.png";
	/** window.json5 keys that only describe the layout (the list reads them; the layout itself ignores them). */
	public static final List<String> KEYS = List.of("name", "description", "author");
	/** Where layouts live, relative to the game folder (what the list scans). */
	public static final String LAYOUTS = "cakeseries/cakeui/layouts";

	/**
	 * {@code <game>/cakeseries/cakeui} (Cakedition ADR 0026; {@code <game>/cakeui} before 0.5.1, moved in once by
	 * {@link io.github.harrythecake.cakeui.CakeSeriesDir}; if the move must wait, the old folder).
	 */
	public static Path uiFolder(Path gameDir) {
		return io.github.harrythecake.cakeui.CakeSeriesDir.of(gameDir, "cakeui", org.slf4j.LoggerFactory.getLogger("CakeUI")::info);
	}

	/** The layouts folder: {@code uiFolder(gameDir)/layouts}. */
	public static Path layoutsFolder(Path gameDir) {
		return uiFolder(gameDir).resolve("layouts");
	}

	/** Sorted by name (ignoring case), then by path. */
	public static final Comparator<LayoutInfo> ORDER = Comparator.comparing((LayoutInfo i) -> i.name().toLowerCase(Locale.ROOT))
			.thenComparing(LayoutInfo::path);

	/** Reads one folder; {@code lang} picks the text of a per-language name or description ("zh_cn"). */
	public static LayoutInfo read(Path folder, String path, String lang) {
		String folderName = folder.getFileName() == null ? path : folder.getFileName().toString();
		Path preview = folder.resolve(PREVIEW);
		Path previewOrNull = Files.isRegularFile(preview) ? preview : null;
		if (!Files.isDirectory(folder)) {
			return new LayoutInfo(path, folder, folderName, "", "", null, NOT_FOUND, "");
		}
		Path window = folder.resolve("window.json5");
		if (!Files.isRegularFile(window)) {
			return new LayoutInfo(path, folder, folderName, "", "", previewOrNull, NO_WINDOW, "");
		}
		JValue v;
		try {
			v = Json5.parse(Files.readString(window, StandardCharsets.UTF_8), "window.json5");
		} catch (Json5Exception e) {
			return new LayoutInfo(path, folder, folderName, "", "", previewOrNull, UNREADABLE, "line " + e.line + ": " + e.problem);
		} catch (IOException | RuntimeException e) {
			return new LayoutInfo(path, folder, folderName, "", "", previewOrNull, UNREADABLE, String.valueOf(e.getMessage()));
		}
		if (!(v instanceof JValue.JObject o)) {
			return new LayoutInfo(path, folder, folderName, "", "", previewOrNull, UNREADABLE, "not an object { … }");
		}
		String name = text(o.get("name"), lang).strip();
		String description = text(o.get("description"), lang).strip();
		String author = text(o.get("author"), lang).strip();
		String problem = null;
		String detail = "";
		if (o.get("format") instanceof JValue.JNumber n && n.value > Layout.FORMAT) {
			problem = NEWER;
			detail = String.valueOf((int) n.value);
		}
		return new LayoutInfo(path, folder, name.isEmpty() ? folderName : name, description, author, previewOrNull, problem, detail);
	}

	/**
	 * Every folder in {@code <gameDir>/cakeseries/cakeui/layouts/} (dot folders skipped), plus the configured layout
	 * {@code current} when it lives elsewhere; sorted by {@link #ORDER}. Never throws: a missing folder lists nothing.
	 */
	public static List<LayoutInfo> list(Path gameDir, String current, String lang) {
		List<LayoutInfo> out = new ArrayList<>();
		Path dir = layoutsFolder(gameDir);
		try (Stream<Path> entries = Files.list(dir)) {
			for (Path p : entries.toList()) {
				String n = p.getFileName().toString();
				if (Files.isDirectory(p) && !n.startsWith(".")) {
					out.add(read(p, LAYOUTS + "/" + n, lang));
				}
			}
		} catch (IOException | RuntimeException e) {
			// no layouts folder yet
		}
		if (current != null && !current.isBlank()) {
			Path folder = resolve(gameDir, current);
			if (out.stream().noneMatch(i -> i.folder().normalize().equals(folder))) {
				out.add(read(folder, current, lang));
			}
		}
		out.sort(ORDER);
		return out;
	}

	/**
	 * A layoutPath as a folder: relative paths start at the game folder, except that {@code cakeseries/cakeui/…} and
	 * the old {@code cakeui/…} (configs from before 0.5.1) both mean {@link #uiFolder}, wherever it really is.
	 */
	public static Path resolve(Path gameDir, String layoutPath) {
		Path p = Path.of(layoutPath.strip().replace('\\', '/')).normalize();
		if (p.isAbsolute()) {
			return p;
		}
		String s = p.toString().replace('\\', '/');
		for (String prefix : new String[] {"cakeseries/cakeui/", "cakeui/"}) {
			if (s.startsWith(prefix)) {
				return uiFolder(gameDir).resolve(s.substring(prefix.length())).normalize();
			}
		}
		return gameDir.resolve(p).normalize();
	}

	/** True when {@code info} is the layout the config's {@code layoutPath} names. */
	public static boolean isCurrent(LayoutInfo info, Path gameDir, String layoutPath) {
		return layoutPath != null && !layoutPath.isBlank() && info.folder().normalize().equals(resolve(gameDir, layoutPath));
	}

	/**
	 * A describing text: a string, or one string per language ({ en_us: "…", zh_cn: "…" }), from which the
	 * language asked for is taken, else en_us, else the first. Anything else is "".
	 */
	public static String text(JValue v, String lang) {
		if (v instanceof JValue.JString s) {
			return s.value;
		}
		if (v instanceof JValue.JObject o) {
			String l = lang == null ? "" : lang.toLowerCase(Locale.ROOT);
			if (o.get(l) instanceof JValue.JString s) {
				return s.value;
			}
			if (o.get("en_us") instanceof JValue.JString s) {
				return s.value;
			}
			for (JValue each : o.map.values()) {
				if (each instanceof JValue.JString s) {
					return s.value;
				}
			}
		}
		return "";
	}

	/** Whether a describing key's value has the right shape (text, or an object of texts by language). */
	public static boolean validText(JValue v) {
		if (v instanceof JValue.JString) {
			return true;
		}
		if (v instanceof JValue.JObject o && !o.map.isEmpty()) {
			return o.map.values().stream().allMatch(e -> e instanceof JValue.JString);
		}
		return false;
	}
}
