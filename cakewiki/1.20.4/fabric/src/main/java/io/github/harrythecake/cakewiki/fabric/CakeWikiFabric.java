package io.github.harrythecake.cakewiki.fabric;

import io.github.harrythecake.cakewiki.CakeWiki;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import io.github.harrythecake.cakewiki.InventoryButton;

/** Fabric's client entrypoint: Fabric API's key, tick and client-command hooks call the shared {@link CakeWiki}. */
public final class CakeWikiFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CakeWiki.init();
		KeyBindingHelper.registerKeyBinding(CakeWiki.openKey);
		ClientTickEvents.END_CLIENT_TICK.register(CakeWiki::onClientTick);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(CakeWiki.<FabricClientCommandSource>command(FabricClientCommandSource::sendFeedback)));
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			Runnable beforeRender = InventoryButton.afterInit(screen, Screens.getButtons(screen)::add);
			if (beforeRender != null) ScreenEvents.beforeRender(screen).register((s, c, mx, my, d) -> beforeRender.run());
		});
		CommandSelfTest.registerIfAsked();
	}
}
