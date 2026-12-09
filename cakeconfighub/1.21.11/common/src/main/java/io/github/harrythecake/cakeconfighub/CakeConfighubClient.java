package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The client side shared by both loaders: the hub's first screen, the "Open CakeConfighub" key (unbound by default),
 * {@code /cakeconfighub} (opens the hub next tick, after the chat screen closed) and {@code /cakeconfighub reload}.
 * The loader part registers the key and calls {@link #endClientTick} (Fabric: only with Fabric API installed).
 */
public final class CakeConfighubClient {
	/** The key category (26.1: an id; its name is the lang key key.category.cakeconfighub.main). */
	public static final Identifier KEY_CATEGORY = Identifier.fromNamespaceAndPath(CakeConfighub.MOD_ID, "main");
	private static @Nullable KeyMapping openKey;
	private static boolean openNextTick;
	private static boolean openSharedNextTick;
	private static int reloads;
	/** Work the shared-settings commands leave for the next tick ({@link #later}). */
	private static final java.util.Queue<Runnable> LATER = new java.util.concurrent.ConcurrentLinkedQueue<>();

	static {
		// the cloud's answers come back on the render thread (ADR 0025); loaded at client start, before any press
		CloudGlue.install();
	}

	private CakeConfighubClient() {
	}

	/**
	 * Makes the open key, unbound by default (the pack sets none). The loader registers the category (Fabric:
	 * {@code KeyMapping.Category.register}, NeoForge: its event) and the key.
	 */
	public static KeyMapping createOpenKey(KeyMapping.Category category) {
		openKey = new KeyMapping("key.cakeconfighub.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category);
		return openKey;
	}

	/** The hub's first screen: the list of mods (Mod Menu's Configure, NeoForge's Config button, the key, the command). */
	public static Screen hubScreen(@Nullable Screen parent) {
		return new ConfigHubScreen(parent);
	}

	/** {@code /cakeconfighub}: the chat screen is still open while the command runs, so the hub opens on the next tick. */
	public static void openNextTick() {
		openNextTick = true;
	}

	/** {@code /cakeconfighub shared}: the Shared settings page on the next tick (the chat screen is still open now). */
	public static void openSharedNextTick() {
		openSharedNextTick = true;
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

	/** The open key (null before the loader made it), for the self-test. */
	static @Nullable KeyMapping openKey() {
		return openKey;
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
			client.setScreen(new SharedSettingsScreen(client.screen instanceof net.minecraft.client.gui.screens.ChatScreen ? null : client.screen));
		}
		while (openKey != null && openKey.consumeClick()) {
			if (client.screen == null) {
				client.setScreen(hubScreen(null));
			}
		}
		SharedSettingsClient.tick(client);
		ConfigHubSelfTest.tick(client);
		SharedSelfTest.tick(client);
	}
}
