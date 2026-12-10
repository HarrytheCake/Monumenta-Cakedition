package io.github.harrythecake.cakeconfighub.configmap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * EMI's {@code config/emi.css} (format {@code css}): {@code #section { key: value; }} blocks and {@code /* ... *}{@code /}
 * comments, as EMI writes it (checked against live files EMI 1.0.30 and 1.1.22/1.1.24 wrote on Forge 1.19.2/1.20.1,
 * CRLF line endings, a tab before each declaration). A path is {@code [section, key]} (the section's name without '#').
 *
 * <p>Values read back as their raw text: a bare value is the text before the ';' ({@code true}, {@code 256},
 * {@code 12, 100}, {@code lookup-history 2}), a quoted one ({@code "ctrl key.keyboard.o"}) is the text between the
 * quotes (no escapes: EMI writes none, and a value with a '"' in it can't be written). A key EMI writes more than once
 * (a hotkey with several binds: {@code view-recipes: "key.keyboard.r";} + {@code view-recipes: "key.mouse.left";})
 * reads as {@link ConfigDoc.Repeated} and is never written: one value can't say which bind it replaces.
 *
 * <p>{@link #set} replaces only the value's characters and keeps its quoting; a missing key is added before its
 * section's '}' with the indentation, separator and quoting the section already uses; a missing section is added at the
 * end. Anything this reader doesn't know (a selector without '#', nested blocks, a declaration without ';', an
 * unclosed comment or quote) makes the whole file unreadable, so CakeConfighub leaves it alone.
 *
 * <p>Limits (the file is another mod's, maybe edited by hand): at most {@link #MAX_CHARS} characters,
 * {@link #MAX_DECLARATIONS} declarations, names of {@link #MAX_NAME} and values of {@link #MAX_VALUE} characters, and
 * no block inside a block.
 */
final class CssDoc extends ConfigDoc {
	static final int MAX_CHARS = 1024 * 1024;
	static final int MAX_DECLARATIONS = 10_000;
	static final int MAX_NAME = 128;
	static final int MAX_VALUE = 4096;
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.-]+");
	/** What a bare value may not hold (it would end the value, start a block or a comment, or a quoted string). */
	private static final Pattern NOT_BARE = Pattern.compile("[;{}\"\\r\\n]|/\\*");

	/** One declaration's value: [start, end) in the text (with the quotes when quoted). */
	private record Decl(int start, int end, boolean quoted) {
	}

	private Map<String, List<Decl>> decls;          // "section\u0000key" -> every declaration of it, in file order
	private Map<String, Integer> sectionClose;      // section -> offset of its (last) block's '}'
	private Map<String, Boolean> sectionQuoted;     // section -> whether its last declaration is quoted
	private String indent = "\t";
	private String separator = ": ";

	CssDoc(String text) {
		super(text);
		scan();
	}

	@Override
	public Object get(List<String> path) {
		if (path.size() != 2) {
			return null;
		}
		List<Decl> ds = decls.get(id(path));
		if (ds == null) {
			return null;
		}
		if (ds.size() == 1) {
			return value(ds.get(0));
		}
		List<String> values = new ArrayList<>();
		for (Decl d : ds) {
			values.add(value(d));
		}
		return new Repeated(values);
	}

	@Override
	public void set(List<String> path, Object value) {
		if (path.size() != 2) {
			throw new ConfigDocException(0, "an emi.css key is section.key, not " + String.join(".", path));
		}
		String raw = value instanceof Number ? number(value) : String.valueOf(value);
		if (raw.length() > MAX_VALUE) {
			throw new ConfigDocException(0, "a value longer than " + MAX_VALUE + " characters");
		}
		String section = path.get(0);
		String key = path.get(1);
		if (!NAME.matcher(section).matches() || !NAME.matcher(key).matches() || section.length() > MAX_NAME || key.length() > MAX_NAME) {
			throw new ConfigDocException(0, "not a section or key name of emi.css: " + String.join(".", path));
		}
		List<Decl> ds = decls.get(id(path));
		if (ds != null && ds.size() > 1) {
			throw new ConfigDocException(lineOf(text, ds.get(0).start), key + " is written " + ds.size()
					+ " times (several binds); CakeConfighub leaves it as it is");
		}
		if (ds != null) {
			Decl d = ds.get(0);
			splice(d.start, d.end, written(raw, d.quoted));
			scan();
			return;
		}
		String nl = text.contains("\r\n") ? "\r\n" : "\n";
		Integer close = sectionClose.get(section);
		if (close != null) {
			String v = written(raw, Boolean.TRUE.equals(sectionQuoted.get(section)) || !bare(raw));
			int lineStart = close;
			while (lineStart > 0 && (text.charAt(lineStart - 1) == ' ' || text.charAt(lineStart - 1) == '\t')) {
				lineStart--;
			}
			if (lineStart == 0 || text.charAt(lineStart - 1) == '\n') {
				splice(lineStart, lineStart, indent + key + separator + v + ";" + nl);
			} else {
				String decl = key + separator + v + ";";  // a one-line block: "#a { x: 1; }"
				splice(close, close, text.charAt(close - 1) == ' ' ? decl + " " : " " + decl);
			}
		} else {
			if (!text.isEmpty() && !text.endsWith("\n")) {
				text += nl;
			}
			text += (text.isEmpty() ? "" : nl) + "#" + section + " {" + nl + indent + key + separator + written(raw, !bare(raw)) + ";"
					+ nl + "}" + nl;
		}
		scan();
	}

	private static boolean bare(String raw) {
		return !raw.isEmpty() && !NOT_BARE.matcher(raw).find() && raw.equals(raw.trim());
	}

	/** The value as written in the file: quoted or bare (throws when it can't be written that way). */
	private static String written(String raw, boolean quoted) {
		if (quoted) {
			if (raw.contains("\"") || raw.contains("\n") || raw.contains("\r")) {
				throw new ConfigDocException(0, "a quoted emi.css value can't hold a '\"' or a line break");
			}
			return "\"" + raw + "\"";
		}
		if (!bare(raw)) {
			throw new ConfigDocException(0, "\"" + raw + "\" can't be written as a bare emi.css value");
		}
		return raw;
	}

	private String value(Decl d) {
		return d.quoted ? text.substring(d.start + 1, d.end - 1) : text.substring(d.start, d.end);
	}

	private static String id(List<String> path) {
		return path.get(0) + "\u0000" + path.get(1);
	}

	// ---- scanner ----

	private int pos;

	private ConfigDocException err(int at, String message) {
		return new ConfigDocException(lineOf(text, at), message);
	}

	private void scan() {
		if (text.length() > MAX_CHARS) {
			throw new ConfigDocException(0, "over " + MAX_CHARS + " characters");
		}
		Map<String, List<Decl>> found = new LinkedHashMap<>();
		Map<String, Integer> closes = new LinkedHashMap<>();
		Map<String, Boolean> quoted = new LinkedHashMap<>();
		boolean styleSeen = false;
		int count = 0;
		pos = 0;
		while (true) {
			skipSpaceAndComments();
			if (pos >= text.length()) {
				break;
			}
			// a block: #name { declarations }
			int selStart = pos;
			int brace = text.indexOf('{', pos);
			if (text.charAt(pos) != '#' || brace < 0) {
				throw err(pos, "expected \"#section {\"");
			}
			String section = text.substring(pos + 1, brace).strip();
			if (!NAME.matcher(section).matches() || section.length() > MAX_NAME) {
				throw err(selStart, "not a section name: \"" + text.substring(pos, brace).strip() + "\"");
			}
			pos = brace + 1;
			while (true) {
				skipSpaceAndComments();
				if (pos >= text.length()) {
					throw err(selStart, "#" + section + " has no closing '}'");
				}
				char c = text.charAt(pos);
				if (c == '}') {
					closes.put(section, pos);
					pos++;
					break;
				}
				if (c == '{') {
					throw err(pos, "blocks don't nest in emi.css");
				}
				int keyStart = pos;
				while (pos < text.length() && nameChar(text.charAt(pos))) {
					pos++;
				}
				String key = text.substring(keyStart, pos);
				if (key.isEmpty() || key.length() > MAX_NAME) {
					throw err(keyStart, key.isEmpty() ? "expected \"key: value;\"" : "a key longer than " + MAX_NAME + " characters");
				}
				int sepStart = pos;
				skipBlanks();
				if (pos >= text.length() || text.charAt(pos) != ':') {
					throw err(keyStart, key + ": expected ':'");
				}
				pos++;
				skipBlanks();
				int vStart = pos;
				boolean q = pos < text.length() && text.charAt(pos) == '"';
				int vEnd;
				if (q) {
					int close = pos + 1;
					while (close < text.length() && text.charAt(close) != '"' && text.charAt(close) != '\n') {
						close++;
					}
					if (close >= text.length() || text.charAt(close) != '"') {
						throw err(vStart, key + ": the quote isn't closed on its line");
					}
					vEnd = close + 1;
					pos = vEnd;
					skipBlanks();
					if (pos >= text.length() || text.charAt(pos) != ';') {
						throw err(vStart, key + ": expected ';' after the value");
					}
				} else {
					int semi = pos;
					while (semi < text.length() && text.charAt(semi) != ';' && text.charAt(semi) != '\n') {
						semi++;
					}
					if (semi >= text.length() || text.charAt(semi) != ';') {
						throw err(vStart, key + ": expected ';' at the end of the line");
					}
					vEnd = semi;
					while (vEnd > vStart && (text.charAt(vEnd - 1) == ' ' || text.charAt(vEnd - 1) == '\t')) {
						vEnd--;
					}
					String v = text.substring(vStart, vEnd);
					if (v.isEmpty() || NOT_BARE.matcher(v).find()) {
						throw err(vStart, key + ": not a value emi.css holds: \"" + v + "\"");
					}
					pos = semi;
				}
				pos++;  // the ';'
				if (vEnd - vStart > MAX_VALUE + 2) {
					throw err(vStart, key + ": a value longer than " + MAX_VALUE + " characters");
				}
				if (++count > MAX_DECLARATIONS) {
					throw err(keyStart, "more than " + MAX_DECLARATIONS + " declarations");
				}
				found.computeIfAbsent(section + "\u0000" + key, k -> new ArrayList<>()).add(new Decl(vStart, vEnd, q));
				quoted.put(section, q);
				if (!styleSeen) {
					int lineStart = keyStart;
					while (lineStart > 0 && (text.charAt(lineStart - 1) == ' ' || text.charAt(lineStart - 1) == '\t')) {
						lineStart--;
					}
					if (lineStart == 0 || text.charAt(lineStart - 1) == '\n') {
						indent = text.substring(lineStart, keyStart);
					}
					separator = text.substring(sepStart, vStart);
					styleSeen = true;
				}
			}
		}
		decls = found;
		sectionClose = closes;
		sectionQuoted = quoted;
	}

	private static boolean nameChar(char c) {
		return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-';
	}

	/** Spaces, tabs, line breaks and block comments. */
	private void skipSpaceAndComments() {
		while (pos < text.length()) {
			char c = text.charAt(pos);
			if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
				pos++;
			} else if (text.startsWith("/*", pos)) {
				int end = text.indexOf("*/", pos + 2);
				if (end < 0) {
					throw err(pos, "the comment isn't closed");
				}
				pos = end + 2;
			} else {
				return;
			}
		}
	}

	/** Spaces and tabs on the same line. */
	private void skipBlanks() {
		while (pos < text.length() && (text.charAt(pos) == ' ' || text.charAt(pos) == '\t')) {
			pos++;
		}
	}
}
