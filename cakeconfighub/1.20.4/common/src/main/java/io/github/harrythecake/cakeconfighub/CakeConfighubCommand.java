package io.github.harrythecake.cakeconfighub;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /cakeconfighub} command (never sent to the server), for either loader's client command
 * source: bare = the hub (next tick, after the chat screen closed), {@code reload} (the config maps again; pack
 * defaults stay a startup thing), {@code sync} (shared settings' Pull now) and {@code status} (ADR 0018), {@code help}
 * (core {@link CommandHelp#withOffer()}); the join offer's {@code use <profile>} (join with "use the profile's
 * settings here"; the rest of the line is the name, in double quotes or not), {@code offer off|on|test} ({@code test} = the line now, for testing) and {@code shared}
 * (the Shared settings page on its join part).
 * {@code feedback} shows a line in the player's own chat. Every literal with children also runs bare, so a half-typed
 * command answers here instead of reaching the server as an unknown client command.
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
				.then(LiteralArgumentBuilder.<S>literal("use")
						.executes(ctx -> {
							feedback.accept(ctx.getSource(), Component.translatable("cakeconfighub.use.usage"));
							return 1;
						})
						.then(RequiredArgumentBuilder.<S, String>argument("profile", StringArgumentType.greedyString())
								.suggests((ctx, b) -> profiles(b))
								.executes(ctx -> JoinOfferClient.use(StringArgumentType.getString(ctx, "profile"),
										line -> feedback.accept(ctx.getSource(), line)))))
				.then(LiteralArgumentBuilder.<S>literal("offer")
						.executes(ctx -> JoinOfferClient.showOffer(line -> feedback.accept(ctx.getSource(), line)))
						.then(LiteralArgumentBuilder.<S>literal("off").executes(ctx -> JoinOfferClient.setOffer(false, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("on").executes(ctx -> JoinOfferClient.setOffer(true, line -> feedback.accept(ctx.getSource(), line))))
						.then(LiteralArgumentBuilder.<S>literal("test").executes(ctx -> JoinOfferClient.test(line -> feedback.accept(ctx.getSource(), line)))))
				.then(LiteralArgumentBuilder.<S>literal("shared").executes(ctx -> {
					CakeConfighubClient.openSharedNextTick();
					return 1;
				}))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}

	/** The profiles for {@code use}: names with a space suggested in quotes. */
	private static CompletableFuture<Suggestions> profiles(SuggestionsBuilder b) {
		String typed = b.getRemaining().toLowerCase(Locale.ROOT);
		try {
			for (String p : SharedSettings.storage().list()) {
				if (JoinOffer.useCommand(p) == null) {
					continue;  // a name with formatting codes or control characters (from another PC) isn't suggested
				}
				String shown = p.contains(" ") ? JoinOffer.quote(p) : p;
				if (shown.toLowerCase(Locale.ROOT).startsWith(typed) || p.toLowerCase(Locale.ROOT).startsWith(typed)) {
					b.suggest(shown);
				}
			}
		} catch (Exception e) {
			// no suggestions
		}
		return b.buildFuture();
	}
}
