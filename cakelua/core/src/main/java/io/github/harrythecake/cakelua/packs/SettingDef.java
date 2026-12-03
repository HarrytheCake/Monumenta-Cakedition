package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One option a manifest declares (Q28): shown behind ⚙ in the pack list, read with {@code settings.get(id)}.
 * Values are Java {@link Boolean} (switch), {@link Double} (slider), {@link String} (choice: one of
 * {@link #options}; text: at most {@link #maxLength} characters).
 *
 * @param name Shown name, or null (the pack's lang key {@code setting.<id>}, else the id).
 */
public record SettingDef(String id, Type type, @Nullable String name, Object defaultValue, double min, double max,
                         double step, List<String> options, int maxLength) {
	public enum Type {
		SWITCH("switch"), SLIDER("slider"), CHOICE("choice"), TEXT("text");

		public final String id;

		Type(String id) {
			this.id = id;
		}

		public static @Nullable Type byId(String id) {
			for (Type t : values()) {
				if (t.id.equals(id)) return t;
			}
			return null;
		}
	}

	/** The longest text a text setting may allow. */
	public static final int TEXT_MAX = 256;

	/** The value if it fits this setting (a slider value is clamped and snapped to its step), else the default. */
	public Object coerce(@Nullable Object value) {
		switch (type) {
			case SWITCH:
				return value instanceof Boolean ? value : defaultValue;
			case SLIDER:
				if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue())) return defaultValue;
				return snap(n.doubleValue());
			case CHOICE:
				return value instanceof String s && options.contains(s) ? s : defaultValue;
			default:
				if (!(value instanceof String s)) return defaultValue;
				return s.length() > maxLength ? s.substring(0, maxLength) : s;
		}
	}

	/** A slider value clamped to min..max and snapped to the step (from min). */
	public double snap(double v) {
		double c = Math.max(min, Math.min(max, v));
		if (step > 0) c = Math.min(max, min + Math.round((c - min) / step) * step);
		return c;
	}
}
