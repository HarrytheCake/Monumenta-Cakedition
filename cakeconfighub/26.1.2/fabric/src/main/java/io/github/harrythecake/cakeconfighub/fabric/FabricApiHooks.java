package io.github.harrythecake.cakeconfighub.fabric;

import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
import io.github.harrythecake.cakeconfighub.SharedSettingsClient;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Everything that uses Fabric API; loaded only when its modules are installed. */
final class FabricApiHooks {
	static final String KEY_MODULE = "fabric-key-mapping-api-v1";

	private FabricApiHooks() {
	}

	static void tick() {
		ClientTickEvents.END_CLIENT_TICK.register(CakeConfighubClient::endClientTick);
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		ClientLifecycleEvents.CLIENT_STOPPING.register(SharedSettingsClient::exit);
	}

	static void key() {
		KeyMappingHelper.registerKeyMapping(CakeConfighubClient.createOpenKey(KeyMapping.Category.register(CakeConfighubClient.KEY_CATEGORY)));
	}

	/** /cakeconfighub [reload | sync | status | help] ({@link CakeConfighubCommand}). Client-side, never sent to the server. */
	static void command() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				CakeConfighubCommand.<FabricClientCommandSource>build(FabricClientCommandSource::sendFeedback)));
	}
}
