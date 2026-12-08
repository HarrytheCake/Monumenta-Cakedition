package io.github.harrythecake.cakecloud.protocol;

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
 * CakeCloud's protocol, shared by the test server and the client (plain Java, no Minecraft).
 *
 * <pre>
 * GET    /v1/hello                          no auth   {service, version, time}
 * POST   /v1/pair     {code, device}        no auth   {token, account, label}       403 bad_code, 429 too_many_attempts
 * GET    /v1/me                             token     {account, label, device, devices}
 * POST   /v1/unpair                         token     {ok}                          (this device's token stops working)
 * GET    /v1/documents[?kind=K]             token     {documents: [{kind, name, version, changed, size}]}
 * GET    /v1/documents/{kind}/{name}        token     {kind, name, version, changed, body}   404 not_found
 * PUT    /v1/documents/{kind}/{name}  {base, body}    {version, changed}            409 conflict {version}
 * DELETE /v1/documents/{kind}/{name}?base=N token     {ok}                          409 conflict {version}
 * </pre>
 *
 * Auth: {@code Authorization: Bearer <token>}. Errors are {@code {error: "<code>"}} with a status: 400 bad_request,
 * 401 unauthorized, 403 bad_code / forbidden / too_many_documents, 404 not_found, 405 method_not_allowed,
 * 409 conflict, 413 too_large, 429 too_many_attempts, 500 server. The server answers only requests from this PC
 * whose Host header names this PC.
 * A put's {@code base} is the version the client last read (0 = "it doesn't exist yet"); any other current
 * version answers 409 with that version, and the client re-reads, merges and tries again (optimistic concurrency).
 * {@code {name}} is percent-encoded UTF-8.
 */
public final class Api {
	public static final int VERSION = 1;
	public static final String PREFIX = "/v1";
	public static final String SERVICE = "cakecloud-test";
	public static final int DEFAULT_PORT = 8253;

	/** Largest document body (a profile is a few KiB; 256 KiB leaves room). */
	public static final int MAX_BODY = 256 * 1024;
	/**
	 * Largest message either side reads, in bytes: a request the server reads, and an answer the client reads (a
	 * document body plus room for the fields around it). Anything longer is refused without reading the rest.
	 */
	public static final int MAX_MESSAGE = MAX_BODY + 4096;
	/** Most documents one account may keep. */
	public static final int MAX_DOCUMENTS = 100;
	/** Most entries a {@code documents} list answer may hold (an account keeps at most {@link #MAX_DOCUMENTS}). */
	public static final int MAX_LIST = MAX_DOCUMENTS;
	/** Longest free-text field (label, time, error code) the client accepts from a server, in characters. */
	public static final int MAX_FIELD = 1024;
	/** Longest server-provided text the client shows (account label, …), in characters, after {@link #cleanText}. */
	public static final int MAX_SHOWN = 64;
	/** How long a pairing code works. */
	public static final long CODE_MINUTES = 10;

	/** The document kind of a CakeConfighub profile. */
	public static final String KIND_PROFILE = "confighub.profile";

	private static final Pattern KIND = Pattern.compile("[a-z0-9_.-]{1,32}");
	private static final Pattern DEVICE = Pattern.compile("[A-Za-z0-9-]{8,64}");
	/** A device token as a server may send it: RFC 6750's b64token characters, 16–256 of them (it goes into a header). */
	private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._~+/=-]{16,256}");
	private static final Pattern ACCOUNT = Pattern.compile("[A-Za-z0-9_-]{1,64}");
	private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	private Api() {
	}

	public static boolean validKind(String kind) {
		return kind != null && KIND.matcher(kind).matches();
	}

	/**
	 * A document name: 1–64 characters, no control characters, no {@code / \ : * ? " < > |} (it becomes a file name
	 * on both sides), not {@code .} or {@code ..}, no leading/trailing space or dot.
	 */
	public static boolean validName(String name) {
		if (name == null || name.isEmpty() || name.length() > 64 || name.equals(".") || name.equals("..")) {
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

	/** A new pairing code, {@code XXXX-XXXX} from 32 unambiguous letters and digits (40 bits). */
	public static String newCode() {
		StringBuilder sb = new StringBuilder(9);
		for (int i = 0; i < 8; i++) {
			if (i == 4) {
				sb.append('-');
			}
			sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
		}
		return sb.toString();
	}

	/** What the player typed, as the code is compared: upper case, without spaces and dashes. */
	public static String normalizeCode(String typed) {
		return typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
	}

	/** A new device token: 32 random bytes as hex. The server keeps only its {@link #hash}. */
	public static String newToken() {
		byte[] b = new byte[32];
		RANDOM.nextBytes(b);
		return HexFormat.of().formatHex(b);
	}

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

	/** Percent-encodes one path segment (UTF-8; everything but unreserved characters). */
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

	/** Decodes one percent-encoded path segment; null when it isn't valid UTF-8 percent-encoding. */
	public static String decodeSegment(String s) {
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
			} else if (c > 0x7f) {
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

	/**
	 * Is this a loopback address (127.0.0.0/8, ::1)? The test server binds only those, and the prototype client
	 * only talks to those: plain HTTP with a token must never leave the PC.
	 */
	public static boolean isLoopback(String host) {
		if (host == null || host.isEmpty()) {
			return false;
		}
		String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
		if (h.equalsIgnoreCase("localhost")) {
			return true;
		}
		// only literal addresses are judged (no DNS lookups for names)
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
	 * The server address the prototype client accepts: {@code http://} + a loopback host + a port, nothing else
	 * (no path, no user info). Returns the normalized base URI, or null.
	 */
	public static URI parseServer(String text) {
		if (text == null) {
			return null;
		}
		try {
			URI u = new URI(text.trim());
			if (!"http".equalsIgnoreCase(u.getScheme()) || u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null) {
				return null;
			}
			String path = u.getRawPath();
			if (path != null && !path.isEmpty() && !path.equals("/")) {
				return null;
			}
			if (!isLoopback(u.getHost())) {
				return null;
			}
			int port = u.getPort() < 0 ? 80 : u.getPort();
			String host = u.getHost().contains(":") && !u.getHost().startsWith("[") ? "[" + u.getHost() + "]" : u.getHost();
			return new URI("http://" + host + ":" + port);
		} catch (Exception e) {
			return null;
		}
	}

	public static String defaultServer() {
		return "http://127.0.0.1:" + DEFAULT_PORT;
	}
}
