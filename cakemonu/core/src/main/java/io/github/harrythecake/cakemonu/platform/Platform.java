package io.github.harrythecake.cakemonu.platform;

import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import java.nio.file.Path;
import java.util.List;

/** What CakeMonu needs from the mod loader. Each loader part implements it (META-INF/services). */
public interface Platform {
	/** "fabric" or "neoforge". */
	String loader();

	/** The game's config folder (config/). */
	Path configDir();

	/** The game folder (.minecraft). */
	Path gameDir();

	boolean isModLoaded(String modId);

	/** Every advancement the client knows (the server's tree + the player's progress); empty outside a world. */
	List<AdvancementInfo> advancements();

	/** Counts up whenever the server sends advancements or progress. */
	int advancementRevision();

	/**
	 * Runs another mod's client-side command (without the slash) when that mod is loaded and the command is registered
	 * on the client; false otherwise. Never sends anything to the server.
	 */
	boolean runClientCommand(String modId, String command);

	/**
	 * Is {@code root} a registered client-side command right now? Lets a caller pick between a mod's new and old command
	 * name (another mod may be an older version), without ever sending anything to the server.
	 */
	boolean hasClientCommand(String root);
}
