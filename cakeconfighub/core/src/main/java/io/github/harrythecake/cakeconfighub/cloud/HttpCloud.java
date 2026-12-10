package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Talks to a CakeCloud server (protocol v1, {@link Api}, {@code server/PROTOCOL.md}): {@code https://} anywhere,
 * {@code http://} only on this PC ({@link Api#parseServer}); no redirects. Blocking: call it off the render thread.
 * <p>
 * <b>Every answer is untrusted</b> (servers may be self-hosted, ADR 0022): a JSON answer is read up to
 * {@link Api#MAX_MESSAGE} bytes unpacked and refused past that without reading the rest ({@code TOO_LARGE}); a
 * profile up to the smaller of the server's {@code profileBytes} and {@link Api#MAX_PROFILE}; one call takes at most
 * {@link #TOTAL}; JSON nests at most {@code Json5.MAX_DEPTH} deep; a list holds at most {@link Api#MAX_LIST} entries;
 * tokens, account ids, names, slots and text fields are checked, and anything else is {@code PROTOCOL}. Text meant
 * for the player (the account label) comes back already cleaned ({@link Api#cleanText}).
 */
public final class HttpCloud {
	public record Hello(List<String> signin, Api.Limits limits) {
		public boolean mojang() {
			return signin.contains("mojang");
		}

		public boolean pairing() {
			return signin.contains("pairing");
		}

		/** Account keys and share links (PROTOCOL.md "Account keys"). */
		public boolean keys() {
			return signin.contains("key");
		}
	}

	public record SignedIn(String token, String account, String label, String keptUntil) {
	}

	/**
	 * An account-key sign-in: {@code key} only when the server just made the account (normalized, checked), else null;
	 * {@code keySet} = when the account's key was last made (cleaned text), or null.
	 */
	public record KeySignedIn(SignedIn signedIn, String key, String keySet) {
	}

	/** A new account key (normalized, checked) and when it was made. */
	public record NewKey(String key, String keySet) {
	}

	/** One share link of the account: {@code code} normalized, {@code url} checked to be this server's link for it. */
	public record Share(String id, int slot, String name, String code, String url, String created) {
	}

	public record Challenge(String challenge, String serverId) {
	}

	/** One used slot. */
	public record Slot(int slot, String name, long version, String changed, long size) {
	}

	public record Slots(List<Slot> profiles, int max, String keptUntil) {
		public Slot byName(String name) {
			return profiles.stream().filter(s -> s.name().equals(name)).findFirst().orElse(null);
		}

		public Slot bySlot(int slot) {
			return profiles.stream().filter(s -> s.slot() == slot).findFirst().orElse(null);
		}
	}

	/** A downloaded profile: its JSON bytes, unpacked. */
	public record Download(String name, long version, byte[] json) {
	}

	/**
	 * A put's or delete's answer: done ({@code version} = the new version), a conflict ({@code version} = the slot's
	 * current one, 0 = empty), or the name is in another slot ({@code takenBy}).
	 */
	public record Write(boolean done, long version, int takenBy) {
		public boolean conflict() {
			return !done && takenBy == 0;
		}
	}

	private static final Duration CONNECT = Duration.ofSeconds(5);
	private static final Duration REQUEST = Duration.ofSeconds(15);
	/** The longest one call may take, answer body included (a server that sends slowly can't hold a press forever). */
	static final Duration TOTAL = Duration.ofSeconds(20);

	private final URI base;
	private final String token;
	private final HttpClient http;
	/** The last CakeCloud-Kept-Until header seen (cleaned), or null. */
	private volatile String keptUntil;

	/**
	 * @param server the server address as the player typed it
	 * @param token  this PC's token, or null before signing in
	 */
	public HttpCloud(String server, String token) throws CloudException {
		if (server == null || server.isBlank()) {
			throw new CloudException(CloudException.Reason.NO_SERVER, "no server address set");
		}
		URI u = Api.parseServer(server);
		if (u == null) {
			throw new CloudException(CloudException.Reason.BAD_ADDRESS, "not an address CakeCloud accepts: " + server);
		}
		this.base = u;
		this.token = token;
		HttpClient.Builder b = HttpClient.newBuilder()
				.connectTimeout(CONNECT)
				.followRedirects(HttpClient.Redirect.NEVER);
		b.proxy(Api.isLoopback(u.getHost()) ? HttpClient.Builder.NO_PROXY : ProxySelector.getDefault() == null ? HttpClient.Builder.NO_PROXY : ProxySelector.getDefault());
		this.http = b.build();
	}

	public URI base() {
		return base;
	}

	/** The account's kept-until time from the last answer that carried it, or null. */
	public String keptUntil() {
		return keptUntil;
	}

	// ---- no token ----

	public Hello hello() throws CloudException {
		Map<String, Object> m = json("GET", "/hello", null, false);
		if (!Api.SERVICE.equals(m.get("service")) || !(m.get("protocol") instanceof Long p) || p != Api.PROTOCOL) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "not a CakeCloud protocol 1 server");
		}
		List<String> signin = new ArrayList<>();
		if (m.get("signin") instanceof List<?> l && l.size() <= 16) {
			for (Object o : l) {
				if ("mojang".equals(o) || "pairing".equals(o) || "key".equals(o)) {
					signin.add((String) o);
				}
			}
		}
		Map<String, Object> lim = Json.obj(m.get("limits"));
		Api.Limits limits = lim == null ? Api.Limits.OFFICIAL
				: Api.Limits.of(Json.num(lim.get("profiles"), -1), Json.num(lim.get("profileBytes"), -1), Json.num(lim.get("keepDays"), -1));
		return new Hello(List.copyOf(signin), limits);
	}

	public Challenge challenge(String device) throws CloudException {
		Map<String, Object> m = json("POST", "/signin/challenge", Map.of("device", device), false);
		String c = Json.str(m.get("challenge"));
		String id = Json.str(m.get("serverId"));
		if (!Api.validChallenge(c) || !Api.validServerId(id)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "challenge: bad fields");
		}
		return new Challenge(c, id);
	}

	public SignedIn signinMojang(String challenge, String username, String device) throws CloudException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("challenge", challenge);
		body.put("username", username);
		body.put("device", device);
		return signedIn(json("POST", "/signin/mojang", body, false));
	}

	public SignedIn pair(String code, String device) throws CloudException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("code", code);
		body.put("device", device);
		return signedIn(json("POST", "/pair", body, false));
	}

	/** Makes a new account with a fresh key and pairs this PC with it. */
	public KeySignedIn createAccount(String device) throws CloudException {
		Map<String, Object> m = json("POST", "/accounts", Map.of("device", device), false);
		String key = Api.normalizeKey(Json.str(m.get("key")), Api.KEY_PREFIX);
		if (key == null) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "accounts: no usable key");
		}
		return new KeySignedIn(signedIn(m), key, cleaned(m, "keySet"));
	}

	/** Pairs this PC with the account the key opens. */
	public KeySignedIn signinKey(String key, String device) throws CloudException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("key", key);
		body.put("device", device);
		Map<String, Object> m = json("POST", "/signin/key", body, false);
		return new KeySignedIn(signedIn(m), null, cleaned(m, "keySet"));
	}

	/**
	 * A shared profile, read with its code (no token): unpacked (at most {@code maxUnpacked} bytes), or null when the
	 * link has ended (unknown, revoked, another profile in its slot, account gone).
	 */
	public Download shared(String code, int maxUnpacked) throws CloudException {
		int cap = Math.min(maxUnpacked, Api.MAX_PROFILE);
		HttpRequest req = request("POST", "/shared", false)
				.header("Accept", "application/gzip")
				.header("Content-Type", "application/json; charset=utf-8")
				.POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("code", code), false), StandardCharsets.UTF_8))
				.build();
		HttpResponse<byte[]> res = send(req, cap + cap / 64 + 1024);
		if (res.statusCode() == 404 && "not_found".equals(errorBody(res).get("error"))) {
			return null;
		}
		if (res.statusCode() != 200) {
			throw failure("POST", "/shared", res);
		}
		return download(res, "shared profile", cap);
	}

	private static SignedIn signedIn(Map<String, Object> m) throws CloudException {
		String t = Json.str(m.get("token"));
		String a = Json.str(m.get("account"));
		if (!Api.validToken(t) || !Api.validAccount(a)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "sign-in: no usable token or account");
		}
		return new SignedIn(t, a, Api.cleanText(text(m, "label"), Api.MAX_SHOWN), Api.cleanText(text(m, "keptUntil"), Api.MAX_SHOWN));
	}

	// ---- token ----

	public Map<String, Object> me() throws CloudException {
		return json("GET", "/me", null, true);
	}

	public void unpair() throws CloudException {
		json("POST", "/unpair", Map.of(), true);
	}

	/** A one-time web page link for this account; only a link to this server's own page is accepted. */
	public String webLink() throws CloudException {
		Map<String, Object> m = json("POST", "/weblink", Map.of(), true);
		String url = Json.str(m.get("url"));
		if (!Api.validWebLink(base, url)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "weblink: not a link to this server's page");
		}
		return url;
	}

	/** A new key for this account: the old one stops at once (PCs already signed in stay). */
	public NewKey newKey() throws CloudException {
		Map<String, Object> m = json("POST", "/key", Map.of(), true);
		String key = Api.normalizeKey(Json.str(m.get("key")), Api.KEY_PREFIX);
		if (key == null) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "key: no usable key");
		}
		return new NewKey(key, cleaned(m, "keySet"));
	}

	/** The account's share links. */
	public List<Share> shares() throws CloudException {
		Map<String, Object> m = json("GET", "/shares", null, true);
		if (!(m.get("shares") instanceof List<?> l)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "shares: no list");
		}
		if (l.size() > Api.MAX_LIST) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "shares: " + l.size() + " entries (at most " + Api.MAX_LIST + ")");
		}
		List<Share> out = new ArrayList<>();
		for (Object o : l) {
			Map<String, Object> d = Json.obj(o);
			if (d == null) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "shares: an entry isn't an object");
			}
			out.add(share(d));
		}
		return List.copyOf(out);
	}

	/** The share link of the profile now in {@code slot} (made on the first ask; the same one after). */
	public Share share(int slot) throws CloudException {
		return share(json("POST", "/shares", Map.of("slot", slot), true));
	}

	/** Ends a share link at once. */
	public void revokeShare(String id) throws CloudException {
		if (!Api.validShareId(id)) {
			throw new CloudException(CloudException.Reason.LOCAL, "bad share id");
		}
		json("DELETE", "/shares/" + id, null, true);
	}

	private Share share(Map<String, Object> d) throws CloudException {
		String id = Json.str(d.get("id"));
		long slot = Json.num(d.get("slot"), -1);
		String name = Json.str(d.get("name"));
		String code = Api.normalizeKey(Json.str(d.get("code")), Api.SHARE_PREFIX);
		String url = Json.str(d.get("url"));
		if (!Api.validShareId(id) || slot < 1 || slot > 100 || !Api.validName(name) || code == null || !Api.validShareLink(base, url, code)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "share: a bad id, slot, name, code or link");
		}
		return new Share(id, (int) slot, name, code, url, cleaned(d, "created"));
	}

	public void deleteAccount() throws CloudException {
		json("DELETE", "/account", Map.of("confirm", "delete"), true);
	}

	public Slots profiles() throws CloudException {
		Map<String, Object> m = json("GET", "/profiles", null, true);
		if (!(m.get("profiles") instanceof List<?> l)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "profiles: no list");
		}
		if (l.size() > Api.MAX_LIST) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "profiles: " + l.size() + " entries (at most " + Api.MAX_LIST + ")");
		}
		long max = Json.num(m.get("max"), -1);
		if (max < 1 || max > 100) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "profiles: bad max");
		}
		List<Slot> out = new ArrayList<>();
		Set<Integer> slots = new HashSet<>();
		Set<String> names = new HashSet<>();
		for (Object o : l) {
			Map<String, Object> d = Json.obj(o);
			if (d == null) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "profiles: an entry isn't an object");
			}
			long slot = Json.num(d.get("slot"), -1);
			String n = Json.str(d.get("name"));
			long v = version(d);
			if (slot < 1 || slot > max || !Api.validName(n) || v < 1 || !slots.add((int) slot) || !names.add(n)) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "profiles: an entry with a bad slot, name or version");
			}
			out.add(new Slot((int) slot, n, v, text(d, "changed"), Math.max(0, Json.num(d.get("size"), 0))));
		}
		out.sort((x, y) -> Integer.compare(x.slot(), y.slot()));
		String kept = text(m, "keptUntil");
		return new Slots(List.copyOf(out), (int) max, kept == null ? keptUntil : Api.cleanText(kept, Api.MAX_SHOWN));
	}

	/** The slot's profile, unpacked (at most {@code maxUnpacked} bytes), or null when the slot is empty. */
	public Download download(int slot, int maxUnpacked) throws CloudException {
		int cap = Math.min(maxUnpacked, Api.MAX_PROFILE);
		HttpResponse<byte[]> res = send(request("GET", "/profiles/" + slot, true).header("Accept", "application/gzip").GET().build(),
				cap + cap / 64 + 1024);
		if (res.statusCode() == 404) {
			return null;
		}
		if (res.statusCode() != 200) {
			throw failure("GET", "/profiles/" + slot, res);
		}
		return download(res, "profile " + slot, cap);
	}

	/** A profile answer (GET /profiles/{slot}, POST /shared): its name and version headers, its body unpacked. */
	private static Download download(HttpResponse<byte[]> res, String what, int cap) throws CloudException {
		String name = Api.decodeSegment(res.headers().firstValue("CakeCloud-Name").orElse(null));
		long version;
		try {
			version = Long.parseLong(res.headers().firstValue("CakeCloud-Version").orElse(""));
		} catch (NumberFormatException e) {
			version = -1;
		}
		if (!Api.validName(name) || version < 1) {
			throw new CloudException(CloudException.Reason.PROTOCOL, what + ": bad name or version header");
		}
		try {
			return new Download(name, version, Gzip.unpack(res.body(), cap));
		} catch (Gzip.TooLarge e) {
			throw new CloudException(CloudException.Reason.TOO_LARGE, -1, what + " unpacks to more than " + cap + " bytes", e);
		} catch (IOException e) {
			throw new CloudException(CloudException.Reason.PROTOCOL, -1, what + " isn't gzip", e);
		}
	}

	/** Puts gzip bytes into the slot if its version is still {@code base} (0 = empty). */
	public Write upload(int slot, long base, String name, byte[] gzip) throws CloudException {
		if (!Api.validName(name)) {
			throw new CloudException(CloudException.Reason.LOCAL, "bad profile name: " + name);
		}
		String path = "/profiles/" + slot + "?base=" + base;
		HttpRequest req = request("PUT", path, true)
				.header("Content-Type", "application/gzip")
				.header("CakeCloud-Name", Api.encodeSegment(name))
				.header("Accept", "application/json")
				.PUT(HttpRequest.BodyPublishers.ofByteArray(gzip))
				.build();
		HttpResponse<byte[]> res = send(req, Api.MAX_MESSAGE);
		if (res.statusCode() == 409) {
			Map<String, Object> m = errorBody(res);
			if ("name_taken".equals(m.get("error"))) {
				long s = Json.num(m.get("slot"), -1);
				return new Write(false, 0, s >= 1 && s <= 100 ? (int) s : -1);
			}
			return new Write(false, Math.max(0, Json.num(m.get("version"), 0)), 0);
		}
		if (res.statusCode() != 200) {
			throw failure("PUT", path, res);
		}
		Map<String, Object> m = parse(res);
		long v = version(m);
		if (v < 1) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "put: no version");
		}
		return new Write(true, v, 0);
	}

	/** Empties the slot if its version is still {@code base}; a slot already empty counts as done. */
	public Write delete(int slot, long base) throws CloudException {
		String path = "/profiles/" + slot + "?base=" + base;
		HttpResponse<byte[]> res = send(request("DELETE", path, true).header("Accept", "application/json").DELETE().build(), Api.MAX_MESSAGE);
		if (res.statusCode() == 404) {
			return new Write(true, 0, 0);
		}
		if (res.statusCode() == 409) {
			return new Write(false, Math.max(0, Json.num(errorBody(res).get("version"), 0)), 0);
		}
		if (res.statusCode() != 200) {
			throw failure("DELETE", path, res);
		}
		return new Write(true, 0, 0);
	}

	// ---- plumbing ----

	/** A version field: a whole number ≥ 0 (absent = 0); anything else is a protocol error. */
	private static long version(Map<String, Object> m) throws CloudException {
		Object v = m.get("version");
		if (v == null) {
			return 0;
		}
		if (!(v instanceof Long l) || l < 0) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "bad version field");
		}
		return l;
	}

	/** A free-text field cleaned for showing ({@link Api#cleanText}), or null when absent. */
	private static String cleaned(Map<String, Object> m, String key) throws CloudException {
		String s = text(m, key);
		return s == null ? null : Api.cleanText(s, Api.MAX_SHOWN);
	}

	/** A free-text field: a string of at most {@link Api#MAX_FIELD} characters, or null when absent. */
	private static String text(Map<String, Object> m, String key) throws CloudException {
		Object v = m.get(key);
		if (v == null) {
			return null;
		}
		if (!(v instanceof String s) || s.length() > Api.MAX_FIELD) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "bad " + key + " field");
		}
		return s;
	}

	private HttpRequest.Builder request(String method, String path, boolean auth) throws CloudException {
		if (auth && !Api.validToken(token)) {
			throw new CloudException(CloudException.Reason.NOT_PAIRED, "not signed in");
		}
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + Api.PREFIX + path)).timeout(REQUEST);
		if (auth) {
			b.header("Authorization", "Bearer " + token);
		}
		return b;
	}

	private Map<String, Object> json(String method, String path, Map<String, Object> body, boolean auth) throws CloudException {
		HttpRequest.Builder b = request(method, path, auth)
				.header("Accept", "application/json")
				.header("Accept-Encoding", "gzip");
		if (body != null) {
			b.header("Content-Type", "application/json; charset=utf-8");
			b.method(method, HttpRequest.BodyPublishers.ofString(Json.write(body, false), StandardCharsets.UTF_8));
		} else {
			b.method(method, HttpRequest.BodyPublishers.noBody());
		}
		HttpResponse<byte[]> res = send(b.build(), Api.MAX_MESSAGE);
		if (res.statusCode() < 200 || res.statusCode() >= 300) {
			throw failure(method, path, res);
		}
		return parse(res);
	}

	/** The answer's JSON object: gzip unpacked (at most {@link Api#MAX_MESSAGE}), depth-limited by the parser. */
	private Map<String, Object> parse(HttpResponse<byte[]> res) throws CloudException {
		byte[] body = res.body();
		if (res.headers().firstValue("Content-Encoding").map(e -> e.trim().equalsIgnoreCase("gzip")).orElse(false)) {
			try {
				body = Gzip.unpack(body, Api.MAX_MESSAGE);
			} catch (Gzip.TooLarge e) {
				throw new CloudException(CloudException.Reason.TOO_LARGE, res.statusCode(), "the answer unpacks to more than " + Api.MAX_MESSAGE + " bytes", e);
			} catch (IOException e) {
				throw new CloudException(CloudException.Reason.PROTOCOL, res.statusCode(), "the answer isn't valid gzip", e);
			}
		}
		try {
			return Json.parseObject(new String(body, StandardCharsets.UTF_8), "answer");
		} catch (RuntimeException e) {
			throw new CloudException(CloudException.Reason.PROTOCOL, res.statusCode(), "unreadable answer (HTTP " + res.statusCode() + ")", e);
		}
	}

	private Map<String, Object> errorBody(HttpResponse<byte[]> res) {
		try {
			return parse(res);
		} catch (CloudException e) {
			return Map.of();
		}
	}

	private CloudException failure(String method, String path, HttpResponse<byte[]> res) {
		int s = res.statusCode();
		Map<String, Object> m = errorBody(res);
		String error = m.get("error") instanceof String e ? Api.cleanText(e, Api.MAX_SHOWN) : "http_" + s;
		CloudException.Reason r = switch (s) {
			case 401 -> CloudException.Reason.UNAUTHORIZED;
			case 403 -> switch (error) {
				case "bad_code" -> CloudException.Reason.BAD_CODE;
				case "signin_failed" -> CloudException.Reason.SIGNIN_FAILED;
				default -> CloudException.Reason.PROTOCOL;
			};
			case 404 -> error.equals("signin_off") ? CloudException.Reason.SIGNIN_OFF : CloudException.Reason.PROTOCOL;
			case 409 -> CloudException.Reason.CONFLICT;
			case 413 -> CloudException.Reason.TOO_LARGE;
			case 429 -> CloudException.Reason.TOO_MANY_REQUESTS;
			case 502, 503, 504 -> CloudException.Reason.UNAVAILABLE;
			default -> CloudException.Reason.PROTOCOL;
		};
		return new CloudException(r, s, error, method + " " + path.replaceAll("\\?.*", "") + ": HTTP " + s + " " + error, null);
	}

	/**
	 * Sends the request and reads at most {@code max} bytes of the answer: a longer one (by its Content-Length, or
	 * while it arrives) is cut off and refused as {@code TOO_LARGE} without keeping the rest. The whole call, body
	 * included, ends after {@link #TOTAL}. Remembers the kept-until header.
	 */
	private HttpResponse<byte[]> send(HttpRequest req, int max) throws CloudException {
		CompletableFuture<HttpResponse<byte[]>> f = http.sendAsync(req, info -> new Capped(max,
				info.headers().firstValueAsLong("Content-Length").orElse(-1)));
		HttpResponse<byte[]> res;
		try {
			res = f.get(TOTAL.toMillis(), TimeUnit.MILLISECONDS);
		} catch (ExecutionException e) {
			Throwable c = e.getCause();
			for (int i = 0; c != null && i < 8; i++, c = c.getCause()) {
				if (c instanceof TooLarge) {
					throw new CloudException(CloudException.Reason.TOO_LARGE, -1, "the answer from " + base + " is longer than " + max + " bytes", null);
				}
			}
			Throwable why = e.getCause() == null ? e : e.getCause();
			throw new CloudException(CloudException.Reason.UNREACHABLE, -1, "no answer from " + base + ": " + why, why);
		} catch (TimeoutException e) {
			f.cancel(true);
			throw new CloudException(CloudException.Reason.UNREACHABLE, -1, "no full answer from " + base + " within " + TOTAL.toSeconds() + " s", e);
		} catch (InterruptedException e) {
			f.cancel(true);
			Thread.currentThread().interrupt();
			throw new CloudException(CloudException.Reason.UNREACHABLE, -1, "interrupted", e);
		}
		HttpHeaders h = res.headers();
		h.firstValue("CakeCloud-Kept-Until").ifPresent(v -> {
			if (v.length() <= Api.MAX_FIELD) {
				keptUntil = Api.cleanText(v, Api.MAX_SHOWN);
			}
		});
		return res;
	}

	/** Marks an answer cut off for being too long. */
	private static final class TooLarge extends IOException {
		TooLarge() {
			super("answer too large");
		}
	}

	/** Collects an answer body up to {@code max} bytes; past that it cancels the download and fails with {@link TooLarge}. */
	private static final class Capped implements HttpResponse.BodySubscriber<byte[]> {
		private final CompletableFuture<byte[]> result = new CompletableFuture<>();
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();
		private final int max;
		private final long declared;
		private Flow.Subscription subscription;

		Capped(int max, long declared) {
			this.max = max;
			this.declared = declared;
		}

		@Override
		public CompletionStage<byte[]> getBody() {
			return result;
		}

		@Override
		public void onSubscribe(Flow.Subscription s) {
			subscription = s;
			if (declared > max) {
				tooLarge();
				return;
			}
			s.request(Long.MAX_VALUE);
		}

		@Override
		public void onNext(List<ByteBuffer> items) {
			if (result.isDone()) {
				return;
			}
			for (ByteBuffer b : items) {
				if (out.size() + (long) b.remaining() > max) {
					tooLarge();
					return;
				}
				byte[] chunk = new byte[b.remaining()];
				b.get(chunk);
				out.write(chunk, 0, chunk.length);
			}
		}

		private void tooLarge() {
			subscription.cancel();
			result.completeExceptionally(new TooLarge());
		}

		@Override
		public void onError(Throwable t) {
			result.completeExceptionally(t);
		}

		@Override
		public void onComplete() {
			result.complete(out.toByteArray());
		}
	}
}
