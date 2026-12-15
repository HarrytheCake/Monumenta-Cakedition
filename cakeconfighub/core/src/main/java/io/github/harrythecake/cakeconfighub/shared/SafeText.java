package io.github.harrythecake.cakeconfighub.shared;

/**
 * Untrusted text (profile names, values and {@code by} labels from profile files, which may come from another PC or a
 * cloud) made safe to show in chat, on a screen or in the sync log: formatting codes ({@code §x}: the section sign and
 * the letter after it), control characters (C0, DEL, C1: no line breaks, so a name can't fake a second log or chat
 * line) and bidirectional overrides (they reorder what follows them) are removed. Show the result as a literal.
 * The one helper for every place shared settings show such text (the join offer, {@code /cakeconfighub status} and
 * {@code sync}, the sync log, the Shared settings page).
 */
public final class SafeText {
	private SafeText() {
	}

	public static String display(String text) {
		if (text == null) {
			return "";
		}
		StringBuilder sb = null;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			boolean drop = c == '§' || unsafe(c);
			if (drop && sb == null) {
				sb = new StringBuilder(text.length()).append(text, 0, i);
			}
			if (c == '§') {
				i++;  // the code letter after it goes too
			} else if (!drop && sb != null) {
				sb.append(c);
			}
		}
		return sb == null ? text : sb.toString();
	}

	/** How long a value or name from a profile may be in a log line or on the page before it is cut. */
	public static final int SHOWN_CHARS = 80;

	/** {@code text} cut to {@code max} characters ("…" at the end when cut); null = "". */
	public static String clip(String text, int max) {
		if (text == null) {
			return "";
		}
		return text.length() <= max ? text : text.substring(0, Math.max(0, max - 1)) + "…";
	}

	/** {@link #display} of an object's text (null = ""). */
	public static String display(Object o) {
		return display(o == null ? null : o.toString());
	}

	private static boolean unsafe(char c) {
		return c < 0x20 || (c >= 0x7f && c <= 0x9f)     // control characters (C0, DEL, C1)
				|| (c >= 0x202a && c <= 0x202e)            // bidi embeddings and overrides
				|| (c >= 0x2066 && c <= 0x2069)            // bidi isolates
				|| c == 0x200e || c == 0x200f || c == 0x061c;  // direction marks
	}
}
