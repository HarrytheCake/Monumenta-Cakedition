package io.github.harrythecake.cakeprobe;

import java.util.Locale;

/**
 * Folder names for servers (copied from CakeMap's {@code WorldKeys}, so both mods name a server the same way): every
 * Monumenta address → {@code monumenta}, other servers → {@code mp_<host>}, single-player worlds → {@code sp_<folder>}.
 */
public final class ServerKeys {
	public static final String MONUMENTA = "monumenta";

	private ServerKeys() {
	}

	/** A server address ("server.playmonumenta.com:25565") → its folder name. */
	public static String server(String address) {
		String host = address == null ? "" : address.trim().toLowerCase(Locale.ROOT);
		int colon = host.lastIndexOf(':');
		if (colon > 0 && host.indexOf(':') == colon) {
			host = host.substring(0, colon);
		}
		if (host.endsWith(".")) {
			host = host.substring(0, host.length() - 1);
		}
		if (host.equals("playmonumenta.com") || host.endsWith(".playmonumenta.com")) {
			return MONUMENTA;
		}
		return "mp_" + safe(host);
	}

	public static String singleplayer(String worldFolder) {
		return "sp_" + safe(worldFolder);
	}

	public static String safe(String s) {
		StringBuilder sb = new StringBuilder();
		for (char c : s.toCharArray()) {
			sb.append(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_' ? Character.toLowerCase(c) : '_');
		}
		return sb.isEmpty() ? "_" : sb.toString();
	}
}
