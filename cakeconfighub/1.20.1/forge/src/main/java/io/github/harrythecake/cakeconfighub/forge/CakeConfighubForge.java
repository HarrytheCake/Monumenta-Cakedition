package io.github.harrythecake.cakeconfighub.forge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
import io.github.harrythecake.cakeconfighub.SharedKeyAccess;
import io.github.harrythecake.cakeconfighub.SharedSettingsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Forge 1.20.1 entry (client only): the mod list's Config button, the key and /cakeconfighub open the hub;
 * /cakeconfighub reload | sync | status | help. The start run (pack defaults, shared settings' file sync) happens
 * earlier, in the Options constructor (common OptionsMixin); the exit sync on {@link GameShuttingDownEvent}.
 */
@Mod(CakeConfighub.MOD_ID)
public final class CakeConfighubForge {
	public CakeConfighubForge() {
		if (FMLEnvironment.dist != Dist.CLIENT) {
			return;
		}
		// shared settings: key bindings with this loader's own modifier keys
		SharedKeyAccess.useNativeModifiers(nativeModifiers());
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> CakeConfighubClient.hubScreen(parent)));
		modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(CakeConfighubClient.OPEN_KEY));
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
			if (e.phase == TickEvent.Phase.END) {
				CakeConfighubClient.endClientTick(Minecraft.getInstance());
			}
		});
		// client-side commands (never sent to the server)
		MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(
				CakeConfighubCommand.<CommandSourceStack>build((source, line) -> source.sendSuccess(() -> line, false))));
		// chat buttons only fill the chat box here: Forge 1.20.1 sends a clicked command to the server
		// (ClientPacketListener.sendUnsignedCommand isn't patched), typed ones run as client commands
		io.github.harrythecake.cakeconfighub.shared.SharedChat.setButtons(() -> {
			var d = net.minecraftforge.client.ClientCommandHandler.getDispatcher();
			return d != null && d.getRoot().getChild(io.github.harrythecake.cakeconfighub.CommandHelp.ROOT) != null
					? io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons.SUGGEST : io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons.NONE;
		});
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		MinecraftForge.EVENT_BUS.addListener((GameShuttingDownEvent e) -> SharedSettingsClient.exit(Minecraft.getInstance()));
	}

	/** Forge/NeoForge's own modifier keys for shared settings (one per binding). */
	private static SharedKeyAccess.NativeModifiers nativeModifiers() {
		return new SharedKeyAccess.NativeModifiers() {
			@Override
			public java.util.List<String> get(net.minecraft.client.KeyMapping k) {
				return switch (k.getKeyModifier()) {
					case CONTROL -> java.util.List.of("control");
					case SHIFT -> java.util.List.of("shift");
					case ALT -> java.util.List.of("alt");
					default -> java.util.List.of();
				};
			}

			@Override
			public void set(net.minecraft.client.KeyMapping k, com.mojang.blaze3d.platform.InputConstants.Key key, java.util.List<String> modifiers) {
				String m = modifiers.isEmpty() ? "" : modifiers.get(0);
				net.minecraftforge.client.settings.KeyModifier mod = switch (m) {
					case "control" -> net.minecraftforge.client.settings.KeyModifier.CONTROL;
					case "shift" -> net.minecraftforge.client.settings.KeyModifier.SHIFT;
					case "alt" -> net.minecraftforge.client.settings.KeyModifier.ALT;
					default -> net.minecraftforge.client.settings.KeyModifier.NONE;
				};
				k.setKeyModifierAndCode(mod, key);
			}

			@Override
			public int max() {
				return 1;
			}
		};
	}
}
