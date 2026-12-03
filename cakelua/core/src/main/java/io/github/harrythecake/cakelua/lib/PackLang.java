package io.github.harrythecake.cakelua.lib;

import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import io.github.harrythecake.cakelua.sandbox.PackFiles;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A script pack's own translations, {@code assets/lang/<code>.json} (flat {@code "key": "text"}, like Minecraft's).
 * The pack list reads {@code pack.name}, {@code pack.description}, {@code setting.<id>},
 * {@code setting.<id>.tooltip} and {@code setting.<id>.<option>}; a missing text falls back to en_us, then to the
 * manifest. (Scripts get their own {@code i18n} library with M2.)
 */
public final class PackLang {
	private static final int MAX_BYTES = 256 * 1024;
	private final PackFiles files;
	private final Map<String, Map<String, String>> cache = new HashMap<>();

	public PackLang(PackFiles files) {
		this.files = files;
	}

	/** The text for {@code key} in {@code language} (e.g. {@code zh_cn}), else en_us, else null. */
	public @Nullable String get(String language, String key) {
		String text = table(language.toLowerCase(Locale.ROOT)).get(key);
		return text != null ? text : table("en_us").get(key);
	}

	private Map<String, String> table(String code) {
		return cache.computeIfAbsent(code, c -> {
			Map<String, String> m = new HashMap<>();
			if (!c.matches("[a-z]{2,3}_[a-z]{2,3}")) return m;
			try {
				byte[] bytes = files.read("assets/lang/" + c + ".json");
				if (bytes == null || bytes.length > MAX_BYTES) return m;
				JValue v = Json5.parse(new String(bytes, StandardCharsets.UTF_8), c + ".json");
				if (v instanceof JValue.JObject o) {
					for (Map.Entry<String, JValue> e : o.map.entrySet()) {
						if (e.getValue() instanceof JValue.JString s && s.value.length() <= 1024) m.put(e.getKey(), s.value);
					}
				}
			} catch (IOException | Json5Exception e) {
				// a broken lang file just means no translations
			}
			return m;
		});
	}
}
