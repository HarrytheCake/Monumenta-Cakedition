package io.github.harrythecake.cakefixes.fabric;

import io.github.harrythecake.cakefixes.CakeFixesCommand;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** Registers {@code /cakefixes} ({@link CakeFixesCommand}): client-side, never sent to the server. Loaded only with Fabric API. */
final class FabricCommand {
	private FabricCommand() {
	}

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				CakeFixesCommand.<FabricClientCommandSource>build(FabricClientCommandSource::sendFeedback)));
	}
}
