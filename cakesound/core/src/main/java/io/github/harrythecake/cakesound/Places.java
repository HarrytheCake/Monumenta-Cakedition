package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code <game>/cakesound/<server>/places.json}: one server's place rules, its "everywhere else" rule, the pin, and the
 * places seen there (so the Places tab can list them).
 */
public final class Places {
	public static final String EVERYWHERE_ELSE = "*";

	public Map<String, PlaceRule> rules = new LinkedHashMap<>();
	public PlaceRule otherwise = new PlaceRule();
	/** The playlist pinned on this server (null = none). */
	public String pin;
	/** The last playlist pinned (the pin key pins it again). */
	public String lastPin;
	public List<String> seen = new ArrayList<>();

	public static Places load(Path file) {
		Places p = JsonFiles.read(file, Places.class);
		if (p == null) {
			p = new Places();
		}
		if (p.rules == null) {
			p.rules = new LinkedHashMap<>();
		}
		p.rules.values().removeIf(r -> r == null || r.mode == null);
		if (p.otherwise == null || p.otherwise.mode == null) {
			p.otherwise = new PlaceRule();
		}
		if (p.seen == null) {
			p.seen = new ArrayList<>();
		}
		return p;
	}

	public void save(Path file) throws IOException {
		JsonFiles.write(file, this);
	}

	/** The place's own rule, else the one for "everywhere else". */
	public PlaceRule rule(String place) {
		PlaceRule r = place == null ? null : rules.get(place);
		return r != null ? r : otherwise;
	}

	public void set(String place, PlaceRule rule) {
		if (EVERYWHERE_ELSE.equals(place)) {
			otherwise = rule;
		} else if (rule == null) {
			rules.remove(place);
		} else {
			rules.put(place, rule);
		}
	}

	/** Remembers a place; true when it's new. */
	public boolean see(String place) {
		if (place == null || seen.contains(place)) {
			return false;
		}
		seen.add(place);
		return true;
	}

	/** A server address as a folder name: lower case, anything but a-z 0-9 . - _ becomes _. */
	public static String folderName(String server) {
		String s = server == null || server.isBlank() ? "unknown" : server.trim().toLowerCase(Locale.ROOT);
		s = s.replaceAll("[^a-z0-9._-]", "_");
		if (s.startsWith(".")) {
			s = "_" + s.substring(1);
		}
		return s.length() > 80 ? s.substring(0, 80) : s;
	}

	/**
	 * The place of a world (design Q18): "minecraft:valley" → "valley"; a numbered instance world "minecraft:white3" →
	 * "instance:white"; worlds of other namespaces keep their whole id.
	 */
	public static String placeOf(String dimensionId) {
		if (dimensionId == null) {
			return null;
		}
		String id = dimensionId.toLowerCase(Locale.ROOT);
		String name = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
		if (name.contains(":")) {
			return name;
		}
		int end = name.length();
		while (end > 0 && Character.isDigit(name.charAt(end - 1))) {
			end--;
		}
		if (end < name.length() && end > 0 && Character.isLetter(name.charAt(end - 1))) {
			return "instance:" + name.substring(0, end);
		}
		return name;
	}
}
