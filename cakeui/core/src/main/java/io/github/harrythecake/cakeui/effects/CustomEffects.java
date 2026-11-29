package io.github.harrythecake.cakeui.effects;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Text and icons for status effects, independent of the game version: which vanilla icon a Monumenta custom
 * effect borrows ("Damage Dealt" draws Strength's), the letter badge for the rest, power and time text, and
 * the order effects are listed in.
 */
public final class CustomEffects {
	/** A custom effect's name (lower case) → {icon when good, icon when bad}; null = a badge. */
	private static final Map<String, String[]> ALIASES = Map.ofEntries(
			pair("speed", "speed", "slowness"),
			pair("movement speed", "speed", "slowness"),
			pair("slowness", "speed", "slowness"),
			pair("slow", "speed", "slowness"),
			pair("attack speed", "haste", "mining_fatigue"),
			pair("haste", "haste", "mining_fatigue"),
			pair("mining fatigue", "haste", "mining_fatigue"),
			pair("damage dealt", "strength", "weakness"),
			pair("damage", "strength", "weakness"),
			pair("melee damage", "strength", "weakness"),
			pair("strength", "strength", "weakness"),
			pair("weakness", "strength", "weakness"),
			pair("resistance", "resistance", null),
			pair("damage resistance", "resistance", null),
			pair("regeneration", "regeneration", "poison"),
			pair("regen", "regeneration", "poison"),
			pair("healing", "instant_health", null),
			pair("healing received", "instant_health", null),
			pair("max health", "health_boost", null),
			pair("health boost", "health_boost", null),
			pair("absorption", "absorption", null),
			pair("fire immunity", "fire_resistance", null),
			pair("fire resistance", "fire_resistance", null),
			pair("jump boost", "jump_boost", null),
			pair("bad luck", "unluck", "unluck"),
			pair("dolphin's grace", "dolphins_grace", null));

	private static Map.Entry<String, String[]> pair(String name, @Nullable String good, @Nullable String bad) {
		return Map.entry(name, new String[] {good == null ? null : "minecraft:" + good, bad == null ? null : "minecraft:" + bad});
	}

	private CustomEffects() {
	}

	/**
	 * The vanilla effect whose icon a custom effect borrows, or null for a badge: a known Monumenta name, else a
	 * vanilla effect of the same name ("Night Vision" → minecraft:night_vision) when {@code exists} knows the id.
	 */
	@Nullable
	public static String iconFor(String name, boolean good, Predicate<String> exists) {
		String key = name.trim().toLowerCase(Locale.ROOT);
		String[] alias = ALIASES.get(key);
		if (alias != null) {
			return good ? alias[0] : alias[1];
		}
		String id = "minecraft:" + key.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
		return id.length() > "minecraft:".length() && exists.test(id) ? id : null;
	}

	/** One or two letters for a badge: the initials of the first two words ("Knockback Resistance" → "KR"), or "St" for "Stasis". */
	public static String badge(String name) {
		List<String> words = new ArrayList<>();
		for (String w : name.trim().split("[^\\p{L}\\p{N}]+")) {
			if (!w.isEmpty()) {
				words.add(w);
			}
		}
		if (words.isEmpty()) {
			return "?";
		}
		if (words.size() == 1) {
			String w = words.get(0);
			return w.length() == 1 ? w.toUpperCase(Locale.ROOT)
					: w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1, 2).toLowerCase(Locale.ROOT);
		}
		return (words.get(0).substring(0, 1) + words.get(1).substring(0, 1)).toUpperCase(Locale.ROOT);
	}

	/**
	 * Whether a custom effect is good for the player: its own good/bad mark agrees with its power's sign (a bad
	 * effect with negative power, e.g. "-10% Vulnerability", is a good thing). Power 0 = the mark alone.
	 */
	public static boolean good(boolean positive, double power) {
		return positive == (power >= 0);
	}

	/** A custom effect's power as text: "+10%", "-2.5", or "" when it has none. */
	public static String power(double power, boolean percent, boolean positive) {
		if (power == 0 || Double.isNaN(power)) {
			return "";
		}
		String sign = positive == (power > 0) ? "+" : "-";
		double a = Math.abs(power);
		String num = a == Math.rint(a) ? Long.toString((long) a) : String.format(Locale.ROOT, "%.2f", a).replaceAll("0+$", "").replaceAll("\\.$", "");
		return sign + num + (percent ? "%" : "");
	}

	/** Time left as "0:05", "12:34", "1:02:03"; negative = infinite ("∞"). */
	public static String time(long millis) {
		if (millis < 0) {
			return "∞";
		}
		long s = (millis + 999) / 1000; // vanilla rounds up: 0.2 s left still shows 0:01
		long h = s / 3600;
		long m = s % 3600 / 60;
		long sec = s % 60;
		return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
	}

	/** The list order: good effects first, then bad; within each, vanilla before custom; otherwise as given. */
	public static List<EffectEntry> order(List<EffectEntry> in) {
		List<EffectEntry> out = new ArrayList<>(in.size());
		for (int pass = 0; pass < 4; pass++) {
			boolean good = pass < 2;
			boolean custom = pass % 2 == 1;
			for (EffectEntry e : in) {
				if (e.good() == good && e.custom() == custom) {
					out.add(e);
				}
			}
		}
		return out;
	}

	/** Which effects a {@code source} keeps: "all", "vanilla" or "monumenta" (custom only). */
	public static boolean shows(String source, EffectEntry e) {
		return switch (source) {
			case "vanilla" -> !e.custom();
			case "monumenta" -> e.custom();
			default -> true;
		};
	}
}
