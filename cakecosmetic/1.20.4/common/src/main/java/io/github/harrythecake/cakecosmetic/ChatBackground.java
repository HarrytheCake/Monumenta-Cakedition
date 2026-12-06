package io.github.harrythecake.cakecosmetic;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Random;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * The chat's background (0.2.0): the picture behind CakeChat's windows while the chat is open. CakeCosmetic only
 * chooses it; CakeChat draws it, through its {@code io.github.harrythecake.cakechat.api.ChatBackgroundApi} (found by
 * reflection, so neither mod needs the other: without CakeChat 0.5.0+ the gallery has no Chat place). The same
 * backgrounds and unlocks as the other places; the choice starts on "No picture". Shuffle picks again on what
 * {@link Choices#chatChange} says: each join / shard or world change (default), once per game start, or every time
 * the chat opens.
 */
final class ChatBackground {
	private static final String API = "io.github.harrythecake.cakechat.api.ChatBackgroundApi";
	private static final Random RANDOM = new Random();
	private static boolean tried;
	private static boolean available;
	private static boolean picked;
	private static String current = Choices.VANILLA;
	private static WeakReference<Object> level = new WeakReference<>(null);
	private static boolean chatWasOpen;

	private ChatBackground() {
	}

	/** Whether CakeChat (with the background API) is installed; registers CakeCosmetic as its provider the first time. */
	static boolean available() {
		if (!tried) {
			tried = true;
			try {
				Class<?> api = Class.forName(API);
				Method set = api.getMethod("setProvider", IntFunction.class);
				set.invoke(null, (IntFunction<Object[]>) ChatBackground::provide);
				available = true;
				CakeCosmetic.LOG.info("CakeCosmetic: chat backgrounds go to CakeChat");
			} catch (ReflectiveOperationException | LinkageError e) {
				available = false;
			}
		}
		return available;
	}

	/** The id shown now ("vanilla" = no picture). */
	static String current() {
		return current;
	}

	/** End of every client tick: picks again when the chosen moment comes. */
	static void tick(Minecraft client) {
		if (!available()) {
			return;
		}
		boolean newLevel = client.level != level.get();
		if (newLevel) {
			level = new WeakReference<>(client.level);
		}
		boolean open = client.screen instanceof ChatScreen;
		boolean opened = open && !chatWasOpen;
		chatWasOpen = open;
		if (!picked) {
			pick();
			return;
		}
		switch (Unlocks.choices().chatChange) {
			case JOIN -> {
				if (newLevel && client.level != null) {
					pick();
				}
			}
			case OPEN -> {
				if (opened) {
					pick();
				}
			}
			case LAUNCH -> {
				// one pick per game start: done
			}
		}
	}

	/** The choices or unlocks changed: pick again now (in "one" mode that's simply the chosen picture). */
	static void invalidate() {
		picked = false;
	}

	private static void pick() {
		picked = true;
		current = Picker.pickOne(Picker.pool(Unlocks.choices().chat, Unlocks.pickableBackgrounds()), current, RANDOM);
		Backgrounds.Background b = Backgrounds.get(current);
		if (b != null) {
			BackgroundTextures.chat(b);
		}
	}

	/** CakeChat asks this every frame a window draws with the chat open: {texture, width, height}, or null for none. */
	private static Object[] provide(int window) {
		if (Choices.VANILLA.equals(current)) {
			return null;
		}
		Backgrounds.Background b = Backgrounds.get(current);
		BackgroundTextures.Tex t = b == null ? null : BackgroundTextures.chat(b);
		return t == null ? null : new Object[] {t.id(), t.width(), t.height()};
	}
}
