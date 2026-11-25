package io.github.harrythecake.cakemonu.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.ConfigReload;
import io.github.harrythecake.cakemonu.HelpLines;
import io.github.harrythecake.cakemonu.SettingsScreen;
import io.github.harrythecake.cakemonu.platform.Services;
import io.github.harrythecake.cakemonu.quest.AdvancementDump;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import io.github.harrythecake.cakemonu.quest.QuestActions;
import io.github.harrythecake.cakemonu.quest.QuestListScreen;
import io.github.harrythecake.cakemonu.quest.Quests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.time.LocalDateTime;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

/**
 * The client-only {@code /cakemonu} command (Fabric's client commands never reach the server): the ability icon
 * settings, {@code reload}, {@code help} (core {@code CommandHelp}), {@code advancements}, {@code quests …}.
 */
final class CakeMonuCommands {
	private CakeMonuCommands() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommandManager.literal("cakemonu")
				.executes(ctx -> {
					// after the chat screen has closed
					Minecraft mc = Minecraft.getInstance();
					mc.tell(() -> mc.setScreen(new SettingsScreen(null)));
					return 1;
				})
				.then(ClientCommandManager.literal("reload").executes(ctx -> {
					ConfigReload.cakeconfighubReloadConfig();
					ctx.getSource().sendFeedback(Component.translatable("cakemonu.command.reloaded"));
					return 1;
				}))
				.then(ClientCommandManager.literal("help").executes(ctx -> {
					List<Component> lines = HelpLines.get();
					lines.forEach(ctx.getSource()::sendFeedback);
					return lines.size();
				}))
				.then(ClientCommandManager.literal("advancements").executes(ctx -> dumpAdvancements(ctx.getSource())))
				.then(ClientCommandManager.literal("quests")
						.executes(ctx -> {
							QuestActions.openBook(null); // CakeBook's quest book, else CakeMonu's own list (next tick)
							return 1;
						})
						.then(ClientCommandManager.literal("list").executes(ctx -> {
							Minecraft mc = Minecraft.getInstance();
							mc.tell(() -> mc.setScreen(new QuestListScreen(null, null)));
							return 1;
						}))
						.then(ClientCommandManager.literal("untrack").executes(ctx -> {
							QuestActions.untrack();
							return 1;
						}))
						.then(ClientCommandManager.literal("match")
								.then(ClientCommandManager.argument("dump", StringArgumentType.greedyString())
										.suggests((ctx, builder) -> {
											for (String name : dumpFiles()) {
												if (name.startsWith(builder.getRemaining())) {
													builder.suggest(name);
												}
											}
											return builder.buildFuture();
										})
										.executes(ctx -> match(ctx.getSource(), StringArgumentType.getString(ctx, "dump")))))));
	}

	/** {@code /cakemonu quests match <dump>}: suggestions for quest-advancements.json, from an advancement dump. */
	static int match(FabricClientCommandSource source, String dump) {
		try {
			Path out = Quests.writeMatches(dump.strip());
			source.sendFeedback(Component.translatable("cakemonu.quests.match.written", folderLink(out)));
			return 1;
		} catch (NoSuchFileException e) {
			source.sendError(Component.translatable("cakemonu.quests.match.noFile", dump));
		} catch (IOException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: quest match from {} failed: {}", dump, e.toString());
			source.sendError(Component.translatable("cakemonu.quests.match.failed", e.toString()));
		}
		return 0;
	}

	/** The advancement dumps in {@code <game>/cakemonu}, newest first. */
	static List<String> dumpFiles() {
		if (!Files.isDirectory(Quests.folder())) {
			return List.of();
		}
		try (Stream<Path> s = Files.list(Quests.folder())) {
			return s.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("advancements-") && n.endsWith(".json"))
					.sorted(java.util.Comparator.reverseOrder()).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	/**
	 * {@code /cakemonu advancements}: every advancement the client knows into {@code cakemonu/advancements-<date>.json},
	 * then at once the quest match suggestions from it (as {@code quests match} would), so one command does both.
	 */
	static int dumpAdvancements(FabricClientCommandSource source) {
		List<AdvancementInfo> list = ClientAdvancementsReader.read(Minecraft.getInstance());
		if (list.isEmpty()) {
			source.sendError(Component.translatable("cakemonu.advancements.none"));
			return 0;
		}
		Path folder = Services.PLATFORM.gameDir().resolve(CakeMonu.MOD_ID);
		Path file;
		try {
			file = AdvancementDump.write(folder, list, LocalDateTime.now());
		} catch (IOException e) {
			CakeMonu.LOG.warn("CakeMonu: can't write the advancement list to {}: {}", folder, e.toString());
			source.sendError(Component.translatable("cakemonu.advancements.failed", e.toString()));
			return 0;
		}
		long done = list.stream().filter(AdvancementInfo::done).count();
		source.sendFeedback(Component.translatable("cakemonu.advancements.written", list.size(), done, folderLink(file)));
		try {
			Path matches = Quests.writeMatches(file.getFileName().toString());
			source.sendFeedback(Component.translatable("cakemonu.advancements.matched", Quests.matchedIn(list), Quests.data().size(),
					folderLink(matches)));
		} catch (IOException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: quest match from {} failed: {}", file, e.toString());
			source.sendError(Component.translatable("cakemonu.quests.match.failed", e.toString()));
		}
		return 1;
	}

	/** The file's name (relative to the game folder), underlined; a click opens the folder that holds it. */
	static Component folderLink(Path file) {
		Path game = Services.PLATFORM.gameDir();
		String shown = (file.startsWith(game) ? game.relativize(file) : file).toString().replace('\\', '/');
		return Component.literal(shown).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, file.getParent().toAbsolutePath().toString()))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("cakemonu.openFolder"))));
	}
}
