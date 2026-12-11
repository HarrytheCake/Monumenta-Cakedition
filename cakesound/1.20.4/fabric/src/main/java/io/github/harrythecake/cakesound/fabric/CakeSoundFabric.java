package io.github.harrythecake.cakesound.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.harrythecake.cakesound.CakeSound;
import io.github.harrythecake.cakesound.CakeSoundScreen;
import io.github.harrythecake.cakesound.CommandHelp;
import io.github.harrythecake.cakesound.ConfigReload;
import io.github.harrythecake.cakesound.HelpLines;
import io.github.harrythecake.cakesound.InventoryButton;
import io.github.harrythecake.cakesound.NowPlaying;
import io.github.harrythecake.cakesound.SelfTest;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

/** Fabric client entrypoint: keys (unbound), the tick, join/leave, the HUD line, resource reloads, {@code /cakesound}. */
public final class CakeSoundFabric implements ClientModInitializer {
	private static final String CATEGORY = "key.categories.cakesound";

	@Override
	public void onInitializeClient() {
		CakeSound.load();
		KeyMapping pause = key("pause");
		KeyMapping next = key("next");
		KeyMapping pin = key("pin");

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (pause.consumeClick()) {
				CakeSound.togglePause(mc);
			}
			while (next.consumeClick()) {
				CakeSound.next(mc);
			}
			while (pin.consumeClick()) {
				CakeSound.togglePin(mc);
			}
			CakeSound.tick(mc);
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> CakeSound.onJoin(mc));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(CakeSound::onLeave));
		HudRenderCallback.EVENT.register((g, delta) -> NowPlaying.render(g));
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			Runnable beforeRender = InventoryButton.afterInit(screen, Screens.getButtons(screen)::add);
			if (beforeRender != null) ScreenEvents.beforeRender(screen).register((s, c, mx, my, d) -> beforeRender.run());
		});
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return new ResourceLocation(CakeSound.MOD_ID, "catalog");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				CakeSound.invalidateCatalog();
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				ClientCommandManager.literal(CommandHelp.ROOT)
						.executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							mc.tell(() -> mc.setScreen(new CakeSoundScreen(null))); // after the chat screen has closed
							return 1;
						})
						.then(ClientCommandManager.literal("pause").executes(ctx -> {
							CakeSound.togglePause(Minecraft.getInstance());
							return 1;
						}))
						.then(ClientCommandManager.literal("next").executes(ctx -> {
							CakeSound.next(Minecraft.getInstance());
							return 1;
						}))
						.then(ClientCommandManager.literal("pin")
								.then(ClientCommandManager.argument("playlist", StringArgumentType.greedyString())
										.suggests((ctx, b) -> {
											CakeSound.playlistNames().forEach(b::suggest);
											return b.buildFuture();
										})
										.executes(ctx -> {
											String name = StringArgumentType.getString(ctx, "playlist");
											ctx.getSource().sendFeedback(CakeSound.pinByCommand(name));
											return 1;
										})))
						.then(ClientCommandManager.literal("unpin").executes(ctx -> {
							ctx.getSource().sendFeedback(CakeSound.unpinByCommand());
							return 1;
						}))
						.then(ClientCommandManager.literal("reload").executes(ctx -> {
							ConfigReload.cakeconfighubReloadConfig();
							ctx.getSource().sendFeedback(Component.translatable("cakesound.command.reloaded"));
							return 1;
						}))
						.then(ClientCommandManager.literal("help").executes(ctx -> {
							List<Component> lines = HelpLines.get();
							lines.forEach(ctx.getSource()::sendFeedback);
							return lines.size();
						}))));

		if (SelfTest.ENABLED) {
			ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
		}
		CommandSelfTest.registerIfAsked();
	}

	private static KeyMapping key(String name) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.cakesound." + name, InputConstants.UNKNOWN.getValue(), CATEGORY));
	}
}
