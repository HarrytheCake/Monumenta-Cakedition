package io.github.harrythecake.cakesnapshot;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the client last saw of screens that aren't live, per server: {@code <game>/cakesnapshot/<server>/snapshots.json}.
 * Items are stored as SNBT strings ("" = empty slot) so this class needs no Minecraft; never uploaded.
 */
public final class Snapshots {
	public static final String ENDER_CHEST = "ender_chest";
	public static final int FORMAT = 1;

	/** One screen: its title (component JSON), rows of 9 slots, items (SNBT or ""), when it was taken (epoch ms). */
	public static final class Snapshot {
		public String title;
		public int rows;
		public List<String> items = new ArrayList<>();
		public long time;

		public Snapshot() {
		}

		public Snapshot(String title, int rows, List<String> items, long time) {
			this.title = title;
			this.rows = rows;
			this.items = new ArrayList<>(items);
			this.time = time;
		}
	}

	private final Map<String, Snapshot> byKey = new LinkedHashMap<>();
	private boolean dirty;

	public Snapshot get(String key) {
		return key == null ? null : byKey.get(key);
	}

	public void put(String key, Snapshot s) {
		Snapshot old = byKey.get(key);
		if (old != null && old.rows == s.rows && old.items.equals(s.items) && java.util.Objects.equals(old.title, s.title)) {
			old.time = s.time; // same contents: only fresher
			return;
		}
		byKey.put(key, s);
		dirty = true;
	}

	public void clear() {
		if (!byKey.isEmpty()) {
			byKey.clear();
			dirty = true;
		}
	}

	public boolean isEmpty() {
		return byKey.isEmpty();
	}

	public static Snapshots load(Path file) {
		Snapshots s = new Snapshots();
		JsonElement e = JsonFiles.read(file);
		if (e == null || !e.isJsonObject()) {
			return s;
		}
		JsonObject o = e.getAsJsonObject();
		if (o.has("format") && o.get("format").getAsInt() > FORMAT) {
			JsonFiles.moveAside(file);
			return s;
		}
		try {
			Map<String, Snapshot> m = JsonFiles.GSON.fromJson(o.get("screens"), new TypeToken<LinkedHashMap<String, Snapshot>>() { }.getType());
			if (m != null) {
				m.forEach((k, v) -> {
					if (k != null && v != null && v.items != null) {
						s.byKey.put(k, v);
					}
				});
			}
		} catch (RuntimeException ex) {
			JsonFiles.LOG.warn("Can't read snapshots in {} ({}); moved to .broken", file, ex.toString());
			JsonFiles.moveAside(file);
			s.byKey.clear();
		}
		return s;
	}

	/** Writes the file when something changed since the last save (a fresher time alone doesn't count). */
	public void saveIfChanged(Path file) {
		if (!dirty) {
			return;
		}
		JsonObject o = new JsonObject();
		o.addProperty("format", FORMAT);
		o.add("screens", JsonFiles.GSON.toJsonTree(byKey));
		JsonFiles.write(file, null, o);
		dirty = false;
	}

	/** A server address as a folder name: "play.example.com:25565" → "play.example.com_25565". */
	public static String folderName(String server) {
		String s = server == null || server.isBlank() ? "unknown" : server.trim().toLowerCase(java.util.Locale.ROOT);
		return s.replaceAll("[^a-z0-9._-]", "_");
	}
}
