package io.github.harrythecake.cakecloud.fabric;

import io.github.harrythecake.cakecloud.mc.CakeCloudClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Fabric client entrypoint: {@code /cakecloud} ({@link CakeCloudCommands}) and, in a dev client, the self-test. Nothing
 * else runs at start: no network until the player presses Pair or Sync now.
 */
public final class CakeCloudFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CakeCloudClient.init();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> CakeCloudCommands.register(dispatcher));
		if (SelfTest.MODE != null) {
			ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
		}
	}
}
