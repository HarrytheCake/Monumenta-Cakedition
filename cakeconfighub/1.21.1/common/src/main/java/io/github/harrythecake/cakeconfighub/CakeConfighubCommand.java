package io.github.harrythecake.cakeconfighub;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakeconfighub} command (never sent to the server), for either loader's client command
 * source: bare = the hub (next tick, after the chat screen closed), {@code reload} (the config maps again; pack
 * defaults stay a startup thing), {@code sync} (shared settings' Pull now) and {@code status} (ADR 0018), {@code help}
 * (core {@link CommandHelp#withShared()}). {@code feedback} shows a line in the player's own chat.
 */
public final class CakeConfighubCommand {
	private CakeConfighubCommand() {
	}

	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		return LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					CakeConfighubClient.openNextTick();
					return 1;
				})
				.then(LiteralArgumentBuilder.<S>literal("reload").executes(ctx -> {
					feedback.accept(ctx.getSource(), CakeConfighubClient.reloadMaps());
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("sync").executes(ctx -> {
					feedback.accept(ctx.getSource(), SharedCommands.sync());
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("status").executes(ctx -> {
					List<Component> lines = SharedCommands.status();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}
}
