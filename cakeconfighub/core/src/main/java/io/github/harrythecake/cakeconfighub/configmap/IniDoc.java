package io.github.harrythecake.cakeconfighub.configmap;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An .ini file ({@code [section]} headers, {@code key = value} lines, '#' and ';' comments), as JEI writes
 * {@code jei-client.ini}. Values are the raw text after the '=' (no quotes, no types), like the other line formats.
 * A path is {@code [section, key]} ({@code [key]} for a key before the first section). A missing key is added at the end
 * of its section with the indentation and separator the file already uses; a missing section is added at the end.
 */
final class IniDoc extends ConfigDoc {
	private Map<String, int[]> spans;            // "section\u0000key" -> [start, end) of the value
	private Map<String, Integer> sectionEnds;    // section -> offset after its last key line (or its header line)
	private String indent = "";
	private String separator = " = ";

	IniDoc(String text) {
		super(text);
		scan();
	}

	@Override
	public Object get(List<String> path) {
		int[] s = spans.get(id(path));
		return s == null ? null : text.substring(s[0], s[1]);
	}

	@Override
	public void set(List<String> path, Object value) {
		String raw = value instanceof Number ? number(value) : String.valueOf(value);
		if (raw.contains("\n") || raw.contains("\r")) {
			throw new ConfigDocException(0, "a value in an .ini file can't hold a line break");
		}
		if (path.size() > 2) {
			throw new ConfigDocException(0, "an .ini key is [section.]key, not " + String.join(".", path));
		}
		int[] s = spans.get(id(path));
		if (s != null) {
			splice(s[0], s[1], raw);
			scan();
			return;
		}
		String nl = text.contains("\r\n") ? "\r\n" : "\n";
		String section = path.size() == 2 ? path.get(0) : "";
		String key = path.get(path.size() - 1);
		String line = (section.isEmpty() ? "" : indent) + key + separator + raw + nl;
		Integer end = sectionEnds.get(section);
		if (end != null) {
			splice(end, end, end == text.length() && !text.isEmpty() && !text.endsWith("\n") ? nl + line : line);
		} else if (section.isEmpty()) {
			splice(0, 0, line);
		} else {
			if (!text.isEmpty() && !text.endsWith("\n")) {
				text += nl;
			}
			text += (text.isEmpty() ? "" : nl) + "[" + section + "]" + nl + line;
		}
		scan();
	}

	private static String id(List<String> path) {
		return path.size() == 1 ? "\u0000" + path.get(0) : path.get(0) + "\u0000" + path.get(1);
	}

	private void scan() {
		spans = new LinkedHashMap<>();
		sectionEnds = new LinkedHashMap<>();
		boolean styleSeen = false;
		String section = "";
		int i = 0;
		while (i < text.length()) {
			int end = text.indexOf('\n', i);
			int next = end < 0 ? text.length() : end + 1;
			if (end < 0) {
				end = text.length();
			}
			int lineEnd = end > i && text.charAt(end - 1) == '\r' ? end - 1 : end;
			int p = i;
			while (p < lineEnd && (text.charAt(p) == ' ' || text.charAt(p) == '\t')) {
				p++;
			}
			if (p < lineEnd && text.charAt(p) == '[') {
				int close = text.indexOf(']', p);
				if (close > p && close < lineEnd) {
					section = text.substring(p + 1, close).trim();
					sectionEnds.put(section, next);
				}
			} else if (p < lineEnd && text.charAt(p) != '#' && text.charAt(p) != ';') {
				int eq = text.indexOf('=', p);
				if (eq > p && eq < lineEnd) {
					int k = eq;
					while (k > p && Character.isWhitespace(text.charAt(k - 1))) {
						k--;
					}
					int v = eq + 1;
					while (v < lineEnd && (text.charAt(v) == ' ' || text.charAt(v) == '\t')) {
						v++;
					}
					int ve = lineEnd;
					while (ve > v && Character.isWhitespace(text.charAt(ve - 1))) {
						ve--;
					}
					String key = text.substring(p, k);
					spans.putIfAbsent(section.isEmpty() ? "\u0000" + key : section + "\u0000" + key, new int[] {v, ve});
					sectionEnds.put(section, next);
					if (!styleSeen && !section.isEmpty()) {
						indent = text.substring(i, p);
						separator = text.substring(k, v);
						styleSeen = true;
					}
				}
			}
			i = next;
		}
	}
}
