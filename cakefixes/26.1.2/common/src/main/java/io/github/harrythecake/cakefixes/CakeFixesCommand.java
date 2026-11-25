package io.github.harrythecake.cakefixes;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakefixes} command (never sent to the server), for either loader's client command source:
 * bare = the settings screen, {@code reload} (the config file again, as CakeConfighub's hook), {@code help} (core
 * {@link CommandHelp}). {@code feedback} shows a line in the player's own chat.
 */
public final class CakeFixesCommand {
	private CakeFixesCommand() {
	}

	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		return LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					Minecraft client = Minecraft.getInstance();
					// next tick: the chat screen closes after this command returns
					client.schedule(() -> client.setScreen(new ConfigScreen(null)));
					return 1;
				})
				.then(LiteralArgumentBuilder.<S>literal("reload").executes(ctx -> {
					ConfigReload.cakeconfighubReloadConfig();
					feedback.accept(ctx.getSource(), Component.translatable("cakefixes.command.reloaded"));
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}
}
