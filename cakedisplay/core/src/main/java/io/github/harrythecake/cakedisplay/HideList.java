package io.github.harrythecake.cakedisplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Mobs that never get a bar: each entry is an entity type ("minecraft:villager", or "villager" for Minecraft's own) or
 * a custom name as plain text (Monumenta's named mobs), case ignored; {@code *} at the start and/or end of a name entry
 * matches any text there ("*Decoy", "Training*", "*Spirit*"). Built once per config; answers are cached per name.
 */
public final class HideList {
	public static final HideList EMPTY = new HideList(List.of());

	private final Set<String> exact = new HashSet<>();
	private final List<String[]> wild = new ArrayList<>();  // {text, mode}: mode "s" starts, "e" ends, "c" contains
	private final Map<String, Boolean> names = new HashMap<>();
	private final boolean empty;

	public HideList(List<String> entries) {
		for (String raw : entries == null ? List.<String>of() : entries) {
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
				exact.add(text);
				if (!text.contains(":") && text.matches("[a-z0-9_./-]+")) {
					exact.add("minecraft:" + text);  // "villager" = minecraft:villager (and still a name)
				}
			}
		}
		empty = exact.isEmpty() && wild.isEmpty();
	}

	public boolean isEmpty() {
		return empty;
	}

	/** True when the type id ("minecraft:zombie") or the plain custom name (null = none) is on the list. */
	public boolean hides(String type, String name) {
		if (empty) {
			return false;
		}
		if (type != null && exact.contains(type.toLowerCase(Locale.ROOT))) {
			return true;
		}
		if (name == null || name.isEmpty()) {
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
		if (exact.contains(n)) {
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

	/** The list as the settings screen's text field shows it: entries joined with ", ". */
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
