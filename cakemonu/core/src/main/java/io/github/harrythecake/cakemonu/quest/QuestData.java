package io.github.harrythecake.cakemonu.quest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * Every quest CakeMonu knows: the list built into the jar from the Monumenta Wiki
 * ({@code assets/cakemonu/quests/quests.json}, CC BY-SA 4.0). Read once; never changes while the game runs.
 */
public final class QuestData {
	public static final String RESOURCE = "/assets/cakemonu/quests/quests.json";
	public static final QuestData EMPTY = new QuestData(List.of(), List.of(), "https://monumenta.wiki.gg/wiki/", "");

	private final List<Quest> quests;
	private final Map<String, Quest> byId = new LinkedHashMap<>();
	private final List<String> regions;
	private final Map<String, String> regionDimensions = new LinkedHashMap<>();
	private final String wiki;
	private final String read;

	private QuestData(List<Quest> quests, List<String[]> regions, String wiki, String read) {
		List<Quest> sorted = new ArrayList<>(quests);
		sorted.sort(Comparator.comparing((Quest q) -> q.name().toLowerCase(Locale.ROOT)).thenComparing(Quest::id));
		this.quests = Collections.unmodifiableList(sorted);
		for (Quest q : sorted) {
			byId.put(q.id(), q);
		}
		List<String> names = new ArrayList<>();
		for (String[] r : regions) {
			names.add(r[0]);
			regionDimensions.put(r[0], r[1]);
		}
		for (Quest q : sorted) {
			if (!q.region().isEmpty() && !names.contains(q.region())) {
				names.add(q.region());
			}
		}
		this.regions = Collections.unmodifiableList(names);
		this.wiki = wiki;
		this.read = read;
	}

	/** The list in the jar; {@link #EMPTY} (logged by the caller) when it can't be read. */
	public static QuestData builtin() throws IOException {
		try (InputStream in = QuestData.class.getResourceAsStream(RESOURCE)) {
			if (in == null) {
				throw new IOException(RESOURCE + " is missing");
			}
			return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	public static QuestData parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		List<String[]> regions = new ArrayList<>();
		for (JsonElement e : array(root, "regions")) {
			JsonObject r = e.getAsJsonObject();
			regions.add(new String[] {str(r, "name"), str(r, "dimension")});
		}
		List<Quest> quests = new ArrayList<>();
		for (JsonElement e : array(root, "quests")) {
			if (!e.isJsonObject()) {
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			String id = str(o, "id");
			if (id.isEmpty()) {
				continue;
			}
			String giver = "";
			Quest.Place giverPlace = null;
			String cakemap = "";
			if (o.has("giver") && o.get("giver").isJsonObject()) {
				JsonObject g = o.getAsJsonObject("giver");
				giver = str(g, "name");
				giverPlace = place(g, giver);
				cakemap = str(g, "cakemap");
			}
			List<Quest.Step> steps = new ArrayList<>();
			for (JsonElement s : array(o, "steps")) {
				JsonObject so = s.getAsJsonObject();
				Quest.Place p = so.has("place") ? place(so.getAsJsonObject("place"), null) : null;
				steps.add(new Quest.Step(str(so, "text"), strings(so, "alternatives"), p));
			}
			String dim = str(o, "dimension");
			quests.add(new Quest(id, str(o, "name").isEmpty() ? id : str(o, "name"), str(o, "page"), o.has("revid") ? o.get("revid").getAsLong() : 0,
					str(o, "region"), dim.isEmpty() ? null : dim, str(o, "town"), giver, giverPlace, cakemap, str(o, "relatedPoi"),
					strings(o, "prerequisites"), str(o, "requirements"), str(o, "length"), str(o, "difficulty"), str(o, "description"),
					o.has("main") && o.get("main").getAsBoolean(), o.has("mainOrder") ? o.get("mainOrder").getAsInt() : -1,
					o.has("spec") && o.get("spec").getAsBoolean(), List.copyOf(steps), strings(o, "rewards")));
		}
		String wiki = str(root, "wiki");
		return new QuestData(quests, regions, wiki.isEmpty() ? EMPTY.wiki : wiki, str(root, "read"));
	}

	/** Sorted by name. */
	public List<Quest> all() {
		return quests;
	}

	public @Nullable Quest get(String id) {
		return byId.get(id);
	}

	public int size() {
		return quests.size();
	}

	/** Region names in the wiki's order (King's Valley, Celsian Isles, Architect's Ring), then any other one quests name. */
	public List<String> regions() {
		return regions;
	}

	public @Nullable String regionDimension(String region) {
		return regionDimensions.get(region);
	}

	/** A region's quests, by name. */
	public List<Quest> inRegion(String region) {
		return quests.stream().filter(q -> q.region().equals(region)).toList();
	}

	/** The main quests in the flowchart's order. */
	public List<Quest> mainChain() {
		return quests.stream().filter(q -> q.mainOrder() >= 0).sorted(Comparator.comparingInt(Quest::mainOrder)).toList();
	}

	/** Specialization trials (main, but not in the flowchart's order), by name. */
	public List<Quest> specializationTrials() {
		return quests.stream().filter(q -> q.spec() && q.mainOrder() < 0).toList();
	}

	/** Quests that need {@code id} first, by name. */
	public List<Quest> unlockedBy(String id) {
		return quests.stream().filter(q -> q.prerequisites().contains(id)).toList();
	}

	/** Base of the wiki's page links, e.g. {@code https://monumenta.wiki.gg/wiki/}. */
	public String wiki() {
		return wiki;
	}

	/** The day the wiki was read (yyyy-MM-dd). */
	public String read() {
		return read;
	}

	/** The wiki page's address: underscores for spaces, the rest percent-encoded as MediaWiki does. */
	public String pageUrl(Quest q) {
		return wiki + encodeTitle(q.page().isEmpty() ? q.name() : q.page());
	}

	static String encodeTitle(String title) {
		StringBuilder out = new StringBuilder();
		for (byte b : title.replace(' ', '_').getBytes(StandardCharsets.UTF_8)) {
			int c = b & 0xFF;
			if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "_-.~:/!*,;@$".indexOf(c) >= 0) {
				out.append((char) c);
			} else {
				out.append('%').append(String.format(Locale.ROOT, "%02X", c));
			}
		}
		return out.toString();
	}

	private static @Nullable Quest.Place place(JsonObject o, @Nullable String name) {
		if (!o.has("x") || !o.has("y") || !o.has("z")) {
			return null;
		}
		return new Quest.Place(name != null ? name : str(o, "name"), o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt());
	}

	private static JsonArray array(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
	}

	private static List<String> strings(JsonObject o, String key) {
		List<String> out = new ArrayList<>();
		for (JsonElement e : array(o, key)) {
			if (e.isJsonPrimitive()) {
				out.add(e.getAsString());
			}
		}
		return List.copyOf(out);
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}
}
