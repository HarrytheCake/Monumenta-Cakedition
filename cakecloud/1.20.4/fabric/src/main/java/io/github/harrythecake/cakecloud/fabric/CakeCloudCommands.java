package io.github.harrythecake.cakecloud.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakecloud.CloudService;
import io.github.harrythecake.cakecloud.mc.CakeCloudClient;
import io.github.harrythecake.cakecloud.mc.CloudScreen;
import io.github.harrythecake.cakecloud.mc.HelpLines;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The client-only {@code /cakecloud} command (Fabric's client commands never reach the game server): bare = the
 * settings screen, {@code sync} = Sync now, {@code status}, {@code help} (core {@code CommandHelp}, ADR 0015).
 */
final class CakeCloudCommands {
	private CakeCloudCommands() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommandManager.literal("cakecloud")
				.executes(ctx -> {
					// after the chat screen has closed
					Minecraft mc = Minecraft.getInstance();
					mc.tell(() -> mc.setScreen(new CloudScreen(null)));
					return 1;
				})
				.then(ClientCommandManager.literal("sync").executes(ctx -> {
					FabricClientCommandSource source = ctx.getSource();
					boolean started = CakeCloudClient.run(() -> CakeCloudClient.service().sync(), m -> say(source, m));
					if (!started) {
						source.sendError(Component.translatable("cakecloud.working"));
						return 0;
					}
					return 1;
				}))
				.then(ClientCommandManager.literal("status").executes(ctx -> {
					CloudService.Message m = CakeCloudClient.service().status();
					ctx.getSource().sendFeedback(Component.translatable(m.key(), m.args().toArray()));
					CloudService.Message last = CakeCloudClient.service().lastResult();
					if (last != null) {
						ctx.getSource().sendFeedback(CakeCloudClient.text(last));
					}
					return 1;
				}))
				.then(ClientCommandManager.literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(ctx.getSource()::sendFeedback);
					return lines.size();
				})));
	}

	private static void say(FabricClientCommandSource source, CloudService.Message m) {
		if (m.ok()) {
			source.sendFeedback(CakeCloudClient.text(m));
		} else {
			source.sendError(CakeCloudClient.text(m));
		}
	}
}
