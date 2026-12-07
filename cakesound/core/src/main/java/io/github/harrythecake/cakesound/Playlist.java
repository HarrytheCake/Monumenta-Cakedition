package io.github.harrythecake.cakesound;

import java.util.ArrayList;
import java.util.List;

/** A named list of tracks (ids), played in order, shuffled, or one track repeated; the list repeats. */
public final class Playlist {
	public String name;
	public boolean shuffle;
	/** Repeat the current track (seamless) until next; wins over {@link #shuffle}. */
	public boolean repeatOne;
	public List<String> tracks = new ArrayList<>();

	public Playlist() {
	}

	public Playlist(String name) {
		this.name = name;
	}

	/** The order button: in order → shuffle → repeat one → in order. */
	public void nextMode() {
		if (repeatOne) {
			repeatOne = false;
			shuffle = false;
		} else if (shuffle) {
			shuffle = false;
			repeatOne = true;
		} else {
			shuffle = true;
		}
	}
}
