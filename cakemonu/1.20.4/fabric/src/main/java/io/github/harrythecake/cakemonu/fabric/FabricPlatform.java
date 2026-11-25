package io.github.harrythecake.cakemonu.fabric;

import io.github.harrythecake.cakemonu.platform.Platform;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.fabricmc.loader.api.FabricLoader;

public final class FabricPlatform implements Platform {
	@Override
	public String loader() {
		return "fabric";
	}

	@Override
	public Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}

	@Override
	public Path gameDir() {
		return FabricLoader.getInstance().getGameDir();
	}

	@Override
	public boolean isModLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	@Override
	public List<AdvancementInfo> advancements() {
		return ClientAdvancementsReader.read(Minecraft.getInstance());
	}

	@Override
	public int advancementRevision() {
		return ClientAdvancementsReader.revision();
	}

	@Override
	public boolean runClientCommand(String modId, String command) {
		return ClientCommands.run(modId, command);
	}

	@Override
	public boolean hasClientCommand(String root) {
		return ClientCommands.registered(root);
	}
}
