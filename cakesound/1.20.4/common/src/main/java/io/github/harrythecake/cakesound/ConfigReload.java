package io.github.harrythecake.cakesound;

/** CakeConfighub's reload hook ({@code cakeconfighub:reload} in the mod's metadata) and {@code /cakesound reload}. */
public final class ConfigReload {
	private ConfigReload() {
	}

	public static void cakeconfighubReloadConfig() {
		CakeSound.load();
	}
}
