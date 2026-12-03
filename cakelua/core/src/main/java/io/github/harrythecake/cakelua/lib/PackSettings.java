package io.github.harrythecake.cakelua.lib;

import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import io.github.harrythecake.cakelua.packs.Manifest;
import io.github.harrythecake.cakelua.packs.SettingDef;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The player's values for one script pack's settings (Q28), {@code config/cakelua/settings/<pack>.json}. Only the
 * settings the manifest declares exist; every value is checked against its setting ({@link SettingDef#coerce}), so a
 * hand-edited file can't hand a script anything else. Values the player never changed aren't written.
 */
public final class PackSettings {
	private final Path file;
	private final Manifest manifest;
	private final Consumer<String> problems;
	private final Map<String, Object> values = new LinkedHashMap<>();

	public PackSettings(Path file, Manifest manifest, Consumer<String> problems) {
		this.file = file;
		this.manifest = manifest;
		this.problems = problems;
		load();
	}

	private void load() {
		if (!Files.isRegularFile(file)) return;
		try {
			if (Files.size(file) > 256 * 1024) throw new IOException("too big");
			JValue v = Json5.parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
			if (!(v instanceof JValue.JObject o)) throw new IOException("not an object");
			for (SettingDef def : manifest.settings()) {
				JValue x = o.get(def.id());
				if (x != null) values.put(def.id(), def.coerce(LuaData.fromJson(x)));
			}
		} catch (IOException | Json5Exception e) {
			problems.accept("can't read " + file + " (" + e.getMessage() + "); the defaults are used");
		}
	}

	public Manifest manifest() {
		return manifest;
	}

	/** The value, or null when the manifest declares no such setting. */
	public @Nullable Object get(String id) {
		SettingDef def = manifest.setting(id);
		if (def == null) return null;
		return values.getOrDefault(id, def.defaultValue());
	}

	/** Every setting's value, in the manifest's order. */
	public Map<String, Object> all() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (SettingDef def : manifest.settings()) m.put(def.id(), get(def.id()));
		return m;
	}

	/** Change a value (checked against its setting) and save. */
	public void set(String id, Object value) throws IOException {
		SettingDef def = manifest.setting(id);
		if (def == null) return;
		Object v = def.coerce(value);
		if (v.equals(def.defaultValue())) values.remove(id);
		else values.put(id, v);
		save();
	}

	/** Back to the manifest's defaults. */
	public void reset() throws IOException {
		values.clear();
		save();
	}

	private void save() throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, LuaData.json(values) + "\n", StandardCharsets.UTF_8);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}
}
