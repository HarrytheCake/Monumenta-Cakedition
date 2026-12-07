package io.github.harrythecake.cakesound;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The director's decisions (design Q1, Q9–Q12, Q15–Q17), against a recording output. */
class DirectorTest {
	static final String CITY = "epic:music.sierhaven";
	static final String CITY2 = "epic:music.farr";
	static final String BOSS = "epic:music.kaul";

	/** Records what the director asked for; {@code playing} is what would be audible. */
	static final class Out implements Director.Output {
		final List<String> log = new ArrayList<>();
		String playing;
		String parked;
		boolean unparkWorks = true;
		Set<String> unknown = new HashSet<>();

		@Override
		public boolean play(Director.Playing p, boolean loop) {
			if (unknown.contains(p.track())) {
				log.add("fail " + p.track());
				return false;
			}
			log.add("play " + p.track() + (loop ? " loop" : ""));
			playing = p.track();
			return true;
		}

		@Override
		public void fadeOut() {
			log.add("fadeOut");
			playing = null;
		}

		@Override
		public void park() {
			log.add("park " + playing);
			parked = playing;
			playing = null;
		}

		@Override
		public boolean unpark() {
			log.add("unpark " + parked);
			if (!unparkWorks) {
				return false;
			}
			playing = parked;
			parked = null;
			return true;
		}

		@Override
		public void dropParked() {
			log.add("drop " + parked);
			parked = null;
		}

		@Override
		public void pause() {
			log.add("pause");
		}

		@Override
		public boolean resume() {
			log.add("resume");
			return true;
		}

		String last() {
			return log.isEmpty() ? null : log.get(log.size() - 1);
		}
	}

	static final class Lib implements Director.Library {
		Settings settings = new Settings();
		Map<String, String> replace = new HashMap<>();
		Set<String> placeholders = new HashSet<>();
		Playlists playlists = new Playlists();
		Places places = new Places();

		@Override
		public Settings settings() {
			return settings;
		}

		@Override
		public String replacement(String event) {
			return replace.get(event);
		}

		@Override
		public boolean placeholder(String track) {
			return placeholders.contains(track);
		}

		@Override
		public Playlist playlist(String name) {
			return playlists.get(name);
		}

		@Override
		public PlaceRule rule(String place) {
			return places.rule(place);
		}

		@Override
		public String pin() {
			return places.pin;
		}
	}

	Lib lib;
	Out out;
	Director d;
	long tick;

	@BeforeEach
	void setUp() {
		lib = new Lib();
		out = new Out();
		d = new Director(lib, out, new Random(1));
		Playlist chill = lib.playlists.create("Chill");
		chill.tracks.addAll(List.of("a", "b", "c"));
		d.placeChanged("valley");
		ticks(200); // past the cue wait: Monumenta's rule, nothing cued → silence
	}

	void ticks(int n) {
		for (int i = 0; i < n; i++) {
			d.tick(++tick);
		}
	}

	@Test
	void monumentasRuleFollowsCues() {
		assertTrue(out.log.isEmpty());
		d.cue(CITY, Kind.PLACE);
		assertEquals("play " + CITY + " loop", out.last());
		int n = out.log.size();
		d.cue(CITY, Kind.PLACE); // the server's repeat: nothing restarts
		assertEquals(n, out.log.size());
		d.cue(CITY2, Kind.PLACE);
		assertEquals("play " + CITY2 + " loop", out.last());
		d.stop(CITY); // another track's stop: ignored
		assertEquals(CITY2, out.playing);
		d.stop(CITY2);
		assertNull(out.playing);
		assertNull(d.current());
	}

	@Test
	void stopForEverything() {
		d.cue(BOSS, Kind.EVENT);
		d.stop(null);
		assertEquals("fadeOut", out.last());
		assertNull(d.current());
	}

	@Test
	void playlistRuleIgnoresPlaceMusicAndParksForEventMusic() {
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		assertEquals("play a", out.last());
		d.cue(CITY, Kind.PLACE);
		assertEquals("a", out.playing); // place music ignored
		d.cue(BOSS, Kind.EVENT);
		assertEquals("park a", out.log.get(out.log.size() - 2));
		assertEquals("play " + BOSS + " loop", out.last());
		d.stop(BOSS);
		assertEquals("unpark a", out.last());
		assertEquals("a", out.playing);
		assertEquals(Director.Source.PLAYLIST, d.current().source());
	}

	@Test
	void likeMonumentaEventMusicEndsBackToTheParkedPlaylist() {
		lib.settings.gapSeconds = Settings.LIKE_MONUMENTA;
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		d.cue(BOSS, Kind.EVENT);
		d.trackEnded(); // the boss track played once
		assertEquals("unpark a", out.last());
		assertEquals(Director.Source.PLAYLIST, d.current().source());
		d.rulesChanged(); // the player edits something: the boss track doesn't come back
		assertEquals("a", out.playing);
	}

	@Test
	void likeMonumentaDoesNotReplayOnRuleChanges() {
		lib.settings.gapSeconds = Settings.LIKE_MONUMENTA;
		d.cue(CITY, Kind.PLACE);
		d.trackEnded();
		int n = out.log.size();
		d.rulesChanged();
		assertEquals(n, out.log.size());
		assertNull(d.current());
	}

	@Test
	void upNextNamesWhatActuallyPlaysNext() {
		assertNull(d.upNext());
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		assertEquals(new Director.Next(Director.NextKind.TRACK, "b", 0), d.upNext());
		d.trackEnded();
		d.trackEnded();
		assertEquals("c", d.current().track());
		assertEquals("a", d.upNext().track()); // in order: round again
		lib.playlists.get("Chill").shuffle = true;
		d.next(); // the order is made again for shuffle
		for (int i = 0; i < 10; i++) { // across several rounds, the named track is the one that plays
			String named = d.upNext().track();
			d.trackEnded();
			assertEquals(named, d.current().track(), "round step " + i);
		}
	}

	@Test
	void upNextForServerMusic() {
		d.cue(CITY, Kind.PLACE);
		assertEquals(new Director.Next(Director.NextKind.REPEAT, CITY, 0), d.upNext());
		lib.settings.gapSeconds = 30;
		assertEquals(30, d.upNext().gapSeconds());
		lib.settings.gapSeconds = Settings.LIKE_MONUMENTA;
		assertEquals(Director.NextKind.SERVER, d.upNext().kind());
		lib.settings.gapSeconds = 0;
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		d.cue(BOSS, Kind.EVENT);
		assertEquals(new Director.Next(Director.NextKind.RESUME, "a", 0), d.upNext());
	}

	@Test
	void aPlaylistPlayedByHandGoesOnThroughItsTracks() {
		assertTrue(d.playPlaylist("Chill", -1));
		assertEquals("play a", out.last()); // not looping: it goes on
		assertEquals("b", d.upNext().track());
		d.trackEnded();
		assertEquals("play b", out.last());
		assertTrue(d.handActive());
		assertEquals("Chill", d.manual());
	}

	@Test
	void playFromATrackAndShuffleStartsAnywhere() {
		d.playPlaylist("Chill", 2);
		assertEquals("play c", out.last());
		assertEquals("a", d.upNext().track());
		lib.playlists.get("Chill").shuffle = true;
		Set<String> firsts = new HashSet<>();
		for (int i = 0; i < 30; i++) {
			d.playPlaylist("Chill", -1);
			firsts.add(d.current().track());
		}
		assertEquals(Set.of("a", "b", "c"), firsts); // "Try" on a shuffled list picks a random track
		d.playPlaylist("Chill", 1);
		assertEquals("b", d.current().track()); // a chosen track first, then the rest shuffled
	}

	@Test
	void repeatOneLoopsTheTrackAndNextMovesOn() {
		Playlist chill = lib.playlists.get("Chill");
		chill.nextMode(); // shuffle
		chill.nextMode(); // repeat one
		assertTrue(chill.repeatOne);
		assertFalse(chill.shuffle);
		d.playPlaylist("Chill", 1);
		assertEquals("play b loop", out.last());
		assertEquals(new Director.Next(Director.NextKind.REPEAT, "b", 0), d.upNext());
		d.trackEnded(); // the engine dropped it: the same track again
		assertEquals("play b loop", out.last());
		d.next();
		assertEquals("play c loop", out.last());
		chill.nextMode();
		assertFalse(chill.repeatOne || chill.shuffle); // back to in order
	}

	@Test
	void newServerMusicEndsWhatThePlayerStarted() {
		d.cue(CITY, Kind.PLACE);
		d.playPlaylist("Chill", -1);
		d.cue(CITY, Kind.PLACE); // the same track sent again (Monumenta repeats it): the playlist goes on
		assertEquals("a", out.playing);
		d.cue(CITY2, Kind.PLACE); // new music: it plays
		assertEquals("play " + CITY2 + " loop", out.last());
		assertFalse(d.handActive());
		d.preview("b");
		assertEquals("b", out.playing);
		d.cue(BOSS, Kind.EVENT);
		assertEquals(BOSS, out.playing);
	}

	@Test
	void newServerMusicEndsHandPlayEvenUnderAPlaylistRule() {
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		d.cue(CITY, Kind.PLACE); // ignored: the place plays Chill
		Playlist other = lib.playlists.create("Other");
		other.tracks.add("x");
		d.playPlaylist("Other", -1);
		assertEquals("x", out.playing);
		d.cue(CITY2, Kind.PLACE);
		assertEquals(CITY2, out.playing);
		d.stop(null); // the server stops it: back to the place's rule
		assertEquals("play a", out.last());
	}

	@Test
	void stoppingHandPlayGoesBackToTheRule() {
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		Playlist other = lib.playlists.create("Other");
		other.tracks.add("x");
		d.playPlaylist("Other", -1);
		assertEquals("x", out.playing);
		d.stopHand();
		assertEquals("play a", out.last());
		assertFalse(d.handActive());
	}

	@Test
	void parkedTrackRestartsWhenTheEngineLostIt() {
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		out.unparkWorks = false;
		d.cue(BOSS, Kind.EVENT);
		d.stop(null);
		assertEquals("play a", out.last());
	}

	@Test
	void eventMusicCanBeToldNotToInterrupt() {
		lib.settings.eventInterrupts = false;
		lib.places.pin = "Chill";
		d.rulesChanged();
		d.cue(BOSS, Kind.EVENT);
		assertEquals("a", out.playing);
	}

	@Test
	void pinBeatsThePlaceRuleAndSurvivesPlaceChanges() {
		lib.places.set("valley", PlaceRule.SILENCE);
		d.rulesChanged();
		assertNull(out.playing);
		lib.places.pin = "Chill";
		d.rulesChanged();
		assertEquals("a", out.playing);
		int n = out.log.size();
		d.placeChanged("isles");
		assertEquals(n, out.log.size()); // no fade, no wait: the pin goes on
		lib.places.pin = null;
		d.cue(CITY, Kind.PLACE); // ignored? no: isles is Monumenta's now
		assertEquals(CITY, out.playing);
	}

	@Test
	void droppingAPlaylistRulePlaysTheLastCue() {
		lib.places.set("valley", PlaceRule.playlist("Chill"));
		d.rulesChanged();
		d.cue(CITY, Kind.PLACE);
		assertEquals("a", out.playing);
		lib.places.set("valley", null);
		d.rulesChanged();
		assertEquals(CITY, out.playing);
	}

	@Test
	void gapBetweenRepeats() {
		lib.settings.gapSeconds = 30;
		d.cue(CITY, Kind.PLACE);
		assertEquals("play " + CITY, out.last()); // no loop flag: the director repeats it
		d.trackEnded();
		assertNull(d.current());
		ticks(30 * 20 - 1);
		assertEquals("play " + CITY, out.last());
		int n = out.log.size();
		ticks(1);
		assertEquals(n + 1, out.log.size());
		assertEquals(CITY, d.current().track());
	}

	@Test
	void sameCueDuringTheGapRepeatsAtOnce() {
		lib.settings.gapSeconds = 120;
		d.cue(CITY, Kind.PLACE);
		d.trackEnded();
		int n = out.log.size();
		d.cue(CITY, Kind.PLACE);
		assertEquals(n + 1, out.log.size());
		assertEquals(CITY, d.current().track());
	}

	@Test
	void likeMonumentaPlaysOnceThenWaits() {
		lib.settings.gapSeconds = Settings.LIKE_MONUMENTA;
		d.cue(CITY, Kind.PLACE);
		d.trackEnded();
		ticks(20 * 600);
		assertNull(d.current());
		d.cue(CITY, Kind.PLACE); // the server's next cue
		assertEquals(CITY, d.current().track());
	}

	@Test
	void seamlessLoopRestartsWhenTheEngineDropsIt() {
		d.cue(CITY, Kind.PLACE);
		d.trackEnded(); // e.g. a resource reload stopped every sound
		assertEquals("play " + CITY + " loop", out.last());
	}

	@Test
	void placeChangeWaitsForACueThenTheRule() {
		lib.places.set("isles", PlaceRule.playlist("Chill"));
		d.cue(CITY, Kind.PLACE);
		d.placeChanged("isles");
		assertEquals("fadeOut", out.last());
		ticks(99);
		assertNull(out.playing);
		ticks(1);
		assertEquals("a", out.playing);
	}

	@Test
	void cueInTheWaitWins() {
		d.placeChanged("isles");
		ticks(10);
		d.cue(CITY2, Kind.PLACE);
		assertEquals(CITY2, out.playing);
		ticks(200);
		assertEquals(CITY2, out.playing);
	}

	@Test
	void eventMusicOnArrivalThenThePlaylist() {
		lib.places.set("instance:white", PlaceRule.playlist("Chill"));
		d.placeChanged("instance:white");
		d.cue(BOSS, Kind.EVENT);
		assertEquals(BOSS, out.playing);
		ticks(200);
		assertEquals(BOSS, out.playing); // the rule waits for the event music
		d.stop(BOSS);
		assertEquals("a", out.playing);
	}

	@Test
	void playlistsAdvanceRepeatAndSkipUnknownTracks() {
		lib.places.pin = "Chill";
		d.rulesChanged();
		assertEquals("a", out.playing);
		d.trackEnded();
		assertEquals("b", out.playing);
		assertTrue(d.next());
		assertEquals("c", out.playing);
		d.trackEnded();
		assertEquals("a", out.playing); // repeats
		out.unknown.add("b");
		d.trackEnded();
		assertEquals("c", out.playing); // b can't play: skipped
	}

	@Test
	void shuffleCoversEveryTrackEachRound() {
		Playlist mix = lib.playlists.create("Mix");
		mix.shuffle = true;
		mix.tracks.addAll(List.of("1", "2", "3", "4", "5"));
		lib.places.pin = "Mix";
		d.rulesChanged();
		Set<String> round = new HashSet<>();
		round.add(out.playing);
		for (int i = 0; i < 4; i++) {
			d.trackEnded();
			round.add(out.playing);
		}
		assertEquals(Set.of("1", "2", "3", "4", "5"), round);
	}

	@Test
	void nextOnlyForPlaylists() {
		d.cue(CITY, Kind.PLACE);
		assertFalse(d.next());
	}

	@Test
	void pauseHoldsAndCuesWaitForResume() {
		d.cue(CITY, Kind.PLACE);
		assertTrue(d.togglePause());
		assertEquals("pause", out.last());
		d.cue(CITY2, Kind.PLACE);
		assertEquals("fadeOut", out.last()); // the held track goes, the new one waits
		assertFalse(d.togglePause());
		assertEquals("play " + CITY2 + " loop", out.last());
		d.togglePause();
		d.togglePause();
		assertEquals("resume", out.last());
	}

	@Test
	void replacementsAndPlaceholders() {
		lib.replace.put(CITY, "cakesound:local/my_song");
		d.cue(CITY, Kind.PLACE);
		assertEquals("cakesound:local/my_song", out.playing);
		d.stop(CITY); // the server's stop names its own event
		assertNull(out.playing);
		lib.placeholders.add("epic:music.custom_plots");
		d.cue(CITY2, Kind.PLACE);
		d.cue("epic:music.custom_plots", Kind.PLACE); // silent slot: the music stops
		assertNull(out.playing);
	}

	@Test
	void deletedPlaylistFallsBackToTheServer() {
		lib.places.set("valley", PlaceRule.playlist("Gone"));
		assertEquals(PlaceRule.MONUMENTA, d.effectiveRule());
	}

	@Test
	void previewParksAPlaylistAndGivesItBack() {
		lib.places.pin = "Chill";
		d.rulesChanged();
		d.preview("x");
		assertEquals("play x loop", out.last());
		d.stopPreview();
		assertEquals("unpark a", out.last());
	}

	@Test
	void leaveStopsEverything() {
		d.cue(CITY, Kind.PLACE);
		d.leave();
		assertNull(out.playing);
		assertNull(d.current());
		assertNull(d.place());
	}
}
