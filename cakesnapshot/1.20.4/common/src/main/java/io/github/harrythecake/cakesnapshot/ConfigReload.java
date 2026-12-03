package io.github.harrythecake.cakesnapshot;

/** CakeConfighub's reload hook ({@code cakeconfighub:reload} in the mod's metadata) and {@code /cakesnapshot reload}: reads settings and groups again. */
public final class ConfigReload {
	private ConfigReload() {
	}

	public static void cakeconfighubReloadConfig() {
		CakeSnapshot.load();
	}
}
