package io.github.harrythecake.cakemonu.quest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.jetbrains.annotations.Nullable;

/**
 * The HUD quest tracker's state (per player, {@code config/cakemonu/quest-tracker.json}): which quest it follows, which
 * place (the giver, or a step with coordinates), and where the panel sits on the HUD. Plain Java.
 * <pre>{ "format": 1, "quest": "a-crew-to-remember", "step": -1, "anchorX": 1, "anchorY": 0, "x": -4, "y": 56 }</pre>
 */
public final class QuestTracker {
	public static final int FORMAT = 1;
	/**
	 * Top right, under vanilla's status effect icons (two rows end at about y 50): clear of a top-left minimap, the
	 * chat (bottom left), UMM's bar (above the hotbar), the crosshair and a scoreboard sidebar (right, middle).
	 */
	public static final Place DEFAULT_PLACE = new Place(1, 0, -4, 56);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private @Nullable String quest;
	private int step = -1;
	private Place place = DEFAULT_PLACE;

	public @Nullable String quest() {
		return quest;
	}

	/** -1 = the giver, else the step's index. */
	public int step() {
		return step;
	}

	public Place place() {
		return place;
	}

	public void track(@Nullable String questId, int stepIndex) {
		quest = questId;
		step = questId == null ? -1 : Math.max(-1, stepIndex);
	}

	public void place(Place p) {
		place = p;
	}

	/** Where to go now: the quest and its place, or null (nothing tracked, unknown quest, or no coordinates). */
	public @Nullable Target target(QuestData data) {
		Quest q = quest == null ? null : data.get(quest);
		if (q == null) {
			return null;
		}
		Quest.Place p = q.place(step);
		if (p == null) {
			return null;
		}
		String label = !p.name().isEmpty() ? p.name() : step < 0 ? q.giver() : "";
		return new Target(q, step, p, label);
	}

	/**
	 * Where the tracker leads.
	 *
	 * @param label who or what is there ("" when the wiki gives only coordinates)
	 */
	public record Target(Quest quest, int step, Quest.Place place, String label) {
		public @Nullable String dimension() {
			return quest.dimension();
		}
	}

	/**
	 * The panel's place on the HUD, tied to one of nine screen anchors like an ability icon ({@code x}/{@code y} go
	 * from the screen's anchor point to the panel's same anchor point), so it stays put when the window changes.
	 */
	public record Place(double anchorX, double anchorY, int x, int y) {
		/** {x, y, w, h} on a screen of that size, kept on the screen. */
		public double[] box(int screenWidth, int screenHeight, int w, int h) {
			double bx = anchorX * screenWidth + x - anchorX * w;
			double by = anchorY * screenHeight + y - anchorY * h;
			bx = Math.max(0, Math.min(bx, screenWidth - w));
			by = Math.max(0, Math.min(by, screenHeight - h));
			return new double[] {bx, by, w, h};
		}

		/** The place for a panel dropped at that box: the nearest of the nine anchors (by its centre, in thirds). */
		public static Place fromBox(double bx, double by, double w, double h, int screenWidth, int screenHeight) {
			double ax = third((bx + w / 2) / Math.max(1, screenWidth));
			double ay = third((by + h / 2) / Math.max(1, screenHeight));
			return new Place(ax, ay, (int) Math.round(bx - ax * screenWidth + ax * w), (int) Math.round(by - ay * screenHeight + ay * h));
		}

		private static double third(double f) {
			return f < 1 / 3.0 ? 0 : f < 2 / 3.0 ? 0.5 : 1;
		}
	}

	// ---------------------------------------------------------------- file

	/** Missing or unreadable file = nothing tracked, default place (an unreadable one is logged by the caller). */
	public static QuestTracker read(Path file) throws IOException {
		QuestTracker t = new QuestTracker();
		if (Files.isRegularFile(file)) {
			t.parse(Files.readString(file, StandardCharsets.UTF_8));
		}
		return t;
	}

	public void parse(String json) {
		JsonObject o = JsonParser.parseString(json).getAsJsonObject();
		JsonElement q = o.get("quest");
		quest = q != null && q.isJsonPrimitive() && !q.getAsString().isBlank() ? q.getAsString() : null;
		step = quest == null ? -1 : Math.max(-1, num(o, "step", -1));
		if (o.has("anchorX")) {
			place = new Place(clamp01(dbl(o, "anchorX")), clamp01(dbl(o, "anchorY")), num(o, "x", 0), num(o, "y", 0));
		}
	}

	public String toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("format", FORMAT);
		if (quest != null) {
			o.addProperty("quest", quest);
			o.addProperty("step", step);
		}
		o.addProperty("anchorX", place.anchorX());
		o.addProperty("anchorY", place.anchorY());
		o.addProperty("x", place.x());
		o.addProperty("y", place.y());
		return GSON.toJson(o) + "\n";
	}

	public void write(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
		try {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static int num(JsonObject o, String key, int fallback) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : fallback;
	}

	private static double dbl(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : 0;
	}

	private static double clamp01(double d) {
		return d < 0.25 ? 0 : d < 0.75 ? 0.5 : 1;
	}

	// ---------------------------------------------------------------- navigation

	/** Horizontal distance in blocks from the player to the place's block centre. */
	public static double distance(double px, double pz, Quest.Place p) {
		double dx = p.x() + 0.5 - px;
		double dz = p.z() + 0.5 - pz;
		return Math.sqrt(dx * dx + dz * dz);
	}

	/**
	 * Which way to turn, as one of eight arrows relative to where the player looks: 0 = ahead (↑), 1 = ahead right (↗),
	 * 2 = right (→), … 7 = ahead left (↖). Minecraft's yaw: 0 = south (+z), 90 = west, clockwise seen from above.
	 */
	public static int arrow(double px, double pz, float yaw, Quest.Place p) {
		return (int) Math.floorMod(Math.round(relativeAngle(px, pz, yaw, p) / 45), 8);
	}

	/** Degrees to turn to face the place: -180..180, 0 = ahead, positive = to the right (clockwise seen from above). */
	public static double relativeAngle(double px, double pz, float yaw, Quest.Place p) {
		double dx = p.x() + 0.5 - px;
		double dz = p.z() + 0.5 - pz;
		double toward = Math.toDegrees(Math.atan2(-dx, dz)); // the yaw that faces the place
		return ((toward - yaw) % 360 + 540) % 360 - 180;
	}

	public static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
}
