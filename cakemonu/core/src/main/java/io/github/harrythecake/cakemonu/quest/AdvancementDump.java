package io.github.harrythecake.cakemonu.quest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * {@code /cakemonu advancements}: every advancement the client knows, written to a JSON file in the game folder
 * ({@code cakemonu/advancements-<date>_<time>.json}), so the pack author can see which advancements mark quests.
 * Local file only: nothing is sent anywhere. {@link #read} reads such a file back for {@code /cakemonu quests match}.
 * <pre>{ "format": 1, "written": "2026-11-25T14:03:12", "count": 2, "done": 1,
 *   "advancements": [ { "id": "…", "title": "…", "description": "…", "parent": "…", "done": true,
 *                       "criteriaDone": 1, "criteriaTotal": 1, "hidden": false, "frame": "task" } ] }</pre>
 */
public final class AdvancementDump {
	public static final int FORMAT = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	private AdvancementDump() {
	}

	/** {@code <folder>/advancements-<date>_<time>.json}. */
	public static Path fileFor(Path folder, LocalDateTime when) {
		return folder.resolve("advancements-" + FILE_TIME.format(when) + ".json");
	}

	/** The file's text: sorted by id, so two dumps diff cleanly. */
	public static String toJson(List<AdvancementInfo> list, LocalDateTime when) {
		List<AdvancementInfo> sorted = new ArrayList<>(list);
		sorted.sort(Comparator.comparing(AdvancementInfo::id));
		JsonObject root = new JsonObject();
		root.addProperty("format", FORMAT);
		root.addProperty("written", when.withNano(0).toString());
		root.addProperty("count", sorted.size());
		root.addProperty("done", sorted.stream().filter(AdvancementInfo::done).count());
		JsonArray array = new JsonArray();
		for (AdvancementInfo a : sorted) {
			JsonObject o = new JsonObject();
			o.addProperty("id", a.id());
			o.addProperty("title", a.title());
			o.addProperty("description", a.description());
			if (a.parent() != null) {
				o.addProperty("parent", a.parent());
			}
			o.addProperty("done", a.done());
			o.addProperty("criteriaDone", a.criteriaDone());
			o.addProperty("criteriaTotal", a.criteriaTotal());
			o.addProperty("hidden", a.hidden());
			o.addProperty("frame", a.frame());
			array.add(o);
		}
		root.add("advancements", array);
		return GSON.toJson(root) + "\n";
	}

	/** Writes the dump into {@code folder} and returns the file. */
	public static Path write(Path folder, List<AdvancementInfo> list, LocalDateTime when) throws IOException {
		Files.createDirectories(folder);
		Path file = fileFor(folder, when);
		Files.writeString(file, toJson(list, when), StandardCharsets.UTF_8);
		return file;
	}

	/** Reads a dump back (any extra fields are ignored). */
	public static List<AdvancementInfo> parse(String text) {
		JsonObject root = JsonParser.parseString(text).getAsJsonObject();
		List<AdvancementInfo> out = new ArrayList<>();
		JsonArray array = root.has("advancements") ? root.getAsJsonArray("advancements") : new JsonArray();
		for (JsonElement e : array) {
			if (!e.isJsonObject()) {
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			String id = str(o, "id");
			if (id.isEmpty()) {
				continue;
			}
			String parent = str(o, "parent");
			out.add(new AdvancementInfo(id, str(o, "title"), str(o, "description"), parent.isEmpty() ? null : parent,
					o.has("done") && o.get("done").getAsBoolean(), num(o, "criteriaDone"), num(o, "criteriaTotal"),
					o.has("hidden") && o.get("hidden").getAsBoolean(), str(o, "frame")));
		}
		return out;
	}

	public static List<AdvancementInfo> read(Path file) throws IOException {
		return parse(Files.readString(file, StandardCharsets.UTF_8));
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}

	private static int num(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : 0;
	}
}
