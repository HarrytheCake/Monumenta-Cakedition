package io.github.harrythecake.cakeui.api;

import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Something a mod places on the HUD itself (a chat window, a minimap) that CakeUI's HUD editor can move
 * and maybe resize (API version 3). The mod keeps its own placement: the editor reads {@link #box},
 * calls {@link #place} while the player drags (so it shows at once), and on Done {@link #save}; on
 * Cancel it puts every box back with {@link #place} and calls {@link #cancel}. GUI pixels, render thread.
 */
public interface Movable {
	/** Unique within its mod, e.g. "window1". */
	String id();

	/** What the editor calls it, e.g. "Chat window 1". */
	Component label();

	/** Where it is now: {x, y, width, height}; null while it isn't shown (the editor leaves it out). */
	@Nullable
	double[] box(int screenWidth, int screenHeight);

	/** Put it there (live while dragging). Round and clamp as you like; the editor reads {@link #box} back. */
	void place(double x, double y, double width, double height, int screenWidth, int screenHeight);

	/** True when the player may also change its size (a handle at the bottom-right corner, or scrolling). */
	default boolean resizable() {
		return false;
	}

	/** The editor's Done: write your config. */
	void save();

	/** The editor's Cancel, after every box was put back with {@link #place}. */
	default void cancel() {
	}

	/**
	 * This piece's own settings, or null (the default) when it has none: given the editor as parent, the mod's
	 * screen. A right-click on the piece in the HUD editor opens it; the editor stays open underneath (moves not
	 * saved yet are kept), so build the screen with that parent and go back to it when it closes. What the screen
	 * changes is the mod's own business: it may add or remove movables, the editor reads them again.
	 * Added after API version 5 without a new version number: a mod may declare it without {@code @Override}
	 * (same name and type) and still build against an older CakeUI, which simply never calls it.
	 */
	@Nullable
	default Function<Screen, Screen> settings() {
		return null;
	}

	/**
	 * {@link #settings()} for a right-click at a point of this piece (GUI px, the screen's coordinates), for pieces made
	 * of parts (UMM's ability bar: the ability under the mouse). Defaults to {@link #settings()}. Added after API
	 * version 5 like {@link #settings()}.
	 */
	@Nullable
	default Function<Screen, Screen> settingsAt(double x, double y) {
		return settings();
	}
}
