package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;
import io.github.harrythecake.cakeconfighub.shared.Limits;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/** Optional local timestamps. Keep no launcher documents and never open a launcher's account store or database. */
final class LauncherTimes {
	private int remaining = 16 * 1024 * 1024;
	private boolean truncated;

	boolean truncated() { return truncated; }

	Instant read(LauncherDiscovery.Candidate candidate) {
		Path game = candidate.game().path();
		Path parent = game.getParent();
		try {
			return switch (candidate.layout()) {
				case PRISM, MULTIMC -> {
					String name = game.getFileName().toString();
					Path dir = name.equalsIgnoreCase(".minecraft") || name.equalsIgnoreCase("minecraft") ? parent : game;
					String cfg = readFile(dir.resolve("instance.cfg"));
					if (cfg == null) yield null;
					String millis = cfg.lines().filter(line -> line.startsWith("lastLaunchTime="))
							.findFirst().map(line -> line.substring("lastLaunchTime=".length()).strip()).orElse("");
					yield millis.length() == 13 ? Instant.ofEpochMilli(Long.parseLong(millis)) : null;
				}
				case ATLAUNCHER -> field(game.resolve("instance.json"), "launcher", "lastPlayed");
				case CURSEFORGE -> field(game.resolve("minecraftinstance.json"), "lastPlayed");
				case GDLAUNCHER -> game.getFileName().toString().equalsIgnoreCase("instance")
						? field(parent.resolve("instance.json"), "last_played") : null;
				default -> null;
			};
		} catch (IOException | SecurityException | Json5Exception | NumberFormatException ignored) {
			return null; // The launcher may be rewriting the file. Fall back to game evidence.
		}
	}

	private Instant field(Path file, String... keys) throws IOException {
		String text = readFile(file);
		if (text == null) return null;
		JValue value = Json5.parse(text, file.getFileName().toString());
		for (String key : keys) {
			if (!(value instanceof JValue.JObject object)) return null;
			value = object.get(key);
		}
		return parse(value);
	}

	static Instant parse(JValue value) {
		if (value instanceof JValue.JNumber n && n.value == (long) n.value) return Instant.ofEpochMilli((long) n.value);
		if (value instanceof JValue.JString text && text.value.length() <= 64) {
			try {
				return Instant.parse(text.value);
			} catch (DateTimeParseException ignored) {
				// Do not guess a time zone for an undated or local-only string.
			}
		}
		return null;
	}

	private String readFile(Path file) throws IOException {
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return null;
		int cap = Math.min(remaining, (int) Limits.STATE_BYTES);
		if (cap == 0 || Files.size(file) > cap) {
			truncated = true;
			return null;
		}
		try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
			byte[] bytes = stream.readNBytes(cap + 1);
			remaining -= Math.min(cap, bytes.length);
			if (bytes.length <= cap) return new String(bytes, StandardCharsets.UTF_8);
			truncated = true;
			return null;
		}
	}
}
