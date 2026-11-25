package io.github.harrythecake.cakedisplay.fabric;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.HealthBars;
import io.github.harrythecake.cakedisplay.SettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Fabric client entrypoint: the config, the bars' draw after the entities, {@code /cakedisplay} (settings) and {@code /cakedisplay reload}. */
public final class CakeDisplayFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CakeDisplay.reloadConfig();
		// every bar recorded while the entities were drawn, in two batches (solid entity layers are already drawn)
		WorldRenderEvents.AFTER_ENTITIES.register(context -> HealthBars.flush(context.consumers() != null
				? context.consumers() : Minecraft.getInstance().renderBuffers().bufferSource()));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				ClientCommandManager.literal(io.github.harrythecake.cakedisplay.CommandHelp.ROOT)
						.executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							mc.tell(() -> mc.setScreen(new SettingsScreen(null)));  // after the chat screen closed
							return 1;
						})
						.then(ClientCommandManager.literal("edit").executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							if (!io.github.harrythecake.cakedisplay.design.CakeUILink.ready()) {
								ctx.getSource().sendError(Component.translatable("cakedisplay.command.needsCakeUI"));
								return 0;
							}
							mc.tell(() -> mc.setScreen(new io.github.harrythecake.cakedisplay.design.DesignEditorScreen(null)));
							return 1;
						}))
						.then(ClientCommandManager.literal("reload").executes(ctx -> {
							CakeDisplay.reloadConfig();
							io.github.harrythecake.cakedisplay.design.ActiveDesign.invalidate();
							ctx.getSource().sendFeedback(Component.translatable("cakedisplay.command.reloaded"));
							return 1;
						}))
						.then(ClientCommandManager.literal("help").executes(ctx -> {
							java.util.List<Component> lines = io.github.harrythecake.cakedisplay.HelpLines.get();
							lines.forEach(ctx.getSource()::sendFeedback);
							return lines.size();
						}))));
		if (SelfTest.ENABLED) {
			ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
		}
		CommandSelfTest.registerIfAsked();
	}
}
