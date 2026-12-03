package io.github.harrythecake.cakesnapshot.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.harrythecake.cakesnapshot.GroupsScreen;

/** Mod Menu's "configure" button opens the group list. Mod Menu is optional; {@code /cakesnapshot} does the same. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return GroupsScreen::new;
	}
}
