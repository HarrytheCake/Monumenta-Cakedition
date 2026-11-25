package io.github.harrythecake.caketext.collector.fabric;

import io.github.harrythecake.caketext.collector.ui.CollectorScreen;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu's "configure" button. Mod Menu is optional; {@code /cakecollector} opens the same screen. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return CollectorScreen::new;
	}
}
