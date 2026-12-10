package io.github.harrythecake.cakeconfighub.shared;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * A chat answer of the {@code /cakeconfighub} shared-settings commands, loader-free ({@link SharedChat} builds it, each
 * version's {@code ChatLines} turns it into a Minecraft component). A {@link Line} is a list of parts shown with a space
 * between them: translated {@link Text} (lang key, colour, arguments), untrusted {@link Name}s (profile names,
 * summaries: shown as literals with formatting codes and control characters removed, {@link SafeText}) and
 * {@link Button}s (a translated label, hover text, the client command a click runs or puts into the chat box).
 */
public final class ChatReply {
	private ChatReply() {
	}

	public enum Color { GOLD, YELLOW, GREEN, RED, GRAY, AQUA, WHITE }

	/** What a button's click does: run its command, or put it into the chat box (Enter runs it). */
	/** RUN / SUGGEST a command; COPY puts {@code command} (any text: a key, a link) on the clipboard and runs nothing. */
	public enum Click { RUN, SUGGEST, COPY }

	/**
	 * What chat buttons may do right now, set by the loader part ({@link SharedChat#setButtons}): {@code RUN} = a click
	 * on {@code /cakeconfighub …} runs it as a client command; {@code SUGGEST} = typed commands are client commands but a
	 * click would send the line to the server (Forge 1.20.1 doesn't catch clicked commands), so every button only fills
	 * the chat box; {@code NONE} = {@code /cakeconfighub} isn't a client command right now: no buttons at all.
	 */
	public enum Buttons { RUN, SUGGEST, NONE }

	public sealed interface Part permits Text, Name, Button {
	}

	/** Translated text; its arguments are parts too (a null colour = the surrounding one). */
	public record Text(String key, Color color, List<Part> args) implements Part {
		public Text {
			Objects.requireNonNull(key);
			args = List.copyOf(args);
		}
	}

	/** Untrusted text (a profile name, a summary), shown as a literal after {@link SafeText#display}, cut to 80 characters. */
	public record Name(String text, Color color) implements Part {
		public Name {
			text = SafeText.clip(SafeText.display(text), SafeText.SHOWN_CHARS);
		}
	}

	/** A chat button: label, hover text, the command (with its slash) and what a click does. */
	public record Button(Text label, Text hover, String command, Click click) implements Part {
	}

	/** One chat line. */
	public record Line(List<Part> parts) {
		public Line {
			parts = List.copyOf(parts);
		}

		/** The buttons' commands, in order (for tests). */
		public List<String> commands() {
			List<String> out = new ArrayList<>();
			for (Part p : parts) {
				if (p instanceof Button b) {
					out.add(b.command());
				}
			}
			return out;
		}

		/** The buttons, in order. */
		public List<Button> buttons() {
			List<Button> out = new ArrayList<>();
			for (Part p : parts) {
				if (p instanceof Button b) {
					out.add(b);
				}
			}
			return out;
		}

		/** Every lang key in the line with how many arguments it is given (for the translation test). */
		public void keys(BiConsumer<String, Integer> out) {
			parts.forEach(p -> keys(p, out));
		}

		private static void keys(Part p, BiConsumer<String, Integer> out) {
			if (p instanceof Text t) {
				out.accept(t.key(), t.args().size());
				t.args().forEach(a -> keys(a, out));
			} else if (p instanceof Button b) {
				keys(b.label(), out);
				keys(b.hover(), out);
			}
		}

		/** The first text's key (for tests), or null. */
		public String key() {
			for (Part p : parts) {
				if (p instanceof Text t) {
					return t.key();
				}
			}
			return null;
		}

		/** The parts without lang lookups (for logs and tests): keys in braces, names as they are, buttons as [command]. */
		@Override
		public String toString() {
			StringBuilder sb = new StringBuilder();
			for (Part p : parts) {
				if (!sb.isEmpty()) {
					sb.append(' ');
				}
				sb.append(plain(p));
			}
			return sb.toString();
		}

		private static String plain(Part p) {
			if (p instanceof Text t) {
				StringBuilder sb = new StringBuilder("{").append(t.key());
				for (Part a : t.args()) {
					sb.append('|').append(plain(a));
				}
				return sb.append('}').toString();
			}
			if (p instanceof Name n) {
				return n.text();
			}
			Button b = (Button) p;
			return "[" + b.click() + " " + b.command() + "]";
		}
	}

	// ---- building ----

	/** Translated text; each argument is a {@link Part} or anything else, which becomes an untrusted {@link Name}. */
	public static Text tr(String key, Color color, Object... args) {
		return new Text(key, color, Arrays.stream(args).map(a -> a instanceof Part p ? p : (Part) new Name(String.valueOf(a), null)).toList());
	}

	public static Name name(String text) {
		return new Name(text, null);
	}

	/** A line from parts, nulls (left-out buttons) skipped. */
	public static Line line(Part... parts) {
		List<Part> out = new ArrayList<>();
		for (Part p : parts) {
			if (p != null) {
				out.add(p);
			}
		}
		return new Line(out);
	}
}
