package io.github.harrythecake.cakeprobe.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.harrythecake.cakeprobe.StatusScreen;

/** Mod Menu's "configure" button opens CakeProbe's status screen. Mod Menu is optional; {@code /cakeprobe} does the same. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return StatusScreen::new;
	}
}
