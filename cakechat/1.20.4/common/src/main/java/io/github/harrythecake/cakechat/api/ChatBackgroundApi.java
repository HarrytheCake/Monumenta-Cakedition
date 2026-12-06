package io.github.harrythecake.cakechat.api;

import java.util.function.IntFunction;

/**
 * Lets another mod supply the picture behind CakeChat's windows (0.5.0, Minecraft 1.20.4; CakeCosmetic's gallery uses
 * it). Only JDK types in the signature, so a mod can call it by reflection without CakeChat on its build path:
 *
 * <pre>
 * Class.forName("io.github.harrythecake.cakechat.api.ChatBackgroundApi")
 *     .getMethod("setProvider", IntFunction.class).invoke(null, (IntFunction&lt;Object[]&gt;) window -&gt; …);
 * </pre>
 *
 * The provider is asked on the render thread, every frame a window draws while the chat is open, with the window's
 * index (0 = main). It answers {@code {ResourceLocation texture, Integer width, Integer height}} for a texture already
 * registered with Minecraft's texture manager (CakeChat crops it to cover the window and applies its opacity setting),
 * or null for "no picture now" (still loading, or the player chose none): then the window draws Minecraft's usual
 * black strips. Windows use it when their background setting is "Automatic" or "From another mod".
 */
public final class ChatBackgroundApi {
	/** Raised when the contract changes. */
	public static final int VERSION = 1;

	private static volatile IntFunction<Object[]> provider;

	private ChatBackgroundApi() {
	}

	/** Sets (or with null, removes) the provider; the last call wins. */
	public static void setProvider(IntFunction<Object[]> p) {
		provider = p;
	}

	/** Whether a mod supplies pictures (the settings' "Automatic" then means "From another mod"). */
	public static boolean hasProvider() {
		return provider != null;
	}

	/** The provider's answer for a window, or null. A provider that throws counts as "no picture". */
	public static Object[] get(int window) {
		IntFunction<Object[]> p = provider;
		if (p == null) {
			return null;
		}
		try {
			return p.apply(window);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
