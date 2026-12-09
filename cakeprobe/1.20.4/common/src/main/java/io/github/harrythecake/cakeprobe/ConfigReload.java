package io.github.harrythecake.cakeprobe;

/** CakeConfighub's reload hook ({@code cakeconfighub:reload} in the mod's metadata) and {@code /cakeprobe reload}. */
public final class ConfigReload {
	private ConfigReload() {
	}

	public static void cakeconfighubReloadConfig() {
		CakeProbe.loadConfig();
	}
}
