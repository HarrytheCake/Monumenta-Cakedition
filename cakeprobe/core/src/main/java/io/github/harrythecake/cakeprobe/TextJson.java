package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;

/**
 * JSON text (an item's display name, a lore line) → plain text without Minecraft: {@code text}, {@code translate}
 * (its {@code fallback}, else the key), {@code keybind}, then {@code extra}; arrays are joined; legacy {@code §}
 * codes are dropped. Anything that isn't JSON is returned as it is (minus {@code §} codes).
 */
public final class TextJson {
	private TextJson() {
	}

	public static String plain(String json) {
		if (json == null) {
			return "";
		}
		JsonElement e;
		try {
			e = JsonParser.parseString(json);
		} catch (RuntimeException ex) {
			return stripCodes(json);
		}
		StringBuilder sb = new StringBuilder();
		append(e, sb, 0);
		return stripCodes(sb.toString());
	}

	private static void append(JsonElement e, StringBuilder sb, int depth) {
		if (e == null || e.isJsonNull() || depth > 64) {
			return;
		}
		if (e.isJsonPrimitive()) {
			sb.append(e.getAsString());
		} else if (e.isJsonArray()) {
			for (JsonElement x : (JsonArray) e) {
				append(x, sb, depth + 1);
			}
		} else {
			JsonObject o = e.getAsJsonObject();
			if (o.has("text")) {
				sb.append(o.get("text").isJsonPrimitive() ? o.get("text").getAsString() : "");
			} else if (o.has("translate")) {
				JsonElement fb = o.get("fallback");
				sb.append(fb != null && fb.isJsonPrimitive() ? fb.getAsString() : o.get("translate").getAsString());
			} else if (o.has("keybind")) {
				sb.append(o.get("keybind").getAsString());
			} else if (o.size() > 0 && !o.has("extra")) {
				// a bare {"": "…"} style some plugins write
				for (Map.Entry<String, JsonElement> en : o.entrySet()) {
					if (en.getKey().isEmpty() && en.getValue().isJsonPrimitive()) {
						sb.append(en.getValue().getAsString());
					}
				}
			}
			JsonElement extra = o.get("extra");
			if (extra != null && extra.isJsonArray()) {
				for (JsonElement x : extra.getAsJsonArray()) {
					append(x, sb, depth + 1);
				}
			}
		}
	}

	static String stripCodes(String s) {
		return s.indexOf('§') < 0 ? s : s.replaceAll("§.?", "");
	}
}
