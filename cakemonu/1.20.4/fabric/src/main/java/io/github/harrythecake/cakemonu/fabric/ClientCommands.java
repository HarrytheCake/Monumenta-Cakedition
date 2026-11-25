package io.github.harrythecake.cakemonu.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.harrythecake.cakemonu.CakeMonu;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Runs another mod's (or CakeMonu's own) <b>client-side</b> command straight through Fabric's client command
 * dispatcher. Never through chat or {@code sendCommand}: a command no installed mod registered would go to the
 * server as a chat command, and CakeMonu never sends anything to the server.
 */
public final class ClientCommands {
	private ClientCommands() {
	}

	/**
	 * Runs {@code command} (without the slash) when the mod {@code modId} is loaded and its first word is a
	 * registered client command; false otherwise (nothing happens then).
	 */
	/** Is {@code root} a registered client command (in a world; false in menus)? */
	public static boolean registered(String root) {
		CommandDispatcher<FabricClientCommandSource> dispatcher = ClientCommandManager.getActiveDispatcher();
		return Minecraft.getInstance().getConnection() != null && dispatcher != null && dispatcher.getRoot().getChild(root) != null;
	}

	public static boolean run(String modId, String command) {
		Minecraft mc = Minecraft.getInstance();
		if (!FabricLoader.getInstance().isModLoaded(modId) || mc.getConnection() == null) {
			return false;
		}
		CommandDispatcher<FabricClientCommandSource> dispatcher = ClientCommandManager.getActiveDispatcher();
		String root = command.split(" ", 2)[0];
		if (dispatcher == null || dispatcher.getRoot().getChild(root) == null) {
			return false;
		}
		try {
			dispatcher.execute(command, (FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
			return true;
		} catch (CommandSyntaxException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: client command \"/{}\" of {} failed: {}", command, modId, e.toString());
			return false;
		}
	}
}
