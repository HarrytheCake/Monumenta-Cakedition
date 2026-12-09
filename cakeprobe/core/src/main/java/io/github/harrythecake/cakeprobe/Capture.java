package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;

/**
 * One captured subject = one line of {@code <kind>.jsonl} (design Q8). Field order in the line: {@code format, kind,
 * hash, source, firstSeen, lastSeen, seen, summary, context, raw}. {@code source} and {@code context} are the first
 * sighting's; {@code seen}/{@code lastSeen} grow with every later sighting (rewritten on compaction).
 *
 * @param raw the redacted subject as canonical SNBT
 */
public record Capture(Kind kind, String hash, Source source, long firstSeen, long lastSeen, long seen, JsonObject summary,
		JsonObject context, String raw) {
	public static final int FORMAT = 1;

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("format", FORMAT);
		o.addProperty("kind", kind.id());
		o.addProperty("hash", hash);
		o.addProperty("source", source.id());
		o.addProperty("firstSeen", time(firstSeen));
		o.addProperty("lastSeen", time(lastSeen));
		o.addProperty("seen", seen);
		o.add("summary", summary);
		o.add("context", context);
		o.addProperty("raw", raw);
		return o;
	}

	public String toLine() {
		return Json.LINE.toJson(toJson());
	}

	public static String time(long millis) {
		return Instant.ofEpochMilli(millis).toString();
	}

	public static long parseTime(JsonElement e, long orElse) {
		try {
			return e == null || e.isJsonNull() ? orElse : Instant.parse(e.getAsString()).toEpochMilli();
		} catch (RuntimeException ex) {
			return orElse;
		}
	}

	/** Reads a line back; throws on a line that isn't one. */
	public static Capture fromLine(String line) {
		JsonObject o = JsonParser.parseString(line).getAsJsonObject();
		Kind kind = Kind.byId(o.get("kind").getAsString());
		if (kind == null) {
			throw new IllegalArgumentException("unknown kind " + o.get("kind"));
		}
		Source source;
		try {
			source = Source.valueOf(o.get("source").getAsString().toUpperCase(java.util.Locale.ROOT));
		} catch (RuntimeException e) {
			source = Source.HAND;
		}
		long first = parseTime(o.get("firstSeen"), 0);
		return new Capture(kind, o.get("hash").getAsString(), source, first, parseTime(o.get("lastSeen"), first),
				o.has("seen") ? o.get("seen").getAsLong() : 1,
				o.has("summary") && o.get("summary").isJsonObject() ? o.getAsJsonObject("summary") : new JsonObject(),
				o.has("context") && o.get("context").isJsonObject() ? o.getAsJsonObject("context") : new JsonObject(),
				o.has("raw") ? o.get("raw").getAsString() : "");
	}
}
