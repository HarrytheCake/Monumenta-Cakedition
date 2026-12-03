package io.github.harrythecake.cakelua.fabric;

import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.EngineSelfTest;
import io.github.harrythecake.cakelua.client.CakeLuaClient;
import io.github.harrythecake.cakelua.client.CakeLuaCommand;
import io.github.harrythecake.cakelua.packs.CakeLuaLog;
import io.github.harrythecake.cakelua.packs.PackDiscovery;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.Limits;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Fabric client entrypoint: script packs start when the game has started (Q26), run at the end of every client tick and
 * are saved and stopped when it closes. {@code /cakelua} is a client command (never sent to the server).
 * <p>
 * Self-tests (dev client): {@code -Dcakelua.selftest=engine} runs {@link EngineSelfTest} at start-up;
 * {@code -Dcakelua.selftest=packs} (in a world) runs {@link PacksSelfTest}.
 */
public final class CakeLuaFabric implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(CakeLua.NAME);

	@Override
	public void onInitializeClient() {
		String version = FabricLoader.getInstance().getModContainer(CakeLua.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
		LOGGER.info(CakeLua.banner(version));

		String selfTest = System.getProperty("cakelua.selftest");
		if ("engine".equals(selfTest)) {
			EngineSelfTest.Result result = EngineSelfTest.run();
			for (String line : result.lines()) LOGGER.info("cakelua self-test: {}", line);
			LOGGER.info("cakelua self-test done: {}", result.pass() ? "PASS" : "FAIL");
		}
		boolean packsTest = "packs".equals(selfTest);
		if (packsTest) PacksSelfTest.prepare(FabricLoader.getInstance().getGameDir());

		Path gameDir = FabricLoader.getInstance().getGameDir();
		PackManager manager = new PackManager(new Host(gameDir), Limits.DEFAULT,
				new CakeLuaLog(gameDir.resolve("logs").resolve("cakelua.log")), b -> {
				});
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> CakeLuaClient.start(manager));
		ClientTickEvents.END_CLIENT_TICK.register(CakeLuaClient::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> CakeLuaClient.close());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				CakeLuaCommand.<FabricClientCommandSource>build(FabricClientCommandSource::sendFeedback)));
		if (packsTest) ClientTickEvents.END_CLIENT_TICK.register(PacksSelfTest::tick);
	}

	/** What Fabric and the game give the pack manager. */
	private static final class Host implements PackManager.Host {
		private final Path gameDir;

		Host(Path gameDir) {
			this.gameDir = gameDir;
		}

		@Override
		public Path gameDir() {
			return gameDir;
		}

		@Override
		public Path configDir() {
			return FabricLoader.getInstance().getConfigDir().resolve(CakeLua.MOD_ID);
		}

		/** Each mod's {@code cakelua/packs/} folder inside its jar (packs never come from resource packs). */
		@Override
		public List<PackDiscovery.ModPacks> modPacks() {
			List<PackDiscovery.ModPacks> out = new ArrayList<>();
			for (ModContainer c : FabricLoader.getInstance().getAllMods()) {
				Optional<Path> dir = c.findPath(CakeLua.MOD_ID + "/" + PackDiscovery.FOLDER);
				if (dir.isPresent() && Files.isDirectory(dir.get())) out.add(new PackDiscovery.ModPacks(c.getMetadata().getId(), dir.get()));
			}
			return out;
		}

		@Override
		public @Nullable String modVersion(String modId) {
			return FabricLoader.getInstance().getModContainer(modId).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(null);
		}

		/** {@code world_<save folder>} in single player, {@code server_<address>} on a server, null in the menus. */
		@Override
		public @Nullable String serverKey() {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) return null;
			if (mc.getSingleplayerServer() != null) {
				Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
				return "world_" + (root.getFileName() == null ? "world" : root.getFileName().toString());
			}
			ServerData server = mc.getCurrentServer();
			return server == null ? "server_unknown" : "server_" + server.ip;
		}

		@Override
		public void onFailure(PackManager.Entry entry, Failure failure) {
			CakeLuaClient.onFailure(entry, failure);
		}

		@Override
		public void log(String message) {
			LOGGER.info(message);
		}
	}
}
