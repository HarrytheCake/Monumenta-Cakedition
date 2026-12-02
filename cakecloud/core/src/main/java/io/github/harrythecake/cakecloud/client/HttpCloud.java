package io.github.harrythecake.cakecloud.client;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Talks to a CakeCloud server ({@link Api}). The prototype accepts only {@code http://} on this PC
 * ({@link Api#parseServer}); no proxy, no redirects. Blocking: call it off the render thread.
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
		if (t == null || a == null) {
			throw new CloudException(CloudException.Reason.PROTOCOL, "pair: no token");
		}
		return new Pairing(t, a, String.valueOf(m.getOrDefault("label", "")));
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
		for (Object o : l) {
			Map<String, Object> d = Json.obj(o);
			if (d != null && Json.str(d.get("kind")) != null && Json.str(d.get("name")) != null) {
				out.add(new DocInfo(Json.str(d.get("kind")), Json.str(d.get("name")), Json.num(d.get("version"), 0), Json.str(d.get("changed"))));
			}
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
			return new Doc(kind, name, Json.num(m.get("version"), 0), Json.str(m.get("changed")), body);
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
			return new Put(false, Json.num(m.get("version"), base + 1));
		} catch (CloudException e) {
			if (e.status == 409 && e.getCause() instanceof ConflictBody c) {
				return new Put(true, c.version);
			}
			throw e;
		}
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
		if (auth && (token == null || token.isEmpty())) {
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
		HttpResponse<String> res;
		try {
			res = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new CloudException(CloudException.Reason.UNREACHABLE, -1, "no answer from " + base + ": " + e, e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CloudException(CloudException.Reason.UNREACHABLE, -1, "interrupted", e);
		}
		Map<String, Object> m;
		try {
			m = Json.parseObject(res.body(), "answer");
		} catch (RuntimeException e) {
			throw new CloudException(CloudException.Reason.PROTOCOL, res.statusCode(), "unreadable answer (HTTP " + res.statusCode() + ")", e);
		}
		int s = res.statusCode();
		if (s >= 200 && s < 300) {
			return m;
		}
		String error = String.valueOf(m.getOrDefault("error", "http_" + s));
		CloudException.Reason r = switch (s) {
			case 401 -> CloudException.Reason.UNAUTHORIZED;
			case 403 -> error.equals("bad_code") ? CloudException.Reason.BAD_CODE
					: error.equals("too_many_documents") ? CloudException.Reason.TOO_LARGE : CloudException.Reason.PROTOCOL;
			case 409 -> CloudException.Reason.CONFLICT;
			case 413 -> CloudException.Reason.TOO_LARGE;
			case 429 -> CloudException.Reason.TOO_MANY_ATTEMPTS;
			default -> CloudException.Reason.PROTOCOL;
		};
		Throwable cause = s == 409 ? new ConflictBody(Json.num(m.get("version"), -1)) : null;
		throw new CloudException(r, s, method + " " + path + ": HTTP " + s + " " + error, cause);
	}
}
