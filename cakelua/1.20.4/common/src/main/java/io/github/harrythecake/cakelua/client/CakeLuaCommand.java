package io.github.harrythecake.cakelua.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.harrythecake.cakelua.CommandHelp;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * The client-side {@code /cakelua} command (ADR 0015; never sent to the server), for either loader's client command
 * source: bare = the pack list (next tick, after the chat screen closed), {@code reload} (every pack again),
 * {@code reload <pack>} (one pack again), {@code help} (core {@link CommandHelp}). {@code feedback} shows a line in
 * the player's own chat.
 */
public final class CakeLuaCommand {
	private CakeLuaCommand() {
	}

	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		SuggestionProvider<S> packs = (ctx, b) -> {
			PackManager m = CakeLuaClient.manager();
			if (m != null) {
				for (PackManager.Entry e : m.entries()) {
					if (e.manifest() != null && e.id().startsWith(b.getRemaining())) b.suggest(e.id());
				}
			}
			return b.buildFuture();
		};
		return LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					CakeLuaClient.openListNextTick();
					return 1;
				})
				.then(LiteralArgumentBuilder.<S>literal("reload")
						.executes(ctx -> {
							feedback.accept(ctx.getSource(), CakeLuaClient.reloadAll());
							return 1;
						})
						.then(RequiredArgumentBuilder.<S, String>argument("pack", StringArgumentType.word()).suggests(packs)
								.executes(ctx -> {
									feedback.accept(ctx.getSource(), CakeLuaClient.reloadOne(StringArgumentType.getString(ctx, "pack")));
									return 1;
								})))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = CakeLuaClient.helpLines();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}
}
