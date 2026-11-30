package io.github.harrythecake.cakeui;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.harrythecake.cakeui.effects.CustomEffects;
import io.github.harrythecake.cakeui.effects.EffectEntry;
import io.github.harrythecake.cakeui.effects.EffectFilter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

/**
 * {@code /cakeui effects …} (1.20.4, client only, typed by the player; nothing goes to the server):
 * <ul>
 * <li>{@code effects}: the effects now, each with what to type to hide it, and the hidden list;</li>
 * <li>{@code effects hide <effect>} / {@code effects show <effect>|all}: the player's hide list ({@link EffectSettings});</li>
 * <li>{@code effects fake good|bad <seconds> <name> [+10%]}, {@code fake vanilla <id> <seconds> [level]},
 * {@code fake sample}, {@code fake clear}: made-up effects to try a HUD with (author, 2026-12-01), only on the
 * player's own screen, gone when they run out or the player leaves the world.</li>
 * </ul>
 */
final class EffectsCommand {
	private EffectsCommand() {
	}

	static <S> LiteralArgumentBuilder<S> build(BiConsumer<S, Component> feedback) {
		SuggestionProvider<S> shown = (ctx, b) -> {
			Set<String> names = new LinkedHashSet<>();
			for (EffectEntry e : EffectSources.unfiltered()) {
				names.add(e.custom() ? e.name() : EffectFilter.baseName(e.name()));
			}
			String typed = b.getRemaining().toLowerCase(Locale.ROOT);
			names.stream().filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed)).forEach(b::suggest);
			return b.buildFuture();
		};
		SuggestionProvider<S> hiddenNow = (ctx, b) -> {
			String typed = b.getRemaining().toLowerCase(Locale.ROOT);
			if ("all".startsWith(typed)) {
				b.suggest("all");
			}
			EffectSettings.hidden().stream().filter(n -> n.startsWith(typed)).forEach(b::suggest);
			return b.buildFuture();
		};
		SuggestionProvider<S> vanillaIds = (ctx, b) -> {
			String typed = b.getRemaining().toLowerCase(Locale.ROOT);
			for (var id : BuiltInRegistries.MOB_EFFECT.keySet()) {
				String s = id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
				if (s.startsWith(typed)) {
					b.suggest(s);
				}
			}
			return b.buildFuture();
		};
		return LiteralArgumentBuilder.<S>literal("effects")
				.executes(ctx -> list(ctx, feedback))
				.then(LiteralArgumentBuilder.<S>literal("hide")
						.then(RequiredArgumentBuilder.<S, String>argument("effect", StringArgumentType.greedyString()).suggests(shown)
								.executes(ctx -> {
									String typed = StringArgumentType.getString(ctx, "effect");
									String key = EffectFilter.keyFor(typed, EffectSources.unfiltered());
									boolean changed = EffectSettings.setHidden(key, true);
									feedback.accept(ctx.getSource(), changed
											? Component.translatable("cakeui.command.effects.hidden", typed, key)
											: Component.translatable("cakeui.command.effects.alreadyHidden", typed));
									return 1;
								})))
				.then(LiteralArgumentBuilder.<S>literal("show")
						.then(RequiredArgumentBuilder.<S, String>argument("effect", StringArgumentType.greedyString()).suggests(hiddenNow)
								.executes(ctx -> {
									String typed = StringArgumentType.getString(ctx, "effect").strip();
									if (typed.equalsIgnoreCase("all")) {
										feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.shownAll", EffectSettings.showAll()));
										return 1;
									}
									String key = EffectSettings.hidden().contains(typed.toLowerCase(Locale.ROOT)) ? typed.toLowerCase(Locale.ROOT)
											: EffectFilter.keyFor(typed, EffectSources.unfiltered());
									boolean changed = EffectSettings.setHidden(key, false);
									feedback.accept(ctx.getSource(), Component.translatable(changed ? "cakeui.command.effects.shown"
											: "cakeui.command.effects.notHidden", typed));
									return 1;
								})))
				.then(LiteralArgumentBuilder.<S>literal("fake")
						.then(fakeCustom("good", true, feedback))
						.then(fakeCustom("bad", false, feedback))
						.then(LiteralArgumentBuilder.<S>literal("vanilla")
								.then(RequiredArgumentBuilder.<S, String>argument("id", StringArgumentType.word()).suggests(vanillaIds)
										.then(RequiredArgumentBuilder.<S, Integer>argument("seconds", IntegerArgumentType.integer(0, 86400))
												.executes(ctx -> fakeVanilla(ctx, 1, feedback))
												.then(RequiredArgumentBuilder.<S, Integer>argument("level", IntegerArgumentType.integer(1, 10))
														.executes(ctx -> fakeVanilla(ctx, IntegerArgumentType.getInteger(ctx, "level"), feedback))))))
						.then(LiteralArgumentBuilder.<S>literal("sample").executes(ctx -> {
							int n = sample();
							feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.fakeSample", n));
							return n;
						}))
						.then(LiteralArgumentBuilder.<S>literal("clear").executes(ctx -> {
							feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.fakeClear", EffectSettings.clearFakes()));
							return 1;
						})));
	}

	private static <S> LiteralArgumentBuilder<S> fakeCustom(String word, boolean good, BiConsumer<S, Component> feedback) {
		return LiteralArgumentBuilder.<S>literal(word)
				.then(RequiredArgumentBuilder.<S, Integer>argument("seconds", IntegerArgumentType.integer(0, 86400))
						.then(RequiredArgumentBuilder.<S, String>argument("name", StringArgumentType.greedyString()).executes(ctx -> {
							String[] np = EffectFilter.namePower(StringArgumentType.getString(ctx, "name"));
							EffectSettings.addFake(custom(np[0], np[1], good), IntegerArgumentType.getInteger(ctx, "seconds"));
							feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.fake", np[0]));
							return 1;
						})));
	}

	private static <S> int fakeVanilla(CommandContext<S> ctx, int level, BiConsumer<S, Component> feedback) {
		String typed = StringArgumentType.getString(ctx, "id");
		String id = typed.contains(":") ? typed : "minecraft:" + typed;
		int seconds = IntegerArgumentType.getInteger(ctx, "seconds");
		EffectEntry e = EffectSources.vanillaEntry(id, level - 1, seconds <= 0 ? -1 : seconds * 1000L);
		if (e == null) {
			feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.unknown", typed).withStyle(ChatFormatting.RED));
			return 0;
		}
		EffectSettings.addFake(e, seconds);
		feedback.accept(ctx.getSource(), Component.translatable("cakeui.command.effects.fake", e.name()));
		return 1;
	}

	/** A made-up custom effect, drawn like Monumenta's (a borrowed vanilla icon or a letter badge). */
	private static EffectEntry custom(String name, String power, boolean good) {
		return new EffectEntry(name, CustomEffects.iconFor(name, good, EffectSources::exists), CustomEffects.badge(name), good, true, power, 0,
				false);
	}

	/** A set of made-up effects: good and bad, vanilla and custom, short and long names, with and without an end. */
	private static int sample() {
		int n = 0;
		Object[][] vanilla = {{"minecraft:speed", 2, 90}, {"minecraft:night_vision", 1, 0}, {"minecraft:weakness", 1, 45}};
		for (Object[] v : vanilla) {
			EffectEntry e = EffectSources.vanillaEntry((String) v[0], (Integer) v[1] - 1, (Integer) v[2] * 1000L);
			if (e != null) {
				EffectSettings.addFake(e, (Integer) v[2]);
				n++;
			}
		}
		Object[][] custom = {{"Damage Dealt", "+10%", true, 120}, {"Stasis", "", true, 0}, {"Knockback Resistance", "+40%", true, 300},
				{"Healing Received", "+15%", true, 60}, {"Vulnerability", "-5%", false, 8}, {"Slowness", "-20%", false, 30}};
		for (Object[] c : custom) {
			EffectSettings.addFake(custom((String) c[0], (String) c[1], (Boolean) c[2]), (Integer) c[3]);
			n++;
		}
		return n;
	}

	private static <S> int list(CommandContext<S> ctx, BiConsumer<S, Component> feedback) {
		List<EffectEntry> all = EffectSources.unfiltered();
		Set<String> hidden = EffectSettings.hidden();
		S src = ctx.getSource();
		if (all.isEmpty()) {
			feedback.accept(src, Component.translatable("cakeui.command.effects.none").withStyle(ChatFormatting.GRAY));
		} else {
			feedback.accept(src, Component.translatable("cakeui.command.effects.now", all.size()).withStyle(ChatFormatting.GOLD));
			for (EffectEntry e : all) {
				boolean h = EffectFilter.hidden(e, hidden);
				var line = Component.literal(" " + (e.good() ? "+ " : "- ") + e.name() + (e.power().isEmpty() ? "" : " " + e.power()))
						.withStyle(h ? ChatFormatting.DARK_GRAY : e.good() ? ChatFormatting.GREEN : ChatFormatting.RED)
						.append(Component.literal("  [" + EffectFilter.key(e) + "]").withStyle(ChatFormatting.GRAY));
				if (h) {
					line.append(Component.translatable("cakeui.command.effects.hiddenTag").withStyle(ChatFormatting.DARK_GRAY));
				}
				feedback.accept(src, line);
			}
		}
		List<String> h = new ArrayList<>(hidden);
		feedback.accept(src, Component.translatable("cakeui.command.effects.hiddenList", h.isEmpty() ? "-" : String.join(", ", h))
				.withStyle(ChatFormatting.GRAY));
		feedback.accept(src, Component.translatable("cakeui.command.effects.note").withStyle(ChatFormatting.DARK_GRAY));
		return all.size();
	}
}
