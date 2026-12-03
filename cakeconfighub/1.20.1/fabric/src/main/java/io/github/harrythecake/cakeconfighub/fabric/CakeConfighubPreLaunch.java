package io.github.harrythecake.cakeconfighub.fabric;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.EarlyStart;
import io.github.harrythecake.cakeconfighub.configmap.HubSelfTestFiles;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * The start run on Fabric ({@link EarlyStart}): pack defaults (config/cakeconfighub/pack-defaults.json5) into other
 * mods' config files before those mods read them (ADR 0011, 0013), then the shared settings' start sync of those files
 * (ADR 0018; only when this instance joined a profile). Loads no Minecraft class; never throws.
 */
public final class CakeConfighubPreLaunch implements PreLaunchEntrypoint {
	@Override
	public void onPreLaunch() {
		if (CakeConfighub.SELF_TEST_FILES) {
			try {
				// the self-test's made-up map, file and pack defaults, so it can check this run and the hub screen
				HubSelfTestFiles.write(FabricLoader.getInstance().getConfigDir());
			} catch (Exception e) {
				CakeConfighub.LOGGER.warn("CakeConfighub self-test: hub files not written: {}", e.toString());
			}
		}
		EarlyStart.run("fabric preLaunch");
	}
}
