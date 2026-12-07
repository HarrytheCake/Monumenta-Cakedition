package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** {@code config/cakesound/playlists.json}: the player's playlists. */
public final class Playlists {
	public List<Playlist> playlists = new ArrayList<>();

	public static Playlists load(Path file) {
		Playlists p = JsonFiles.read(file, Playlists.class);
		if (p == null || p.playlists == null) {
			p = new Playlists();
		}
		p.playlists.removeIf(l -> l == null || l.name == null || l.name.isBlank());
		for (Playlist l : p.playlists) {
			if (l.tracks == null) {
				l.tracks = new ArrayList<>();
			}
			l.tracks.removeIf(t -> t == null || t.isBlank());
		}
		return p;
	}

	public void save(Path file) throws IOException {
		JsonFiles.write(file, this);
	}

	public Playlist get(String name) {
		if (name == null) {
			return null;
		}
		for (Playlist l : playlists) {
			if (l.name.equalsIgnoreCase(name)) {
				return l;
			}
		}
		return null;
	}

	/** A new empty playlist with a name not taken yet ("Name", "Name 2", …). */
	public Playlist create(String wanted) {
		String base = wanted == null || wanted.isBlank() ? "Playlist" : wanted.trim();
		String name = base;
		for (int n = 2; get(name) != null; n++) {
			name = base + " " + n;
		}
		Playlist l = new Playlist(name);
		playlists.add(l);
		return l;
	}

	public List<String> names() {
		return playlists.stream().map(l -> l.name).toList();
	}
}
