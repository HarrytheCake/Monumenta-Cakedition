package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The player's own tracks (design Q5): every {@code .ogg} in {@code <game>/cakesound/music/} becomes the track
 * {@code cakesound:local/<name>} (lower case, other characters as _; a clash gets _2, _3 …).
 */
public final class LocalTracks {
	public static final String NAMESPACE = "cakesound";
	public static final String PREFIX = "local/";

	private final Map<String, Path> files = new LinkedHashMap<>();

	public static LocalTracks scan(Path folder) {
		LocalTracks t = new LocalTracks();
		if (!Files.isDirectory(folder)) {
			return t;
		}
		List<Path> found = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
			for (Path p : stream) {
				if (Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg")) {
					found.add(p);
				}
			}
		} catch (IOException e) {
			CakeSoundMod.LOG.warn("CakeSound: could not list {}: {}", folder, e.toString());
		}
		found.sort(null);
		for (Path p : found) {
			String base = safeName(p.getFileName().toString());
			String name = base;
			for (int n = 2; t.files.containsKey(NAMESPACE + ":" + PREFIX + name); n++) {
				name = base + "_" + n;
			}
			t.files.put(NAMESPACE + ":" + PREFIX + name, p);
		}
		return t;
	}

	/** "My Song (live).ogg" → "my_song__live_". */
	public static String safeName(String fileName) {
		String n = fileName.toLowerCase(Locale.ROOT);
		if (n.endsWith(".ogg")) {
			n = n.substring(0, n.length() - 4);
		}
		n = n.replaceAll("[^a-z0-9._-]", "_");
		return n.isEmpty() ? "track" : n;
	}

	public static boolean isLocal(String trackId) {
		return trackId != null && trackId.startsWith(NAMESPACE + ":" + PREFIX);
	}

	public Map<String, Path> all() {
		return files;
	}

	public Path file(String trackId) {
		return files.get(trackId);
	}

	/** The file for a sound path the sound engine asks for ("cakesound:sounds/local/x.ogg"), or null. */
	public Path fileForSoundPath(String namespace, String path) {
		if (!NAMESPACE.equals(namespace) || !path.startsWith("sounds/" + PREFIX) || !path.endsWith(".ogg")) {
			return null;
		}
		String name = path.substring("sounds/".length(), path.length() - 4);
		return files.get(NAMESPACE + ":" + name);
	}

	/** The title shown for an own track: its file name without .ogg. */
	public String title(String trackId) {
		Path p = files.get(trackId);
		if (p == null) {
			return trackId;
		}
		String n = p.getFileName().toString();
		return n.toLowerCase(Locale.ROOT).endsWith(".ogg") ? n.substring(0, n.length() - 4) : n;
	}
}
