package io.github.harrythecake.cakesnapshot;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The player's groups, {@code config/cakesnapshot/groups.json5} (per player: never shipped):
 * <pre>{ "format": 1, "groups": [ { "name": "Potions", "showOnOpen": true, "members": [ { "kind": "SHULKER", … } ] } ] }</pre>
 * A newer format or an unreadable file is moved to {@code .broken} and the list starts empty.
 */
public final class Groups {
	public static final int FORMAT = 1;
	private static final String HEADER = "// CakeSnapshot groups (made in game: pick mode, /cakesnapshot). One per player; never shipped.";

	public final List<Group> groups = new ArrayList<>();

	public static Groups load(Path file) {
		Groups g = new Groups();
		JsonElement e = JsonFiles.read(file);
		if (e == null || !e.isJsonObject()) {
			return g;
		}
		JsonObject o = e.getAsJsonObject();
		int format = o.has("format") ? o.get("format").getAsInt() : FORMAT;
		if (format > FORMAT) {
			JsonFiles.LOG.warn("{} is format {} (newer than {}); moved to .broken", file, format, FORMAT);
			JsonFiles.moveAside(file);
			return g;
		}
		try {
			Group[] read = JsonFiles.GSON.fromJson(o.get("groups"), Group[].class);
			if (read != null) {
				for (Group gr : read) {
					if (gr != null) {
						if (gr.members == null) {
							gr.members = new ArrayList<>();
						}
						gr.members.removeIf(m -> m == null || m.kind == null);
						if (gr.name == null) {
							gr.name = "";
						}
						g.groups.add(gr);
					}
				}
			}
		} catch (RuntimeException ex) {
			JsonFiles.LOG.warn("Can't read the groups in {} ({}); moved to .broken", file, ex.toString());
			JsonFiles.moveAside(file);
			g.groups.clear();
		}
		return g;
	}

	public void save(Path file) {
		JsonObject o = new JsonObject();
		o.addProperty("format", FORMAT);
		o.add("groups", JsonFiles.GSON.toJsonTree(groups));
		JsonFiles.write(file, HEADER, o);
	}

	/** "Group N" with the first N no group uses. */
	public String freshName(String prefix) {
		for (int n = 1; ; n++) {
			String name = prefix + " " + n;
			if (groups.stream().noneMatch(gr -> name.equals(gr.name))) {
				return name;
			}
		}
	}
}
