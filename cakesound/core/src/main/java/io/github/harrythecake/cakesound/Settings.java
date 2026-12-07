package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code config/cakesound/config.json5}: the player's settings (written with comments on first launch, and again whenever
 * the screen changes one). Fields the file leaves out keep the defaults below.
 */
public final class Settings {
	/** Gap value meaning "play once and wait for the server's next cue" (design Q10). */
	public static final int LIKE_MONUMENTA = -1;
	/** The gap choices the screen cycles through, in seconds. */
	public static final int[] GAPS = {0, 30, 120, 240, LIKE_MONUMENTA};
	public static final double PANEL_SCALE_MIN = 0.5;
	public static final double PANEL_SCALE_MAX = 2.0;

	public boolean enabled = true;
	/** CakeSound's own volume, 0–1, on top of Minecraft's Music slider. */
	public double volume = 1.0;
	/** Seconds between repeats of a cued track: 0 = seamless loop, -1 = like Monumenta. */
	public int gapSeconds = 0;
	public double fadeOutSeconds = 2.0;
	public double fadeInSeconds = 1.0;
	/** Event music (boss, strike, dungeon) interrupts a playlist rule or a pin. */
	public boolean eventInterrupts = true;
	/** Minecraft's own music when CakeSound plays nothing (in a world). */
	public boolean vanillaMusicWhenIdle = false;
	public boolean nowPlayingToast = true;
	/** The now-playing panel on the HUD (scoreboard-like: title, time bar, next track); moved/resized with CakeUI's HUD editor. */
	public boolean nowPlayingHud = false;
	/** The panel's place as a share of the free space: 0 = left/top edge, 1 = right/bottom edge. */
	public double panelX = 0.0;
	public double panelY = 0.3;
	/** The panel's size: 1 = normal. */
	public double panelScale = 1.0;
	/** Seconds to wait for the server's cue after a shard or world change before the place rule decides. */
	public int cueWaitSeconds = 5;
	/** Which server sounds are music: ids, "*" matches any text ("epic:music.*"). */
	public List<String> music = new ArrayList<>(List.of("epic:music.*"));
	/** The first folder of a music event's sound file → "event" or "place" (anything else: place). */
	public Map<String, String> kinds = defaultKinds();

	static Map<String, String> defaultKinds() {
		Map<String, String> k = new LinkedHashMap<>();
		k.put("boss", "event");
		k.put("strike", "event");
		k.put("dungeon", "event");
		k.put("city", "place");
		k.put("overworldandplots", "place");
		k.put("misc", "place");
		k.put("custom", "place");
		return k;
	}

	/** Out-of-range values back into range, missing lists back to their defaults. */
	public Settings fix() {
		volume = Math.max(0, Math.min(1, volume));
		fadeOutSeconds = Math.max(0, Math.min(30, fadeOutSeconds));
		fadeInSeconds = Math.max(0, Math.min(30, fadeInSeconds));
		if (gapSeconds < LIKE_MONUMENTA) {
			gapSeconds = LIKE_MONUMENTA;
		}
		gapSeconds = Math.min(gapSeconds, 3600);
		cueWaitSeconds = Math.max(0, Math.min(60, cueWaitSeconds));
		panelX = Math.max(0, Math.min(1, panelX));
		panelY = Math.max(0, Math.min(1, panelY));
		panelScale = Math.max(PANEL_SCALE_MIN, Math.min(PANEL_SCALE_MAX, panelScale));
		if (music == null) {
			music = new ArrayList<>(List.of("epic:music.*"));
		}
		music.removeIf(s -> s == null || s.isBlank());
		if (kinds == null) {
			kinds = defaultKinds();
		}
		return this;
	}

	public MusicList musicList() {
		return new MusicList(music);
	}

	/** Kind of a music event whose (first) sound file is {@code soundPath} ("boss/kaul"), by its first folder. */
	public Kind kindOf(String soundPath) {
		if (soundPath == null) {
			return Kind.PLACE;
		}
		String path = soundPath.contains(":") ? soundPath.substring(soundPath.indexOf(':') + 1) : soundPath;
		int slash = path.indexOf('/');
		String folder = slash < 0 ? "" : path.substring(0, slash);
		return "event".equalsIgnoreCase(kinds.getOrDefault(folder.toLowerCase(Locale.ROOT), "place")) ? Kind.EVENT : Kind.PLACE;
	}

	/** The next gap choice after the current one (the screen's button). */
	public static int nextGap(int current) {
		for (int i = 0; i < GAPS.length; i++) {
			if (GAPS[i] == current) {
				return GAPS[(i + 1) % GAPS.length];
			}
		}
		return GAPS[0];
	}

	public static Settings load(Path file) {
		Settings s = JsonFiles.read(file, Settings.class);
		if (s == null) {
			s = new Settings();
			if (!java.nio.file.Files.exists(file)) {
				try {
					s.save(file);
				} catch (IOException e) {
					CakeSoundMod.LOG.warn("CakeSound: could not write {}: {}", file, e.toString());
				}
			}
		}
		return s.fix();
	}

	public void save(Path file) throws IOException {
		JsonFiles.writeText(file, toJson5());
	}

	/** The file with a comment on every setting. */
	public String toJson5() {
		StringBuilder kindsText = new StringBuilder();
		for (Map.Entry<String, String> e : kinds.entrySet()) {
			if (!kindsText.isEmpty()) {
				kindsText.append(", ");
			}
			kindsText.append(JsonFiles.GSON.toJson(e.getKey())).append(": ").append(JsonFiles.GSON.toJson(e.getValue()));
		}
		return """
				// CakeSound settings. Comments are allowed; trailing commas are not. /cakesound reload reads them again.
				{
				  // Off = Minecraft and the server play music as if CakeSound weren't installed.
				  "enabled": %s,
				  // CakeSound's own volume (0 to 1), on top of Minecraft's Music slider.
				  "volume": %s,
				  // Seconds between repeats of the server's track: 0 = seamless loop, -1 = like Monumenta (once, then wait).
				  "gapSeconds": %d,
				  // Fade lengths in seconds when one track replaces another.
				  "fadeOutSeconds": %s,
				  "fadeInSeconds": %s,
				  // Boss, strike and dungeon music interrupts your playlist or pin (it tells you a fight has started).
				  "eventInterrupts": %s,
				  // Minecraft's own music when CakeSound plays nothing.
				  "vanillaMusicWhenIdle": %s,
				  // A toast with the composer and title when a track starts.
				  "nowPlayingToast": %s,
				  // The now-playing panel on the HUD: title, time bar, next track (CakeUI's HUD editor moves and resizes it).
				  "nowPlayingHud": %s,
				  // Its place: 0 = left/top edge, 1 = right/bottom edge; its size: 0.5 to 2.
				  "panelX": %s,
				  "panelY": %s,
				  "panelScale": %s,
				  // Seconds to wait for the server's music after changing shard before your place rule decides.
				  "cueWaitSeconds": %d,
				  // Which server sounds are music (* matches anything). Every other sound is left alone.
				  "music": %s,
				  // The first folder of a music file: "event" music interrupts playlists, "place" music follows place rules.
				  "kinds": {%s}
				}
				""".formatted(enabled, num(volume), gapSeconds, num(fadeOutSeconds), num(fadeInSeconds), eventInterrupts,
				vanillaMusicWhenIdle, nowPlayingToast, nowPlayingHud, num(panelX), num(panelY), num(panelScale), cueWaitSeconds, JsonFiles.GSON.toJson(music)
						.replaceAll("\\s*\\n\\s*", " ").replace("[ ", "[").replace(" ]", "]"), kindsText);
	}

	private static String num(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) + ".0" : String.valueOf(Math.round(v * 1000) / 1000.0);
	}
}
