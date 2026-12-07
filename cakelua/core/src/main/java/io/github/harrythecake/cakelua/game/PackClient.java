package io.github.harrythecake.cakelua.game;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One running script pack's game-side state: its HUD elements, world drawings, open screen and per-tick read counts.
 * Made fresh each time the pack starts (so a stopped pack's drawings are gone with its Lua state); the game side reads
 * {@link #hud()} and {@link #world()} of running packs only.
 */
public final class PackClient {
	public static final int MAX_HUD = 256;
	public static final int MAX_WORLD = 512;
	/** Per tick: block reads, entity lists, sounds, particle calls, local messages. */
	public static final int BLOCK_READS = 1024;
	public static final int ENTITY_LISTS = 16;
	public static final int SOUNDS = 16;
	public static final int PARTICLES = 64;
	public static final int MESSAGES = 8;

	public final String pack;
	final Map<Integer, HudElement> hud = new LinkedHashMap<>();
	final Map<Integer, WorldElement> world = new LinkedHashMap<>();
	@Nullable PackScreen screen;
	int nextId = 1;

	private long countTick = Long.MIN_VALUE;
	private final int[] counts = new int[5];

	public PackClient(String pack) {
		this.pack = pack;
	}

	public Collection<HudElement> hud() {
		return Collections.unmodifiableCollection(hud.values());
	}

	public Collection<WorldElement> world() {
		return Collections.unmodifiableCollection(world.values());
	}

	public @Nullable PackScreen screen() {
		return screen;
	}

	/** The game side: the pack's screen was closed (Esc, another screen). */
	public void screenClosed(PackScreen s) {
		if (screen == s) screen = null;
		s.markClosed();
	}

	// region Used by the client library

	public boolean useBlock(long tick) {
		return use(tick, 0);
	}

	public boolean useEntities(long tick) {
		return use(tick, 1);
	}

	public int hudCount() {
		return hud.size();
	}

	public HudElement addHud(HudElement.Kind kind, Props p) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		HudElement el = new HudElement(nextId++, kind);
		el.apply(p);
		hud.put(el.id, el);
		return el;
	}

	public void setHud(int id, Props p) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		HudElement el = hud.get(id);
		if (el == null) throw new io.github.harrythecake.cakelua.shadow.cobalt.LuaError("this HUD element was removed");
		if (p.has("kind")) throw new io.github.harrythecake.cakelua.shadow.cobalt.LuaError("a HUD element's kind can't change");
		el.apply(p);
	}

	public boolean removeHud(int id) {
		return hud.remove(id) != null;
	}

	public void clearHud() {
		hud.clear();
	}

	public int worldCount() {
		return world.size();
	}

	public WorldElement addWorld(WorldElement.Kind kind, Props p) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		WorldElement el = new WorldElement(nextId++, kind);
		el.apply(p);
		world.put(el.id, el);
		return el;
	}

	public void setWorld(int id, Props p) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		WorldElement el = world.get(id);
		if (el == null) throw new io.github.harrythecake.cakelua.shadow.cobalt.LuaError("this drawing was removed");
		el.apply(p);
	}

	public boolean removeWorld(int id) {
		return world.remove(id) != null;
	}

	public void clearWorld() {
		world.clear();
	}

	/** A new screen from the script's definition; the one already open (if any) is replaced. */
	public PackScreen openScreen(io.github.harrythecake.cakelua.shadow.cobalt.LuaValue def) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		PackScreen s = PackScreen.read(pack, def);
		if (screen != null) screen.markClosed();
		screen = s;
		return s;
	}

	public void setWidget(PackScreen s, String id, io.github.harrythecake.cakelua.shadow.cobalt.LuaValue props) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		s.set(id, props);
	}

	/** An input's text, a widget's other state as data. */
	public @Nullable Object widgetValue(PackScreen s, String id) throws io.github.harrythecake.cakelua.shadow.cobalt.LuaError {
		PackScreen.Widget w = s.widget(id);
		if (w == null) throw new io.github.harrythecake.cakelua.shadow.cobalt.LuaError("no widget '" + (id.length() > 64 ? id.substring(0, 64) : id) + "' on this screen");
		return w.kind == PackScreen.Kind.INPUT ? w.value : w.text == null ? null : w.text.plainText();
	}

	// endregion

	/** Every element of every kind, for tests and the self-test. */
	public List<Object> all() {
		List<Object> out = new ArrayList<>(hud.values());
		out.addAll(world.values());
		return out;
	}

	/**
	 * Count one use of a per-tick allowance.
	 *
	 * @param which 0 blocks, 1 entity lists, 2 sounds, 3 particles, 4 messages.
	 * @return false when the allowance for this tick is used up.
	 */
	public boolean use(long tick, int which) {
		if (tick != countTick) {
			countTick = tick;
			java.util.Arrays.fill(counts, 0);
		}
		int max = switch (which) {
			case 0 -> BLOCK_READS;
			case 1 -> ENTITY_LISTS;
			case 2 -> SOUNDS;
			case 3 -> PARTICLES;
			default -> MESSAGES;
		};
		return ++counts[which] <= max;
	}
}
