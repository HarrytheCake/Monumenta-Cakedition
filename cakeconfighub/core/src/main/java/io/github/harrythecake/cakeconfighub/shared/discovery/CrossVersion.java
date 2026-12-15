package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.shared.Value;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Values another Minecraft version wrote differently, brought to the form this version reads (first-profile import
 * M9). The import reads another folder with this game's own maps; across the versions CakeConfighub supports, no shared
 * option changed its type, range or choices (only options were added or removed; checked 2026-12-16 over the five
 * versions' maps), so these few rules cover what older files spell differently, found by reading every local instance
 * (1.8.9–26.1.2):
 * <ul>
 * <li>{@code minecraft:lang}: 1.12 and older wrote language codes with capitals ({@code en_US}); 1.13+ only knows
 * lower case ({@code en_us}).</li>
 * <li>{@code minecraft:soundDevice}: 1.19.x wrote the system default as an empty value ({@code soundDevice:}); later
 * versions write it quoted ({@code soundDevice:""}), the form this version's map takes.</li>
 * </ul>
 * Anything else is passed through unchanged; a value this version still can't take is a misfit in the review.
 */
public final class CrossVersion {
	private static final Pattern OLD_LANG = Pattern.compile("[A-Za-z]{2,4}(_[A-Za-z0-9]{2,4})?");

	private CrossVersion() {
	}

	/** {@code v} in this version's form (the same object when nothing changes). */
	public static Value normalize(String id, Value v) {
		if (v == null || v.type() != Value.Type.TEXT) {
			return v;
		}
		String t = v.asText();
		if ("minecraft:lang".equals(id) && OLD_LANG.matcher(t).matches() && !t.equals(t.toLowerCase(Locale.ROOT))) {
			return Value.text(t.toLowerCase(Locale.ROOT));
		}
		if ("minecraft:soundDevice".equals(id) && t.isEmpty()) {
			return Value.text("\"\"");
		}
		return v;
	}
}
