package io.github.harrythecake.cakeprobe;

import java.util.Locale;

/** Where a capture came from (written as the line's {@code source}). */
public enum Source {
	/** Press: the item in the main hand. */
	HAND(false),
	/** Press: the slot under the mouse in a container screen. */
	HOVERED(false),
	/** Press (whole inventory) or recording (own inventory packets). */
	INVENTORY(true),
	/** Press (whole open / last container) or recording (container packets). */
	CONTAINER(true),
	/** Recording: an item lying on the ground. */
	GROUND(true),
	/** Recording: an item in an item frame. */
	FRAME(true),
	/** Recording: gear held or worn by a mob or another player. */
	EQUIPMENT(true),
	/** Recording: an item link (show_item hover) in a chat message. */
	CHAT(true);

	private final boolean recorded;

	Source(boolean recorded) {
		this.recorded = recorded;
	}

	/** True when recording mode captures from this source (and the config has a switch for it). */
	public boolean recorded() {
		return recorded;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}
}
