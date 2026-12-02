package io.github.harrythecake.cakecloud.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.harrythecake.cakecloud.mc.CloudScreen;

/** Mod Menu's "configure" button opens CakeCloud's settings. Mod Menu is optional; {@code /cakecloud} does the same. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return CloudScreen::new;
	}
}
