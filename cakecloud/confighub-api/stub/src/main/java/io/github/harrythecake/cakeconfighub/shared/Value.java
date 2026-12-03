package io.github.harrythecake.cakeconfighub.shared;

/** COMPILE-ONLY STUB (see {@code CakeConfighubApi}'s stub). */
public record Value(Type type, Object data) {
	public enum Type {
		BOOL, NUMBER, TEXT, KEY, COLOUR
	}

	public static Value number(double d) {
		throw new UnsupportedOperationException("stub");
	}

	public double asNumber() {
		throw new UnsupportedOperationException("stub");
	}
}
