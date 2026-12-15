package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;

import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * A profile (glossary "Profile"): a named set of shared settings, stored by setting id (ADR 0018).
 *
 * <pre>
 * {
 *   format: 1,
 *   name: "Main",
 *   groups: { keys: true, vanilla: true, mods: true },
 *   deviceOnly: { "minecraft:fov": true },          // marks by hand (true = device-only, false = shared after all)
 *   settings: {
 *     "minecraft:key.jump": { type: "key", value: { key: "key.keyboard.space", modifiers: [] }, changed: "…", by: "…" },
 *     "minecraft:fov":      { type: "number", value: 80, changed: "…", by: "…" },
 *   },
 *   device: { "&lt;device id&gt;": { "minecraft:renderDistance": { type: "number", value: 12, changed: "…", by: "…" } } },
 * }
 * </pre>
 *
 * Self-contained: no paths, player names or server addresses. {@code by} is the instance's label. Entries this
 * version can't read (a newer type) and unknown top-level fields are kept as they are.
 */
public final class Profile {
	public static final int FORMAT = 1;

	/** One setting's value, when it changed and in which instance. */
	public record Entry(Value value, Instant changed, String by) {
		public Entry {
			changed = J5.ms(changed);
		}
	}

	public String name;
	public final Map<Group, Boolean> groups = new EnumMap<>(Group.class);
	/** Device-only marks by hand: id → true (device-only) / false (shared, though device-only by default). */
	public final Map<String, Boolean> deviceOnly = new TreeMap<>();
	public final Map<String, Entry> settings = new TreeMap<>();
	/** device id → id → entry. */
	public final Map<String, Map<String, Entry>> device = new TreeMap<>();
	/** Entries this version can't read (kept as they are): "settings" or a device id → id → raw value. */
	final Map<String, Map<String, JValue>> unreadable = new TreeMap<>();
	/** Top-level fields this version doesn't know (kept as they are). */
	final Map<String, JValue> extra = new LinkedHashMap<>();

	public Profile(String name) {
		this.name = name;
		for (Group g : Group.values()) {
			groups.put(g, true);
		}
	}

	public boolean group(Group g) {
		return groups.getOrDefault(g, true);
	}

	/** Whether a setting is device-only here: the hand mark if there is one, else its default. */
	public boolean isDeviceOnly(String id, boolean byDefault) {
		Boolean mark = deviceOnly.get(id);
		return mark != null ? mark : byDefault;
	}

	/** The entry an instance on this device sees for a setting (device-only ones from the device's part). */
	public Entry entry(String id, String deviceId, boolean deviceOnlySetting) {
		if (deviceOnlySetting) {
			Map<String, Entry> d = device.get(deviceId);
			return d == null ? null : d.get(id);
		}
		return settings.get(id);
	}

	/**
	 * Puts a value in, newest wins (Q5): kept only when no entry is there or the one there isn't newer. Returns
	 * whether it went in.
	 */
	public boolean put(String id, Entry e, String deviceId, boolean deviceOnlySetting) {
		Map<String, Entry> target = deviceOnlySetting ? device.computeIfAbsent(deviceId, d -> new TreeMap<>()) : settings;
		Entry there = target.get(id);
		if (there != null && there.changed() != null && e.changed() != null && there.changed().isAfter(e.changed())) {
			return false;
		}
		target.put(id, e);
		Map<String, JValue> raw = unreadable.get(deviceOnlySetting ? deviceId : "settings");
		if (raw != null) {
			raw.remove(id);
		}
		return true;
	}

	/** The newest entry of the shared part and this device's part, or null. */
	public Entry newest(String deviceId) {
		Entry best = null;
		for (Entry e : settings.values()) {
			best = newer(best, e);
		}
		Map<String, Entry> d = device.get(deviceId);
		if (d != null) {
			for (Entry e : d.values()) {
				best = newer(best, e);
			}
		}
		return best;
	}

	/**
	 * When anything in the profile last changed: the newest entry time in the shared part and every device's part; null
	 * when no entry has a time (a new, empty profile). For the favorite profile's fallback (JoinOffer).
	 */
	public Instant lastChanged() {
		Entry best = null;
		for (Entry e : settings.values()) {
			best = newer(best, e);
		}
		for (Map<String, Entry> d : device.values()) {
			for (Entry e : d.values()) {
				best = newer(best, e);
			}
		}
		return best == null ? null : best.changed();
	}

	private static Entry newer(Entry a, Entry b) {
		if (a == null || a.changed() == null) {
			return b;
		}
		return b.changed() != null && b.changed().isAfter(a.changed()) ? b : a;
	}

	/**
	 * Makes this profile's content (groups, device-only marks, settings, device parts, entries and fields this version
	 * can't read) a copy of {@code other}'s; the name stays this profile's. For a storage or another mod (CakeCloud)
	 * that brings a whole profile from elsewhere inside {@link Storage#update}.
	 */
	public void replaceWith(Profile other) {
		Profile c = other.copy();
		groups.clear();
		groups.putAll(c.groups);
		deviceOnly.clear();
		deviceOnly.putAll(c.deviceOnly);
		settings.clear();
		settings.putAll(c.settings);
		device.clear();
		device.putAll(c.device);
		unreadable.clear();
		unreadable.putAll(c.unreadable);
		extra.clear();
		extra.putAll(c.extra);
	}

	public Profile copy() {
		Profile p = new Profile(name);
		p.groups.putAll(groups);
		p.deviceOnly.putAll(deviceOnly);
		p.settings.putAll(settings);
		device.forEach((k, v) -> p.device.put(k, new TreeMap<>(v)));
		unreadable.forEach((k, v) -> p.unreadable.put(k, new TreeMap<>(v)));
		p.extra.putAll(extra);
		return p;
	}

	/**
	 * Reads a profile file; throws {@link ProfileException} when it isn't one, its format is newer, or it is over a
	 * {@link Limits} cap (text longer than {@link Limits#PROFILE_BYTES}, nested deeper than {@link Limits#JSON_DEPTH},
	 * more than {@link Limits#SETTINGS} settings). Profile text is untrusted (another PC, a cloud): no input makes this
	 * throw anything but a ProfileException.
	 */
	public static Profile read(String text, String fileName) throws ProfileException {
		if (text.length() > Limits.PROFILE_BYTES) {
			throw new ProfileException(SharedText.tr("cakeconfighub.log.tooBig", fileName, Limits.size(Limits.PROFILE_BYTES)));
		}
		try {
			return readChecked(text, fileName);
		} catch (StackOverflowError | OutOfMemoryError e) {
			throw new ProfileException(fileName + ": " + Limits.errorText(e));
		} catch (RuntimeException e) {
			throw new ProfileException(fileName + ": " + (e.getMessage() == null ? e.toString() : e.getMessage()), e);
		}
	}

	private static Profile readChecked(String text, String fileName) throws ProfileException {
		JValue root;
		try {
			root = Json5.parse(text, fileName);
		} catch (Json5Exception e) {
			throw new ProfileException(fileName + " isn't valid JSON5: " + e.getMessage());
		}
		if (!(root instanceof JValue.JObject o)) {
			throw new ProfileException(fileName + " isn't a profile");
		}
		if (o.get("format") instanceof JValue.JNumber n && n.value > FORMAT) {
			throw new ProfileException(fileName + ": format " + (int) n.value + " is newer than this CakeConfighub (" + FORMAT
					+ "); update CakeConfighub to use this profile");
		}
		String name = J5.str(o, "name");
		Profile p = new Profile(name == null || name.isBlank() ? fileName.replaceFirst("\\.json5$", "") : name);
		if (o.get("groups") instanceof JValue.JObject g) {
			for (Group gr : Group.values()) {
				p.groups.put(gr, J5.bool(g, gr.id(), true));
			}
		}
		if (o.get("deviceOnly") instanceof JValue.JObject d) {
			d.map.forEach((id, v) -> {
				if (v instanceof JValue.JBool b) {
					p.deviceOnly.put(id, b.value);
				}
			});
		}
		if (o.get("settings") instanceof JValue.JObject s) {
			readEntries(s, p.settings, p.unreadable.computeIfAbsent("settings", k -> new TreeMap<>()));
		}
		if (o.get("device") instanceof JValue.JObject devs) {
			devs.map.forEach((dev, v) -> {
				if (v instanceof JValue.JObject entries) {
					readEntries(entries, p.device.computeIfAbsent(dev, k -> new TreeMap<>()), p.unreadable.computeIfAbsent(dev, k -> new TreeMap<>()));
				}
			});
		}
		o.map.forEach((k, v) -> {
			if (!k.equals("format") && !k.equals("name") && !k.equals("groups") && !k.equals("deviceOnly") && !k.equals("settings")
					&& !k.equals("device")) {
				p.extra.put(k, v);
			}
		});
		p.unreadable.values().removeIf(Map::isEmpty);
		int count = p.settingCount();
		if (count > Limits.SETTINGS) {
			throw new ProfileException(SharedText.tr("cakeconfighub.log.tooManySettings", fileName, count, Limits.SETTINGS));
		}
		return p;
	}

	/** Settings in the profile: the shared part, every device part and the entries kept for newer versions. */
	public int settingCount() {
		long n = settings.size();
		for (Map<String, Entry> d : device.values()) {
			n += d.size();
		}
		for (Map<String, JValue> u : unreadable.values()) {
			n += u.size();
		}
		return (int) Math.min(Integer.MAX_VALUE, n);
	}

	private static void readEntries(JValue.JObject from, Map<String, Entry> into, Map<String, JValue> unreadable) {
		from.map.forEach((id, v) -> {
			if (v instanceof JValue.JObject e) {
				Value value = Value.read(e.get("value"), J5.str(e, "type"));
				if (value != null) {
					into.put(id, new Entry(value, J5.time(e, "changed"), J5.str(e, "by")));
					return;
				}
			}
			unreadable.put(id, v);
		});
	}

	/** The profile as written to its file (settings sorted by id). */
	public String text() {
		StringBuilder sb = new StringBuilder("// A CakeConfighub profile (shared settings). Settings are stored by setting id, the same in every\n")
				.append("// Minecraft version and loader; edit them in the game, not here.\n{\n")
				.append("  format: ").append(FORMAT).append(",\n")
				.append("  name: ").append(J5.quote(name)).append(",\n")
				.append("  groups: { ");
		for (Group g : Group.values()) {
			sb.append(g.id()).append(": ").append(group(g)).append(g.ordinal() < Group.values().length - 1 ? ", " : " ");
		}
		sb.append("},\n");
		if (!deviceOnly.isEmpty()) {
			sb.append("  deviceOnly: {\n");
			deviceOnly.forEach((id, b) -> sb.append("    ").append(J5.quote(id)).append(": ").append(b).append(",\n"));
			sb.append("  },\n");
		}
		sb.append("  settings: {\n");
		writeEntries(sb, settings, unreadable.get("settings"), "    ");
		sb.append("  },\n");
		TreeMap<String, Boolean> devices = new TreeMap<>();
		device.keySet().forEach(d -> devices.put(d, true));
		unreadable.keySet().stream().filter(k -> !k.equals("settings")).forEach(d -> devices.put(d, true));
		if (!devices.isEmpty()) {
			sb.append("  device: {\n");
			for (String d : devices.keySet()) {
				sb.append("    ").append(J5.quote(d)).append(": {\n");
				writeEntries(sb, device.getOrDefault(d, Map.of()), unreadable.get(d), "      ");
				sb.append("    },\n");
			}
			sb.append("  },\n");
		}
		extra.forEach((k, v) -> sb.append("  ").append(J5.key(k)).append(": ").append(J5.write(v)).append(",\n"));
		return sb.append("}\n").toString();
	}

	private static void writeEntries(StringBuilder sb, Map<String, Entry> entries, Map<String, JValue> raw, String indent) {
		TreeMap<String, String> lines = new TreeMap<>();
		entries.forEach((id, e) -> {
			StringBuilder l = new StringBuilder("{ type: ").append(J5.quote(e.value().type().id())).append(", value: ").append(e.value().json5());
			if (e.changed() != null) {
				l.append(", changed: ").append(J5.quote(e.changed().toString()));
			}
			if (e.by() != null) {
				l.append(", by: ").append(J5.quote(e.by()));
			}
			lines.put(id, l.append(" }").toString());
		});
		if (raw != null) {
			raw.forEach((id, v) -> lines.putIfAbsent(id, J5.write(v)));
		}
		lines.forEach((id, l) -> sb.append(indent).append(J5.quote(id)).append(": ").append(l).append(",\n"));
	}
}
