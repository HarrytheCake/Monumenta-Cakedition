package io.github.harrythecake.cakesound;

/** What plays in a place (design Q9): the server's music, a playlist, or nothing. */
public final class PlaceRule {
	public enum Mode {
		MONUMENTA, PLAYLIST, SILENCE
	}

	public static final PlaceRule MONUMENTA = new PlaceRule(Mode.MONUMENTA, null);
	public static final PlaceRule SILENCE = new PlaceRule(Mode.SILENCE, null);

	public Mode mode = Mode.MONUMENTA;
	public String playlist;

	public PlaceRule() {
	}

	public PlaceRule(Mode mode, String playlist) {
		this.mode = mode;
		this.playlist = playlist;
	}

	public static PlaceRule playlist(String name) {
		return new PlaceRule(Mode.PLAYLIST, name);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof PlaceRule r && r.mode == mode && java.util.Objects.equals(r.playlist, playlist);
	}

	@Override
	public int hashCode() {
		return java.util.Objects.hash(mode, playlist);
	}

	@Override
	public String toString() {
		return mode == Mode.PLAYLIST ? "playlist:" + playlist : mode.name().toLowerCase(java.util.Locale.ROOT);
	}
}
