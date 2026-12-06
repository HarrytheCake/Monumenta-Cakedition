package io.github.harrythecake.cakechat;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * The edit commands under {@code /cakechat} (0.5.0): {@code get}/{@code set} for every plain setting,
 * {@code window list|add|<w> get|set|remove} and {@code tab <w> list|add|<t> get|set|move|remove}, plus
 * {@code confirm <id>} behind the [Confirm] button a remove prints. What they change is core {@link ChatEdits} /
 * {@link ConfigPaths}; each change saves the file and rebuilds the windows at once, like the settings screen's save.
 *
 * <p>Client commands only: nothing here sends to the server. Clickable lines either put a command into the chat
 * field to edit (SUGGEST_COMMAND) or run a {@code /cakechat} command, which Fabric (and on NeoForge 1.20.4 our
 * {@code ClientPacketListenerMixin}) runs on the client.
 */
public final class EditCommands {
	private static final long CONFIRM_MILLIS = 60_000;
	private static final Map<Integer, Pending> PENDING = new HashMap<>();
	private static int nextId = 1;

	/** A remove waiting for its [Confirm] click; {@code action} answers what happened. */
	private record Pending(long until, Supplier<Component> action) {
	}

	private EditCommands() {
	}

	static <S> LiteralArgumentBuilder<S> attach(LiteralArgumentBuilder<S> root, Function<String, LiteralArgumentBuilder<S>> literal,
			BiConsumer<S, Component> feedback) {
		Out<S> out = new Out<>(feedback);
		SuggestionProvider<S> configPaths = (ctx, b) -> suggest(b, ConfigPaths.paths(CakeChat.config(), ChatEdits.CONFIG));
		SuggestionProvider<S> configHints = (ctx, b) -> suggest(b,
				ConfigPaths.hints(CakeChat.config(), ChatEdits.CONFIG, StringArgumentType.getString(ctx, "setting")));
		SuggestionProvider<S> windowRefs = (ctx, b) -> {
			List<String> refs = new ArrayList<>();
			for (int i = 1; i <= CakeChat.config().windows.size(); i++) {
				refs.add(Integer.toString(i));
			}
			refs.add(ChatEdits.MAIN);
			return suggest(b, refs);
		};
		SuggestionProvider<S> windowPaths = (ctx, b) -> suggest(b, ConfigPaths.paths(new ChatConfig.Window(), ChatEdits.WINDOW));
		SuggestionProvider<S> windowHints = (ctx, b) -> {
			ChatConfig.Window w = window(ctx);
			return suggest(b, w == null ? List.of() : ConfigPaths.hints(w, ChatEdits.WINDOW, StringArgumentType.getString(ctx, "setting")));
		};
		SuggestionProvider<S> tabRefs = (ctx, b) -> {
			ChatConfig.Window w = window(ctx);
			List<String> refs = new ArrayList<>();
			if (w != null) {
				for (int i = 0; i < w.tabs.size(); i++) {
					refs.add(Integer.toString(i + 1));
					refs.add(ChatEdits.argument(CakeChat.tabName(w.tabs.get(i))));
				}
			}
			return suggest(b, refs);
		};
		SuggestionProvider<S> tabPaths = (ctx, b) -> suggest(b, ConfigPaths.paths(new ChatConfig.Tab(), ChatEdits.TAB));
		SuggestionProvider<S> tabHints = (ctx, b) -> {
			ChatConfig.Tab t = tab(ctx);
			return suggest(b, t == null ? List.of() : ConfigPaths.hints(t, ChatEdits.TAB, StringArgumentType.getString(ctx, "setting")));
		};

		return root
				.then(literal.apply("get")
						.executes(ctx -> getAll(out, ctx.getSource()))
						.then(RequiredArgumentBuilder.<S, String>argument("setting", StringArgumentType.word()).suggests(configPaths)
								.executes(ctx -> getOne(out, ctx.getSource(), StringArgumentType.getString(ctx, "setting")))))
				.then(literal.apply("set")
						.then(RequiredArgumentBuilder.<S, String>argument("setting", StringArgumentType.word()).suggests(configPaths)
								.then(RequiredArgumentBuilder.<S, String>argument("value", StringArgumentType.greedyString()).suggests(configHints)
										.executes(ctx -> set(out, ctx.getSource(), CakeChat.config(), ChatEdits.CONFIG, "",
												StringArgumentType.getString(ctx, "setting"), StringArgumentType.getString(ctx, "value"))))))
				.then(literal.apply("confirm")
						.then(RequiredArgumentBuilder.<S, Integer>argument("id", IntegerArgumentType.integer(1))
								.executes(ctx -> confirm(out, ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id")))))
				.then(literal.apply("window")
						.then(literal.apply("list").executes(ctx -> windowList(out, ctx.getSource())))
						.then(literal.apply("add").executes(ctx -> windowAdd(out, ctx.getSource())))
						.then(RequiredArgumentBuilder.<S, String>argument("window", StringArgumentType.word()).suggests(windowRefs)
								.executes(ctx -> windowGet(out, ctx))
								.then(literal.apply("get").executes(ctx -> windowGet(out, ctx)))
								.then(literal.apply("set")
										.then(RequiredArgumentBuilder.<S, String>argument("setting", StringArgumentType.word()).suggests(windowPaths)
												.then(RequiredArgumentBuilder.<S, String>argument("value", StringArgumentType.greedyString())
														.suggests(windowHints).executes(ctx -> windowSet(out, ctx)))))
								.then(literal.apply("remove").executes(ctx -> windowRemove(out, ctx)))))
				.then(literal.apply("tab")
						.then(RequiredArgumentBuilder.<S, String>argument("window", StringArgumentType.word()).suggests(windowRefs)
								.executes(ctx -> tabList(out, ctx))
								.then(literal.apply("list").executes(ctx -> tabList(out, ctx)))
								.then(literal.apply("add")
										.then(RequiredArgumentBuilder.<S, String>argument("name", StringArgumentType.greedyString())
												.executes(ctx -> tabAdd(out, ctx))))
								.then(RequiredArgumentBuilder.<S, String>argument("tab", NameArgument.name()).suggests(tabRefs)
										.executes(ctx -> tabGet(out, ctx))
										.then(literal.apply("get").executes(ctx -> tabGet(out, ctx)))
										.then(literal.apply("set")
												.then(RequiredArgumentBuilder.<S, String>argument("setting", StringArgumentType.word()).suggests(tabPaths)
														.then(RequiredArgumentBuilder.<S, String>argument("value", StringArgumentType.greedyString())
																.suggests(tabHints).executes(ctx -> tabSet(out, ctx)))))
										.then(literal.apply("move")
												.then(literal.apply("left").executes(ctx -> tabMove(out, ctx, -1)))
												.then(literal.apply("right").executes(ctx -> tabMove(out, ctx, 1))))
										.then(literal.apply("remove").executes(ctx -> tabRemove(out, ctx))))));
	}

	// ---- settings -------------------------------------------------------------------------------------------------

	private static <S> int getAll(Out<S> out, S source) {
		out.send(source, Component.translatable("cakechat.cmd.settings").withStyle(ChatFormatting.GOLD));
		values(out, source, CakeChat.config(), ChatEdits.CONFIG, "/cakechat set ");
		return 1;
	}

	private static <S> int getOne(Out<S> out, S source, String path) {
		String found = ConfigPaths.find(CakeChat.config(), ChatEdits.CONFIG, path);
		if (found == null) {
			out.send(source, Component.translatable("cakechat.cmd.unknown", path).withStyle(ChatFormatting.RED));
			return 0;
		}
		out.send(source, valueLine(found, ConfigPaths.get(CakeChat.config(), ChatEdits.CONFIG, found), "/cakechat set "));
		return 1;
	}

	/** One line per setting of {@code root}; a click puts "{@code command}path value" into the chat field to edit. */
	private static <S> void values(Out<S> out, S source, Object root, ConfigPaths.Spec spec, String command) {
		for (Map.Entry<String, String> e : ConfigPaths.values(root, spec).entrySet()) {
			out.send(source, valueLine(e.getKey(), e.getValue(), command));
		}
	}

	private static Component valueLine(String path, String value, String command) {
		String shown = ConfigPaths.quoteIfNeeded(value);
		return Component.literal("  " + path).withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" = ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(shown).withStyle(ChatFormatting.WHITE))
				.withStyle(suggest(command + path + " " + shown));
	}

	/** {@code set} on any of the three specs; {@code label} goes in front of the path in the answer ("tab Trade "). */
	private static <S> int set(Out<S> out, S source, Object root, ConfigPaths.Spec spec, String label, String path, String value) {
		ConfigPaths.Result r = ConfigPaths.set(root, spec, path, value);
		String name = label + r.path();
		Component line = switch (r.status()) {
			case OK -> Component.translatable("cakechat.cmd.changed", name, ConfigPaths.quoteIfNeeded(r.before()),
					ConfigPaths.quoteIfNeeded(r.after())).withStyle(ChatFormatting.GREEN);
			case UNKNOWN -> Component.translatable("cakechat.cmd.unknown", path);
			case NOT_BOOLEAN -> Component.translatable("cakechat.cmd.notBoolean", name);
			case NOT_WHOLE -> Component.translatable("cakechat.cmd.notWhole", name);
			case NOT_NUMBER -> Component.translatable("cakechat.cmd.notNumber", name);
			case NOT_CHOICE -> Component.translatable("cakechat.cmd.notChoice", name, r.detail());
			case OUT_OF_RANGE -> Component.translatable("cakechat.cmd.outOfRange", name, r.detail());
			case REFUSED -> Component.translatable("cakechat.cmd.refused", name, r.detail());
		};
		if (!r.ok()) {
			out.send(source, line.copy().withStyle(ChatFormatting.RED));
			return 0;
		}
		CakeChat.saveConfig();
		out.send(source, line);
		return 1;
	}

	// ---- windows --------------------------------------------------------------------------------------------------

	private static <S> int windowList(Out<S> out, S source) {
		out.send(source, Component.translatable("cakechat.cmd.windows").withStyle(ChatFormatting.GOLD));
		List<ChatConfig.Window> windows = CakeChat.config().windows;
		for (int i = 0; i < windows.size(); i++) {
			ChatConfig.Window w = windows.get(i);
			out.send(source, Component.translatable("cakechat.cmd.windowLine", windowLabel(i), tabNames(w))
					.withStyle(run("/cakechat tab " + (i + 1) + " list")));
		}
		return windows.size();
	}

	private static <S> int windowAdd(Out<S> out, S source) {
		int i = ChatEdits.addWindow(CakeChat.config());
		CakeChat.saveConfig();
		out.send(source, Component.translatable("cakechat.cmd.window.added", i + 1, i + 1).withStyle(ChatFormatting.GREEN));
		return 1;
	}

	private static <S> int windowGet(Out<S> out, CommandContext<S> ctx) {
		int i = windowIndex(out, ctx);
		if (i < 0) {
			return 0;
		}
		out.send(ctx.getSource(), Component.translatable("cakechat.cmd.window.header", windowLabel(i)).withStyle(ChatFormatting.GOLD));
		values(out, ctx.getSource(), CakeChat.config().windows.get(i), ChatEdits.WINDOW, "/cakechat window " + (i + 1) + " set ");
		return 1;
	}

	private static <S> int windowSet(Out<S> out, CommandContext<S> ctx) {
		int i = windowIndex(out, ctx);
		if (i < 0) {
			return 0;
		}
		return set(out, ctx.getSource(), CakeChat.config().windows.get(i), ChatEdits.WINDOW, "window " + (i + 1) + " ",
				StringArgumentType.getString(ctx, "setting"), StringArgumentType.getString(ctx, "value"));
	}

	private static <S> int windowRemove(Out<S> out, CommandContext<S> ctx) {
		int i = windowIndex(out, ctx);
		if (i < 0) {
			return 0;
		}
		if (i == 0) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.window.main").withStyle(ChatFormatting.RED));
			return 0;
		}
		ChatConfig.Window w = CakeChat.config().windows.get(i);
		ask(out, ctx.getSource(), Component.translatable("cakechat.cmd.window.removeAsk", i + 1, tabNames(w)), () -> {
			int now = ChatEdits.indexOf(CakeChat.config().windows, w);
			if (!ChatEdits.removeWindow(CakeChat.config(), w)) {
				return null;
			}
			CakeChat.saveConfig();
			return Component.translatable("cakechat.cmd.window.removed", now + 1).withStyle(ChatFormatting.GREEN);
		});
		return 1;
	}

	// ---- tabs -----------------------------------------------------------------------------------------------------

	private static <S> int tabList(Out<S> out, CommandContext<S> ctx) {
		int wi = windowIndex(out, ctx);
		if (wi < 0) {
			return 0;
		}
		ChatConfig.Window w = CakeChat.config().windows.get(wi);
		out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tabs", windowLabel(wi)).withStyle(ChatFormatting.GOLD));
		for (int i = 0; i < w.tabs.size(); i++) {
			ChatConfig.Tab t = w.tabs.get(i);
			MutableComponent line = Component.literal("  " + (i + 1) + ". ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(CakeChat.tabName(t)).withStyle(ChatFormatting.YELLOW));
			if (!t.pattern.isEmpty()) {
				line.append(Component.literal("  " + t.pattern).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (!t.channel.isEmpty()) {
				line.append(Component.literal("  → /join " + t.channel).withStyle(ChatFormatting.DARK_AQUA));
			}
			out.send(ctx.getSource(), line.withStyle(run("/cakechat tab " + (wi + 1) + " " + (i + 1))));
		}
		return w.tabs.size();
	}

	private static <S> int tabAdd(Out<S> out, CommandContext<S> ctx) {
		int wi = windowIndex(out, ctx);
		if (wi < 0) {
			return 0;
		}
		String name = ConfigPaths.unquote(StringArgumentType.getString(ctx, "name").strip());
		if (name.isBlank()) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.refused", "name", "empty name").withStyle(ChatFormatting.RED));
			return 0;
		}
		ChatConfig.Window w = CakeChat.config().windows.get(wi);
		int ti = ChatEdits.addTab(w, name);
		CakeChat.saveConfig();
		out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tab.added", name, wi + 1).withStyle(ChatFormatting.GREEN)
				.withStyle(suggest("/cakechat tab " + (wi + 1) + " " + (ti + 1) + " set pattern ")));
		return 1;
	}

	private static <S> int tabGet(Out<S> out, CommandContext<S> ctx) {
		int[] at = tabIndex(out, ctx);
		if (at == null) {
			return 0;
		}
		ChatConfig.Tab t = CakeChat.config().windows.get(at[0]).tabs.get(at[1]);
		out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tab.header", CakeChat.tabName(t), windowLabel(at[0]))
				.withStyle(ChatFormatting.GOLD));
		values(out, ctx.getSource(), t, ChatEdits.TAB, "/cakechat tab " + (at[0] + 1) + " " + (at[1] + 1) + " set ");
		return 1;
	}

	private static <S> int tabSet(Out<S> out, CommandContext<S> ctx) {
		int[] at = tabIndex(out, ctx);
		if (at == null) {
			return 0;
		}
		ChatConfig.Tab t = CakeChat.config().windows.get(at[0]).tabs.get(at[1]);
		return set(out, ctx.getSource(), t, ChatEdits.TAB, "tab " + CakeChat.tabName(t) + " ",
				StringArgumentType.getString(ctx, "setting"), StringArgumentType.getString(ctx, "value"));
	}

	private static <S> int tabMove(Out<S> out, CommandContext<S> ctx, int by) {
		int[] at = tabIndex(out, ctx);
		if (at == null) {
			return 0;
		}
		ChatConfig.Window w = CakeChat.config().windows.get(at[0]);
		String name = CakeChat.tabName(w.tabs.get(at[1]));
		int to = ChatEdits.moveTab(w, at[1], by);
		if (to < 0) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tab.edge", name).withStyle(ChatFormatting.YELLOW));
			return 0;
		}
		CakeChat.saveConfig();
		out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tab.moved", name, to + 1).withStyle(ChatFormatting.GREEN));
		return 1;
	}

	private static <S> int tabRemove(Out<S> out, CommandContext<S> ctx) {
		int[] at = tabIndex(out, ctx);
		if (at == null) {
			return 0;
		}
		ChatConfig.Window w = CakeChat.config().windows.get(at[0]);
		if (w.tabs.size() <= 1) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.tab.last").withStyle(ChatFormatting.RED));
			return 0;
		}
		ChatConfig.Tab t = w.tabs.get(at[1]);
		String name = CakeChat.tabName(t);
		ask(out, ctx.getSource(), Component.translatable("cakechat.cmd.tab.removeAsk", name, windowLabel(at[0])), () -> {
			// a /cakechat reload since the question made a new config: the old window object is gone then
			if (ChatEdits.indexOf(CakeChat.config().windows, w) < 0 || !ChatEdits.removeTab(w, t)) {
				return null;
			}
			CakeChat.saveConfig();
			return Component.translatable("cakechat.cmd.tab.removed", name).withStyle(ChatFormatting.GREEN);
		});
		return 1;
	}

	// ---- confirm --------------------------------------------------------------------------------------------------

	/** Prints the question with a [Confirm] button that runs {@code /cakechat confirm <id>} within a minute. */
	private static <S> void ask(Out<S> out, S source, Component question, Supplier<Component> action) {
		long now = Util.getMillis();
		PENDING.values().removeIf(p -> p.until < now);
		int id = nextId++;
		PENDING.put(id, new Pending(now + CONFIRM_MILLIS, action));
		out.send(source, question.copy().withStyle(ChatFormatting.YELLOW).append(" ")
				.append(Component.translatable("cakechat.cmd.confirm").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true)
						.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cakechat confirm " + id))
						.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("cakechat.cmd.confirm.hover"))))));
	}

	/** The id the last [Confirm] button runs, for the dev-client self-test (which clicks it the way the chat does). */
	public static int lastAskId() {
		return nextId - 1;
	}

	private static <S> int confirm(Out<S> out, S source, int id) {
		Pending p = PENDING.remove(id);
		Component done = p == null || p.until < Util.getMillis() ? null : p.action.get();
		if (done == null) {
			out.send(source, Component.translatable("cakechat.cmd.confirm.none").withStyle(ChatFormatting.YELLOW));
			return 0;
		}
		out.send(source, done);
		return 1;
	}

	// ---- helpers --------------------------------------------------------------------------------------------------

	private static String tabNames(ChatConfig.Window w) {
		List<String> names = new ArrayList<>();
		w.tabs.forEach(t -> names.add(CakeChat.tabName(t)));
		return String.join(", ", names);
	}

	private static Component windowLabel(int index) {
		MutableComponent label = Component.literal(Integer.toString(index + 1));
		return index == 0 ? label.append(" (").append(Component.translatable("cakechat.cmd.main")).append(")") : label;
	}

	private static <S> ChatConfig.Window window(CommandContext<S> ctx) {
		int i = ChatEdits.window(CakeChat.config(), StringArgumentType.getString(ctx, "window"));
		return i < 0 ? null : CakeChat.config().windows.get(i);
	}

	private static <S> ChatConfig.Tab tab(CommandContext<S> ctx) {
		ChatConfig.Window w = window(ctx);
		if (w == null) {
			return null;
		}
		int t = ChatEdits.tab(w, ctx.getArgument("tab", String.class), CakeChat::tabName);
		return t < 0 ? null : w.tabs.get(t);
	}

	private static <S> int windowIndex(Out<S> out, CommandContext<S> ctx) {
		String ref = StringArgumentType.getString(ctx, "window");
		int i = ChatEdits.window(CakeChat.config(), ref);
		if (i < 0) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.noWindow", ref).withStyle(ChatFormatting.RED));
		}
		return i;
	}

	/** {window index, tab index}, or null after telling the player what's missing. */
	private static <S> int[] tabIndex(Out<S> out, CommandContext<S> ctx) {
		int wi = windowIndex(out, ctx);
		if (wi < 0) {
			return null;
		}
		String ref = ctx.getArgument("tab", String.class);
		int ti = ChatEdits.tab(CakeChat.config().windows.get(wi), ref, CakeChat::tabName);
		if (ti < 0) {
			out.send(ctx.getSource(), Component.translatable("cakechat.cmd.noTab", ref, wi + 1, wi + 1).withStyle(ChatFormatting.RED));
			return null;
		}
		return new int[] {wi, ti};
	}

	private static Style suggest(String command) {
		return Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command));
	}

	private static Style run(String command) {
		return Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
	}

	private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder, List<String> options) {
		String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
		for (String o : options) {
			if (o.toLowerCase(Locale.ROOT).startsWith(typed)) {
				builder.suggest(o);
			}
		}
		return builder.buildFuture();
	}

	/** The loader's way of showing a line in the player's own chat. */
	private record Out<S>(BiConsumer<S, Component> feedback) {
		void send(S source, Component line) {
			feedback.accept(source, line);
		}
	}
}
