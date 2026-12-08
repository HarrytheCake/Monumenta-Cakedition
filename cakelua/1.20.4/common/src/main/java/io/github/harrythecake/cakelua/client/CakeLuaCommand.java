package io.github.harrythecake.cakelua.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.harrythecake.cakelua.CommandHelp;
import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * The client-side {@code /cakelua} command (ADR 0015; never sent to the server), for either loader's client command
 * source: bare = the pack list (next tick, after the chat screen closed), {@code reload} (every pack again),
 * {@code reload <pack>} (one pack again), {@code run <pack> [words]} (the pack's {@code command} event, a press),
 * {@code dev on|off}, {@code eval <pack> <lua>} (dev mode, own world only), {@code help} (core {@link CommandHelp}).
 * {@code feedback} shows a line in the player's own chat. {@link #packCommands} adds {@code /<pack>} for every running
 * pack that listens for {@code command}, unless the server (or another client command) already has that name.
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
				.then(LiteralArgumentBuilder.<S>literal("run")
						.then(RequiredArgumentBuilder.<S, String>argument("pack", StringArgumentType.word()).suggests(packs)
								.executes(ctx -> run(ctx.getSource(), feedback, StringArgumentType.getString(ctx, "pack"), ""))
								.then(RequiredArgumentBuilder.<S, String>argument("words", StringArgumentType.greedyString())
										.executes(ctx -> run(ctx.getSource(), feedback, StringArgumentType.getString(ctx, "pack"),
												StringArgumentType.getString(ctx, "words"))))))
				.then(LiteralArgumentBuilder.<S>literal("dev")
						.then(LiteralArgumentBuilder.<S>literal("on").executes(ctx -> {
							DevMode.set(true);
							feedback.accept(ctx.getSource(), Component.translatable("cakelua.command.dev.on"));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<S>literal("off").executes(ctx -> {
							DevMode.set(false);
							feedback.accept(ctx.getSource(), Component.translatable("cakelua.command.dev.off"));
							return 1;
						})))
				.then(LiteralArgumentBuilder.<S>literal("eval")
						.then(RequiredArgumentBuilder.<S, String>argument("pack", StringArgumentType.word()).suggests(packs)
								.then(RequiredArgumentBuilder.<S, String>argument("lua", StringArgumentType.greedyString())
										.executes(ctx -> eval(ctx.getSource(), feedback, StringArgumentType.getString(ctx, "pack"),
												StringArgumentType.getString(ctx, "lua"))))))
				.then(LiteralArgumentBuilder.<S>literal("help").executes(ctx -> {
					List<Component> lines = CakeLuaClient.helpLines();
					lines.forEach(line -> feedback.accept(ctx.getSource(), line));
					return lines.size();
				}));
	}

	/** The pack's {@code command} handlers with the words and the whole text (a press: it may send once). */
	private static <S> int run(S source, BiConsumer<S, Component> feedback, String pack, String raw) {
		PackManager m = CakeLuaClient.manager();
		List<String> words = raw.isBlank() ? List.of() : new ArrayList<>(Arrays.asList(raw.trim().split("\s+")));
		if (m == null || !m.press(pack, GameEvent.COMMAND, words, raw)) {
			feedback.accept(source, Component.translatable("cakelua.command.noCommand", pack).withStyle(ChatFormatting.RED));
			return 0;
		}
		return 1;
	}

	/** {@code /cakelua eval}: Lua in a running pack, only with dev mode on and only in the player's own world. */
	private static <S> int eval(S source, BiConsumer<S, Component> feedback, String pack, String lua) {
		if (!DevMode.on()) {
			feedback.accept(source, Component.translatable("cakelua.command.eval.needsDev").withStyle(ChatFormatting.RED));
			return 0;
		}
		if (McGameView.modeNow() != Mode.OPEN) {
			feedback.accept(source, Component.translatable("cakelua.command.eval.needsOpen").withStyle(ChatFormatting.RED));
			return 0;
		}
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(pack);
		ScriptPack p = e == null ? null : e.pack();
		if (p == null || p.status() != ScriptPack.Status.RUNNING) {
			feedback.accept(source, Component.translatable("cakelua.command.unknownPack", pack).withStyle(ChatFormatting.RED));
			return 0;
		}
		Outcome o = p.eval(lua);
		if (o.status() == Outcome.Status.FAILED || o.status() == Outcome.Status.REFUSED) {
			String msg = o.failure() == null ? "?" : o.failure().message();
			feedback.accept(source, Component.translatable("cakelua.command.eval.failed", msg).withStyle(ChatFormatting.RED));
			return 0;
		}
		List<String> parts = new ArrayList<>();
		for (int i = 1; i <= o.values().count(); i++) parts.add(o.values().arg(i).toString());
		feedback.accept(source, Component.translatable("cakelua.command.eval.result", parts.isEmpty() ? "nil" : String.join(", ", parts)));
		return 1;
	}

	/** The root command names the server sent last (set when its command list arrives). */
	private static volatile java.util.Set<String> serverRoots = java.util.Set.of();

	public static void serverCommands(java.util.Set<String> names) {
		serverRoots = java.util.Set.copyOf(names);
		hinted.retainAll(serverRoots); // told once while the server keeps the name (new lists come on every shard change)
	}

	/** Packs already told about, while the server's lists keep having their name. */
	private static final java.util.Set<String> hinted = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/**
	 * Once per pack while the server keeps the name: when the server has a command with a running pack's name, a chat line
	 * (and a log line) says the pack's command is {@code /cakelua run <pack>} here, since {@code /<pack>} goes to the
	 * server. Called from the client tick. @return how many lines it showed.
	 */
	public static int hintServerNames(net.minecraft.client.Minecraft mc) {
		PackManager m = CakeLuaClient.manager();
		if (m == null || mc.player == null) return 0;
		int shown = 0;
		for (String id : m.commandPacks()) {
			if (!serverRoots.contains(id) || !hinted.add(id)) continue;
			org.slf4j.LoggerFactory.getLogger(io.github.harrythecake.cakelua.CakeLua.MOD_ID)
					.info("CakeLua: the server has its own /{}, so the {} pack's command is /{} run {} here", id, id, CommandHelp.ROOT, id);
			mc.gui.getChat().addMessage(Component.translatable("cakelua.command.serverHasName", id, CommandHelp.ROOT + " run " + id).withStyle(ChatFormatting.GRAY));
			shown++;
		}
		return shown;
	}

	/** Whether {@code /<pack>} is ours right now: the pack runs, listens for {@code command}, and the server has no such command. */
	public static boolean packCommandAvailable(String id) {
		PackManager m = CakeLuaClient.manager();
		return m != null && !serverRoots.contains(id) && m.commandPacks().contains(id);
	}

	/**
	 * {@code /<pack>} for every pack found (registered once per join, when Fabric builds its client commands). Each
	 * node is usable only while {@link #packCommandAvailable}: otherwise Brigadier treats it as unknown and Fabric
	 * passes the command on to the server, so a server command of the same name always wins. {@code taken} = names
	 * another client command already uses (skipped).
	 */
	public static <S> List<LiteralArgumentBuilder<S>> packCommands(Predicate<String> taken, BiConsumer<S, Component> feedback) {
		List<LiteralArgumentBuilder<S>> out = new ArrayList<>();
		PackManager m = CakeLuaClient.manager();
		if (m == null) return out;
		for (String id : m.usableIds()) {
			if (id.equals(CommandHelp.ROOT) || taken.test(id)) continue;
			out.add(LiteralArgumentBuilder.<S>literal(id)
					.requires(src -> packCommandAvailable(id))
					.executes(ctx -> run(ctx.getSource(), feedback, id, ""))
					.then(RequiredArgumentBuilder.<S, String>argument("words", StringArgumentType.greedyString())
							.executes(ctx -> run(ctx.getSource(), feedback, id, StringArgumentType.getString(ctx, "words")))));
		}
		return out;
	}
}
