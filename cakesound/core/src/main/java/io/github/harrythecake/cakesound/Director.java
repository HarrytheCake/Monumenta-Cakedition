package io.github.harrythecake.cakesound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Decides what plays (docs/cakesound-design.md "How a cue becomes a track"). Plain Java: the game feeds it cues, stops,
 * place changes, ticks and the player's presses; it tells an {@link Output} what to play. One instance, render thread.
 *
 * <ul>
 * <li>A <b>cue</b> (a music sound the server sent) plays under a <i>Monumenta's</i> rule; under a playlist rule, a pin or
 * silence only <b>event music</b> plays (when it interrupts), and the playlist is <b>parked</b> until it stops.</li>
 * <li>A cue for the track already playing changes nothing.</li>
 * <li>A cued track loops (seamless with gap 0, else after the gap; "like Monumenta" = once).</li>
 * <li>A <b>place</b> change fades out, waits for a cue, then the place rule decides; a pin or the same playlist goes on.</li>
 * </ul>
 */
public final class Director {
	public enum Source {
		CUE, PLAYLIST, PREVIEW
	}

	/** What is playing: the track, why, the event the server cued (CUE only) and the playlist (PLAYLIST only). */
	public record Playing(String track, Source source, Kind kind, String event, String playlist) {
	}

	/** The sound side (the game: faded sound instances on the Music slider; tests: a recorder). */
	/** What comes after the current track (the HUD panel's "Next"). */
	public record Next(NextKind kind, String track, int gapSeconds) {
	}

	public enum NextKind {
		/** Another track: {@link Next#track}. */
		TRACK,
		/** The same track again (after {@link Next#gapSeconds}). */
		REPEAT,
		/** Event music over a playlist: the parked track {@link Next#track} goes on. */
		RESUME,
		/** Like Monumenta: nothing until the server's next cue. */
		SERVER
	}

	public interface Output {
		/** Fade out whatever plays now and start this (fade in). False when the track can't be played (unknown sound). */
		boolean play(Playing playing, boolean loop);

		/** Fade out what plays now. */
		void fadeOut();

		/** Pause what plays now and keep it aside (event music is about to play). */
		void park();

		/** Resume the parked track where it was; false when it's gone (then it's started again). */
		boolean unpark();

		void dropParked();

		/** The player's pause: hold what plays now where it is. */
		void pause();

		/** Resume after {@link #pause}; false when it's gone. */
		boolean resume();
	}

	/** What the director asks about the player's things. */
	public interface Library {
		Settings settings();

		/** The replacement track for a music event, or null. */
		String replacement(String event);

		/** A music event whose files are silent placeholders. */
		boolean placeholder(String track);

		Playlist playlist(String name);

		/** The rule for a place on this server (never null). */
		PlaceRule rule(String place);

		/** The pinned playlist on this server, or null. */
		String pin();
	}

	private final Library library;
	private final Output out;
	private final Random random;
	private final Map<String, Cursor> cursors = new HashMap<>();

	private long now;
	private String place;
	private Playing current;
	private Playing parked;
	/** A playlist the player started from the screen: a pin until new server music (or stop, or leaving). */
	private String manual;
	/** The server's music event when the player started something by hand: that one sent again doesn't end it. */
	private String handSince;
	/** The last cue in this place (kept while ignored, so dropping a playlist rule or pin can play it). */
	private Playing lastCue;
	private long waitUntil = -1;
	private long gapUntil = -1;
	private boolean paused;
	/** Paused and the current track hasn't been started (it changed while paused). */
	private boolean pendingStart;

	public Director(Library library, Output out, Random random) {
		this.library = library;
		this.out = out;
		this.random = random;
	}

	// --- what the game reports ---

	/** The server sent a music sound (already known to be music, design Q2). */
	public void cue(String event, Kind kind) {
		String replacement = library.replacement(event);
		String track = replacement != null ? replacement : event;
		waitUntil = -1;
		if (replacement == null && library.placeholder(event)) {
			// a silent slot: as if the server stopped the music
			stop(null);
			return;
		}
		Playing cued = new Playing(track, Source.CUE, kind, event, null);
		if (handActive() && !event.equals(handSince)) {
			// the player's own choice gives way to new music from the server
			manual = null;
			handSince = null;
			if (parked != null) {
				out.dropParked();
				parked = null;
			}
			lastCue = cued;
			start(cued, true);
			return;
		}
		lastCue = cued;
		if (current != null && current.source() == Source.CUE && current.track().equals(track)) {
			gapUntil = -1; // the same track: it keeps playing (or starts its repeat now, if it was in the gap)
			if (gapWaiting) {
				gapWaiting = false;
				start(current, false);
			}
			return;
		}
		PlaceRule rule = effectiveRule();
		if (rule.mode == PlaceRule.Mode.MONUMENTA) {
			start(cued, true);
			return;
		}
		if (kind == Kind.EVENT && library.settings().eventInterrupts) {
			if (current != null && current.source() == Source.PLAYLIST && parked == null && !gapWaiting) {
				out.park();
				parked = current;
				current = null;
			}
			start(cued, true);
		}
		// place music under a playlist, pin or silence: ignored (kept as lastCue)
	}

	/** The server stopped music: one event, or every music sound (null). */
	public void stop(String event) {
		if (lastCue != null && (event == null || event.equals(lastCue.event()))) {
			lastCue = null;
		}
		if (current == null || current.source() != Source.CUE || (event != null && !event.equals(current.event()))) {
			return;
		}
		out.fadeOut();
		current = null;
		gapUntil = -1;
		gapWaiting = false;
		afterCue();
	}

	/** The current track ended by itself (not looping, or the engine dropped it). */
	public void trackEnded() {
		if (current == null) {
			return;
		}
		switch (current.source()) {
			case PLAYLIST -> {
				String name = current.playlist();
				Cursor c = cursors.get(key(name));
				Playlist list = library.playlist(name);
				if (c != null && (list == null || !list.repeatOne)) {
					c.advance(); // repeat one: the engine dropped it, the same track again
				}
				current = null;
				startPlaylist(name);
			}
			case PREVIEW -> {
				current = null;
				applyRule();
			}
			case CUE -> {
				int gap = library.settings().gapSeconds;
				if (gap == Settings.LIKE_MONUMENTA) {
					// played once: silence until the server's next cue (event music over a playlist: the playlist goes on)
					current = null;
					lastCue = null;
					if (effectiveRule().mode != PlaceRule.Mode.MONUMENTA) {
						afterCue();
					}
				} else if (gap == 0) {
					start(current, false);
				} else {
					gapWaiting = true;
					gapUntil = now + gap * 20L;
				}
			}
		}
	}

	/** Entered another world (shard, instance, single-player dimension). */
	public void placeChanged(String newPlace) {
		if (java.util.Objects.equals(place, newPlace)) {
			return;
		}
		place = newPlace;
		lastCue = null;
		gapUntil = -1;
		gapWaiting = false;
		PlaceRule rule = effectiveRule();
		boolean samePlaylist = rule.mode == PlaceRule.Mode.PLAYLIST;
		if (current != null && current.source() == Source.PLAYLIST && samePlaylist && sameName(current.playlist(), rule.playlist)) {
			return; // a pin, or the same playlist here: it goes on
		}
		if (current != null) {
			out.fadeOut();
			current = null;
		}
		if (parked != null) {
			if (samePlaylist && sameName(parked.playlist(), rule.playlist) && !paused && out.unpark()) {
				current = parked;
				parked = null;
				return;
			}
			out.dropParked();
			parked = null;
		}
		waitUntil = now + library.settings().cueWaitSeconds * 20L;
	}

	/** Left the server or world: everything stops. */
	public void leave() {
		manual = null;
		handSince = null;
		if (current != null) {
			out.fadeOut();
		}
		if (parked != null) {
			out.dropParked();
		}
		current = null;
		parked = null;
		lastCue = null;
		place = null;
		waitUntil = -1;
		gapUntil = -1;
		gapWaiting = false;
		pendingStart = false;
	}

	/** Every client tick (20 per second). */
	public void tick(long tick) {
		now = tick;
		if (waitUntil >= 0 && now >= waitUntil) {
			waitUntil = -1;
			applyRule();
		}
		if (gapUntil >= 0 && now >= gapUntil && current != null) {
			gapUntil = -1;
			gapWaiting = false;
			start(current, false);
		}
	}

	// --- the player's presses ---

	/** The place rules or the pin changed: play what they say now (event music keeps playing). */
	public void rulesChanged() {
		applyRule();
	}

	/** Next track of the playing playlist; false when no playlist plays. */
	public boolean next() {
		if (current == null || current.source() != Source.PLAYLIST) {
			return false;
		}
		String name = current.playlist();
		Cursor c = cursors.get(key(name));
		if (c != null) {
			c.advance();
		}
		startPlaylist(name);
		return true;
	}

	/** Pause or resume; returns the new state (true = paused). */
	public boolean togglePause() {
		if (!paused) {
			paused = true;
			if (current != null && !gapWaiting) {
				out.pause();
			}
			return true;
		}
		paused = false;
		if (current != null && !gapWaiting) {
			if (pendingStart || !out.resume()) {
				out.play(current, loops(current));
			}
		}
		pendingStart = false;
		return false;
	}

	/** Play one track now (the Tracks tab's ▶) until it ends, is stopped, or anything else starts. */
	public void preview(String track) {
		handSince = lastCue == null ? null : lastCue.event();
		if (current != null && current.source() == Source.PLAYLIST && parked == null) {
			out.park();
			parked = current;
			current = null;
		}
		start(new Playing(track, Source.PREVIEW, Kind.PLACE, null, null), true);
	}

	/**
	 * Play a playlist by hand from {@code index} (-1 = its start; shuffled: a random track): like a pin until the server
	 * sends new music, the player stops it, or leaves. False when it's empty or missing.
	 */
	public boolean playPlaylist(String name, int index) {
		Playlist list = library.playlist(name);
		if (list == null || list.tracks.isEmpty()) {
			return false;
		}
		handSince = lastCue == null ? null : lastCue.event();
		manual = list.name;
		cursors.computeIfAbsent(key(list.name), k -> new Cursor()).startAt(list, index, random);
		if (current != null) {
			out.fadeOut();
			current = null;
		}
		if (parked != null) {
			out.dropParked();
			parked = null;
		}
		waitUntil = -1;
		gapUntil = -1;
		gapWaiting = false;
		startPlaylist(list.name);
		return true;
	}

	/** True while something the player started by hand plays (a preview or a playlist). */
	public boolean handActive() {
		return manual != null || (current != null && current.source() == Source.PREVIEW);
	}

	/** The playlist played by hand, or null. */
	public String manual() {
		return manual;
	}

	/** Stop what the player started by hand: back to the pin or the place's rule. */
	public void stopHand() {
		handSince = null;
		if (manual != null) {
			manual = null;
			applyRule();
			return;
		}
		if (current != null && current.source() == Source.PREVIEW) {
			out.fadeOut();
			current = null;
			afterCue();
		}
	}

	/** Forget the hand-played playlist without switching (a pin follows at once). */
	public void forgetHand() {
		manual = null;
	}

	/** Same as {@link #stopHand} (the Tracks tab's ■). */
	public void stopPreview() {
		stopHand();
	}

	// --- what the screen shows ---

	/** What plays after the current track, or null (nothing plays, or a preview). */
	public Next upNext() {
		Playing p = current();
		if (p == null) {
			return null;
		}
		switch (p.source()) {
			case PLAYLIST -> {
				Playlist list = library.playlist(p.playlist());
				if (list != null && list.repeatOne) {
					return new Next(NextKind.REPEAT, p.track(), 0);
				}
				Cursor c = cursors.get(key(p.playlist()));
				String next = list == null || c == null ? null : c.peek(list, random);
				return next == null ? null : new Next(NextKind.TRACK, next, 0);
			}
			case CUE -> {
				if (parked != null) {
					return new Next(NextKind.RESUME, parked.track(), 0);
				}
				int gap = library.settings().gapSeconds;
				return gap == Settings.LIKE_MONUMENTA ? new Next(NextKind.SERVER, null, 0) : new Next(NextKind.REPEAT, p.track(), gap);
			}
			default -> {
				return null;
			}
		}
	}

	public Playing current() {
		return gapWaiting ? null : current;
	}

	public String place() {
		return place;
	}

	public boolean paused() {
		return paused;
	}

	public PlaceRule effectiveRule() {
		if (manual != null && library.playlist(manual) != null) {
			return PlaceRule.playlist(manual);
		}
		String pin = library.pin();
		if (pin != null && library.playlist(pin) != null) {
			return PlaceRule.playlist(pin);
		}
		PlaceRule r = library.rule(place);
		if (r.mode == PlaceRule.Mode.PLAYLIST && library.playlist(r.playlist) == null) {
			return PlaceRule.MONUMENTA; // a deleted playlist: the server's music
		}
		return r;
	}

	// --- inside ---

	private boolean gapWaiting;

	/** After event music or a preview ended: the parked playlist, else the rule. */
	private void afterCue() {
		PlaceRule rule = effectiveRule();
		if (parked != null) {
			Playing p = parked;
			parked = null;
			if (rule.mode == PlaceRule.Mode.PLAYLIST && sameName(p.playlist(), rule.playlist)) {
				if (!paused && out.unpark()) {
					current = p;
				} else {
					start(p, true);
				}
				return;
			}
			out.dropParked();
		}
		applyRule();
	}

	private void applyRule() {
		PlaceRule rule = effectiveRule();
		if (current != null && current.source() == Source.CUE && current.kind() == Kind.EVENT
				&& rule.mode != PlaceRule.Mode.MONUMENTA && library.settings().eventInterrupts) {
			return; // event music finishes first; the parked playlist follows
		}
		if (current != null && current.source() == Source.PREVIEW) {
			return;
		}
		switch (rule.mode) {
			case PLAYLIST -> {
				if (current != null && current.source() == Source.PLAYLIST && sameName(current.playlist(), rule.playlist)) {
					return;
				}
				startPlaylist(rule.playlist);
			}
			case MONUMENTA -> {
				if (current != null && current.source() == Source.CUE) {
					return;
				}
				if (lastCue != null) {
					start(lastCue, true);
				} else if (current != null) {
					out.fadeOut();
					current = null;
				}
			}
			case SILENCE -> {
				if (current != null) {
					out.fadeOut();
					current = null;
				}
			}
		}
	}

	private void startPlaylist(String name) {
		Playlist list = library.playlist(name);
		if (list == null || list.tracks.isEmpty()) {
			if (current != null) {
				out.fadeOut();
				current = null;
			}
			return;
		}
		Cursor c = cursors.computeIfAbsent(key(name), k -> new Cursor());
		for (int tries = 0; tries < list.tracks.size(); tries++) {
			String track = c.track(list, random);
			if (start(new Playing(track, Source.PLAYLIST, Kind.PLACE, null, list.name), true)) {
				return;
			}
			c.advance();
		}
		current = null; // nothing in it can be played
	}

	/** Make this the current track. {@code fresh} = a new track (fade in), not a repeat of the same one. */
	private boolean start(Playing p, boolean fresh) {
		gapUntil = -1;
		gapWaiting = false;
		if (paused) {
			if (current != null && current != p) {
				out.fadeOut();
			}
			current = p;
			pendingStart = true;
			return true;
		}
		boolean ok = out.play(p, loops(p));
		current = ok ? p : null;
		return ok;
	}

	private boolean loops(Playing p) {
		if (p.source() == Source.PLAYLIST) {
			Playlist list = library.playlist(p.playlist());
			return list != null && list.repeatOne;
		}
		return (p.source() == Source.CUE && library.settings().gapSeconds == 0) || p.source() == Source.PREVIEW;
	}

	private static boolean sameName(String a, String b) {
		return a != null && b != null && a.equalsIgnoreCase(b);
	}

	private static String key(String name) {
		return name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
	}

	/** Where a playlist is: its position, and a shuffled order when it shuffles (new each round). */
	static final class Cursor {
		int pos;
		List<Integer> order;
		int size = -1;
		boolean shuffled;
		/** The order after this round, chosen early so {@link #peek} can name the next track when shuffling. */
		List<Integer> nextOrder;

		String track(Playlist list, Random random) {
			int n = list.tracks.size();
			if (order == null || size != n || shuffled != list.shuffle) {
				order = makeOrder(n, list.shuffle, random);
				nextOrder = null;
				size = n;
				shuffled = list.shuffle;
				if (pos >= n) {
					pos = 0;
				}
			}
			if (pos >= n) {
				pos = 0;
				order = nextOrder != null && nextOrder.size() == n ? nextOrder : makeOrder(n, list.shuffle, random);
				nextOrder = null;
			}
			return list.tracks.get(order.get(pos));
		}

		/** The track after the current one, without moving; null when the list changed since. */
		String peek(Playlist list, Random random) {
			int n = list.tracks.size();
			if (order == null || size != n || shuffled != list.shuffle || n == 0) {
				return null;
			}
			if (pos + 1 < n) {
				return list.tracks.get(order.get(pos + 1));
			}
			if (nextOrder == null || nextOrder.size() != n) {
				nextOrder = makeOrder(n, list.shuffle, random);
			}
			return list.tracks.get(nextOrder.get(0));
		}

		void advance() {
			pos++;
		}

		/** Start a new round at track {@code index} (-1 = the start; shuffled: it comes first, -1 = a random one). */
		void startAt(Playlist list, int index, Random random) {
			int n = list.tracks.size();
			order = makeOrder(n, list.shuffle, random);
			if (list.shuffle && index >= 0 && index < n) {
				order.remove(Integer.valueOf(index));
				order.add(0, index);
			}
			pos = list.shuffle || index < 0 || index >= n ? 0 : index;
			size = n;
			shuffled = list.shuffle;
			nextOrder = null;
		}

		private static List<Integer> makeOrder(int n, boolean shuffle, Random random) {
			List<Integer> order = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				order.add(i);
			}
			if (shuffle) {
				Collections.shuffle(order, random);
			}
			return order;
		}
	}
}
