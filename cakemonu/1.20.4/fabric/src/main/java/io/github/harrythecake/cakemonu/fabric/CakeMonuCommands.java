package io.github.harrythecake.cakemonu.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.ConfigReload;
import io.github.harrythecake.cakemonu.SettingsScreen;
import io.github.harrythecake.cakemonu.platform.Services;
import io.github.harrythecake.cakemonu.quest.AdvancementDump;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import java.io.IOException;
import java.nio.file.Path;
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
 * settings, {@code reload}, {@code advancements}.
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
				.then(ClientCommandManager.literal("advancements").executes(ctx -> dumpAdvancements(ctx.getSource()))));
	}

	/** {@code /cakemonu advancements}: every advancement the client knows into {@code cakemonu/advancements-<date>.json}. */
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
