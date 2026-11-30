package io.github.harrythecake.cakedisplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mobs that never get a bar, in two lists (author, 2026-12-01: types and names apart, easier to set up):
 * <ul>
 * <li><b>types</b>: entity type ids, "minecraft:villager" or just "villager" (Minecraft's own);</li>
 * <li><b>names</b>: custom names as plain text (Monumenta's named mobs), case ignored; {@code *} at the start and/or
 * end matches any text there ("*Decoy", "Training*", "*Spirit*").</li>
 * </ul>
 * Built once per config; name answers are cached.
 */
public final class HideList {
	public static final HideList EMPTY = new HideList(List.of(), List.of());
	/** What an entity type id looks like ("villager", "minecraft:iron_golem", "mymod:thing"). */
	public static final Pattern TYPE_ID = Pattern.compile("[a-z0-9_.-]+(:[a-z0-9_./-]+)?");

	private final Set<String> types = new HashSet<>();
	private final Set<String> exactNames = new HashSet<>();
	private final List<String[]> wild = new ArrayList<>();  // {text, mode}: mode "s" starts, "e" ends, "c" contains
	private final Map<String, Boolean> names = new HashMap<>();
	private final boolean empty;

	public HideList(List<String> typeEntries, List<String> nameEntries) {
		for (String raw : typeEntries == null ? List.<String>of() : typeEntries) {
			String id = typeId(raw);
			if (id != null) {
				types.add(id);
			}
		}
		for (String raw : nameEntries == null ? List.<String>of() : nameEntries) {
			if (raw == null) {
				continue;
			}
			String e = raw.strip().toLowerCase(Locale.ROOT);
			if (e.isEmpty() || e.equals("*")) {
				continue;
			}
			boolean start = e.startsWith("*");
			boolean end = e.endsWith("*") && e.length() > 1;
			String text = e.substring(start ? 1 : 0, e.length() - (end ? 1 : 0));
			if (text.isEmpty()) {
				continue;
			}
			if (start && end) {
				wild.add(new String[] {text, "c"});
			} else if (start) {
				wild.add(new String[] {text, "e"});
			} else if (end) {
				wild.add(new String[] {text, "s"});
			} else {
				exactNames.add(text);
			}
		}
		empty = types.isEmpty() && exactNames.isEmpty() && wild.isEmpty();
	}

	/** "villager" / "minecraft:villager" → "minecraft:villager"; null when it isn't an id. */
	public static String typeId(String raw) {
		if (raw == null) {
			return null;
		}
		String t = raw.strip().toLowerCase(Locale.ROOT);
		if (t.isEmpty() || !TYPE_ID.matcher(t).matches()) {
			return null;
		}
		return t.contains(":") ? t : "minecraft:" + t;
	}

	public boolean isEmpty() {
		return empty;
	}

	/** True when the type id ("minecraft:zombie") or the plain custom name (null = none) is on the lists. */
	public boolean hides(String type, String name) {
		if (empty) {
			return false;
		}
		if (type != null && types.contains(type.toLowerCase(Locale.ROOT))) {
			return true;
		}
		if (name == null || name.isEmpty() || exactNames.isEmpty() && wild.isEmpty()) {
			return false;
		}
		Boolean known = names.get(name);
		if (known != null) {
			return known;
		}
		boolean hit = matchesName(name.strip().toLowerCase(Locale.ROOT));
		if (names.size() > 4096) {
			names.clear();  // never grows without end (names with changing numbers in them)
		}
		names.put(name, hit);
		return hit;
	}

	private boolean matchesName(String n) {
		if (exactNames.contains(n)) {
			return true;
		}
		for (String[] w : wild) {
			boolean hit = switch (w[1]) {
				case "s" -> n.startsWith(w[0]);
				case "e" -> n.endsWith(w[0]);
				default -> n.contains(w[0]);
			};
			if (hit) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The old single list (before 2026-12-01) split into {types, names}: an entry that looks like a type id (lower case,
	 * no spaces) is a type, anything else a name.
	 */
	public static List<List<String>> splitOld(List<String> old) {
		List<String> t = new ArrayList<>();
		List<String> n = new ArrayList<>();
		for (String e : old == null ? List.<String>of() : old) {
			if (e == null || e.isBlank()) {
				continue;
			}
			if (e.strip().equals(e.strip().toLowerCase(Locale.ROOT)) && TYPE_ID.matcher(e.strip()).matches()) {
				t.add(e.strip());
			} else {
				n.add(e.strip());
			}
		}
		return List.of(t, n);
	}

	/** A list as a text field shows it: entries joined with ", ". */
	public static String join(List<String> entries) {
		return entries == null ? "" : String.join(", ", entries);
	}

	/** The text field's text back to entries (split on commas, blanks dropped). */
	public static List<String> split(String text) {
		List<String> out = new ArrayList<>();
		if (text == null) {
			return out;
		}
		for (String part : text.split(",")) {
			String p = part.strip();
			if (!p.isEmpty()) {
				out.add(p);
			}
		}
		return out;
	}
}
