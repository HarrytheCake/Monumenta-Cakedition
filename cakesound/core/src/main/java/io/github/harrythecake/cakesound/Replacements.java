package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** {@code config/cakesound/replacements.json}: music event id → the track played when the server cues it (design Q17). */
public final class Replacements {
	public Map<String, String> replace = new LinkedHashMap<>();

	public static Replacements load(Path file) {
		Replacements r = JsonFiles.read(file, Replacements.class);
		if (r == null || r.replace == null) {
			r = new Replacements();
		}
		r.replace.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null || e.getValue().isBlank());
		return r;
	}

	public void save(Path file) throws IOException {
		JsonFiles.write(file, this);
	}

	public String get(String event) {
		return event == null ? null : replace.get(event);
	}
}
