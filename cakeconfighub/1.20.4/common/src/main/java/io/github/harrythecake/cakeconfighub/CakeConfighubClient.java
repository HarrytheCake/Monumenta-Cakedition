package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The client side shared by both loaders: the hub's first screen, the "Open CakeConfighub" key (unbound by default),
 * {@code /cakeconfighub} (opens the hub next tick, after the chat screen closed) and {@code /cakeconfighub reload}.
 * The loader part registers the key and calls {@link #endClientTick} (Fabric: only with Fabric API installed).
 */
public final class CakeConfighubClient {
	/** Unbound by default (the pack sets none); in its own category. */
	public static final KeyMapping OPEN_KEY = new KeyMapping("key.cakeconfighub.open", InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.cakeconfighub");
	private static boolean openNextTick;
	private static boolean openSharedNextTick;
	private static boolean openWelcomeNextTick;
	private static int reloads;
	/** Work the shared-settings commands leave for the next tick ({@link #later}). */
	private static final java.util.Queue<Runnable> LATER = new java.util.concurrent.ConcurrentLinkedQueue<>();

	static {
		// the cloud's answers come back on the render thread (ADR 0025); loaded at client start, before any press
		CloudGlue.install();
	}

	private CakeConfighubClient() {
	}

	/** The hub's first screen: the list of mods (Mod Menu's Configure, NeoForge's Config button, the key, the command). */
	public static Screen hubScreen(@Nullable Screen parent) {
		return new ConfigHubScreen(parent);
	}

	/** {@code /cakeconfighub}: the chat screen is still open while the command runs, so the hub opens on the next tick. */
	public static void openNextTick() {
		openNextTick = true;
	}

	/**
	 * {@code /cakeconfighub shared} (the join offer's [Choose a profile…]): the Shared settings page on the next tick,
	 * on its Settings tab, which joins a profile while shared settings are off here, with the favorite picked.
	 */
	public static void openSharedNextTick() {
		openSharedNextTick = true;
	}

	/** {@code /cakeconfighub welcome} (the welcome offer's [Set up…]): the Welcome screen on the next tick. */
	public static void openWelcomeNextTick() {
		openWelcomeNextTick = true;
	}

	/**
	 * Runs {@code r} at the start of the next client tick: a command that joins or restores runs while the chat screen
	 * is still handling it, so the live reloads wait (the page's own buttons run them from a screen event).
	 */
	public static void later(Runnable r) {
		LATER.add(r);
	}

	/** {@code /cakeconfighub reload}: reads the config maps again (pack defaults stay a startup thing). */
	public static Component reloadMaps() {
		ConfigMaps.Loaded maps = ConfigHub.reloadMaps();
		reloads++;
		return Component.translatable("cakeconfighub.command.reloaded", maps.maps().size(), maps.problems().size());
	}

	/** How many times {@code /cakeconfighub reload} ran (the self-test checks it). */
	static int reloads() {
		return reloads;
	}

	public static void endClientTick(Minecraft client) {
		for (Runnable r; (r = LATER.poll()) != null; ) {
			try {
				r.run();
			} catch (RuntimeException e) {
				CakeConfighub.LOGGER.error("CakeConfighub: a chat command's work failed", e);
			}
		}
		if (openNextTick) {
			openNextTick = false;
			client.setScreen(hubScreen(client.screen));
		}
		if (openSharedNextTick) {
			openSharedNextTick = false;
			client.setScreen(SharedSettingsScreen.forJoining(client.screen instanceof net.minecraft.client.gui.screens.ChatScreen ? null : client.screen));
		}
		if (openWelcomeNextTick) {
			openWelcomeNextTick = false;
			client.setScreen(new WelcomeScreen(client.screen instanceof net.minecraft.client.gui.screens.ChatScreen ? null : client.screen));
		}
		while (OPEN_KEY.consumeClick()) {
			if (client.screen == null) {
				client.setScreen(hubScreen(null));
			}
		}
		SharedSettingsClient.tick(client);
		JoinOfferClient.tick(client);
		WelcomeClient.tick(client);
		ConfigHubSelfTest.tick(client);
		SharedSelfTest.tick(client);
		UiSelfTest.tick(client);
		ImportSelfTest.tick(client);
		CloudSelfTest.tick(client);
	}
}
