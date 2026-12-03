package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Which versions a {@code requires} entry accepts: {@code *} (any), or constraints separated by spaces that must all
 * hold: {@code >=1.0}, {@code >1.0}, {@code <=2}, {@code <2}, {@code =1.2.3} or a bare version (exactly it),
 * {@code ^1.2} (at least 1.2, same first number), {@code ~1.2} (at least 1.2, same first two numbers).
 */
public final class VersionRange {
	public static final VersionRange ANY = new VersionRange("*", List.of());

	private record Constraint(String op, Version version) {
		boolean test(Version v) {
			int c = v.compareTo(version);
			return switch (op) {
				case ">=" -> c >= 0;
				case ">" -> c > 0;
				case "<=" -> c <= 0;
				case "<" -> c < 0;
				case "^" -> c >= 0 && v.number(0) == version.number(0);
				case "~" -> c >= 0 && v.number(0) == version.number(0) && v.number(1) == version.number(1);
				default -> c == 0;
			};
		}
	}

	private final String text;
	private final List<Constraint> constraints;

	private VersionRange(String text, List<Constraint> constraints) {
		this.text = text;
		this.constraints = constraints;
	}

	/** @return The range, or null when it can't be read. */
	public static @Nullable VersionRange parse(String text) {
		String s = text.strip();
		if (s.isEmpty() || s.equals("*")) return ANY;
		if (s.length() > 128) return null;
		List<Constraint> list = new ArrayList<>();
		for (String part : s.split("\\s+")) {
			String op = "=";
			for (String o : new String[]{">=", "<=", ">", "<", "=", "^", "~"}) {
				if (part.startsWith(o)) {
					op = o;
					part = part.substring(o.length());
					break;
				}
			}
			Version v = Version.parse(part);
			if (v == null) return null;
			list.add(new Constraint(op, v));
		}
		return new VersionRange(s, List.copyOf(list));
	}

	/** Whether the version is accepted; an unreadable version (null) only passes {@code *}. */
	public boolean test(@Nullable Version v) {
		if (constraints.isEmpty()) return true;
		if (v == null) return false;
		for (Constraint c : constraints) {
			if (!c.test(v)) return false;
		}
		return true;
	}

	@Override
	public String toString() {
		return text;
	}
}
