package io.github.harrythecake.cakesound.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.harrythecake.cakesound.CakeSoundScreen;

/** Mod Menu's "configure" button opens CakeSound's screen. Mod Menu is optional; {@code /cakesound} does the same. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return CakeSoundScreen::new;
	}
}
