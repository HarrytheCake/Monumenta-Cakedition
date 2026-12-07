package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.packs.Permission;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * The game's own events a script listens to with {@code events.on(name, handler)} (Q17). Names have no colon; pack
 * events always have one ({@code "<pack>:<event>"}).
 * <p>
 * Most events reach every listener as a new task at the next tick (handlers may {@code wait}). {@link #press} events
 * ({@code key}, {@code command}) run at once, while the press happens: only then may a handler use the send gate
 * ({@code client.send}, ADR 0012: one line per press).
 */
public enum GameEvent {
	/** Every game tick (20 per second), also on the title screen. Data: the tick number. */
	TICK("tick", null, false, "the tick number (integer)"),
	/** One of the pack's own keys (cakelua.json5 {@code keys}) was pressed. Data: the key's id. */
	KEY("key", null, true, "the key's id from cakelua.json5 (string)"),
	/** The player typed the pack's command ({@code /<pack> ...} or {@code /cakelua run <pack> ...}). */
	COMMAND("command", null, true, "the words after the command (string[]), then the whole text after it (string)"),
	/** A world or server was joined. Data: {@code {server = address or nil, mode = "strict"|"open"}}. */
	JOIN("join", null, false, "{server: string?, mode: \"strict\"|\"open\"}"),
	/** The player left the world or server. */
	LEAVE("leave", null, false, "nothing"),
	/** The player moved to another dimension (on Monumenta: another shard). Data: {@code {dimension = id}}. */
	WORLD_CHANGE("world_change", null, false, "{dimension: string}"),
	/** A screen opened. Data: {@code {kind, title}}. */
	SCREEN_OPEN("screen_open", null, false, "{kind: string, title: string}"),
	/** The screen closed (back to the game). */
	SCREEN_CLOSE("screen_close", null, false, "{kind: string}"),
	/** The player died. */
	DEATH("death", null, false, "{message: string}"),
	/** The player is alive again after a death. */
	RESPAWN("respawn", null, false, "nothing"),
	/** A chat line arrived (player chat and server messages). Data: {@code {text, component}}. */
	CHAT("chat", Permission.CHAT_READ, false, "{text: string, component: table}"),
	/** A title or subtitle was shown. Data: {@code {kind = "title"|"subtitle", text, component}}. */
	TITLE("title", Permission.CHAT_READ, false, "{kind: \"title\"|\"subtitle\", text: string, component: table}"),
	/** The action bar (above the hotbar) changed. Data: {@code {text, component}}. */
	ACTIONBAR("actionbar", Permission.CHAT_READ, false, "{text: string, component: table}");

	public final String id;
	public final @Nullable Permission permission;
	public final boolean press;
	/** What the handler gets, for the API reference. */
	public final String data;

	GameEvent(String id, @Nullable Permission permission, boolean press, String data) {
		this.id = id;
		this.permission = permission;
		this.press = press;
		this.data = data;
	}

	public static @Nullable GameEvent byId(String id) {
		for (GameEvent e : values()) {
			if (e.id.equals(id)) return e;
		}
		return null;
	}

	public static List<String> ids() {
		return Arrays.stream(values()).map(e -> e.id).toList();
	}
}
