package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.harrythecake.cakeprobe.nbt.Nbt;
import java.util.Map;

/**
 * An NBT tree → JSON for the readable summary: compounds → objects, lists and arrays → arrays, strings → strings,
 * numbers → JSON numbers (the type suffix is dropped; the exact form stays in the line's {@code raw}).
 */
public final class NbtJson {
	private NbtJson() {
	}

	public static JsonElement toJson(Nbt n) {
		if (n instanceof Nbt.Str s) {
			return new JsonPrimitive(s.value());
		}
		if (n instanceof Nbt.Num num) {
			return number(num);
		}
		if (n instanceof Nbt.Arr a) {
			JsonArray arr = new JsonArray();
			a.values().forEach(arr::add);
			return arr;
		}
		if (n instanceof Nbt.ListOf l) {
			JsonArray arr = new JsonArray();
			l.items().forEach(x -> arr.add(toJson(x)));
			return arr;
		}
		JsonObject o = new JsonObject();
		for (Map.Entry<String, Nbt> e : ((Nbt.Compound) n).map().entrySet()) {
			o.add(e.getKey(), toJson(e.getValue()));
		}
		return o;
	}

	public static JsonPrimitive number(Nbt.Num num) {
		try {
			if (num.integral()) {
				return new JsonPrimitive(num.asLong());
			}
			double d = num.asDouble();
			return Double.isFinite(d) ? new JsonPrimitive(d) : new JsonPrimitive(num.text());
		} catch (NumberFormatException e) {
			return new JsonPrimitive(num.text());
		}
	}
}
