package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The search bar's matching: a query is split into words, and an item matches when its searchable text (name,
 * lore lines, item id) contains every word, ignoring case and formatting codes. An empty query searches nothing.
 */
public final class Search {
	private Search() {
	}

	/** The query's words, lowercase, formatting codes removed; empty = no search. */
	public static List<String> words(String query) {
		List<String> out = new ArrayList<>();
		if (query == null) {
			return out;
		}
		for (String w : clean(query).split("\\s+")) {
			if (!w.isEmpty()) {
				out.add(w);
			}
		}
		return out;
	}

	/** Text made searchable: formatting codes (§x) removed, lowercase. */
	public static String clean(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§' && i + 1 < s.length()) {
				i++;
				continue;
			}
			b.append(c);
		}
		return b.toString().toLowerCase(Locale.ROOT);
	}

	/** An item id ("minecraft:diamond_sword") as searchable words ("diamond sword"). */
	public static String idWords(String id) {
		if (id == null) {
			return "";
		}
		int colon = id.indexOf(':');
		return (colon >= 0 ? id.substring(colon + 1) : id).replace('_', ' ').toLowerCase(Locale.ROOT);
	}

	/** {@code text} (already {@link #clean}ed) holds every word. False for no words. */
	public static boolean matches(String text, List<String> words) {
		if (words.isEmpty() || text == null) {
			return false;
		}
		for (String w : words) {
			if (!text.contains(w)) {
				return false;
			}
		}
		return true;
	}
}
