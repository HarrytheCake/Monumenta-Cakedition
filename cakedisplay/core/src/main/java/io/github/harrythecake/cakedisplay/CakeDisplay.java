package io.github.harrythecake.cakedisplay;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** CakeDisplay: health bars over mobs and players. Holds the live config. */
public final class CakeDisplay {
	public static final String MOD_ID = "cakedisplay";
	public static final Logger LOGGER = LoggerFactory.getLogger("CakeDisplay");
	private static volatile Config config = new Config();

	private CakeDisplay() {
	}

	public static Config config() {
		return config;
	}

	public static void setConfig(Config c) {
		config = c;
	}

	/** Reads config/cakedisplay/config.json5 (writes it with the defaults when missing). */
	public static void reloadConfig() {
		config = Config.load();
	}
}
