package io.github.harrythecake.cakelua.game;

import java.util.Locale;

/**
 * Fair-play modes (ADR 0017). Decided by where the player is, never by a setting: {@link #OPEN} in the player's own
 * world (the integrated server, also when opened to LAN), {@link #STRICT} everywhere else (servers, Realms, someone
 * else's LAN world) and in the menus.
 */
public enum Mode {
	/** A script learns nothing a vanilla player couldn't see: reads in line of sight, no drawing through walls. */
	STRICT,
	/** Anything the sandbox (ADR 0016) allows. */
	OPEN;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}
}
