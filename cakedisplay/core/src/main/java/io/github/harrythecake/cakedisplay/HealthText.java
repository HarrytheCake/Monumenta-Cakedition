package io.github.harrythecake.cakedisplay;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The "health/max" text, built only when a value changes (no String.format per frame). Numbers of 100 or more and
 * whole numbers have no decimals, others one ("12.5"). Absorption is its own number (drawn at the bar's left).
 */
public final class HealthText {
	private record Entry(float health, float max, float absorption, String text, String absorptionText, long seen) {
	}

	private final Map<Integer, Entry> byEntity = new HashMap<>();
	private long built;

	/** The texts for entity {@code id}; {@code tick} lets entries of entities no longer drawn be dropped. */
	public Texts text(int id, float health, float max, float absorption, long tick) {
		Entry e = byEntity.get(id);
		if (e != null && e.health == health && e.max == max && e.absorption == absorption) {
			if (e.seen != tick) {
				byEntity.put(id, new Entry(health, max, absorption, e.text, e.absorptionText, tick));
			}
			return new Texts(e.text, e.absorptionText);
		}
		String text = format(health, max);
		String abs = absorption > 0 ? number(new StringBuilder(8), absorption).toString() : null;
		built++;
		byEntity.put(id, new Entry(health, max, absorption, text, abs, tick));
		return new Texts(text, abs);
	}

	/** "health/max", and the absorption number or null. */
	public record Texts(String health, String absorption) {
	}

	/** Drops entities not drawn since {@code olderThan} (call now and then, e.g. once a second). */
	public void forget(long olderThan) {
		for (Iterator<Entry> it = byEntity.values().iterator(); it.hasNext(); ) {
			if (it.next().seen < olderThan) {
				it.remove();
			}
		}
	}

	/** How many texts were built so far (the self-test checks that unchanged health builds none). */
	public long built() {
		return built;
	}

	public int size() {
		return byEntity.size();
	}

	public static String format(float health, float max) {
		StringBuilder sb = new StringBuilder(16);
		number(sb, health).append('/');
		number(sb, max);
		return sb.toString();
	}

	/** One number as the bar shows it ("12.5", "1234"). */
	public static String number(float v) {
		return number(new StringBuilder(8), v).toString();
	}

	static StringBuilder number(StringBuilder sb, float v) {
		if (v >= 100 || v == Math.rint(v)) {
			return sb.append(Math.round(v));
		}
		long tenths = Math.round(v * 10);
		if (tenths % 10 == 0) {
			return sb.append(tenths / 10);
		}
		return sb.append(tenths / 10).append('.').append(Math.abs(tenths % 10));
	}
}
