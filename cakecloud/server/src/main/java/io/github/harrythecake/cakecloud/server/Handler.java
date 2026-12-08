package io.github.harrythecake.cakecloud.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.json.Json5Exception;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every {@code /v1/…} request (see {@link Api} for the list). Order of checks: the peer must be this PC, the Host header
 * must name this PC (a web page can't reach the server through a DNS trick), the body must fit, then the route and its
 * token.
 */
final class Handler implements HttpHandler {
	private static final int MAX_FAILED_PAIRS_PER_MINUTE = 10;

	private final Store store;
	private final Clock clock;
	private final Deque<Instant> failedPairs = new ArrayDeque<>();

	Handler(Store store, Clock clock) {
		this.store = store;
		this.clock = clock;
	}

	@Override
	public void handle(HttpExchange ex) throws IOException {
		try (ex) {
			try {
				route(ex);
			} catch (Store.Refused r) {
				Map<String, Object> m = new LinkedHashMap<>();
				m.put("error", r.error);
				if (r.version >= 0) {
					m.put("version", r.version);
				}
				send(ex, r.status, m);
			} catch (Json5Exception e) {
				// bad JSON, also nested deeper than Json5.MAX_DEPTH
				send(ex, 400, Map.of("error", "bad_request"));
			} catch (RuntimeException e) {
				System.err.println("[cakecloud] " + ex.getRequestMethod() + " " + ex.getRequestURI().getRawPath() + " failed: " + e);
				send(ex, 500, Map.of("error", "server"));
			} catch (StackOverflowError | OutOfMemoryError e) {
				// backstop: answer and close the exchange instead of losing a pool thread with the request left hanging
				System.err.println("[cakecloud] " + ex.getRequestMethod() + " " + ex.getRequestURI().getRawPath() + " failed: " + e.getClass().getSimpleName());
				try {
					send(ex, 500, Map.of("error", "server"));
				} catch (IOException | RuntimeException | Error ignored) {
					// the answer may have started already; closing the exchange is what matters
				}
			}
		}
	}

	private void route(HttpExchange ex) throws IOException {
		InetAddress peer = ex.getRemoteAddress().getAddress();
		if (peer == null || !peer.isLoopbackAddress()) {
			throw new Store.Refused(403, "forbidden");
		}
		String host = ex.getRequestHeaders().getFirst("Host");
		if (host == null || !Api.isLoopback(hostOnly(host))) {
			throw new Store.Refused(403, "forbidden");
		}
		String method = ex.getRequestMethod();
		String raw = ex.getRequestURI().getRawPath();
		if (raw == null || !raw.startsWith(Api.PREFIX + "/") && !raw.equals(Api.PREFIX)) {
			throw new Store.Refused(404, "not_found");
		}
		List<String> seg = new ArrayList<>();
		for (String s : raw.substring(Api.PREFIX.length()).split("/")) {
			if (!s.isEmpty()) {
				String d = Api.decodeSegment(s);
				if (d == null) {
					throw new Store.Refused(400, "bad_request");
				}
				seg.add(d);
			}
		}
		Map<String, Object> body = readBody(ex, method);

		if (seg.size() == 1 && seg.get(0).equals("hello")) {
			only(method, "GET");
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("service", Api.SERVICE);
			m.put("version", Api.VERSION);
			m.put("time", clock.instant().toString());
			send(ex, 200, m);
			return;
		}
		if (seg.size() == 1 && seg.get(0).equals("pair")) {
			only(method, "POST");
			pair(ex, body);
			return;
		}

		Store.Caller caller = store.caller(bearer(ex));
		if (caller == null) {
			throw new Store.Refused(401, "unauthorized");
		}
		String account = caller.account().id();
		if (seg.size() == 1 && seg.get(0).equals("me")) {
			only(method, "GET");
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("account", account);
			m.put("label", caller.account().label());
			m.put("device", caller.device().device());
			m.put("devices", caller.account().devices().size());
			send(ex, 200, m);
		} else if (seg.size() == 1 && seg.get(0).equals("unpair")) {
			only(method, "POST");
			store.unpair(caller);
			send(ex, 200, Map.of("ok", true));
		} else if (seg.size() == 1 && seg.get(0).equals("documents")) {
			only(method, "GET");
			String kind = query(ex, "kind");
			if (kind != null && !Api.validKind(kind)) {
				throw new Store.Refused(400, "bad_request");
			}
			List<Object> docs = new ArrayList<>();
			for (Store.Doc d : store.list(account, kind)) {
				Map<String, Object> m = new LinkedHashMap<>();
				m.put("kind", d.kind());
				m.put("name", d.name());
				m.put("version", d.version());
				m.put("changed", d.changed());
				m.put("size", d.size());
				docs.add(m);
			}
			send(ex, 200, Map.of("documents", docs));
		} else if (seg.size() == 3 && seg.get(0).equals("documents")) {
			String kind = seg.get(1);
			String name = seg.get(2);
			if (!Api.validKind(kind) || !Api.validName(name)) {
				throw new Store.Refused(400, "bad_request");
			}
			switch (method) {
				case "GET" -> {
					Store.Doc d = store.get(account, kind, name);
					if (d == null) {
						throw new Store.Refused(404, "not_found");
					}
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("kind", d.kind());
					m.put("name", d.name());
					m.put("version", d.version());
					m.put("changed", d.changed());
					m.put("body", d.body());
					send(ex, 200, m);
				}
				case "PUT" -> {
					if (body == null || !(body.get("base") instanceof Number base) || base.longValue() < 0) {
						throw new Store.Refused(400, "bad_request");
					}
					Map<String, Object> doc = Json.obj(body.get("body"));
					if (doc == null) {
						throw new Store.Refused(400, "bad_request");
					}
					Store.Doc d = store.put(account, kind, name, base.longValue(), doc);
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("version", d.version());
					m.put("changed", d.changed());
					send(ex, 200, m);
				}
				case "DELETE" -> {
					String base = query(ex, "base");
					long b;
					try {
						b = Long.parseLong(base == null ? "" : base);
					} catch (NumberFormatException e) {
						throw new Store.Refused(400, "bad_request");
					}
					store.delete(account, kind, name, b);
					send(ex, 200, Map.of("ok", true));
				}
				default -> throw new Store.Refused(405, "method_not_allowed");
			}
		} else {
			throw new Store.Refused(404, "not_found");
		}
	}

	private void pair(HttpExchange ex, Map<String, Object> body) throws IOException {
		synchronized (failedPairs) {
			Instant cutoff = clock.instant().minusSeconds(60);
			while (!failedPairs.isEmpty() && failedPairs.peekFirst().isBefore(cutoff)) {
				failedPairs.removeFirst();
			}
			if (failedPairs.size() >= MAX_FAILED_PAIRS_PER_MINUTE) {
				throw new Store.Refused(429, "too_many_attempts");
			}
		}
		if (body == null || Json.str(body.get("code")) == null || Json.str(body.get("device")) == null) {
			throw new Store.Refused(400, "bad_request");
		}
		Store.Account[] account = new Store.Account[1];
		String token;
		try {
			token = store.pair(Json.str(body.get("code")), Json.str(body.get("device")), account);
		} catch (Store.Refused r) {
			if (r.status == 403) {
				synchronized (failedPairs) {
					failedPairs.addLast(clock.instant());
				}
			}
			throw r;
		}
		System.out.println("[cakecloud] paired a device with account \"" + account[0].label() + "\" (" + account[0].id() + ")");
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("token", token);
		m.put("account", account[0].id());
		m.put("label", account[0].label());
		send(ex, 200, m);
	}

	private static void only(String method, String allowed) {
		if (!method.equals(allowed)) {
			throw new Store.Refused(405, "method_not_allowed");
		}
	}

	private static String bearer(HttpExchange ex) {
		String h = ex.getRequestHeaders().getFirst("Authorization");
		if (h == null || !h.regionMatches(true, 0, "Bearer ", 0, 7)) {
			return null;
		}
		return h.substring(7).trim();
	}

	private static String query(HttpExchange ex, String key) {
		String q = ex.getRequestURI().getRawQuery();
		if (q == null) {
			return null;
		}
		for (String part : q.split("&")) {
			int eq = part.indexOf('=');
			String k = Api.decodeSegment(eq < 0 ? part : part.substring(0, eq));
			if (key.equals(k)) {
				return eq < 0 ? "" : Api.decodeSegment(part.substring(eq + 1));
			}
		}
		return null;
	}

	/** "127.0.0.1:8253" → "127.0.0.1", "[::1]:8253" → "::1", "localhost" → "localhost". */
	static String hostOnly(String host) {
		String h = host.trim();
		if (h.startsWith("[")) {
			int end = h.indexOf(']');
			return end < 0 ? "" : h.substring(1, end);
		}
		int colon = h.indexOf(':');
		return colon < 0 ? h : h.substring(0, colon);
	}

	private static Map<String, Object> readBody(HttpExchange ex, String method) throws IOException {
		if (!method.equals("POST") && !method.equals("PUT")) {
			return null;
		}
		byte[] bytes;
		try (InputStream in = ex.getRequestBody()) {
			bytes = in.readNBytes(Api.MAX_MESSAGE + 1);
		}
		if (bytes.length > Api.MAX_MESSAGE) {
			throw new Store.Refused(413, "too_large");
		}
		if (bytes.length == 0) {
			return null;
		}
		Object parsed = Json.parse(new String(bytes, StandardCharsets.UTF_8), "request");
		if (!(parsed instanceof Map)) {
			throw new Store.Refused(400, "bad_request");
		}
		return Json.obj(parsed);
	}

	static void send(HttpExchange ex, int status, Map<String, Object> body) throws IOException {
		byte[] bytes = Json.write(body, false).getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		ex.getResponseHeaders().set("Cache-Control", "no-store");
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}
}
