package io.github.harrythecake.cakemap;

import io.github.harrythecake.cakemap.core.Waypoint;
import io.github.harrythecake.cakemap.core.WaypointKind;
import io.github.harrythecake.cakemap.core.WaypointStore;
import java.util.function.Supplier;

/**
 * CakeMap's API for other mods (since 0.2.0, {@link #VERSION} 1). Only JDK types, so a mod can call it by reflection
 * without depending on CakeMap ({@code Class.forName("io.github.harrythecake.cakemap.CakeMapApi")}; read
 * {@code VERSION} with {@code getField}, the constant is inlined). Call on the game thread. CakeMap only changes its own
 * waypoints here: nothing is sent to the server.
 */
public final class CakeMapApi {
	public static final int VERSION = 2;
	/** Source of the temporary waypoint {@link #track} adds (one at a time: a new one replaces it). */
	public static final String SOURCE = "api";

	/** Set by the game side: the open map session's waypoints (null outside a world). */
	static volatile Supplier<WaypointStore> store = () -> null;
	/** The waypoint id the last {@link #track} made the tracked one (so {@link #untrack} leaves the player's own choice alone). */
	private static volatile String lastTracked;

	private CakeMapApi() {
	}

	static void connect(Supplier<WaypointStore> waypoints) {
		store = waypoints;
	}

	/**
	 * Makes a place CakeMap's tracked waypoint (shown in the world, pinned to the minimap edge, ringed on the world map):
	 * the built-in waypoint {@code builtinId} when this server has it (e.g. {@code wiki:quest/<npc>/<x>,<z>}), else a
	 * temporary quest-objective waypoint named {@code name} at {@code x y z} in {@code dimension} (it replaces the one
	 * an earlier call added, and goes away when the player reaches it, as temporary waypoints do).
	 *
	 * @param builtinId "" for none
	 * @return "builtin" or "temporary" for what is tracked now; "" when CakeMap has no map open (not in a world)
	 */
	public static String track(String dimension, int x, int y, int z, String name, String builtinId) {
		WaypointStore waypoints = store.get();
		if (waypoints == null) {
			return "";
		}
		if (builtinId != null && !builtinId.isEmpty()) {
			Waypoint builtin = waypoints.find(builtinId);
			if (builtin != null && builtin.builtin) {
				waypoints.track(builtin);
				lastTracked = builtin.id;
				return "builtin";
			}
		}
		Waypoint w = new Waypoint(name, WaypointKind.QUEST_OBJECTIVE, dimension, x, y, z);
		w.source = SOURCE;
		waypoints.replaceTemporary(SOURCE, w);
		waypoints.track(w);
		lastTracked = w.id;
		return "temporary";
	}

	/**
	 * Undoes {@link #track} (VERSION 2): removes the temporary waypoint the API added and stops tracking, but only when
	 * the tracked waypoint is still the one the API set (a waypoint the player tracked since then stays tracked).
	 * The player's own waypoints are never touched.
	 *
	 * @return true when something was removed or untracked; false when nothing of the API's was left (or no map open)
	 */
	public static boolean untrack() {
		WaypointStore waypoints = store.get();
		if (waypoints == null) {
			return false;
		}
		boolean changed = false;
		Waypoint tracked = waypoints.tracked();
		if (tracked != null && tracked.id.equals(lastTracked)) {
			waypoints.track(null);
			changed = true;
		}
		boolean hadTemporary = waypoints.temporary().stream().anyMatch(t -> SOURCE.equals(t.source));
		if (hadTemporary) {
			waypoints.replaceTemporary(SOURCE, null);
			changed = true;
		}
		lastTracked = null;
		return changed;
	}
}
