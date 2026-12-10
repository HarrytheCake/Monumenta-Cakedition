package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;

/**
 * A mapped option's value (as {@link ConfigMap.Option#read} gives it) ↔ its shared value (Q11/Q12): numbers through
 * the option's scale and offset, enum values through its renames, bools through {@code invert}, colours with or without
 * alpha, a mod's own hotkeys ({@code key}) through its {@link KeyFormat} as the same key value vanilla key bindings share
 * (several keys held together: a {@code keys} value, which only meets other key lists).
 */
public final class Convert {
	private Convert() {
	}

	/** The shared value of a typed option value, or null when there is none. */
	public static Value toShared(ConfigMap.Option o, Object typed) {
		if (typed == null) {
			return null;
		}
		ConfigMap.Share sh = o.share;
		return switch (o.kind) {
			case BOOL -> typed instanceof Boolean b ? Value.bool(b != sh.invert()) : null;
			case INT, FLOAT -> typed instanceof Number n ? Value.number(n.doubleValue() * sh.scale() + sh.offset()) : null;
			case STRING -> typed instanceof String s ? Value.text(s) : null;
			case COLOUR -> typed instanceof Number n ? Value.colour(n.longValue(), o.alpha) : null;
			case KEY -> {
				KeyFormat.Hotkey h = typed instanceof String s ? KeyFormat.hotkey(s) : null;
				if (h instanceof KeyFormat.Combo c) {
					yield Value.key(c.key(), c.modifiers());
				}
				yield h instanceof KeyFormat.KeyList l ? Value.keys(l.keys()) : null;
			}
			case ENUM -> {
				String renamed = sh.rename().get(ConfigMap.Option.choiceText(typed));
				if (renamed != null) {
					yield Value.text(renamed);
				}
				if (typed instanceof Boolean b) {
					yield Value.bool(b);
				}
				if (typed instanceof Number n) {
					yield Value.number(n.doubleValue());
				}
				yield Value.text(typed.toString());
			}
		};
	}

	/** A shared value as this option's typed value, or why it doesn't fit (Q16). */
	public record Fit(Object typed, String why) {
		static Fit no(String why) {
			return new Fit(null, why);
		}
	}

	public static Fit fromShared(ConfigMap.Option o, Value v) {
		ConfigMap.Share sh = o.share;
		Object typed;
		switch (o.kind) {
			case BOOL -> {
				if (v.type() != Value.Type.BOOL) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.bool", v.type().id()));
				}
				typed = v.asBool() != sh.invert();
			}
			case INT, FLOAT -> {
				if (v.type() != Value.Type.NUMBER) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.number", v.type().id()));
				}
				double x = (v.asNumber() - sh.offset()) / sh.scale();
				if (o.kind == ConfigMap.Kind.INT) {
					double r = Math.rint(x);
					if (Math.abs(x - r) > 1e-6) {
						return Fit.no(SharedText.tr("cakeconfighub.log.fit.whole", v.display()));
					}
					typed = (long) r;
				} else {
					typed = x;
				}
			}
			case STRING -> {
				if (v.type() != Value.Type.TEXT) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.text", v.type().id()));
				}
				if (!o.takesSharedText(v.asText())) {
					// profiles are untrusted: free text only as the map's pattern (or the plain-word default) allows
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.pattern", v.display()));
				}
				typed = v.asText();
			}
			case KEY -> {
				KeyFormat.Hotkey c;
				if (v.type() == Value.Type.KEY) {
					c = KeyFormat.Combo.of(v.asKey().key(), v.asKey().modifiers());
				} else if (v.type() == Value.Type.KEYS) {
					c = KeyFormat.ofKeys(v.asKeys());  // a list that is one key + modifiers comes back as that combo
				} else {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.key", v.type().id()));
				}
				if (c == null) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.noKey", v.display()));
				}
				if (!o.keyFormat.expresses(c)) {
					// e.g. Alt+G for a mod whose own hotkeys can't have Alt: never written, the instance keeps its own
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.keyFormat", v.display(), o.keyFormat.id));
				}
				typed = c.text();
			}
			case COLOUR -> {
				if (v.type() != Value.Type.COLOUR) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.colour", v.type().id()));
				}
				typed = o.alpha ? v.argb() : v.argb() & 0xFFFFFF;
			}
			case ENUM -> {
				typed = null;
				for (ConfigMap.Choice c : o.choices) {
					if (v.same(toShared(o, c.value()))) {
						typed = c.value();
						break;
					}
				}
				if (typed == null) {
					return Fit.no(SharedText.tr("cakeconfighub.log.fit.choice", v.display()));
				}
			}
			default -> {
				return Fit.no(SharedText.tr("cakeconfighub.log.fit.kind"));
			}
		}
		if (!o.allows(typed)) {
			return Fit.no(o.min != null || o.max != null ? SharedText.tr("cakeconfighub.log.fit.rangeOf", v.display(), range(o))
					: SharedText.tr("cakeconfighub.log.fit.range", v.display()));
		}
		return new Fit(typed, null);
	}

	private static String range(ConfigMap.Option o) {
		ConfigMap.Share sh = o.share;
		String lo = o.min == null ? "…" : J5.number(o.min * sh.scale() + sh.offset());
		String hi = o.max == null ? "…" : J5.number(o.max * sh.scale() + sh.offset());
		return sh.scale() < 0 ? hi + "–" + lo : lo + "–" + hi;
	}
}
