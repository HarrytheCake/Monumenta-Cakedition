package io.github.harrythecake.cakelua.packs;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The player's choices, {@code config/cakelua/config.json5} (Q27; per player, so on {@code YOSBR_EXCLUDE} when the
 * modpack ships CakeLua): packs turned on, packs turned off, and the permissions the player allowed per pack.
 * <p>
 * A pack in neither list starts <b>on</b> when a mod's jar ships it or the modpack lists it in
 * {@code config/cakelua/defaults.json5} ({@code startOn: [...]}); a pack the player dropped into the packs folder starts
 * <b>off</b>, so its permissions are shown before it ever runs. A pack the player turned on whose manifest now asks
 * for more permissions than they allowed stays off until they allow them.
 */
public final class PackConfig {
	public static final String FILE = "config.json5";
	public static final String DEFAULTS = "defaults.json5";

	private final Set<String> enabled = new TreeSet<>();
	private final Set<String> disabled = new TreeSet<>();
	private final Map<String, Set<String>> allowed = new LinkedHashMap<>();
	private final Set<String> startOn = new TreeSet<>();

	/** Read both files from {@code config/cakelua/}; missing or broken files count as empty (problems go to the log). */
	public static PackConfig load(Path configDir, java.util.function.Consumer<String> problems) {
		PackConfig c = new PackConfig();
		JValue.JObject o = read(configDir.resolve(FILE), problems);
		if (o != null) {
			strings(o.get("enabled"), c.enabled);
			strings(o.get("disabled"), c.disabled);
			if (o.get("allowed") instanceof JValue.JObject a) {
				for (Map.Entry<String, JValue> e : a.map.entrySet()) {
					Set<String> s = new TreeSet<>();
					strings(e.getValue(), s);
					c.allowed.put(e.getKey(), s);
				}
			}
		}
		JValue.JObject d = read(configDir.resolve(DEFAULTS), problems);
		if (d != null) strings(d.get("startOn"), c.startOn);
		return c;
	}

	public static PackConfig empty() {
		return new PackConfig();
	}

	/** Whether the pack is turned on (by the player, or by default). */
	public boolean isOn(PackDiscovery.Candidate c) {
		String id = c.id();
		if (disabled.contains(id)) return false;
		if (enabled.contains(id)) return true;
		return c.source() == PackDiscovery.Source.MOD || startOn.contains(id);
	}

	/** Whether the player turned it on themselves (then its permissions must have been allowed). */
	public boolean turnedOnByPlayer(String id) {
		return enabled.contains(id);
	}

	/** Permissions the manifest asks for that the player hasn't allowed (only for packs the player turned on). */
	public Set<String> notAllowed(Manifest m) {
		Set<String> missing = new TreeSet<>();
		if (!enabled.contains(m.id())) return missing;
		Set<String> ok = allowed.getOrDefault(m.id(), Set.of());
		for (Permission p : m.permissions()) {
			if (!ok.contains(p.id)) missing.add(p.id);
		}
		return missing;
	}

	/** Turn on, allowing the given permissions (the ones the player was shown). */
	public void turnOn(String id, Collection<Permission> permissions) {
		disabled.remove(id);
		enabled.add(id);
		Set<String> s = allowed.computeIfAbsent(id, k -> new TreeSet<>());
		for (Permission p : permissions) s.add(p.id);
	}

	public void turnOff(String id) {
		enabled.remove(id);
		disabled.add(id);
	}

	public void save(Path configDir) throws IOException {
		JsonObject o = new JsonObject();
		o.add("enabled", array(enabled));
		o.add("disabled", array(disabled));
		JsonObject a = new JsonObject();
		allowed.forEach((k, v) -> a.add(k, array(v)));
		o.add("allowed", a);
		String text = "// CakeLua: script packs you turned on / off, and the permissions you allowed. /cakelua changes it.\n"
				+ new GsonBuilder().setPrettyPrinting().create().toJson(o) + "\n";
		Files.createDirectories(configDir);
		Path tmp = configDir.resolve(FILE + ".tmp");
		Files.writeString(tmp, text, StandardCharsets.UTF_8);
		Files.move(tmp, configDir.resolve(FILE), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static JsonArray array(Collection<String> values) {
		JsonArray a = new JsonArray();
		values.forEach(a::add);
		return a;
	}

	private static void strings(@Nullable JValue v, Set<String> out) {
		if (v instanceof JValue.JArray arr) {
			for (JValue x : arr.list) {
				if (x instanceof JValue.JString s && s.value.length() <= 64) out.add(s.value);
			}
		}
	}

	private static JValue.@Nullable JObject read(Path file, java.util.function.Consumer<String> problems) {
		if (!Files.isRegularFile(file)) return null;
		try {
			if (Files.size(file) > 1024 * 1024) {
				problems.accept(file.getFileName() + " is too big; ignored");
				return null;
			}
			JValue v = Json5.parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
			if (v instanceof JValue.JObject o) return o;
			problems.accept(file.getFileName() + " must be an object; ignored");
		} catch (IOException | Json5Exception e) {
			problems.accept("can't read " + file.getFileName() + ": " + e.getMessage());
		}
		return null;
	}
}
