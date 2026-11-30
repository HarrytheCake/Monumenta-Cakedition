package io.github.harrythecake.cakeui;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakeui} command (typed by the player, never sent to the server; CakeUI itself still never
 * sends chat or commands), for either loader's client command source: bare = the settings screen, {@code reload} (the
 * config and the layout again, as the reload key does), {@code help} (core {@link CommandHelp}). {@code feedback}
 * shows a line in the player's own chat.
 */
public final class CakeUICommand {
	private CakeUICommand() {
	}

	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		return LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					Minecraft client = Minecraft.getInstance();
					// next tick: the chat screen closes after this command returns
					client.tell(() -> client.setScreen(new ConfigScreen(null)));
					return 1;
				})
				.then(EffectsCommand.build(feedback))
				.then(LiteralArgumentBuilder.<S>literal("reload").executes(ctx -> {
					EffectSettings.reload();
					Ui.reload();
					feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.reloaded", Ui.problems().size()));
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}
}
