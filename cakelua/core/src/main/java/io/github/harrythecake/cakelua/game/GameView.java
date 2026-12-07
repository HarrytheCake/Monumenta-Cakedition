package io.github.harrythecake.cakelua.game;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * What the game gives the client API (Q17): the Fabric side reads Minecraft, tests use a fake. Every read returns
 * fresh plain data (maps, lists, strings, numbers, booleans: {@code LuaData.toLua} turns them into new Lua tables), so
 * nothing live reaches a script.
 * <p>
 * <b>Fair play is the game side's job here:</b> in {@link Mode#STRICT} {@link #block} answers only for blocks the
 * player could see, {@link #entities} lists only entities in line of sight (invisible ones only when glowing), and the
 * renderer never draws through walls (ADR 0017).
 */
public interface GameView {
	/** Whether a world is loaded (false on the title screen and in menus). */
	boolean inWorld();

	Mode mode();

	/** The game's language code ({@code en_us}, {@code zh_cn}, …). */
	String language();

	/** The player's own state, or null without a world. */
	@Nullable Map<String, Object> player();

	/** The inventory: 41 entries (hotbar 1–9, main 10–36, armor 37–40 feet to head, offhand 41); empty slots null. */
	@Nullable List<@Nullable Object> inventory();

	/** Time, weather, dimension, biome, server, or null without a world. */
	@Nullable Map<String, Object> world();

	/** A block, or null: not loaded, too far, or (strict) not in line of sight. */
	@Nullable Map<String, Object> block(int x, int y, int z);

	/**
	 * Entities around the player, nearest first.
	 *
	 * @param radius At most this far (the game side caps it).
	 * @param type   Only this entity type id ({@code minecraft:zombie}), or null for all.
	 */
	List<Map<String, Object>> entities(double radius, @Nullable String type);

	/** What the crosshair points at ({@code kind = "block" | "entity"}), or null. */
	@Nullable Map<String, Object> target();

	/** Whether the pack's key (cakelua.json5 {@code keys}) is held down. */
	boolean keyDown(String pack, String key);

	/** Plays a sound the game knows (game sounds and resource packs) at the player. False for an unknown id. */
	boolean playSound(String id, float volume, float pitch);

	/** Spawns local particles. False for an unknown or unsupported particle id. */
	boolean particle(String id, double x, double y, double z, double dx, double dy, double dz, int count, double speed);

	void toast(TextData title, @Nullable TextData text);

	/** A chat line only this player sees (never sent). */
	void chatShow(TextData text);

	void titleShow(@Nullable TextData title, @Nullable TextData subtitle, int fadeIn, int stay, int fadeOut);

	void actionbarShow(TextData text);

	/** Sends a chat line to the server (the send gate already checked the press). */
	void sendChat(String text);

	/** Sends a command (without the slash) to the server (the send gate already checked the press). */
	void sendCommand(String command);

	void openScreen(PackScreen screen);

	/** Closes the screen if it is the one showing. */
	void closeScreen(PackScreen screen);

	/** No game at all (tests that don't need one, and before the game side is ready). */
	GameView NONE = new GameView() {
		public boolean inWorld() { return false; }
		public Mode mode() { return Mode.STRICT; }
		public String language() { return "en_us"; }
		public @Nullable Map<String, Object> player() { return null; }
		public @Nullable List<@Nullable Object> inventory() { return null; }
		public @Nullable Map<String, Object> world() { return null; }
		public @Nullable Map<String, Object> block(int x, int y, int z) { return null; }
		public List<Map<String, Object>> entities(double radius, @Nullable String type) { return List.of(); }
		public @Nullable Map<String, Object> target() { return null; }
		public boolean keyDown(String pack, String key) { return false; }
		public boolean playSound(String id, float volume, float pitch) { return false; }
		public boolean particle(String id, double x, double y, double z, double dx, double dy, double dz, int count, double speed) { return false; }
		public void toast(TextData title, @Nullable TextData text) { }
		public void chatShow(TextData text) { }
		public void titleShow(@Nullable TextData title, @Nullable TextData subtitle, int fadeIn, int stay, int fadeOut) { }
		public void actionbarShow(TextData text) { }
		public void sendChat(String text) { }
		public void sendCommand(String command) { }
		public void openScreen(PackScreen screen) { }
		public void closeScreen(PackScreen screen) { }
	};
}
