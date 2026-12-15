package io.github.harrythecake.cakeconfighub;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakeconfighub} command (never sent to the server), for either loader's client command
 * source: bare = the hub (next tick, after the chat screen closed), {@code reload} (the config maps again; pack
 * defaults stay a startup thing), {@code status}, the shared-settings subcommands of {@link SharedChatCommands}
 * ({@code sync}, {@code use}, {@code put}, {@code off}, {@code favorite}, {@code profile new|delete},
 * {@code restore}, {@code confirm}, {@code shared}; ADR 0018), the join offer's {@code offer off|on|test}
 * ({@code test} = the line now, for testing), the welcome offer's {@code welcome [off|on|test]} (bare = its screen) and {@code help} (core {@link CommandHelp#withOffer()}).
 * {@code feedback} shows a line in the player's own chat. Every literal with children also runs bare, so a half-typed
 * command never reaches the server; a mistyped subcommand is answered by Fabric API on Fabric, here elsewhere.
 */
public final class CakeConfighubCommand {
	private CakeConfighubCommand() {
	}

	/** The tree for Forge/NeoForge (and tests): anything it doesn't know is answered here. */
	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		return build(feedback, true);
	}

	/**
	 * The tree; {@code catchUnknown} = answer unknown subcommands here (Forge/NeoForge: their client command handler
	 * sends them to the server). Fabric passes false: Fabric API answers them on the client itself.
	 */
	public static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback, boolean catchUnknown) {
		LiteralArgumentBuilder<S> root = LiteralArgumentBuilder.<S>literal(CommandHelp.ROOT)
				.executes(ctx -> {
					CakeConfighubClient.openNextTick();
					return 1;
				})
				.then(LiteralArgumentBuilder.<S>literal("reload")
						.executes(ctx -> {
							feedback.accept(ctx.getSource(), CakeConfighubClient.reloadMaps());
							return 1;
						})
						.then(SharedChatCommands.rest("reload", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("status")
						.executes(ctx -> {
							List<Component> lines = SharedCommands.status();
							lines.forEach(line -> feedback.accept(ctx.getSource(), line));
							return lines.size();
						})
						.then(SharedChatCommands.rest("status", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("offer")
						.executes(ctx -> JoinOfferClient.showOffer(line -> feedback.accept(ctx.getSource(), line)))
						.then(LiteralArgumentBuilder.<S>literal("off").executes(ctx -> JoinOfferClient.setOffer(false, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("on").executes(ctx -> JoinOfferClient.setOffer(true, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("test").executes(ctx -> JoinOfferClient.test(line -> feedback.accept(ctx.getSource(), line)))))
				.then(LiteralArgumentBuilder.<S>literal("welcome")
						.executes(ctx -> {
							CakeConfighubClient.openWelcomeNextTick();
							return 1;
						})
						.then(LiteralArgumentBuilder.<S>literal("off").executes(ctx -> WelcomeClient.set(false, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("on").executes(ctx -> WelcomeClient.set(true, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("test").executes(ctx -> WelcomeClient.test(line -> feedback.accept(ctx.getSource(), line)))))
				.then(LiteralArgumentBuilder.<S>literal("help")
						.executes(ctx -> {
							List<Component> lines = HelpLines.get();
							lines.forEach(line -> feedback.accept(ctx.getSource(), line));
							return lines.size();
						})
						.then(SharedChatCommands.rest("help", feedback)));
		return SharedChatCommands.attach(root, feedback, catchUnknown);
	}
}
