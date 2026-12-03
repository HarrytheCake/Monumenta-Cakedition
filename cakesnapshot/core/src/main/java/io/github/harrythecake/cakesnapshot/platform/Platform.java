package io.github.harrythecake.cakesnapshot.platform;

import java.nio.file.Path;

/** What CakeSnapshot needs from the mod loader. Each loader part implements it (META-INF/services). */
public interface Platform {
	/** "fabric" or "neoforge". */
	String loader();

	/** The game's config folder (config/). */
	Path configDir();

	boolean isModLoaded(String modId);
}
