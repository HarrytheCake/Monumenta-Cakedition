package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.platform.Services;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The shared-settings texts that leave core as plain strings (the sync log, {@code /cakeconfighub status}, the
 * summary after a sync, why a value doesn't fit) in the game's language (S5): keys {@code cakeconfighub.log.*} in the
 * mod's own {@code assets/cakeconfighub/lang/<code>.json}, read without Minecraft (the start run comes before the game
 * loads its languages). The language is the running game's (the client sets {@link #setLanguage}); before the game is
 * up, options.txt's {@code lang}. A language without the key falls back to en_us, like the game. Arguments use
 * Minecraft's {@code %s} / {@code %1$s}.
 */
public final class SharedText {
	private static final String EN = "en_us";
	private static final Map<String, Map<String, String>> LANGS = new ConcurrentHashMap<>();
	private static final Supplier<String> NONE = () -> null;
	private static volatile Supplier<String> language = NONE;
	private static volatile Path optionsPath;
	private static volatile FileTime optionsTime;
	private static volatile String optionsLang = EN;

	/** How a sync's reason (SharedSettings.sync's {@code why}) is named in the log. */
	private static final Map<String, String> WHY = Map.of("start", "cakeconfighub.log.why.start", "start (key bindings, live)",
			"cakeconfighub.log.why.startLive", "pull now", "cakeconfighub.log.why.pull", "exit", "cakeconfighub.log.why.exit", "join",
			"cakeconfighub.log.why.join");

	private SharedText() {
	}

	/** The text in the game's language. */
	public static String tr(String key, Object... args) {
		return in(language(), key, args);
	}

	/** The text in English (unit tests compare against it). */
	public static String en(String key, Object... args) {
		return in(EN, key, args);
	}

	/** A sync's reason in the game's language ("start", "pull now", …); an unknown one as it is. */
	public static String why(String why) {
		String key = WHY.get(why);
		return key == null ? why : tr(key);
	}

	/**
	 * The text in one language; the key itself when no language has it. Arguments that aren't numbers are shown through
	 * {@link SafeText#display} (they may hold profile names and values from another PC: no formatting codes or control
	 * characters reach the log, chat or a screen).
	 */
	public static String in(String code, String key, Object... args) {
		args = safe(args);
		String pattern = lang(code).get(key);
		if (pattern == null) {
			pattern = lang(EN).get(key);
		}
		if (pattern == null) {
			return args.length == 0 ? key : key + " " + List.of(args);
		}
		try {
			return args.length == 0 ? pattern : String.format(Locale.ROOT, pattern, args);
		} catch (IllegalFormatException e) {
			return pattern + " " + List.of(args);
		}
	}

	private static Object[] safe(Object[] args) {
		Object[] out = args;
		for (int i = 0; i < args.length; i++) {
			if (args[i] != null && !(args[i] instanceof Number)) {
				String shown = SafeText.display(args[i]);
				if (out == args && !shown.equals(args[i])) {
					out = args.clone();
				}
				if (out != args) {
					out[i] = shown;
				}
			}
		}
		return out;
	}

	/** Every key of a language file (for tests). */
	public static Map<String, String> lang(String code) {
		return LANGS.computeIfAbsent(code, SharedText::load);
	}

	/**
	 * Where the game's language comes from (the client: its language manager); null from it, or a null supplier, means
	 * options.txt. options.txt alone can't follow a live change: the sync keeps that file's time as it was.
	 */
	public static void setLanguage(Supplier<String> from) {
		language = from == null ? NONE : from;
	}

	public static String language() {
		String code;
		try {
			code = language.get();
		} catch (RuntimeException | LinkageError e) {
			code = null;
		}
		if (code == null || code.isBlank()) {
			code = optionsLanguage();
		}
		return code == null || code.isBlank() ? EN : code.toLowerCase(Locale.ROOT);
	}

	private static Map<String, String> load(String code) {
		Map<String, String> out = new HashMap<>();
		if (!code.matches("[a-z0-9_]+")) {
			return out;
		}
		try (InputStream in = SharedText.class.getResourceAsStream("/assets/cakeconfighub/lang/" + code + ".json")) {
			if (in != null && Json5.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), code + ".json") instanceof JValue.JObject o) {
				for (Map.Entry<String, JValue> e : o.map.entrySet()) {
					if (e.getValue() instanceof JValue.JString s) {
						out.put(e.getKey(), s.value);
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			// no texts in that language: en_us is used
		}
		return out;
	}

	/** options.txt's {@code lang:} (read again when the file changed). */
	private static String optionsLanguage() {
		try {
			Path p = optionsPath;
			if (p == null) {
				p = Services.PLATFORM.gameDir().resolve("options.txt");
				optionsPath = p;
			}
			if (!Files.isRegularFile(p)) {
				return EN;
			}
			FileTime t = Files.getLastModifiedTime(p);
			if (!t.equals(optionsTime)) {
				String lang = EN;
				for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
					if (line.startsWith("lang:")) {
						lang = line.substring(5).trim();
						break;
					}
				}
				optionsLang = lang;
				optionsTime = t;
			}
			return optionsLang;
		} catch (IOException | RuntimeException | LinkageError e) {
			return EN;
		}
	}
}
