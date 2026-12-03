package io.github.harrythecake.cakesnapshot.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakesnapshot.CakeSnapshot;
import io.github.harrythecake.cakesnapshot.ConfigReload;
import io.github.harrythecake.cakesnapshot.GroupView;
import io.github.harrythecake.cakesnapshot.GroupsScreen;
import io.github.harrythecake.cakesnapshot.SelfTest;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Fabric client entrypoint: keys, the group view on container screens, command watching, {@code /cakesnapshot}. */
public final class CakeSnapshotFabric implements ClientModInitializer {
	private static final String CATEGORY = "key.categories.cakesnapshot";

	@Override
	public void onInitializeClient() {
		CakeSnapshot.load();
		GroupView.keyToggle = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.cakesnapshot.toggle", InputConstants.UNKNOWN.getValue(), CATEGORY));
		GroupView.keyPick = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.cakesnapshot.pick", InputConstants.UNKNOWN.getValue(), CATEGORY));
		for (int i = 0; i < GroupView.KEY_GROUP.length; i++) {
			GroupView.KEY_GROUP[i] = KeyBindingHelper.registerKeyBinding(
					new KeyMapping("key.cakesnapshot.group." + (i + 1), InputConstants.UNKNOWN.getValue(), CATEGORY));
		}

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			GroupView.tickKeys(mc);
			CakeSnapshot.tick(mc);
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> CakeSnapshot.onJoin(serverKey(mc)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> CakeSnapshot.onLeave());
		// watched only: the command still goes out exactly as typed
		ClientSendMessageEvents.COMMAND.register(CakeSnapshot::noteCommand);

		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!CakeSnapshot.hosts(screen)) {
				return;
			}
			CakeSnapshot.onScreenInit(screen);
			GroupView.onInit(screen);
			ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> GroupView.render(s, g, mx, my));
			ScreenMouseEvents.allowMouseClick(screen).register(GroupView::mouseClicked);
			ScreenMouseEvents.allowMouseRelease(screen).register(GroupView::mouseReleased);
			ScreenKeyboardEvents.allowKeyPress(screen).register(GroupView::keyPressed);
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				ClientCommandManager.literal(io.github.harrythecake.cakesnapshot.CommandHelp.ROOT)
						.executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							mc.tell(() -> mc.setScreen(new GroupsScreen(null))); // after the chat screen has closed
							return 1;
						})
						.then(ClientCommandManager.literal("reload").executes(ctx -> {
							ConfigReload.cakeconfighubReloadConfig();
							ctx.getSource().sendFeedback(Component.translatable("cakesnapshot.command.reloaded"));
							return 1;
						}))
						.then(ClientCommandManager.literal("help").executes(ctx -> {
							java.util.List<Component> lines = io.github.harrythecake.cakesnapshot.HelpLines.get();
							lines.forEach(ctx.getSource()::sendFeedback);
							return lines.size();
						}))));

		if (SelfTest.ENABLED) {
			ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
		}
		CommandSelfTest.registerIfAsked();
	}

	private static String serverKey(Minecraft mc) {
		if (mc.getCurrentServer() != null) {
			return mc.getCurrentServer().ip;
		}
		return mc.hasSingleplayerServer() ? "singleplayer" : "unknown";
	}
}
