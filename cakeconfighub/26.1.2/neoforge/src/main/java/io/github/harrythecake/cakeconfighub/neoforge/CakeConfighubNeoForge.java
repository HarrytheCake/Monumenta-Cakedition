package io.github.harrythecake.cakeconfighub.neoforge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
import io.github.harrythecake.cakeconfighub.SharedKeyAccess;
import io.github.harrythecake.cakeconfighub.SharedSettingsClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

/**
 * NeoForge entry (client only): the mod list's Config button, the key and /cakeconfighub open the hub;
 * /cakeconfighub reload | sync | status | help. The start run (pack defaults, shared settings' file sync) happens
 * earlier, in the Options constructor (common OptionsMixin); the exit sync on {@link GameShuttingDownEvent}.
 */
@Mod(value = CakeConfighub.MOD_ID, dist = Dist.CLIENT)
public final class CakeConfighubNeoForge {
	public CakeConfighubNeoForge(IEventBus modBus, ModContainer container) {
		// shared settings: key bindings with this loader's own modifier keys
		SharedKeyAccess.useNativeModifiers(nativeModifiers());
		container.registerExtensionPoint(IConfigScreenFactory.class, (mc, parent) -> CakeConfighubClient.hubScreen(parent));
		KeyMapping.Category category = new KeyMapping.Category(CakeConfighubClient.KEY_CATEGORY);
		KeyMapping openKey = CakeConfighubClient.createOpenKey(category);
		modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
			e.registerCategory(category);
			e.register(openKey);
		});
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> CakeConfighubClient.endClientTick(Minecraft.getInstance()));
		// client-side commands (never sent to the server)
		NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, e -> e.getDispatcher().register(
				CakeConfighubCommand.<CommandSourceStack>build((source, line) -> source.sendSuccess(() -> line, false))));
		// chat buttons run /cakeconfighub only while it is a client command (NeoForge runs clicked client commands on the
		// client: ClientPacketListener.sendUnsignedCommand/sendUnattendedCommand); else a click would reach the server
		io.github.harrythecake.cakeconfighub.shared.SharedChat.setButtons(() -> {
			var d = net.neoforged.neoforge.client.ClientCommandHandler.getDispatcher();
			return d != null && d.getRoot().getChild(io.github.harrythecake.cakeconfighub.CommandHelp.ROOT) != null
					? io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons.RUN : io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons.NONE;
		});
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, e -> SharedSettingsClient.exit(Minecraft.getInstance()));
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
				net.neoforged.neoforge.client.settings.KeyModifier mod = switch (m) {
					case "control" -> net.neoforged.neoforge.client.settings.KeyModifier.CONTROL;
					case "shift" -> net.neoforged.neoforge.client.settings.KeyModifier.SHIFT;
					case "alt" -> net.neoforged.neoforge.client.settings.KeyModifier.ALT;
					default -> net.neoforged.neoforge.client.settings.KeyModifier.NONE;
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
