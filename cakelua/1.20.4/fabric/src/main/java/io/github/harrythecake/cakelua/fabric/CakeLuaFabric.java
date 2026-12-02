package io.github.harrythecake.cakelua.fabric;

import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.EngineSelfTest;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric client entrypoint. M0 only proves the jar loads with its Cobalt copy inside; nothing runs scripts yet.
 * {@code -Dcakelua.selftest=engine} (dev client) runs {@link EngineSelfTest} once at start-up and logs
 * "cakelua self-test done: PASS|FAIL".
 */
public final class CakeLuaFabric implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(CakeLua.NAME);

	@Override
	public void onInitializeClient() {
		String version = FabricLoader.getInstance().getModContainer(CakeLua.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
		LOGGER.info(CakeLua.banner(version));

		if ("engine".equals(System.getProperty("cakelua.selftest"))) {
			EngineSelfTest.Result result = EngineSelfTest.run();
			for (String line : result.lines()) LOGGER.info("cakelua self-test: {}", line);
			LOGGER.info("cakelua self-test done: {}", result.pass() ? "PASS" : "FAIL");
		}
	}
}
