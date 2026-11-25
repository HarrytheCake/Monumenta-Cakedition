package io.github.harrythecake.cakecosmetic;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakecosmetic} command (never sent to the server), for either loader's client command source:
 * bare = the background gallery, {@code reload} (config.json5 and rules.json5 again, as opening the gallery does; the
 * backgrounds pick again), {@code help} (core {@link CommandHelp}). {@code feedback} shows a line in the player's own
 * chat.
 */
public final class CakeCosmeticCommand {
	private CakeCosmeticCommand() {
	}

	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		return LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					Minecraft client = Minecraft.getInstance();
					// next tick: the chat screen closes after this command returns
					client.schedule(() -> client.setScreen(GalleryScreen.open(null)));
					return 1;
				})
				.then(LiteralArgumentBuilder.<S>literal("reload").executes(ctx -> {
					Unlocks.reloadFiles();
					MenuBackground.invalidate();
					LoadingBackground.invalidate();
					feedback.accept(ctx.getSource(), Component.translatable("cakecosmetic.command.reloaded"));
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}
}
