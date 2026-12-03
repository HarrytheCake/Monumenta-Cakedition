package io.github.harrythecake.cakeconfighub.neoforge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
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
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, e -> SharedSettingsClient.exit(Minecraft.getInstance()));
	}
}
