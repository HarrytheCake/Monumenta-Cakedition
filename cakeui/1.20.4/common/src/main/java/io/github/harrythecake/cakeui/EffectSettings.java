package io.github.harrythecake.cakeui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.harrythecake.cakeui.effects.EffectEntry;
import io.github.harrythecake.cakeui.platform.Services;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The player's own effect choices: which effects CakeUI's effects display leaves out ({@code config/cakeui/effects.json},
 * {@code "hidden"}: vanilla ids and custom effects' names in lower case, see
 * {@link io.github.harrythecake.cakeui.effects.EffectFilter}), and the made-up effects of
 * {@code /cakeui effects fake …} for testing a HUD (memory only, client only, never sent anywhere; gone when the
 * player leaves the world or they run out).
 */
public final class EffectSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Set<String> hidden;
	private static final List<Fake> FAKES = new ArrayList<>();

	/** A made-up effect: {@code until} = System.currentTimeMillis() when it ends, or -1 (no end). */
	record Fake(EffectEntry entry, long until) {
	}

	private EffectSettings() {
	}

	static Path file() {
		return Services.PLATFORM.configDir().resolve("cakeui").resolve("effects.json");
	}

	public static synchronized Set<String> hidden() {
		if (hidden == null) {
			hidden = new LinkedHashSet<>();
			try {
				Path f = file();
				if (Files.isRegularFile(f)) {
					JsonObject o = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), JsonObject.class);
					if (o != null && o.has("hidden") && o.get("hidden").isJsonArray()) {
						o.getAsJsonArray("hidden").forEach(e -> hidden.add(e.getAsString()));
					}
				}
			} catch (Exception e) {
				CakeUI.LOGGER.warn("CakeUI: can't read {} ({}); every effect shows", file(), e.toString());
			}
		}
		return hidden;
	}

	/** Adds or removes a key; true when it changed. Saved at once. */
	static synchronized boolean setHidden(String key, boolean hide) {
		boolean changed = hide ? hidden().add(key) : hidden().remove(key);
		if (changed) {
			save();
			EffectSources.invalidate();
		}
		return changed;
	}

	static synchronized int showAll() {
		int n = hidden().size();
		hidden().clear();
		save();
		EffectSources.invalidate();
		return n;
	}

	private static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("_comment", "CakeUI: effects the effects display leaves out (/cakeui effects hide|show). "
				+ "Vanilla effects by id, Monumenta's custom effects by name in lower case.");
		JsonArray a = new JsonArray();
		hidden.forEach(a::add);
		o.add("hidden", a);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Exception e) {
			CakeUI.LOGGER.warn("CakeUI: can't save {}: {}", file(), e.toString());
		}
	}

	/** Re-read from the file (the reload key / {@code /cakeui reload}). */
	static synchronized void reload() {
		hidden = null;
		EffectSources.invalidate();
	}

	// ---- made-up effects ----

	static synchronized void addFake(EffectEntry e, long seconds) {
		FAKES.removeIf(f -> f.entry().name().equalsIgnoreCase(e.name()));
		FAKES.add(new Fake(e, seconds <= 0 ? -1 : System.currentTimeMillis() + seconds * 1000));
		EffectSources.invalidate();
	}

	static synchronized int clearFakes() {
		int n = FAKES.size();
		if (n > 0) {
			FAKES.clear();
			EffectSources.invalidate();
		}
		return n;
	}

	/** The made-up effects still running, with their time left now. */
	static synchronized List<EffectEntry> fakes() {
		if (FAKES.isEmpty()) {
			return List.of();
		}
		long now = System.currentTimeMillis();
		FAKES.removeIf(f -> f.until() >= 0 && f.until() <= now);
		List<EffectEntry> out = new ArrayList<>();
		for (Fake f : FAKES) {
			EffectEntry e = f.entry();
			out.add(new EffectEntry(e.name(), e.icon(), e.badge(), e.good(), e.custom(), e.power(), f.until() < 0 ? -1 : f.until() - now,
					e.ambient()));
		}
		return out;
	}
}
