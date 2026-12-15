package io.github.harrythecake.cakeconfighub.fabric;

import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
import io.github.harrythecake.cakeconfighub.CommandHelp;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import io.github.harrythecake.cakeconfighub.SharedSettingsClient;
import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SharedChat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

/** Everything that uses Fabric API; loaded only when its modules are installed. */
final class FabricApiHooks {
	static final String KEY_MODULE = "fabric-key-binding-api-v1";

	private FabricApiHooks() {
	}

	static void tick() {
		ClientTickEvents.END_CLIENT_TICK.register(CakeConfighubClient::endClientTick);
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		ClientLifecycleEvents.CLIENT_STOPPING.register(SharedSettingsClient::exit);
	}

	static void key() {
		KeyBindingHelper.registerKeyBinding(CakeConfighubClient.OPEN_KEY);
	}

	/** /cakeconfighub [reload | sync | status | use | put | off | favorite | profile | restore | confirm | offer | shared | help] ({@link CakeConfighubCommand}). Client-side, never sent to the server. */
	static void command() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				CakeConfighubCommand.<FabricClientCommandSource>build(FabricClientCommandSource::sendFeedback, false)));
		// the join offer's buttons run /cakeconfighub: only while it is a client command in Fabric's dispatcher (else a
		// click would send the command line, profile name and all, to the server)
		JoinOffer.setCommandCheck(FabricApiHooks::registered);
		// the chat commands' buttons too (Fabric API keeps clicked client commands on the client)
		SharedChat.setButtons(() -> registered() ? ChatReply.Buttons.RUN : ChatReply.Buttons.NONE);
		CommandSelfTest.registerIfAsked();
		WelcomeSelfTest.registerIfAsked();
	}

	/** Whether /cakeconfighub is in Fabric API's client dispatcher right now (it exists only in a world). */
	private static boolean registered() {
		var d = ClientCommandManager.getActiveDispatcher();
		return d != null && d.getRoot().getChild(CommandHelp.ROOT) != null;
	}
}
