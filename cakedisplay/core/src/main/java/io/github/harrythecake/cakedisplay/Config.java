package io.github.harrythecake.cakedisplay;

import com.google.gson.Gson;
import io.github.harrythecake.cakedisplay.platform.Services;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * config/cakedisplay/config.json5. The defaults give the look the Cakedition pack had with AsteorBar's mob health bars
 * (its shipped settings: 32 blocks, players and bosses on, full-health mobs shown, hidden behind walls). Created on
 * first launch; packs can ship their own. {@link #parse} and {@link #write} are plain Java for the tests.
 */
public final class Config {
	public boolean enabled = true;
	/** Blocks from the camera; farther mobs get no bar. */
	public double maxDistance = 32;
	public boolean showOnPlayers = true;
	public boolean showOnBosses = true;
	public boolean showOnArmorStands = false;
	/** Monsters (Monumenta's mobs are mostly these). */
	public boolean showOnHostile = true;
	/** Neutral mobs: wolves, iron golems, bees, … */
	public boolean showOnNeutral = true;
	/** Animals, villagers and the rest. */
	public boolean showOnPassive = true;
	/** Invisible mobs that wear armor or hold an item (you see those parts; on Monumenta they fight you). */
	public boolean showInvisibleWithGear = true;
	/** Invisible mobs with the glowing outline. */
	public boolean showInvisibleGlowing = true;
	/** Invisible or glowing mobs' bars get the frame colour {@link #markColor}. */
	public boolean markSpecial = true;
	/** "#AARRGGBB" frame colour of marked bars. */
	public String markColor = "#FFC080FF";
	/** Players' own distance limit in blocks (0 = maxDistance). */
	public double maxDistancePlayers = 0;
	/** Bosses' own distance limit in blocks (0 = maxDistance). */
	public double maxDistanceBosses = 0;
	/** Entity types that never get a bar: "minecraft:villager" or "villager". */
	public java.util.List<String> hideTypes = new java.util.ArrayList<>();
	/** Mob names that never get a bar (plain text, case ignored; "*Decoy", "Training*"). */
	public java.util.List<String> hideNames = new java.util.ArrayList<>();
	/** Mobs at full health (no absorption). */
	public boolean showOnFullHealth = true;
	/** Mobs at full health that have absorption hearts. */
	public boolean showOnFullHealthWithAbsorption = true;
	/** No bar for a mob you can't see (a wall between you): checked every few ticks, not every frame. */
	public boolean hideBehindWalls = true;
	/** The "health/max" text on the bar. */
	public boolean showText = true;
	/** The bar's template ({@link Look#STYLES}); "custom" draws with the size and colour settings below. */
	public String style = Look.CLASSIC;

	// Size and place, in the bar's own pixels (one pixel = scale blocks)
	public int barHalfWidth = 50;
	public int barHalfHeight = 3;
	public int borderWidth = 2;
	/** Blocks above the mob's head (negative = lower); used with every style. */
	public double offsetY = 0.2;
	public double scale = 0.015;
	public double textScale = 0.8;
	/** Text height relative to the bar, in bar pixels (negative = up). */
	public double textOffsetY = -2.75;

	// Colours, "#AARRGGBB"
	public String healthColorFull = "#AA008000";
	public String healthColorEmpty = "#AA800000";
	/** true: the health colour slides from healthColorFull to healthColorEmpty as health drops. */
	public boolean dynamicColor = true;
	public String healthColor = "#AA008000";
	public String absorptionColor = "#AAFFFF00";
	public String borderColor = "#55606060";
	public String emptyColor = "#33404040";
	/** Replaces the alpha of the health and absorption colours unless 0 (the frame and empty part keep theirs). */
	public int alpha = 180;

	private transient java.util.List<String> hideTypesFor;
	private transient java.util.List<String> hideNamesFor;
	private transient HideList hideListBuilt;

	/** The hide lists, built again only when a list changes. */
	public HideList hides() {
		if (hideListBuilt == null || hideTypesFor != hideTypes || hideNamesFor != hideNames) {
			hideTypesFor = hideTypes;
			hideNamesFor = hideNames;
			hideListBuilt = hideTypes.isEmpty() && hideNames.isEmpty() ? HideList.EMPTY : new HideList(hideTypes, hideNames);
		}
		return hideListBuilt;
	}

	static Path file() {
		return Services.PLATFORM.configDir().resolve(CakeDisplay.MOD_ID).resolve("config.json5");
	}

	static Config load() {
		Path file = file();
		try {
			if (!Files.exists(file)) {
				Config defaults = new Config();
				save(file, defaults);
				return defaults;
			}
			String text = Files.readString(file, StandardCharsets.UTF_8);
			Config config = parse(text);
			if (needsRewrite(text)) {
				save(file, config);  // a file from an older version: add the new settings, keep the values
			}
			return config;
		} catch (Exception e) {
			CakeDisplay.LOGGER.error("Could not read {}, using defaults: {}", file, e.toString());
			return new Config();
		}
	}

	/** Gson reads leniently, which allows the // comments; missing settings keep their defaults. */
	static Config parse(String json) {
		Config config = new Gson().fromJson(json, Config.class);
		if (config == null) {
			return new Config();
		}
		if (config.hideTypes == null) {
			config.hideTypes = new java.util.ArrayList<>();
		}
		if (config.hideNames == null) {
			config.hideNames = new java.util.ArrayList<>();
		}
		// a file from before 2026-12-01 had one "hideList" for both: split it (written back as the two lists)
		if (!json.contains("\"hideTypes\"") && !json.contains("\"hideNames\"")) {
			try {
				com.google.gson.JsonObject raw = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
				if (raw.has("hideList") && raw.get("hideList").isJsonArray()) {
					java.util.List<String> old = new java.util.ArrayList<>();
					raw.getAsJsonArray("hideList").forEach(e -> old.add(e.getAsString()));
					java.util.List<java.util.List<String>> split = HideList.splitOld(old);
					config.hideTypes = new java.util.ArrayList<>(split.get(0));
					config.hideNames = new java.util.ArrayList<>(split.get(1));
				}
			} catch (RuntimeException ignored) {
				// unreadable as plain JSON (comments): no old list taken over
			}
		}
		return config;
	}

	/** True when the file lacks a setting this version has. */
	static boolean needsRewrite(String text) {
		for (Field f : Config.class.getFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && !Modifier.isTransient(f.getModifiers()) && !text.contains("\"" + f.getName() + "\"")) {
				return true;
			}
		}
		return false;
	}

	static String write(Config c) {
		return """
				// CakeDisplay settings. Comments are allowed; trailing commas are not.
				{
				  // Health bars over mobs and players.
				  "enabled": %s,
				  // Blocks from you; farther mobs get no bar.
				  "maxDistance": %s,
				  "showOnPlayers": %s,
				  "showOnBosses": %s,
				  "showOnArmorStands": %s,
				  // Mob kinds: monsters, neutral mobs (wolves, golems, bees, …), animals/villagers/the rest.
				  "showOnHostile": %s,
				  "showOnNeutral": %s,
				  "showOnPassive": %s,
				  // Invisible mobs get a bar when they wear armor or hold an item, or when they glow.
				  "showInvisibleWithGear": %s,
				  "showInvisibleGlowing": %s,
				  // Bars of invisible or glowing mobs get this frame colour ("#AARRGGBB").
				  "markSpecial": %s,
				  "markColor": "%s",
				  // Own distance limits for players and bosses in blocks (0 = the same as maxDistance).
				  "maxDistancePlayers": %s,
				  "maxDistanceBosses": %s,
				  // Never a bar for these entity types ("minecraft:villager" or "villager").
				  "hideTypes": %s,
				  // Never a bar for mobs with these names (case ignored; * at the start/end matches any text:
				  // "*Decoy", "Training*").
				  "hideNames": %s,
				  // Mobs at full health, without and with absorption.
				  "showOnFullHealth": %s,
				  "showOnFullHealthWithAbsorption": %s,
				  // No bar for a mob behind a wall (checked a few times a second).
				  "hideBehindWalls": %s,
				  // The "health/max" text on the bar.
				  "showText": %s,
				  // Blocks above the head (negative = lower), with every style.
				  "offsetY": %s,
				  // The bar's look: "classic", "slim", "bold", "segmented", "numbers", or "custom" for the size and
				  // colour settings below (they are used only with "custom").
				  "style": "%s",
				  // Size and place, in the bar's own pixels (one pixel = "scale" blocks). The frame is half of
				  // borderWidth thick, the absorption frame all of it.
				  "barHalfWidth": %d,
				  "barHalfHeight": %d,
				  "borderWidth": %d,
				  "scale": %s,
				  "textScale": %s,
				  // Text height relative to the bar, in bar pixels (negative = up).
				  "textOffsetY": %s,
				  // Colours "#AARRGGBB". dynamicColor: the health colour slides from full to empty as health drops,
				  // else healthColor. alpha replaces the health and absorption colours' alpha unless 0.
				  "healthColorFull": "%s",
				  "healthColorEmpty": "%s",
				  "dynamicColor": %s,
				  "healthColor": "%s",
				  "absorptionColor": "%s",
				  "borderColor": "%s",
				  "emptyColor": "%s",
				  "alpha": %d
				}
				""".formatted(c.enabled, num(c.maxDistance), c.showOnPlayers, c.showOnBosses, c.showOnArmorStands,
				c.showOnHostile, c.showOnNeutral, c.showOnPassive, c.showInvisibleWithGear, c.showInvisibleGlowing,
				c.markSpecial, colorText(c.markColor, "#FFC080FF"), num(c.maxDistancePlayers), num(c.maxDistanceBosses),
				jsonList(c.hideTypes), jsonList(c.hideNames),
				c.showOnFullHealth, c.showOnFullHealthWithAbsorption, c.hideBehindWalls, c.showText, num(c.offsetY),
				styleId(c.style), c.barHalfWidth, c.barHalfHeight, c.borderWidth, num(c.scale), num(c.textScale), num(c.textOffsetY),
				c.healthColorFull, c.healthColorEmpty, c.dynamicColor, c.healthColor, c.absorptionColor, c.borderColor,
				c.emptyColor, c.alpha);
	}

	/** A "#AARRGGBB" / "#RRGGBB" colour safe to write between quotes, else {@code fallback}. */
	private static String colorText(String s, String fallback) {
		return s != null && s.matches("#?[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?") ? s : fallback;
	}

	/** A JSON array of strings, one line. */
	static String jsonList(java.util.List<String> list) {
		if (list == null || list.isEmpty()) {
			return "[]";
		}
		StringBuilder b = new StringBuilder("[");
		for (String e : list) {
			if (e == null) {
				continue;
			}
			if (b.length() > 1) {
				b.append(", ");
			}
			b.append(new Gson().toJson(e));
		}
		return b.append(']').toString();
	}

	/** A style id safe to write between quotes (a hand-edited odd value becomes "custom"). */
	private static String styleId(String s) {
		return s != null && s.matches("[a-z0-9_-]{1,32}") ? s : Look.CUSTOM;
	}

	/** Plain decimal without a locale (formatted() would use the system's decimal comma). */
	private static String num(double d) {
		return d == Math.rint(d) && Math.abs(d) < 1e9 ? Long.toString((long) d) : Double.toString(d);
	}

	static void save(Path file, Config config) throws Exception {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, write(config), StandardCharsets.UTF_8);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/** Saves to config/cakedisplay/config.json5 and makes it the live config. */
	public static void saveAndApply(Config config) {
		try {
			save(file(), config);
		} catch (Exception e) {
			CakeDisplay.LOGGER.error("Could not save {}: {}", file(), e.toString());
		}
		CakeDisplay.setConfig(config);
	}

	public Config copy() {
		return parse(write(this));
	}
}
