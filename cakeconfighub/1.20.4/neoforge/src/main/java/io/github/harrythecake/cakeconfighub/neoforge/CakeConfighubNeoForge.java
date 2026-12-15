package io.github.harrythecake.cakeconfighub.neoforge;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.CakeConfighubClient;
import io.github.harrythecake.cakeconfighub.SharedKeyAccess;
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
		// shared settings: key bindings with this loader's own modifier keys
		SharedKeyAccess.useNativeModifiers(nativeModifiers());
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
