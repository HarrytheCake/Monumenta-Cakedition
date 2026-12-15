package io.github.harrythecake.cakeconfighub.fabric;

import io.github.harrythecake.cakeconfighub.EarlyStart;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * The start run on Fabric ({@link EarlyStart}): pack defaults (config/cakeconfighub/pack-defaults.json5) into other
 * mods' config files before those mods read them (ADR 0011, 0013), then the shared settings' start sync of those files
 * (ADR 0018; only when this instance joined a profile). Loads no Minecraft class; never throws.
 */
public final class CakeConfighubPreLaunch implements PreLaunchEntrypoint {
	@Override
	public void onPreLaunch() {
		EarlyStart.run("fabric preLaunch");
	}
}
