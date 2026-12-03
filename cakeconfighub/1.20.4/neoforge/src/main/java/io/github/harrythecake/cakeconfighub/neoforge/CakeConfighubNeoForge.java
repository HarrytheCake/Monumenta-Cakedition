package io.github.harrythecake.cakeconfighub.neoforge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.SharedSettingsClient;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.ConfigScreenHandler;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.TickEvent;

/**
 * NeoForge entry (client only): the mod list's Config button and the key open the hub. No /cakeconfighub here
 * (NeoForge 20.4 would need a client-command mixin). The start run (pack defaults, shared settings' file sync) happens
 * earlier, in the Options constructor (common OptionsMixin); the exit sync on {@link GameShuttingDownEvent}.
 */
@Mod(CakeConfighub.MOD_ID)
public final class CakeConfighubNeoForge {
	public CakeConfighubNeoForge(IEventBus modBus) {
		if (FMLEnvironment.dist != Dist.CLIENT) {
			return;
		}
		ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> CakeConfighubClient.hubScreen(parent)));
		modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(CakeConfighubClient.OPEN_KEY));
		NeoForge.EVENT_BUS.addListener(TickEvent.ClientTickEvent.class, e -> {
			if (e.phase == TickEvent.Phase.END) {
				CakeConfighubClient.endClientTick(Minecraft.getInstance());
			}
		});
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, e -> SharedSettingsClient.exit(Minecraft.getInstance()));
	}
}
