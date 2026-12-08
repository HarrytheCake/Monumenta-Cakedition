package io.github.harrythecake.cakeconfighub.platform;

import java.nio.file.Path;

/**
 * The unit tests' {@link Platform} (META-INF/services in the test resources only): a made-up game folder a test sets,
 * no mods loaded, no mod asset folders. Lets tests run core's entry points ({@code EarlyStart}, {@code SharedSettings}).
 */
public final class TestPlatform implements Platform {
	/** The made-up game folder (a test's temporary folder). */
	public static volatile Path game = Path.of("build", "test-game");

	@Override
	public String loader() {
		return "fabric";
	}

	@Override
	public Path configDir() {
		return game.resolve("config");
	}

	@Override
	public Path gameDir() {
		return game;
	}

	@Override
	public boolean isModLoaded(String modId) {
		return false;
	}
}
