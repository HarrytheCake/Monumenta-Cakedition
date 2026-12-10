package io.github.harrythecake.cakeconfighub.cloud;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * CakeCloud protocol v1, the client's side (plain Java, no Minecraft). The contract is {@code server/PROTOCOL.md};
 * the reference server is the Go program in {@code server/}.
 *
 * <pre>
 * GET    /v1/hello                       none          {service, protocol, signin, limits}
 * POST   /v1/signin/challenge            none          {device} -> {challenge, serverId, expires}
 * POST   /v1/signin/mojang               none          {challenge, username, device} -> SignedIn
 * POST   /v1/pair                        none          {code, device} -> SignedIn       (servers with pairing on)
 * GET    /v1/me                          token         account summary
 * POST   /v1/unpair                      token         this token stops working
 * POST   /v1/weblink                     token         one-time web page link
 * GET    /v1/profiles                    token         {profiles: [{slot, name, version, changed, size}], max, keptUntil}
 * GET    /v1/profiles/{slot}             token         gzip bytes; CakeCloud-Name / -Version headers
 * PUT    /v1/profiles/{slot}?base=N      token         gzip bytes + CakeCloud-Name -> {slot, name, version, …}
 * DELETE /v1/profiles/{slot}?base=N      token         {ok}
 * DELETE /v1/account                     token         {confirm: "delete"} -> {ok}
 * POST   /v1/accounts                    none          {device} -> SignedIn + key, keySet  (servers with "key" on)
 * POST   /v1/signin/key                  none          {key, device} -> SignedIn + keySet
 * POST   /v1/key                         token         -> {key, keySet}: a new key, the old one stops
 * GET    /v1/shares                      token         {shares: [{id, slot, name, code, url, created}]}
 * POST   /v1/shares                      token         {slot} -> one share
 * DELETE /v1/shares/{id}                 token         {ok}: the link stops
 * POST   /v1/shared                      none          {code} -> gzip bytes, like GET /v1/profiles/{slot}
 * </pre>
 *
 * Every answer is untrusted (ADR 0022: servers may be self-hosted): the limits below are the client's own, whatever a
 * server says.
 */
public final class Api {
	public static final int PROTOCOL = 1;
	public static final String PREFIX = "/v1";
	public static final String SERVICE = "cakecloud";

	/**
	 * The official host's address. Empty until the first deploy (the author fills it in then, ADR 0023); until then a
	 * player types a server address on CakeCloud's screen.
	 */
	public static final String OFFICIAL_SERVER = "";

	/** Largest JSON answer the client reads, unpacked (256 KiB + 4 KiB): PROTOCOL.md "Client limits". */
	public static final int MAX_MESSAGE = 256 * 1024 + 4096;
	/** Largest profile the client downloads or sends, unpacked, whatever a server's {@code hello} says. */
	public static final int MAX_PROFILE = 8 * 1024 * 1024;
	/** Most entries a list answer may hold. */
	public static final int MAX_LIST = 100;
	/** Longest free-text field (label, time, error code) the client accepts from a server, in characters. */
	public static final int MAX_FIELD = 1024;
	/** Longest server-provided text the client shows (account label, …), in characters, after {@link #cleanText}. */
	public static final int MAX_SHOWN = 64;
	/** Longest challenge the client passes back. */
	public static final int MAX_CHALLENGE = 512;

	/** A server's settings from {@code hello} (PROTOCOL.md "Limits"), kept inside what the client accepts. */
	public record Limits(int profiles, int profileBytes, int keepDays) {
		public static final Limits OFFICIAL = new Limits(3, 1 << 20, 365);

		/** The server's values, each replaced by the official default when outside the client's range. */
		public static Limits of(long profiles, long profileBytes, long keepDays) {
			return new Limits(profiles >= 1 && profiles <= 100 ? (int) profiles : OFFICIAL.profiles,
					profileBytes >= 1 && profileBytes <= MAX_PROFILE ? (int) profileBytes : OFFICIAL.profileBytes,
					keepDays >= 1 && keepDays <= 36500 ? (int) keepDays : OFFICIAL.keepDays);
		}
	}

	private static final Pattern DEVICE = Pattern.compile("[A-Za-z0-9-]{8,64}");
	/** A token as a server may send it: RFC 6750's b64token characters, 16–256 of them (it goes into a header). */
	private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._~+/=-]{16,256}");
	private static final Pattern ACCOUNT = Pattern.compile("[A-Za-z0-9_-]{1,64}");
	/** Mojang's serverId for a sign-in: what the game passes to joinServer. */
	private static final Pattern SERVER_ID = Pattern.compile("[0-9a-f]{40}");
	private static final Pattern CHALLENGE = Pattern.compile("[A-Za-z0-9._~+/=-]{1," + MAX_CHALLENGE + "}");
	private static final Pattern HOST_NAME = Pattern.compile("[A-Za-z0-9.-]{1,253}");
	private static final SecureRandom RANDOM = new SecureRandom();

	private Api() {
	}

	/**
	 * A profile name: 1–64 characters, no control characters, no {@code / \ : * ? " < > |} (it becomes a file name),
	 * not {@code .} or {@code ..}, no leading/trailing space or trailing dot.
	 */
	public static boolean validName(String name) {
		if (name == null || name.isEmpty() || name.codePointCount(0, name.length()) > 64 || name.equals(".") || name.equals("..")) {
			return false;
		}
		if (name.startsWith(" ") || name.endsWith(" ") || name.endsWith(".")) {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < 0x20 || c == 0x7f || "/\\:*?\"<>|".indexOf(c) >= 0) {
				return false;
			}
		}
		return true;
	}

	public static boolean validDevice(String device) {
		return device != null && DEVICE.matcher(device).matches();
	}

	/** A token the client will keep and send in its {@code Authorization} header. */
	public static boolean validToken(String token) {
		return token != null && TOKEN.matcher(token).matches();
	}

	/** An account id the client will keep (letters, digits, {@code _ -}; 1–64). */
	public static boolean validAccount(String account) {
		return account != null && ACCOUNT.matcher(account).matches();
	}

	public static boolean validServerId(String id) {
		return id != null && SERVER_ID.matcher(id).matches();
	}

	public static boolean validChallenge(String c) {
		return c != null && CHALLENGE.matcher(c).matches();
	}

	/**
	 * Text from a server (or a file a server's answer was saved in), made safe to show: {@code §} formatting codes
	 * (the {@code §} and the character after it), control characters, invisible format characters (bidi overrides,
	 * zero-width ones), line/paragraph separators and lone surrogates removed, then at most {@code max} characters
	 * (code points), trimmed. Null → "".
	 */
	public static String cleanText(String s, int max) {
		if (s == null) {
			return "";
		}
		StringBuilder sb = new StringBuilder(Math.min(s.length(), max));
		int kept = 0;
		for (int i = 0; i < s.length() && kept < max; ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == 0xA7) {  // §
				if (i < s.length()) {
					i += Character.charCount(s.codePointAt(i));
				}
				continue;
			}
			switch (Character.getType(cp)) {
				case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE,
						Character.PRIVATE_USE, Character.UNASSIGNED -> {
					continue;
				}
				default -> {
				}
			}
			sb.appendCodePoint(cp);
			kept++;
		}
		return sb.toString().strip();
	}

	/** What the player typed, as a pairing code is compared: upper case, without spaces and dashes. */
	public static String normalizeCode(String typed) {
		return typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
	}

	/** 32 random bytes as hex (tests: a token of the right shape). */
	public static String newToken() {
		byte[] b = new byte[32];
		RANDOM.nextBytes(b);
		return HexFormat.of().formatHex(b);
	}

	/** 12 random bytes as hex (tests: an account id of the right shape). */
	public static String newId() {
		byte[] b = new byte[12];
		RANDOM.nextBytes(b);
		return HexFormat.of().formatHex(b);
	}

	/** SHA-256 of the text, hex. */
	public static String hash(String text) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Constant-time comparison of two hex hashes. */
	public static boolean sameHash(String a, String b) {
		return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
	}

	/** Percent-encodes UTF-8 (everything but unreserved characters): profile names in the CakeCloud-Name header. */
	public static String encodeSegment(String s) {
		StringBuilder sb = new StringBuilder();
		for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
			int c = b & 0xff;
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~') {
				sb.append((char) c);
			} else {
				sb.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16))).append(Character.toUpperCase(Character.forDigit(c & 15, 16)));
			}
		}
		return sb.toString();
	}

	/** Decodes {@link #encodeSegment}; null when it isn't valid UTF-8 percent-encoding. */
	public static String decodeSegment(String s) {
		if (s == null) {
			return null;
		}
		byte[] out = new byte[s.length()];
		int n = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '%') {
				if (i + 2 >= s.length()) {
					return null;
				}
				int hi = Character.digit(s.charAt(i + 1), 16);
				int lo = Character.digit(s.charAt(i + 2), 16);
				if (hi < 0 || lo < 0) {
					return null;
				}
				out[n++] = (byte) (hi * 16 + lo);
				i += 2;
			} else if (c > 0x7e || c < 0x20) {
				return null;
			} else {
				out[n++] = (byte) c;
			}
		}
		var decoder = StandardCharsets.UTF_8.newDecoder();
		try {
			return decoder.decode(java.nio.ByteBuffer.wrap(out, 0, n)).toString();
		} catch (java.nio.charset.CharacterCodingException e) {
			return null;
		}
	}

	/** Is this a loopback address (127.0.0.0/8, ::1, localhost)? Only literal addresses are judged (no DNS lookups). */
	public static boolean isLoopback(String host) {
		if (host == null || host.isEmpty()) {
			return false;
		}
		String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
		if (h.equalsIgnoreCase("localhost")) {
			return true;
		}
		if (!h.matches("[0-9.]+") && !h.contains(":")) {
			return false;
		}
		try {
			return InetAddress.getByName(h).isLoopbackAddress();
		} catch (UnknownHostException e) {
			return false;
		}
	}

	/**
	 * A server address the client accepts (PROTOCOL.md "Transport"): {@code https://host[:port]}, or
	 * {@code http://} to a loopback address only; no path, query, fragment or user info. Returns the normalized base
	 * URI (no trailing slash), or null.
	 */
	public static URI parseServer(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		try {
			URI u = new URI(text.trim());
			String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
			if (u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null || u.getHost() == null) {
				return null;
			}
			String path = u.getRawPath();
			if (path != null && !path.isEmpty() && !path.equals("/")) {
				return null;
			}
			String host = u.getHost().toLowerCase(Locale.ROOT);
			boolean loopback = isLoopback(host);
			if (scheme.equals("http")) {
				if (!loopback) {
					return null;
				}
			} else if (!scheme.equals("https")) {
				return null;
			}
			String bare = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
			if (!bare.contains(":") && !HOST_NAME.matcher(bare).matches()) {
				return null;
			}
			int port = u.getPort();
			String shownHost = bare.contains(":") ? "[" + bare + "]" : bare;
			boolean defaultPort = port < 0 || (scheme.equals("https") && port == 443) || (scheme.equals("http") && port == 80);
			return new URI(scheme + "://" + shownHost + (defaultPort ? "" : ":" + port));
		} catch (Exception e) {
			return null;
		}
	}

	/** The address a new install starts with: the official host (empty until it exists). */
	public static String defaultServer() {
		return OFFICIAL_SERVER;
	}

	/**
	 * Is {@code url} a web-page link the client may open for this server: same scheme, host and port as the server,
	 * path "/" (or none), the one-time code in the fragment ({@code #link=<64 hex>}), nothing else. A server can't make
	 * the game open another site.
	 */
	public static boolean validWebLink(URI server, String url) {
		if (server == null || url == null || url.length() > 512) {
			return false;
		}
		try {
			URI u = new URI(url);
			URI base = parseServer(u.getScheme() + "://" + u.getRawAuthority());
			String path = u.getRawPath();
			return base != null && base.equals(server) && (path == null || path.isEmpty() || path.equals("/")) && u.getRawQuery() == null
					&& u.getRawFragment() != null && u.getRawFragment().matches("link=[0-9a-f]{64}");
		} catch (Exception e) {
			return false;
		}
	}

	// ---- account keys and share codes (PROTOCOL.md "Account keys", "Share links") ----

	/** The characters of keys and codes: letters and digits without the look-alikes O 0 I 1 L. */
	public static final String KEY_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	public static final String KEY_PREFIX = "CAKE";
	public static final String SHARE_PREFIX = "SHARE";
	/** Characters after the prefix. */
	public static final int KEY_CHARS = 24;

	/**
	 * A typed account key ({@code prefix} {@link #KEY_PREFIX}) or share code ({@link #SHARE_PREFIX}), or a link
	 * carrying one ({@code https://host/#key=…}, {@code #share=…}): upper case without dashes or spaces, or null when it
	 * isn't one. Case, dashes and spaces don't matter.
	 */
	public static String normalizeKey(String typed, String prefix) {
		if (typed == null || typed.length() > 512) {
			return null;
		}
		String t = typed.strip();
		String marker = prefix.equals(SHARE_PREFIX) ? "#share=" : "#key=";
		int at = t.indexOf(marker);
		if (at >= 0) {
			t = t.substring(at + marker.length()).replace("%20", " ");
		}
		String n = t.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		if (!n.startsWith(prefix) || n.length() != prefix.length() + KEY_CHARS) {
			return null;
		}
		for (int i = prefix.length(); i < n.length(); i++) {
			if (KEY_ALPHABET.indexOf(n.charAt(i)) < 0) {
				return null;
			}
		}
		return n;
	}

	/** A normalized key or code in groups of four: {@code CAKE-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX}. */
	public static String formatKey(String norm) {
		String prefix = norm.startsWith(SHARE_PREFIX) ? SHARE_PREFIX : KEY_PREFIX;
		StringBuilder sb = new StringBuilder(prefix);
		for (int i = prefix.length(); i < norm.length(); i += 4) {
			sb.append('-').append(norm, i, Math.min(norm.length(), i + 4));
		}
		return sb.toString();
	}

	/**
	 * The server of a key or share link ({@code kind} "key" or "share"): {@code https://host/#key=…} → that server, when
	 * it is an address CakeCloud accepts with path "/" (or none) and no query; null for plain typed keys and anything
	 * else.
	 */
	public static URI linkServer(String text, String kind) {
		if (text == null || text.length() > 512 || !text.contains("#" + kind + "=")) {
			return null;
		}
		try {
			URI u = new URI(text.strip());
			if (u.getScheme() == null || u.getRawAuthority() == null || u.getRawQuery() != null) {
				return null;
			}
			String path = u.getRawPath();
			if (path != null && !path.isEmpty() && !path.equals("/")) {
				return null;
			}
			return parseServer(u.getScheme() + "://" + u.getRawAuthority());
		} catch (Exception e) {
			return null;
		}
	}

	/** Is {@code url} this server's share link for {@code code}: {@code <server>/#share=<code>}. */
	public static boolean validShareLink(URI server, String url, String code) {
		URI s = linkServer(url, "share");
		String n = normalizeKey(url, SHARE_PREFIX);
		return s != null && s.equals(server) && n != null && n.equals(normalizeKey(code, SHARE_PREFIX));
	}

	/** A server's share-link id: 16 lower-case hex. */
	public static boolean validShareId(String id) {
		return id != null && id.matches("[0-9a-f]{16}");
	}
}
