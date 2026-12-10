package io.github.harrythecake.cakeconfighub;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudChat;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SharedChat;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The shared-settings subcommands of {@code /cakeconfighub} (core {@link SharedChat}; author, 2026-12-09: everything
 * the Shared settings page does to join or leave a profile, from chat): {@code sync}, {@code use}, {@code put},
 * {@code off}, {@code favorite}, {@code profile new|delete}, {@code restore}, {@code confirm}, {@code shared}, and
 * {@code cloud …} (core {@link CloudChat}, ADR 0025; only while the pack hasn't turned the cloud off). Every
 * literal with children also runs bare, and text after a subcommand that takes nothing is answered here. With
 * {@code catchUnknown} (Forge/NeoForge, whose client command handler sends an unknown subcommand to the server, profile
 * name and all) anything else typed after {@code /cakeconfighub} or {@code profile} is answered here too; Fabric API
 * answers those on the client itself, and a catch-all argument beside the literals would make it log Brigadier
 * "Ambiguity" warnings at every join. Client commands only, never sent.
 */
public final class SharedChatCommands {
	/** The game side of core's commands: the page's own join and Restore, on the next client tick. */
	static final SharedChat.Client CLIENT = new SharedChat.Client() {
		@Override
		public void later(Runnable r) {
			CakeConfighubClient.later(r);
		}

		@Override
		public SyncEngine.Result join(String profile, boolean use) {
			return SharedSettingsClient.join(Minecraft.getInstance(), profile, use);
		}

		@Override
		public boolean restore(Backups.Backup backup) throws IOException {
			return SharedSettingsClient.restore(Minecraft.getInstance(), backup);
		}
	};
	private static final int KEPT = 30;
	private static final Deque<ChatReply.Line> recentLines = new ArrayDeque<>();
	private static final Deque<Component> recent = new ArrayDeque<>();

	private SharedChatCommands() {
	}

	/** Adds the subcommands to the {@code /cakeconfighub} tree. */
	static <S> LiteralArgumentBuilder<S> attach(LiteralArgumentBuilder<S> root, BiConsumer<S, Component> feedback, boolean catchUnknown) {
		LiteralArgumentBuilder<S> profile = LiteralArgumentBuilder.<S>literal("profile")
				.executes(ctx -> SharedChat.newProfile("", out(feedback, ctx)))
				.then(LiteralArgumentBuilder.<S>literal("new")
						.executes(ctx -> SharedChat.newProfile("", out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, String>argument("profile", StringArgumentType.greedyString())
								.executes(ctx -> SharedChat.newProfile(name(ctx), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("delete")
						.executes(ctx -> SharedChat.deleteProfile("", out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> SharedChat.deleteProfile(name(ctx), out(feedback, ctx)))));
		if (catchUnknown) {
			profile.then(rest("profile", feedback));
			// anything else after /cakeconfighub: answered here, never sent to the server
			root.then(RequiredArgumentBuilder.<S, String>argument("unknown", StringArgumentType.greedyString())
					.executes(ctx -> SharedChat.unknown(StringArgumentType.getString(ctx, "unknown"), out(feedback, ctx))));
		}
		root.then(profile).then(LiteralArgumentBuilder.<S>literal("sync")
						.executes(ctx -> {
							out(feedback, ctx).accept(SharedCommands.sync());
							return 1;
						})
						.then(rest("sync", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("use")
						.executes(ctx -> SharedChat.use("", CLIENT, out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> SharedChat.use(name(ctx), CLIENT, out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("put")
						.executes(ctx -> SharedChat.put("", CLIENT, out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> SharedChat.put(name(ctx), CLIENT, out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("off")
						.executes(ctx -> SharedChat.off(out(feedback, ctx)))
						.then(rest("off", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("favorite")
						.executes(ctx -> SharedChat.favorite("", out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> SharedChat.favorite(name(ctx), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("restore")
						.executes(ctx -> SharedChat.restore(null, CLIENT, out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, Integer>argument("number", IntegerArgumentType.integer())
								.executes(ctx -> SharedChat.restore(IntegerArgumentType.getInteger(ctx, "number"), CLIENT, out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal(SharedChat.CONFIRM)
						.executes(ctx -> SharedChat.confirm("", out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, String>argument("id", StringArgumentType.greedyString())
								.executes(ctx -> SharedChat.confirm(StringArgumentType.getString(ctx, "id"), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("shared")
						.executes(ctx -> {
							CakeConfighubClient.openSharedNextTick();
							return 1;
						})
						.then(rest("shared", feedback)));
		if (Cloud.enabled()) {
			root.then(cloud(feedback, catchUnknown));
		}
		return root;
	}

	/**
	 * {@code cloud [status|server|signin|pair|create|key|sync|slots|tick|untick|replace|share|unshare|shares|shared|web|signout|delete]} (ADR 0025): never
	 * registered while the pack switch has the cloud off, so nothing of it exists then. Every press goes to the server
	 * in the background; the answer comes as another chat line.
	 */
	static <S> LiteralArgumentBuilder<S> cloud(BiConsumer<S, Component> feedback, boolean catchUnknown) {
		LiteralArgumentBuilder<S> cloud = LiteralArgumentBuilder.<S>literal(CloudChat.SUB)
				.executes(ctx -> CloudChat.status(out(feedback, ctx)))
				.then(LiteralArgumentBuilder.<S>literal("status")
						.executes(ctx -> CloudChat.status(out(feedback, ctx)))
						.then(rest("cloud status", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("server")
						.executes(ctx -> CloudChat.server("", out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, String>argument("address", StringArgumentType.greedyString())
								.executes(ctx -> CloudChat.server(StringArgumentType.getString(ctx, "address"), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("signin")
						.executes(ctx -> CloudChat.signIn(out(feedback, ctx)))
						.then(rest("cloud signin", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("pair")
						.executes(ctx -> CloudChat.pair("", out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, String>argument("code", StringArgumentType.greedyString())
								.executes(ctx -> CloudChat.pair(StringArgumentType.getString(ctx, "code"), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("sync")
						.executes(ctx -> CloudChat.sync(out(feedback, ctx)))
						.then(rest("cloud sync", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("slots")
						.executes(ctx -> CloudChat.slots(out(feedback, ctx)))
						.then(rest("cloud slots", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("tick")
						.executes(ctx -> CloudChat.tick("", true, out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.tick(name(ctx), true, out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("untick")
						.executes(ctx -> CloudChat.tick("", false, out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.tick(name(ctx), false, out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("replace")
						.executes(ctx -> CloudChat.replace(0, "", out(feedback, ctx)))
						.then(RequiredArgumentBuilder.<S, Integer>argument("slot", IntegerArgumentType.integer(0, 99))
								.executes(ctx -> CloudChat.replace(IntegerArgumentType.getInteger(ctx, "slot"), "", out(feedback, ctx)))
								.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.replace(IntegerArgumentType.getInteger(ctx, "slot"), name(ctx),
										out(feedback, ctx))))))
				.then(LiteralArgumentBuilder.<S>literal("create")
						.executes(ctx -> CloudChat.create(out(feedback, ctx)))
						.then(rest("cloud create", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("key")
						.executes(ctx -> CloudChat.key(out(feedback, ctx)))
						.then(LiteralArgumentBuilder.<S>literal("new")
								.executes(ctx -> CloudChat.keyNew(out(feedback, ctx))))
						.then(RequiredArgumentBuilder.<S, String>argument("key", StringArgumentType.greedyString())
								.executes(ctx -> CloudChat.keyIn(StringArgumentType.getString(ctx, "key"), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("share")
						.executes(ctx -> CloudChat.share("", out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.share(name(ctx), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("unshare")
						.executes(ctx -> CloudChat.unshare("", out(feedback, ctx)))
						.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.unshare(name(ctx), out(feedback, ctx)))))
				.then(LiteralArgumentBuilder.<S>literal("shares")
						.executes(ctx -> CloudChat.shares(out(feedback, ctx)))
						.then(rest("cloud shares", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("shared")
						.executes(ctx -> CloudChat.shared(out(feedback, ctx)))
						.then(LiteralArgumentBuilder.<S>literal("add")
								.executes(ctx -> CloudChat.sharedAdd("", out(feedback, ctx)))
								.then(RequiredArgumentBuilder.<S, String>argument("link", StringArgumentType.greedyString())
										.executes(ctx -> CloudChat.sharedAdd(StringArgumentType.getString(ctx, "link"), out(feedback, ctx)))))
						.then(LiteralArgumentBuilder.<S>literal("update")
								.executes(ctx -> CloudChat.sharedUpdate("", out(feedback, ctx)))
								.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.sharedUpdate(name(ctx), out(feedback, ctx)))))
						.then(LiteralArgumentBuilder.<S>literal("forget")
								.executes(ctx -> CloudChat.sharedForget("", out(feedback, ctx)))
								.then(SharedChatCommands.<S>profileArgument(ctx -> CloudChat.sharedForget(name(ctx), out(feedback, ctx)))))
						.then(rest("cloud shared", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("web")
						.executes(ctx -> CloudChat.web(out(feedback, ctx)))
						.then(rest("cloud web", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("signout")
						.executes(ctx -> CloudChat.signOut(out(feedback, ctx)))
						.then(rest("cloud signout", feedback)))
				.then(LiteralArgumentBuilder.<S>literal("delete")
						.executes(ctx -> CloudChat.delete(out(feedback, ctx)))
						.then(rest("cloud delete", feedback)));
		if (catchUnknown) {
			cloud.then(rest("cloud", feedback));
		}
		return cloud;
	}

	/** After a subcommand that takes nothing more: what follows is answered as unknown. */
	static <S> RequiredArgumentBuilder<S, String> rest(String sub, BiConsumer<S, Component> feedback) {
		return RequiredArgumentBuilder.<S, String>argument("rest", StringArgumentType.greedyString())
				.executes(ctx -> SharedChat.unknown(sub + " " + StringArgumentType.getString(ctx, "rest"), out(feedback, ctx)));
	}

	private interface Run<S> {
		int run(CommandContext<S> ctx);
	}

	/** {@code <profile>}: the rest of the line, a Brigadier quoted string or plain; the profiles suggested. */
	private static <S> RequiredArgumentBuilder<S, String> profileArgument(Run<S> run) {
		return RequiredArgumentBuilder.<S, String>argument("profile", StringArgumentType.greedyString())
				.suggests((ctx, b) -> profiles(b))
				.executes(run::run);
	}

	private static String name(CommandContext<?> ctx) {
		return StringArgumentType.getString(ctx, "profile");
	}

	/** Where a command's answer goes: rendered into the player's own chat, kept for the self-tests. */
	static <S> Consumer<ChatReply.Line> out(BiConsumer<S, Component> feedback, CommandContext<S> ctx) {
		S source = ctx.getSource();
		return line -> {
			Component c = ChatLines.render(line);
			synchronized (recent) {
				recentLines.addLast(line);
				recent.addLast(c);
				while (recent.size() > KEPT) {
					recent.removeFirst();
					recentLines.removeFirst();
				}
			}
			feedback.accept(source, c);
		};
	}

	/** The profiles for a {@code <profile>} argument: names with a space suggested in quotes. */
	static CompletableFuture<Suggestions> profiles(SuggestionsBuilder b) {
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

	// ---- for the self-tests ----

	/** The newest answers (core lines), oldest first. */
	public static List<ChatReply.Line> recentLines() {
		synchronized (recent) {
			return new ArrayList<>(recentLines);
		}
	}

	/** The newest answers as shown in chat, oldest first. */
	public static List<Component> recent() {
		synchronized (recent) {
			return new ArrayList<>(recent);
		}
	}

	public static void clearRecent() {
		synchronized (recent) {
			recent.clear();
			recentLines.clear();
		}
	}
}
