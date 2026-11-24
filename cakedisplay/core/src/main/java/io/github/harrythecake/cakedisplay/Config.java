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
		return config == null ? new Config() : config;
	}

	/** True when the file lacks a setting this version has. */
	static boolean needsRewrite(String text) {
		for (Field f : Config.class.getFields()) {
			if (!Modifier.isStatic(f.getModifiers()) && !text.contains("\"" + f.getName() + "\"")) {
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
				c.showOnFullHealth, c.showOnFullHealthWithAbsorption, c.hideBehindWalls, c.showText, num(c.offsetY),
				styleId(c.style), c.barHalfWidth, c.barHalfHeight, c.borderWidth, num(c.scale), num(c.textScale), num(c.textOffsetY),
				c.healthColorFull, c.healthColorEmpty, c.dynamicColor, c.healthColor, c.absorptionColor, c.borderColor,
				c.emptyColor, c.alpha);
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
