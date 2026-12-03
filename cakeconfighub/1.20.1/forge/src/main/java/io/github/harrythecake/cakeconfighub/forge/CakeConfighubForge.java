package io.github.harrythecake.cakeconfighub.forge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.CakeConfighubCommand;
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
		// shared settings (ADR 0018): put this instance's changes into the profile when the game closes
		MinecraftForge.EVENT_BUS.addListener((GameShuttingDownEvent e) -> SharedSettingsClient.exit(Minecraft.getInstance()));
	}
}
