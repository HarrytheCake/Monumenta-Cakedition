package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A version like {@code 1.2.3}, {@code 1.0} or {@code 0.97.3+1.20.4}: dot-separated numbers, an optional
 * {@code -pre.release} part (lower than the release) and an optional {@code +build} part (ignored). Missing numbers
 * count as 0, so {@code 1.0} equals {@code 1.0.0}.
 */
public final class Version implements Comparable<Version> {
	private static final Pattern NUMBERS = Pattern.compile("\\d{1,9}(\\.\\d{1,9}){0,7}");
	private static final Pattern DOT = Pattern.compile("\\.");
	private static final Pattern DIGITS = Pattern.compile("\\d{1,9}");
	private static final int MAX_LENGTH = 64;

	private final int[] numbers;
	private final @Nullable String pre;
	private final String text;

	private Version(int[] numbers, @Nullable String pre, String text) {
		this.numbers = numbers;
		this.pre = pre;
		this.text = text;
	}

	/** @return The version, or null when it isn't one. */
	public static @Nullable Version parse(String text) {
		String s = text.strip();
		if (s.isEmpty() || s.length() > MAX_LENGTH) return null;
		if (s.startsWith("v")) s = s.substring(1);
		int plus = s.indexOf('+');
		if (plus >= 0) s = s.substring(0, plus);
		String pre = null;
		int dash = s.indexOf('-');
		if (dash >= 0) {
			pre = s.substring(dash + 1);
			s = s.substring(0, dash);
			if (pre.isEmpty()) return null;
		}
		if (!NUMBERS.matcher(s).matches()) return null;
		String[] parts = DOT.split(s);
		int[] n = new int[parts.length];
		for (int i = 0; i < parts.length; i++) n[i] = Integer.parseInt(parts[i]);
		return new Version(n, pre, text.strip());
	}

	public int number(int i) {
		return i < numbers.length ? numbers[i] : 0;
	}

	@Override
	public int compareTo(Version o) {
		int len = Math.max(numbers.length, o.numbers.length);
		for (int i = 0; i < len; i++) {
			int c = Integer.compare(number(i), o.number(i));
			if (c != 0) return c;
		}
		if (pre == null) return o.pre == null ? 0 : 1;
		if (o.pre == null) return -1;
		return comparePre(pre, o.pre);
	}

	private static int comparePre(String a, String b) {
		String[] x = DOT.split(a);
		String[] y = DOT.split(b);
		for (int i = 0; i < Math.min(x.length, y.length); i++) {
			boolean nx = DIGITS.matcher(x[i]).matches();
			boolean ny = DIGITS.matcher(y[i]).matches();
			int c;
			if (nx && ny) c = Integer.compare(Integer.parseInt(x[i]), Integer.parseInt(y[i]));
			else if (nx) c = -1;
			else if (ny) c = 1;
			else c = x[i].compareTo(y[i]);
			if (c != 0) return c;
		}
		return Integer.compare(x.length, y.length);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Version v && compareTo(v) == 0;
	}

	@Override
	public int hashCode() {
		List<Integer> n = new ArrayList<>();
		for (int v : numbers) n.add(v);
		while (!n.isEmpty() && n.get(n.size() - 1) == 0) n.remove(n.size() - 1);
		return n.hashCode() * 31 + (pre == null ? 0 : pre.hashCode());
	}

	@Override
	public String toString() {
		return text;
	}
}
