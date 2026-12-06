package io.github.harrythecake.cakecosmetic;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * config/cakecosmetic/choices.json: what the player picked for each place. Per player; the Cakedition pack ships one
 * through yosbr as a new player's start (main menu = anniversary, 2026-12-06). Default here for the main menu and
 * loading screens: shuffle over everything unlocked. The chat
 * (0.2.0, behind CakeChat's windows while the chat is open) starts on the "No picture" tile: nothing until the player
 * picks (author, 2026-12-06).
 */
final class Choices {
	static final String FILE = "choices.json";
	/**
	 * The "Vanilla" tile: vanilla's panorama on the main menu, vanilla's background on loading screens, no picture
	 * (CakeChat's usual line strips) behind the chat.
	 */
	static final String VANILLA = "vanilla";

	enum Mode {
		ONE, SHUFFLE
	}

	/** When the chat's shuffle picks a new background (author, 2026-12-06: all three, default JOIN). */
	enum ChatChange {
		/** Joining a world or server, and every shard or world change after (a new world on the client). */
		JOIN,
		/** Once per game start. */
		LAUNCH,
		/** Every time the chat opens. */
		OPEN
	}

	/** One place's choice. */
	static final class Choice {
		Mode mode = Mode.SHUFFLE;
		/** The background shown in ONE mode. */
		String one = "";
		/** The backgrounds ticked for SHUFFLE; none ticked = every unlocked background. */
		Set<String> shuffle = new LinkedHashSet<>();

		Choice fix() {
			if (mode == null) {
				mode = Mode.SHUFFLE;
			}
			if (one == null) {
				one = "";
			}
			if (shuffle == null) {
				shuffle = new LinkedHashSet<>();
			}
			return this;
		}
	}

	Choice mainMenu = new Choice();
	Choice loading = new Choice();
	Choice chat = chatDefault();
	ChatChange chatChange = ChatChange.JOIN;

	/** The chat's start: one picture, the "No picture" tile. Files from 0.2.0 have no chat entry and get this. */
	static Choice chatDefault() {
		Choice c = new Choice();
		c.mode = Mode.ONE;
		c.one = VANILLA;
		return c;
	}

	static Choices load(Path dir) {
		Choices c = JsonFiles.read(dir.resolve(FILE), Choices.class, Choices::new);
		c.mainMenu = c.mainMenu == null ? new Choice() : c.mainMenu.fix();
		c.loading = c.loading == null ? new Choice() : c.loading.fix();
		c.chat = c.chat == null ? chatDefault() : c.chat.fix();
		if (c.chatChange == null) {
			c.chatChange = ChatChange.JOIN;
		}
		return c;
	}

	void save(Path dir) {
		JsonFiles.write(dir.resolve(FILE), this);
	}
}
