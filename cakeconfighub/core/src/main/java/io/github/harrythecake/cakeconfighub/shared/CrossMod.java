package io.github.harrythecake.cakeconfighub.shared;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Cross-mod setting ids (author's answer E4, 2026-12-10): mods that do the same job share one neutral namespace for the
 * settings and hotkeys that mean exactly the same thing in each, so a choice made in one reaches the others. The only
 * group so far is {@code recipeviewer} (EMI, REI, JEI; the maps repo's {@code data/recipe-viewers.md}).
 *
 * <p>Rules:
 * <ul>
 * <li>Only a member's map may give an id in the group's namespace (a full-id {@code shareId}, {@code
 * "recipeviewer:key.showRecipe"}); any other map that tries gets a problem and the option isn't shared.</li>
 * <li><b>Two members in one instance</b> (Star Technology CE runs EMI with JEI): the member first in {@link Group#members}
 * leads: its value is the one listed, put into the profile and written from it; the others' copies of that setting
 * aren't touched at all (they stay the instance's own), without a log line. EMI leads, then REI, then JEI: the viewer a
 * pack runs on top of another is the one that draws its overlay, the one the player uses.</li>
 * <li>JEI's hotkeys are vanilla key bindings: {@link #KEY_ALIASES} names the ones that meet a cross-mod id, and
 * {@link KeySettings} lists such a binding under that id unless a map of a member ranked before JEI gives it here.</li>
 * <li>Cheat, give and delete modes and hotkeys are never paired (they change items, not a preference).</li>
 * </ul>
 */
public final class CrossMod {
	private CrossMod() {
	}

	/** A cross-mod namespace and its member mods, in priority order (the first present leads). */
	public record Group(String namespace, List<String> members) {
		/** The member's place in the priority order (0 = leads), or {@link Integer#MAX_VALUE} for a non-member. */
		public int rank(String mod) {
			int i = members.indexOf(mod);
			return i < 0 ? Integer.MAX_VALUE : i;
		}
	}

	public static final Group RECIPE_VIEWERS = new Group("recipeviewer", List.of("emi", "roughlyenoughitems", "jei"));
	public static final List<Group> GROUPS = List.of(RECIPE_VIEWERS);

	/**
	 * Vanilla key bindings that meet a cross-mod id: binding name → id. JEI's names are the live {@code key_key.jei.*}
	 * lines of options.txt (JEI 15 on 1.20.1 up to JEI 29 on 26.1.2 on the author's PC).
	 */
	public static final Map<String, String> KEY_ALIASES;
	/** Which member a {@link #KEY_ALIASES} binding belongs to: binding name → mod id. */
	public static final Map<String, String> KEY_MEMBERS;

	static {
		Map<String, String> a = new LinkedHashMap<>();
		a.put("key.jei.toggleOverlay", "recipeviewer:key.toggleOverlay");
		a.put("key.jei.focusSearch", "recipeviewer:key.focusSearch");
		a.put("key.jei.clearSearchBar", "recipeviewer:key.clearSearch");
		a.put("key.jei.showRecipe", "recipeviewer:key.showRecipe");
		a.put("key.jei.showUses", "recipeviewer:key.showUses");
		a.put("key.jei.bookmark", "recipeviewer:key.bookmark");
		a.put("key.jei.recipeBack", "recipeviewer:key.back");
		a.put("key.jei.recipeForward", "recipeviewer:key.forward");
		a.put("key.jei.copy.recipe.id", "recipeviewer:key.copyRecipeId");
		KEY_ALIASES = Map.copyOf(a);
		Map<String, String> m = new LinkedHashMap<>();
		a.keySet().forEach(k -> m.put(k, "jei"));
		KEY_MEMBERS = Map.copyOf(m);
	}

	/** The group of a setting id's namespace, or null. */
	public static Group of(String id) {
		if (id == null || id.indexOf(':') < 0) {
			return null;
		}
		String ns = id.substring(0, id.indexOf(':'));
		for (Group g : GROUPS) {
			if (g.namespace.equals(ns)) {
				return g;
			}
		}
		return null;
	}

	/** Whether this is a cross-mod id. */
	public static boolean isCrossMod(String id) {
		return of(id) != null;
	}

	/**
	 * The cross-mod ids a key binding of ours would give but a map's member ranked before the binding's member gives
	 * here (so {@link KeySettings} leaves them to the map): {@code mapIds} = setting id → the member mod whose map gives it.
	 */
	public static Set<String> keysLedByMaps(Map<String, String> mapIds) {
		Set<String> out = new TreeSet<>();
		for (Map.Entry<String, String> a : KEY_ALIASES.entrySet()) {
			String mapMod = mapIds.get(a.getValue());
			Group g = of(a.getValue());
			if (mapMod != null && g != null && g.rank(mapMod) < g.rank(KEY_MEMBERS.get(a.getKey()))) {
				out.add(a.getValue());
			}
		}
		return out;
	}
}
