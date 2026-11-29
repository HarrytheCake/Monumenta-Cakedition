package io.github.harrythecake.cakemap.core;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Changes to the built-in waypoints, made in dev mode before the wiki has them: new waypoints (id
 * {@code manual:…}), fixes to existing ones by id, and removed ids. Kept in the built-in waypoint format, so
 * the same file works as the dev file ({@code <game>/cakemap/dev/<server>.json}), inside a resource pack
 * ({@code assets/<ns>/cakemap/waypoints/<server>.json}) and as input for {@code tools/wiki_waypoints.py --manual}:
 *
 * <pre>
 * { "monumenta:isles": [ { "id": "manual:…", "name": …, "kind": …, "x": …, "y": …, "z": … } ],
 *   "_changed": { "wiki:npc/Someone": { "name": …, "kind": …, "dimension": …, "x": …, "y": …, "z": … } },
 *   "_removed": [ "wiki:poi/Gone" ] }
 * </pre>
 *
 * Older CakeMap versions read the new waypoints and ignore {@code _changed}/{@code _removed} ("_" keys). Pure Java.
 */
public final class BuiltinEdits {
	public static final String MANUAL = "manual:";

	private final Map<String, Waypoint> added = new LinkedHashMap<>();
	private final Map<String, Waypoint> changed = new LinkedHashMap<>();
	private final Set<String> removed = new LinkedHashSet<>();

	public static BuiltinEdits parse(String json) {
		BuiltinEdits e = new BuiltinEdits();
		for (Waypoint w : WaypointStore.parseBuiltin(json)) {
			e.added.put(w.id, w);
		}
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (root.get("_changed") instanceof JsonObject ch) {
			for (Map.Entry<String, JsonElement> en : ch.entrySet()) {
				JsonObject o = en.getValue().getAsJsonObject();
				Waypoint w = new Waypoint();
				w.id = en.getKey();
				w.name = o.has("name") ? o.get("name").getAsString() : "";
				w.kind = WaypointKind.parse(o.has("kind") ? o.get("kind").getAsString() : null, WaypointKind.POI).id();
				w.dimension = o.has("dimension") ? o.get("dimension").getAsString() : "";
				w.x = o.get("x").getAsInt();
				w.y = o.has("y") ? o.get("y").getAsInt() : 64;
				w.z = o.get("z").getAsInt();
				w.builtin = true;
				w.source = "builtin";
				e.changed.put(w.id, w);
			}
		}
		if (root.get("_removed") instanceof JsonArray a) {
			for (JsonElement id : a) {
				e.removed.add(id.getAsString());
			}
		}
		return e;
	}

	public static BuiltinEdits load(Path file) {
		if (!Files.isRegularFile(file)) {
			return new BuiltinEdits();
		}
		try {
			return parse(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			io.github.harrythecake.cakemap.CakeMapCore.LOG.warn("CakeMap: {} can't be read: {}", file, e.toString());
			return new BuiltinEdits();
		}
	}

	/**
	 * The built-in waypoints with these edits: {@code base} (a later entry with the same id replaces an earlier
	 * one), plus the new ones, each changed one replaced (keeping its id), removed ones left out. New copies.
	 */
	public List<Waypoint> apply(List<Waypoint> base) {
		Map<String, Waypoint> byId = new LinkedHashMap<>();
		for (Waypoint w : base) {
			byId.put(w.id, w);
		}
		for (Waypoint w : added.values()) {
			byId.put(w.id, w);
		}
		List<Waypoint> out = new ArrayList<>(byId.size());
		for (Waypoint w : byId.values()) {
			if (removed.contains(w.id)) {
				continue;
			}
			Waypoint fix = changed.get(w.id);
			Waypoint c = (fix != null ? fix : w).copy();
			c.id = w.id;
			if (c.dimension.isEmpty()) {
				c.dimension = w.dimension;
			}
			c.builtin = true;
			c.source = "builtin";
			out.add(c);
		}
		return out;
	}

	/** A new built-in waypoint (gets a {@code manual:} id); returns it. */
	public Waypoint addNew(Waypoint w) {
		Waypoint c = clean(w);
		if (!c.id.startsWith(MANUAL)) {
			c.id = MANUAL + UUID.randomUUID();
		}
		added.put(c.id, c);
		return c;
	}

	/** Saves an edited built-in waypoint: a new one is replaced, an existing (wiki) one gets a fix by its id. */
	public void update(String id, Waypoint edited) {
		Waypoint c = clean(edited);
		c.id = id;
		if (added.containsKey(id)) {
			added.put(id, c);
		} else {
			changed.put(id, c);
		}
	}

	/** Removes a built-in waypoint: a new one is dropped, an existing one is listed as removed. */
	public void remove(String id) {
		if (added.remove(id) == null) {
			changed.remove(id);
			removed.add(id);
		}
	}

	/** Back to what the wiki says for an existing waypoint. */
	public void resetFix(String id) {
		changed.remove(id);
	}

	/** Brings back every removed waypoint; returns how many. */
	public int restoreRemoved() {
		int n = removed.size();
		removed.clear();
		return n;
	}

	public boolean isNew(String id) {
		return added.containsKey(id);
	}

	public boolean isFixed(String id) {
		return changed.containsKey(id);
	}

	public int newCount() {
		return added.size();
	}

	public int fixedCount() {
		return changed.size();
	}

	public int removedCount() {
		return removed.size();
	}

	public boolean isEmpty() {
		return added.isEmpty() && changed.isEmpty() && removed.isEmpty();
	}

	private static Waypoint clean(Waypoint w) {
		Waypoint c = new Waypoint();
		c.id = w.id;
		c.name = w.name;
		c.kind = w.kind;
		c.dimension = w.dimension;
		c.x = w.x;
		c.y = w.y;
		c.z = w.z;
		c.builtin = true;
		c.source = "builtin";
		return c;
	}

	public String toJson(String comment) {
		JsonObject root = new JsonObject();
		root.addProperty("_comment", comment);
		Map<String, JsonArray> dims = new TreeMap<>();
		for (Waypoint w : added.values()) {
			dims.computeIfAbsent(w.dimension, d -> new JsonArray()).add(entry(w, false));
		}
		dims.forEach(root::add);
		JsonObject ch = new JsonObject();
		for (Waypoint w : changed.values()) {
			ch.add(w.id, entry(w, true));
		}
		root.add("_changed", ch);
		JsonArray rm = new JsonArray();
		removed.forEach(rm::add);
		root.add("_removed", rm);
		return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
	}

	private static JsonObject entry(Waypoint w, boolean withDimension) {
		JsonObject o = new JsonObject();
		if (!withDimension) {
			o.addProperty("id", w.id);
		}
		o.addProperty("name", w.name);
		o.addProperty("kind", w.kind);
		if (withDimension) {
			o.addProperty("dimension", w.dimension);
		}
		o.addProperty("x", w.x);
		o.addProperty("y", w.y);
		o.addProperty("z", w.z);
		return o;
	}

	public void save(Path file, String comment) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, toJson(comment), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	/** Applies only the fixes and removals of a resource pack's waypoint file to all built-in waypoints (its new ones are already in). */
	public List<Waypoint> applyFixes(List<Waypoint> all) {
		BuiltinEdits fixesOnly = new BuiltinEdits();
		fixesOnly.changed.putAll(changed);
		fixesOnly.removed.addAll(removed);
		return fixesOnly.apply(all);
	}
}
