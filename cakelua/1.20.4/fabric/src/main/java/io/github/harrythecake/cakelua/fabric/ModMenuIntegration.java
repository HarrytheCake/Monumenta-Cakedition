package io.github.harrythecake.cakelua.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.harrythecake.cakelua.client.CakeLuaClient;

/** Mod Menu's Configure button opens the script pack list. Only loaded when Mod Menu is installed. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return CakeLuaClient::listScreen;
	}
}
