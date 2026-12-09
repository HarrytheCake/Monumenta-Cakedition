package io.github.harrythecake.cakeprobe.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.harrythecake.cakeprobe.CakeProbe;
import io.github.harrythecake.cakeprobe.CommandHelp;
import io.github.harrythecake.cakeprobe.ConfigReload;
import io.github.harrythecake.cakeprobe.HelpLines;
import io.github.harrythecake.cakeprobe.Recorder;
import io.github.harrythecake.cakeprobe.StatusScreen;
import io.github.harrythecake.cakeprobe.mixin.AbstractContainerScreenAccessor;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/**
 * Fabric client entrypoint: two unbound keys (capture, record), {@code /cakeprobe}, chat item links, join / leave /
 * quit. Nothing here sends anything to the server.
 */
public final class CakeProbeFabric implements ClientModInitializer {
	private static final String CATEGORY = "key.categories.cakeprobe";

	@Override
	public void onInitializeClient() {
		CakeProbe.init();
		KeyMapping capture = key("capture");
		KeyMapping record = key("record");

		// outside screens: the main hand (Shift: the whole inventory)
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (capture.consumeClick()) {
				tell(mc, CakeProbe.message(Screen.hasShiftDown() ? CakeProbe.captureInventory(mc) : CakeProbe.captureHand(mc)));
			}
			while (record.consumeClick()) {
				tell(mc, CakeProbe.toggleRecording(mc));
			}
		});
		// in container screens: the hovered slot (Shift: the whole container)
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof AbstractContainerScreen<?> acs) {
				ScreenKeyboardEvents.afterKeyPress(screen).register((s, key, scancode, mods) -> {
					if (capture.matches(key, scancode)) {
						tell(mc, CakeProbe.message(Screen.hasShiftDown() ? CakeProbe.captureContainer(mc)
								: CakeProbe.captureHovered(mc, ((AbstractContainerScreenAccessor) acs).cakeprobe$hoveredSlot(),
										acs.getTitle().getString())));
					} else if (record.matches(key, scancode)) {
						tell(mc, CakeProbe.toggleRecording(mc));
					}
				});
			}
		});

		ClientReceiveMessageEvents.GAME.register((message, overlay) -> Recorder.onChat(message));
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> Recorder.onChat(message));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(() -> CakeProbe.onJoin(mc)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(CakeProbe::onLeave));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> CakeProbe.onStop());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				ClientCommandManager.literal(CommandHelp.ROOT)
						.executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							mc.tell(() -> mc.setScreen(new StatusScreen(null)));  // after the chat screen has closed
							return 1;
						})
						.then(ClientCommandManager.literal("item")
								.then(feedback("hand", mc -> CakeProbe.message(CakeProbe.captureHand(mc))))
								.then(feedback("inventory", mc -> CakeProbe.message(CakeProbe.captureInventory(mc))))
								.then(feedback("container", mc -> CakeProbe.message(CakeProbe.captureContainer(mc)))))
						.then(ClientCommandManager.literal("record")
								.then(feedback("start", CakeProbe::startRecording))
								.then(feedback("stop", mc -> CakeProbe.stopRecording()))
								.then(feedback("status", CakeProbe::status)))
						.then(ClientCommandManager.literal("open").executes(ctx -> {
							CakeProbe.openFolder(Minecraft.getInstance());
							return 1;
						}))
						.then(ClientCommandManager.literal("reload").executes(ctx -> {
							ConfigReload.cakeconfighubReloadConfig();
							ctx.getSource().sendFeedback(Component.translatable("cakeprobe.command.reloaded"));
							return 1;
						}))
						.then(ClientCommandManager.literal("help").executes(ctx -> {
							List<Component> lines = HelpLines.get();
							lines.forEach(ctx.getSource()::sendFeedback);
							return lines.size();
						}))));

		SelfTest.registerIfAsked();
		CommandSelfTest.registerIfAsked();
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> feedback(String name, Function<Minecraft, Component> action) {
		return ClientCommandManager.literal(name).executes(ctx -> {
			ctx.getSource().sendFeedback(action.apply(Minecraft.getInstance()));
			return 1;
		});
	}

	private static void tell(Minecraft mc, Component c) {
		if (mc.player != null) {
			mc.player.sendSystemMessage(c);
		}
	}

	private static KeyMapping key(String name) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.cakeprobe." + name, InputConstants.UNKNOWN.getValue(), CATEGORY));
	}
}
