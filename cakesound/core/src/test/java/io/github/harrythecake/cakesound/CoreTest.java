package io.github.harrythecake.cakesound;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Settings, the music list, kinds, places, stores, own tracks, help and translations. */
class CoreTest {
	@TempDir
	Path dir;

	@Test
	void musicList() {
		MusicList m = new MusicList(List.of("epic:music.*", "custom:theme", "music.menu"));
		assertTrue(m.matches("epic:music.kaul"));
		assertTrue(m.matches("EPIC:music.Kaul"));
		assertFalse(m.matches("epic:ability.flame"));
		assertFalse(m.matches("epic:musicbox"));
		assertTrue(m.matches("custom:theme"));
		assertFalse(m.matches("custom:theme2"));
		assertTrue(m.matches("minecraft:music.menu"));
		assertFalse(m.matches(null));
	}

	@Test
	void kindsByFolder() {
		Settings s = new Settings();
		assertEquals(Kind.EVENT, s.kindOf("epic:boss/kaul"));
		assertEquals(Kind.EVENT, s.kindOf("dungeon/lime/cave"));
		assertEquals(Kind.EVENT, s.kindOf("epic:strike/forsworn"));
		assertEquals(Kind.PLACE, s.kindOf("epic:city/sierhaven"));
		assertEquals(Kind.PLACE, s.kindOf("epic:overworldandplots/lobby"));
		assertEquals(Kind.PLACE, s.kindOf("epic:somethingnew/x"));
		assertEquals(Kind.PLACE, s.kindOf("noslash"));
		assertEquals(Kind.PLACE, s.kindOf(null));
		s.kinds.put("city", "event");
		assertEquals(Kind.EVENT, s.kindOf("epic:city/sierhaven"));
	}

	@Test
	void settingsFileRoundTripsWithComments() throws Exception {
		Path file = dir.resolve("config/cakesound/config.json5");
		Settings s = Settings.load(file); // writes the file with defaults
		assertTrue(Files.exists(file));
		assertTrue(Files.readString(file).contains("// "));
		s.volume = 0.35;
		s.gapSeconds = Settings.LIKE_MONUMENTA;
		s.nowPlayingHud = true;
		s.panelX = 0.75;
		s.panelScale = 1.5;
		s.music.add("custom:theme");
		s.kinds.put("city", "event");
		s.save(file);
		Settings t = Settings.load(file);
		assertEquals(0.35, t.volume, 1e-9);
		assertEquals(-1, t.gapSeconds);
		assertTrue(t.nowPlayingHud);
		assertEquals(0.75, t.panelX, 1e-9);
		assertEquals(1.5, t.panelScale, 1e-9);
		assertEquals(0.3, t.panelY, 1e-9);
		assertEquals(List.of("epic:music.*", "custom:theme"), t.music);
		assertEquals("event", t.kinds.get("city"));
		assertEquals(2.0, t.fadeOutSeconds, 1e-9);
	}

	@Test
	void settingsAreFixedIntoRange() {
		Settings s = JsonFiles.parse("{panelX: 4, panelScale: 9, volume: 3, gapSeconds: -7, fadeInSeconds: -1, cueWaitSeconds: 999, music: null, kinds: null}", Settings.class).fix();
		assertEquals(1.0, s.volume, 1e-9);
		assertEquals(1.0, s.panelX, 1e-9);
		assertEquals(Settings.PANEL_SCALE_MAX, s.panelScale, 1e-9);
		assertEquals(-1, s.gapSeconds);
		assertEquals(0, s.fadeInSeconds, 1e-9);
		assertEquals(60, s.cueWaitSeconds);
		assertEquals(List.of("epic:music.*"), s.music);
		assertEquals("event", s.kinds.get("boss"));
	}

	@Test
	void oggLength() throws Exception {
		// identification page (rate 44100), a granule -1 page, then the last page at 2.5 s
		java.io.ByteArrayOutputStream ogg = new java.io.ByteArrayOutputStream();
		byte[] ident = new byte[30];
		ident[0] = 1;
		System.arraycopy("vorbis".getBytes(StandardCharsets.US_ASCII), 0, ident, 1, 6);
		ident[11] = 2;
		int rate = 44100;
		for (int i = 0; i < 4; i++) {
			ident[12 + i] = (byte) (rate >> (8 * i));
		}
		page(ogg, 0, 7, ident);
		page(ogg, -1, 7, new byte[300]);
		page(ogg, 0, 99, new byte[10]); // another stream's page: ignored
		page(ogg, 44100L * 5 / 2, 7, new byte[40]);
		assertEquals(2500, OggLength.millis(new java.io.ByteArrayInputStream(ogg.toByteArray())));
		assertEquals(-1, OggLength.millis(new java.io.ByteArrayInputStream("not ogg at all, no".getBytes(StandardCharsets.US_ASCII))));
		assertEquals(-1, OggLength.millis(new java.io.ByteArrayInputStream(new byte[0])));
		assertEquals("0:00", OggLength.format(-5));
		assertEquals("1:05", OggLength.format(65_900));
		assertEquals("1:02:03", OggLength.format(3_723_000));
	}

	private static void page(java.io.ByteArrayOutputStream out, long granule, int serial, byte[] body) {
		byte[] h = new byte[27];
		System.arraycopy("OggS".getBytes(StandardCharsets.US_ASCII), 0, h, 0, 4);
		for (int i = 0; i < 8; i++) {
			h[6 + i] = (byte) (granule >> (8 * i));
		}
		for (int i = 0; i < 4; i++) {
			h[14 + i] = (byte) (serial >> (8 * i));
		}
		java.io.ByteArrayOutputStream table = new java.io.ByteArrayOutputStream();
		int left = body.length;
		do {
			int seg = Math.min(255, left);
			table.write(seg);
			left -= seg;
		} while (left > 0 || body.length % 255 == 0 && table.size() * 255 == body.length);
		h[26] = (byte) table.size();
		out.writeBytes(h);
		out.writeBytes(table.toByteArray());
		out.writeBytes(body);
	}

	@Test
	void gapChoicesCycle() {
		assertEquals(30, Settings.nextGap(0));
		assertEquals(Settings.LIKE_MONUMENTA, Settings.nextGap(240));
		assertEquals(0, Settings.nextGap(Settings.LIKE_MONUMENTA));
		assertEquals(0, Settings.nextGap(77));
	}

	@Test
	void placeNames() {
		assertEquals("valley", Places.placeOf("minecraft:valley"));
		assertEquals("instance:white", Places.placeOf("minecraft:white3"));
		assertEquals("instance:willows", Places.placeOf("minecraft:willows12"));
		assertEquals("overworld", Places.placeOf("minecraft:overworld"));
		assertEquals("123", Places.placeOf("minecraft:123"));
		assertEquals("othermod:dim1", Places.placeOf("othermod:dim1"));
		assertNull(Places.placeOf(null));
		assertEquals("server.playmonumenta.com", Places.folderName("Server.PlayMonumenta.com"));
		assertEquals("127.0.0.1_25565", Places.folderName("127.0.0.1:25565"));
		assertEquals("_hidden", Places.folderName(".hidden"));
		assertEquals("unknown", Places.folderName(" "));
	}

	@Test
	void placesStore() throws Exception {
		Path file = dir.resolve("cakesound/x/places.json");
		Places p = Places.load(file);
		assertEquals(PlaceRule.Mode.MONUMENTA, p.rule("valley").mode);
		p.set("valley", PlaceRule.playlist("Chill"));
		p.set(Places.EVERYWHERE_ELSE, PlaceRule.SILENCE);
		p.pin = "Chill";
		assertTrue(p.see("valley"));
		assertFalse(p.see("valley"));
		p.save(file);
		Places q = Places.load(file);
		assertEquals(PlaceRule.playlist("Chill"), q.rule("valley"));
		assertEquals(PlaceRule.SILENCE, q.rule("isles"));
		assertEquals("Chill", q.pin);
		assertEquals(List.of("valley"), q.seen);
		q.set("valley", null);
		assertEquals(PlaceRule.SILENCE, q.rule("valley"));
		Files.writeString(file, "{broken");
		assertEquals(PlaceRule.Mode.MONUMENTA, Places.load(file).rule("valley").mode);
	}

	@Test
	void playlistsAndReplacements() throws Exception {
		Path file = dir.resolve("playlists.json");
		Playlists p = Playlists.load(file);
		Playlist a = p.create("Chill");
		Playlist b = p.create("Chill");
		assertEquals("Chill 2", b.name);
		assertEquals("Playlist", p.create(" ").name);
		a.tracks.add("epic:music.kaul");
		a.shuffle = true;
		p.save(file);
		Playlists q = Playlists.load(file);
		assertEquals(List.of("Chill", "Chill 2", "Playlist"), q.names());
		assertTrue(q.get("chill").shuffle);
		assertEquals(List.of("epic:music.kaul"), q.get("CHILL").tracks);
		assertNull(q.get(null));

		Path rf = dir.resolve("replacements.json");
		Replacements r = Replacements.load(rf);
		r.replace.put("epic:music.plots", "cakesound:local/my_song");
		r.save(rf);
		assertEquals("cakesound:local/my_song", Replacements.load(rf).get("epic:music.plots"));
		assertNull(Replacements.load(rf).get("epic:music.other"));
	}

	@Test
	void ownTracks() throws Exception {
		Path music = dir.resolve("cakesound/music");
		Files.createDirectories(music);
		Files.write(music.resolve("My Song (live).ogg"), new byte[] {1});
		Files.write(music.resolve("My Song [live].OGG"), new byte[] {2}); // same safe name (and Windows ignores case)
		Files.write(music.resolve("notes.txt"), new byte[] {3});
		LocalTracks t = LocalTracks.scan(music);
		assertEquals(2, t.all().size());
		assertTrue(t.all().containsKey("cakesound:local/my_song__live_"));
		assertTrue(t.all().containsKey("cakesound:local/my_song__live__2"));
		assertEquals("My Song (live)", t.title("cakesound:local/my_song__live_"));
		assertNotNull(t.fileForSoundPath("cakesound", "sounds/local/my_song__live_.ogg"));
		assertNull(t.fileForSoundPath("epic", "sounds/local/my_song__live_.ogg"));
		assertNull(t.fileForSoundPath("cakesound", "sounds/other/x.ogg"));
		assertTrue(LocalTracks.isLocal("cakesound:local/x"));
		assertFalse(LocalTracks.isLocal("epic:music.kaul"));
		assertTrue(LocalTracks.scan(dir.resolve("missing")).all().isEmpty());
	}

	@Test
	void helpLinesAndTranslations() throws Exception {
		JsonObject en = lang("en_us");
		for (String code : new String[] {"en_us", "zh_cn", "zh_tw"}) {
			JsonObject l = lang(code);
			assertEquals(en.keySet(), l.keySet(), code);
			for (String key : en.keySet()) {
				assertEquals(args(en.get(key).getAsString()), args(l.get(key).getAsString()), code + " " + key);
			}
			assertTrue(l.has(CommandHelp.TITLE));
			for (CommandHelp.Line line : CommandHelp.LINES) {
				assertTrue(line.usage().startsWith("/" + CommandHelp.ROOT));
				assertTrue(l.has(line.key()), code + " " + line.key());
			}
		}
	}

	private static JsonObject lang(String code) throws Exception {
		try (InputStream in = CoreTest.class.getResourceAsStream("/assets/cakesound/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) {
			n++;
		}
		return n;
	}
}
