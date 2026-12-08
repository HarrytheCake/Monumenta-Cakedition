package io.github.harrythecake.cakecloud.client;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Talks to a CakeCloud server ({@link Api}). The prototype accepts only {@code http://} on this PC
 * ({@link Api#parseServer}); no proxy, no redirects. Blocking: call it off the render thread.
 * <p>
 * <b>Every answer is untrusted</b> (servers may be self-hosted, ADR 0022): an answer is read up to
 * {@link Api#MAX_MESSAGE} bytes and refused past that without reading the rest ({@code TOO_LARGE}); one call takes at
 * most {@link #TOTAL} in all; JSON nests at most {@code Json5.MAX_DEPTH} deep; a list holds at most
 * {@link Api#MAX_LIST} entries; tokens, account ids, names and text fields are checked, and anything else is
 * {@code PROTOCOL}. Text meant for the player (the account label) comes back already cleaned
 * ({@link Api#cleanText}).
 */
public final class HttpCloud {
	public record Pairing(String token, String account, String label) {
	}

	public record DocInfo(String kind, String name, long version, String changed) {
	}

	public record Doc(String kind, String name, long version, String changed, Map<String, Object> body) {
	}

	/** A put's answer: written as {@code version}, or a conflict with the server's current {@code version}. */
	public record Put(boolean conflict, long version) {
	}

	private static final Duration CONNECT = Duration.ofSeconds(3);
	private static final Duration REQUEST = Duration.ofSeconds(10);
	/** The longest one call may take, answer body included (a server that sends slowly can't hold a press forever). */
	static final Duration TOTAL = Duration.ofSeconds(20);

	private final URI base;
	private final String token;
	private final HttpClient http;

	/**
	 * @param server the server address as the player typed it
	 * @param token  this device's token, or null before pairing
	 */
	public HttpCloud(String server, String token) throws CloudException {
		URI u = Api.parseServer(server);
		if (u == null) {
			throw new CloudException(CloudException.Reason.BAD_ADDRESS, "not a server on this PC: " + server);
		}
		this.base = u;
		this.token = token;
		this.http = HttpClient.newBuilder()
				.connectTimeout(CONNECT)
				.followRedirects(HttpClient.Redirect.NEVER)
				.proxy(HttpClient.Builder.NO_PROXY)
				.version(HttpClient.Version.HTTP_1_1)
				.build();
	}

	public URI base() {
		return base;
	}

	public Map<String, Object> hello() throws CloudException {
		Map<String, Object> m = call("GET", "/hello", null, false);
		if (!Api.SERVICE.equals(m.get("service"))) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "not a CakeCloud server");
		}
		return m;
	}

	public Pairing pair(String code, String device) throws CloudException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("code", code);
		body.put("device", device);
		Map<String, Object> m = call("POST", "/pair", body, false);
		String t = Json.str(m.get("token"));
		String a = Json.str(m.get("account"));
		if (!Api.validToken(t) || !Api.validAccount(a)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "pair: no usable token or account");
		}
		return new Pairing(t, a, Api.cleanText(text(m, "label"), Api.MAX_SHOWN));
	}

	public Map<String, Object> me() throws CloudException {
		return call("GET", "/me", null, true);
	}

	public void unpair() throws CloudException {
		call("POST", "/unpair", Map.of(), true);
	}

	public List<DocInfo> list(String kind) throws CloudException {
		Map<String, Object> m = call("GET", "/documents" + (kind == null ? "" : "?kind=" + Api.encodeSegment(kind)), null, true);
		List<DocInfo> out = new ArrayList<>();
		if (!(m.get("documents") instanceof List<?> l)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "documents: no list");
		}
		if (l.size() > Api.MAX_LIST) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "documents: " + l.size() + " entries (at most " + Api.MAX_LIST + ")");
		}
		for (Object o : l) {
			Map<String, Object> d = Json.obj(o);
			if (d == null) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "documents: an entry isn't an object");
			}
			String k = Json.str(d.get("kind"));
			String n = Json.str(d.get("name"));
			if (!Api.validKind(k) || !Api.validName(n)) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "documents: an entry without a usable kind and name");
			}
			if (kind != null && !kind.equals(k)) {
				continue;  // asked for one kind only
			}
			out.add(new DocInfo(k, n, version(d), text(d, "changed")));
		}
		return out;
	}

	/** The document, or null when the server has none by that name. */
	public Doc get(String kind, String name) throws CloudException {
		try {
			Map<String, Object> m = call("GET", docPath(kind, name), null, true);
			Map<String, Object> body = Json.obj(m.get("body"));
			if (body == null) {
				throw new CloudException(CloudException.Reason.PROTOCOL, "document without body");
			}
			return new Doc(kind, name, version(m), text(m, "changed"), body);
		} catch (CloudException e) {
			if (e.status == 404) {
				return null;
			}
			throw e;
		}
	}

	/** Writes the document if the server's version is still {@code base} (0 = new). */
	public Put put(String kind, String name, long base, Map<String, Object> body) throws CloudException {
		Map<String, Object> req = new LinkedHashMap<>();
		req.put("base", base);
		req.put("body", body);
		try {
			Map<String, Object> m = call("PUT", docPath(kind, name), req, true);
			return new Put(false, m.containsKey("version") ? version(m) : base + 1);
		} catch (CloudException e) {
			if (e.status == 409 && e.getCause() instanceof ConflictBody c) {
				return new Put(true, c.version);
			}
			throw e;
		}
	}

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

	private static String docPath(String kind, String name) throws CloudException {
		if (!Api.validKind(kind) || !Api.validName(name)) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "bad document name: " + name);
		}
		return "/documents/" + Api.encodeSegment(kind) + "/" + Api.encodeSegment(name);
	}

	/** Carries a 409's current version from {@link #call} to {@link #put}. */
	private static final class ConflictBody extends RuntimeException {
		final long version;

		ConflictBody(long version) {
			super(null, null, false, false);
			this.version = version;
		}
	}

	private Map<String, Object> call(String method, String path, Map<String, Object> body, boolean auth) throws CloudException {
		if (auth && !Api.validToken(token)) {
			throw new CloudException(CloudException.Reason.NOT_PAIRED, "not paired");
		}
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + Api.PREFIX + path))
				.timeout(REQUEST)
				.header("Accept", "application/json");
		if (auth) {
			b.header("Authorization", "Bearer " + token);
		}
		if (body != null) {
			b.header("Content-Type", "application/json; charset=utf-8");
			b.method(method, HttpRequest.BodyPublishers.ofString(Json.write(body, false), StandardCharsets.UTF_8));
		} else {
			b.method(method, HttpRequest.BodyPublishers.noBody());
		}
		HttpResponse<byte[]> res = send(b.build(), Api.MAX_MESSAGE);
		int s = res.statusCode();
		Map<String, Object> m;
		try {
			m = Json.parseObject(new String(res.body(), StandardCharsets.UTF_8), "answer");
		} catch (RuntimeException e) {
			throw new CloudException(CloudException.Reason.PROTOCOL, s, "unreadable answer (HTTP " + s + ")", e);
		}
		if (s >= 200 && s < 300) {
			return m;
		}
		String error = m.get("error") instanceof String e ? Api.cleanText(e, Api.MAX_SHOWN) : "http_" + s;
		CloudException.Reason r = switch (s) {
			case 401 -> CloudException.Reason.UNAUTHORIZED;
			case 403 -> error.equals("bad_code") ? CloudException.Reason.BAD_CODE
					: error.equals("too_many_documents") ? CloudException.Reason.TOO_LARGE : CloudException.Reason.PROTOCOL;
			case 409 -> CloudException.Reason.CONFLICT;
			case 413 -> CloudException.Reason.TOO_LARGE;
			case 429 -> CloudException.Reason.TOO_MANY_ATTEMPTS;
			default -> CloudException.Reason.PROTOCOL;
		};
		Throwable cause = s == 409 ? new ConflictBody(m.get("version") instanceof Long v && v >= 0 ? v : -1) : null;
		throw new CloudException(r, s, method + " " + path + ": HTTP " + s + " " + error, cause);
	}

	/**
	 * Sends the request and reads at most {@code max} bytes of the answer: a longer one (by its Content-Length, or
	 * while it arrives) is cut off and refused as {@code TOO_LARGE} without keeping the rest. The whole call, body
	 * included, ends after {@link #TOTAL}.
	 */
	private HttpResponse<byte[]> send(HttpRequest req, int max) throws CloudException {
		CompletableFuture<HttpResponse<byte[]>> f = http.sendAsync(req, info -> new Capped(max,
				info.headers().firstValueAsLong("Content-Length").orElse(-1)));
		try {
			return f.get(TOTAL.toMillis(), TimeUnit.MILLISECONDS);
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
