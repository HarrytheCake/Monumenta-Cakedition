package io.github.harrythecake.cakeprobe.nbt;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A plain-Java copy of an NBT tree (no Minecraft classes), so core can redact, hash and summarize it. The game side
 * converts Minecraft's tags into this ({@code NbtConvert}); {@link Snbt} reads and writes it as SNBT the way
 * Minecraft 1.20.4 writes {@code CompoundTag.toString()}.
 */
public sealed interface Nbt permits Nbt.Compound, Nbt.ListOf, Nbt.Str, Nbt.Num, Nbt.Arr {
	/** A compound; keys keep their insertion order here, {@link Snbt#write} sorts them like Minecraft. */
	record Compound(Map<String, Nbt> map) implements Nbt {
		public Compound {
			map = Collections.unmodifiableMap(new LinkedHashMap<>(map));
		}

		public Nbt get(String key) {
			return map.get(key);
		}

		public Compound compound(String key) {
			return map.get(key) instanceof Compound c ? c : null;
		}

		public String string(String key) {
			return map.get(key) instanceof Str s ? s.value() : null;
		}

		/** A copy without the given key. */
		public Compound without(String key) {
			Map<String, Nbt> m = new LinkedHashMap<>(map);
			m.remove(key);
			return new Compound(m);
		}
	}

	record ListOf(List<Nbt> items) implements Nbt {
		public ListOf {
			items = List.copyOf(items);
		}
	}

	record Str(String value) implements Nbt {
	}

	/**
	 * A number as Minecraft writes it, suffix included: {@code 1b} byte, {@code 2s} short, {@code 3} int, {@code 4L} long,
	 * {@code 1.5f} float, {@code 2.0d} double.
	 */
	record Num(String text) implements Nbt {
		public double asDouble() {
			return Double.parseDouble(strip(text));
		}

		public long asLong() {
			String s = strip(text);
			return s.contains(".") || s.contains("e") || s.contains("E") ? (long) Double.parseDouble(s) : Long.parseLong(s);
		}

		/** True for byte, short, int and long. */
		public boolean integral() {
			char last = text.charAt(text.length() - 1);
			return Character.isDigit(last) || last == 'b' || last == 's' || last == 'L';
		}

		static String strip(String t) {
			char last = t.charAt(t.length() - 1);
			return Character.isDigit(last) ? t : t.substring(0, t.length() - 1);
		}
	}

	/** A typed array: {@code type} 'B' (bytes), 'I' (ints) or 'L' (longs); values as plain numbers, no suffix. */
	record Arr(char type, List<Long> values) implements Nbt {
		public Arr {
			values = List.copyOf(values);
		}
	}
}
