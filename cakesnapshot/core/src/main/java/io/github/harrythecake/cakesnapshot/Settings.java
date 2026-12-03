package io.github.harrythecake.cakesnapshot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** {@code config/cakesnapshot/config.json5}: a few settings (also on CakeConfighub). Missing keys keep their defaults. */
public final class Settings {
	private static final String HEADER = "// CakeSnapshot settings. /cakesnapshot reload reads this file again.";

	/** Smallest scale snapshots are drawn at before the view pages instead (0.3–1). */
	public double minScale = 0.5;
	/** Where snapshots go around the live screen, in order: right, left, below. */
	public String tileOrder = "right,left,below";
	/** Items whose right click in an inventory opens the ender chest (matched in the item's name). */
	public List<String> enderChestItems = new ArrayList<>(List.of("Remnant of the Rose"));
	/** Titles that mean "ender chest" besides the vanilla one (container.enderchest). */
	public List<String> enderChestTitles = new ArrayList<>(List.of("Ender Chest"));
	/** Ticks to wait after a screen CakeSnapshot opened before its next click (Monumenta refuses shulker opens for 10). */
	public int lockoutTicks = 12;
	/** A screen opening this many ticks after the player's command counts as that command's screen. */
	public int commandWindowTicks = 100;

	public static Settings load(Path file) {
		Settings s = new Settings();
		JsonElement e = JsonFiles.read(file);
		if (e == null || !e.isJsonObject()) {
			s.save(file);
			return s;
		}
		JsonObject o = e.getAsJsonObject();
		try {
			if (o.has("minScale")) {
				s.minScale = Math.max(0.3, Math.min(1.0, o.get("minScale").getAsDouble()));
			}
			if (o.has("tileOrder")) {
				s.tileOrder = o.get("tileOrder").getAsString();
			}
			if (o.has("enderChestItems")) {
				s.enderChestItems = strings(o.get("enderChestItems"));
			}
			if (o.has("enderChestTitles")) {
				s.enderChestTitles = strings(o.get("enderChestTitles"));
			}
			if (o.has("lockoutTicks")) {
				s.lockoutTicks = Math.max(0, Math.min(100, o.get("lockoutTicks").getAsInt()));
			}
			if (o.has("commandWindowTicks")) {
				s.commandWindowTicks = Math.max(1, Math.min(1200, o.get("commandWindowTicks").getAsInt()));
			}
		} catch (RuntimeException ex) {
			JsonFiles.LOG.warn("Some settings in {} can't be read ({}); defaults used for those", file, ex.toString());
		}
		return s;
	}

	private static List<String> strings(JsonElement e) {
		List<String> out = new ArrayList<>();
		if (e instanceof JsonArray a) {
			a.forEach(x -> out.add(x.getAsString()));
		}
		return out;
	}

	public void save(Path file) {
		JsonFiles.write(file, HEADER, this);
	}

	/** The tile sides in order, unknown words skipped; never empty. */
	public List<String> sides() {
		List<String> out = new ArrayList<>();
		for (String s : tileOrder.split(",")) {
			String t = s.trim().toLowerCase(java.util.Locale.ROOT);
			if ((t.equals("right") || t.equals("left") || t.equals("below")) && !out.contains(t)) {
				out.add(t);
			}
		}
		return out.isEmpty() ? List.of("right", "left", "below") : out;
	}
}
