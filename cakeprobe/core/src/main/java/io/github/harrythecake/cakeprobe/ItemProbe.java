package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.harrythecake.cakeprobe.nbt.Nbt;
import io.github.harrythecake.cakeprobe.nbt.Snbt;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * The item capturer's plain-Java part: an item's identity hash and its readable summary (design Q7, Q8), both made
 * from the <b>redacted</b> tree ({@code {id:…, Count:…, tag:{…}}}, what {@code ItemStack.save} writes).
 * <ul>
 * <li>{@link #hash}: SHA-256 of the canonical SNBT without {@code Count}, first 32 hex digits (a stack of 1 and a
 * stack of 64 of the same item are one capture).</li>
 * <li>{@link #summary}: id, count, display name and lore as {@code {json, plain}}, {@code CustomModelData}, and a
 * {@code monumenta} part when the item has a {@code Monumenta} compound (tier, region, location, enchantments,
 * attributes, infusions, the {@code plain} name/lore, every other key copied). Tolerant: anything unexpected is
 * skipped here and stays in the line's {@code raw}.</li>
 * </ul>
 */
public final class ItemProbe {
	private static final Set<String> MONUMENTA_KNOWN = Set.of("tier", "region", "location", "stock", "playermodified");

	private ItemProbe() {
	}

	public static String hash(Nbt.Compound redactedItem) {
		return sha256(Snbt.write(redactedItem.without("Count"))).substring(0, 32);
	}

	public static String sha256(String s) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(d);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static JsonObject summary(Nbt.Compound item) {
		JsonObject o = new JsonObject();
		String id = item.string("id");
		o.addProperty("id", id == null ? "minecraft:air" : id);
		if (item.get("Count") instanceof Nbt.Num c) {
			o.add("count", NbtJson.number(c));
		}
		Nbt.Compound tag = item.compound("tag");
		if (tag == null) {
			return o;
		}
		Nbt.Compound display = tag.compound("display");
		if (display != null) {
			String name = display.string("Name");
			if (name != null) {
				o.add("name", text(name));
			}
			if (display.get("Lore") instanceof Nbt.ListOf lore) {
				JsonArray lines = new JsonArray();
				for (Nbt l : lore.items()) {
					if (l instanceof Nbt.Str s) {
						lines.add(text(s.value()));
					}
				}
				o.add("lore", lines);
			}
		}
		if (tag.get("CustomModelData") instanceof Nbt.Num cmd) {
			o.add("customModelData", NbtJson.number(cmd));
		}
		Nbt.Compound mon = tag.compound("Monumenta");
		if (mon != null) {
			o.add("monumenta", monumenta(mon, tag.compound("plain")));
		}
		return o;
	}

	static JsonObject text(String json) {
		JsonObject t = new JsonObject();
		t.addProperty("json", json);
		t.addProperty("plain", TextJson.plain(json));
		return t;
	}

	static JsonObject monumenta(Nbt.Compound mon, @Nullable Nbt.Compound plain) {
		JsonObject m = new JsonObject();
		copyString(mon, "Tier", "tier", m);
		copyString(mon, "Region", "region", m);
		copyString(mon, "Location", "location", m);
		Nbt.Compound stock = compoundIgnoreCase(mon, "Stock");
		if (stock != null) {
			JsonObject stockOther = new JsonObject();
			for (Map.Entry<String, Nbt> e : stock.map().entrySet()) {
				String k = e.getKey();
				if (k.equalsIgnoreCase("Enchantments")) {
					m.add("enchantments", NbtJson.toJson(e.getValue()));
				} else if (k.equalsIgnoreCase("Attributes")) {
					m.add("attributes", NbtJson.toJson(e.getValue()));
				} else {
					stockOther.add(k, NbtJson.toJson(e.getValue()));
				}
			}
			if (stockOther.size() > 0) {
				m.add("stockOther", stockOther);
			}
		}
		Nbt.Compound mod = compoundIgnoreCase(mon, "PlayerModified");
		if (mod != null) {
			Nbt inf = getIgnoreCase(mod, "Infusions");
			if (inf != null) {
				m.add("infusions", NbtJson.toJson(inf));
			}
		}
		if (plain != null) {
			Nbt.Compound pd = plain.compound("display");
			if (pd != null) {
				String n = pd.string("Name");
				if (n != null) {
					m.addProperty("plainName", n);
				}
				if (pd.get("Lore") instanceof Nbt.ListOf l) {
					JsonArray lore = new JsonArray();
					for (Nbt x : l.items()) {
						if (x instanceof Nbt.Str s) {
							lore.add(new JsonPrimitive(s.value()));
						}
					}
					m.add("plainLore", lore);
				}
			}
		}
		JsonObject other = new JsonObject();
		for (Map.Entry<String, Nbt> e : mon.map().entrySet()) {
			if (!MONUMENTA_KNOWN.contains(e.getKey().toLowerCase(java.util.Locale.ROOT))) {
				other.add(e.getKey(), NbtJson.toJson(e.getValue()));
			}
		}
		if (other.size() > 0) {
			m.add("other", other);
		}
		return m;
	}

	private static void copyString(Nbt.Compound c, String key, String to, JsonObject out) {
		Nbt v = getIgnoreCase(c, key);
		if (v instanceof Nbt.Str s) {
			out.addProperty(to, s.value());
		} else if (v != null) {
			JsonElement j = NbtJson.toJson(v);
			out.add(to, j);
		}
	}

	private static @Nullable Nbt getIgnoreCase(Nbt.Compound c, String key) {
		Nbt v = c.get(key);
		if (v != null) {
			return v;
		}
		for (Map.Entry<String, Nbt> e : c.map().entrySet()) {
			if (e.getKey().equalsIgnoreCase(key)) {
				return e.getValue();
			}
		}
		return null;
	}

	private static Nbt.@Nullable Compound compoundIgnoreCase(Nbt.Compound c, String key) {
		return getIgnoreCase(c, key) instanceof Nbt.Compound x ? x : null;
	}
}
