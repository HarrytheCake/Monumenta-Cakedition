package io.github.harrythecake.cakecloud.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The client against a hostile server (a tiny {@link HttpServer} on 127.0.0.1 that answers whatever the test sets):
 * long answers, deep JSON, long lists and odd fields are refused, the account label comes back clean.
 */
class HttpCloudLimitsTest {
	/** What the server answers next: status, body bytes, and whether to send them chunked (no Content-Length). */
	record Answer(int status, byte[] body, boolean chunked) {
		static Answer json(String text) {
			return new Answer(200, text.getBytes(StandardCharsets.UTF_8), false);
		}
	}

	HttpServer server;
	final AtomicReference<Answer> next = new AtomicReference<>();
	/** Bytes the server managed to write of the last answer. */
	final AtomicLong written = new AtomicLong();
	HttpCloud cloud;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newFixedThreadPool(2));
		server.createContext("/", this::answer);
		server.start();
		cloud = new HttpCloud("http://127.0.0.1:" + server.getAddress().getPort(), "a".repeat(64));
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	void answer(HttpExchange ex) throws IOException {
		try (ex) {
			ex.getRequestBody().readAllBytes();
			Answer a = next.get();
			written.set(0);
			ex.getResponseHeaders().set("Content-Type", "application/json");
			ex.sendResponseHeaders(a.status(), a.chunked() ? 0 : a.body().length);
			try (OutputStream out = ex.getResponseBody()) {
				for (int off = 0; off < a.body().length; off += 16384) {
					int n = Math.min(16384, a.body().length - off);
					out.write(a.body(), off, n);
					out.flush();
					written.addAndGet(n);
				}
			}
		} catch (IOException e) {
			// the client hung up: expected for answers that are too long
		}
	}

	static String padded(int totalBytes) {
		// {"service":"cakecloud-test","pad":"aaa…"} of exactly totalBytes bytes
		String head = "{\"service\":\"" + Api.SERVICE + "\",\"pad\":\"";
		return head + "a".repeat(totalBytes - head.length() - 2) + "\"}";
	}

	@Test
	void anAnswerUpToTheLimitIsRead() throws Exception {
		next.set(Answer.json(padded(Api.MAX_MESSAGE)));
		assertEquals(Api.SERVICE, cloud.hello().get("service"));
	}

	@Test
	void aLongerAnswerIsRefusedByItsLength() {
		next.set(Answer.json(padded(Api.MAX_MESSAGE + 1)));
		CloudException e = assertThrows(CloudException.class, () -> cloud.hello());
		assertEquals(CloudException.Reason.TOO_LARGE, e.reason);
	}

	@Test
	void aHugeChunkedAnswerIsCutOffWithoutReadingItAll() {
		byte[] huge = new byte[64 * 1024 * 1024];  // 64 MiB, no Content-Length
		java.util.Arrays.fill(huge, (byte) ' ');
		next.set(new Answer(200, huge, true));
		long t0 = System.nanoTime();
		CloudException e = assertThrows(CloudException.class, () -> cloud.hello());
		assertEquals(CloudException.Reason.TOO_LARGE, e.reason);
		assertTrue(System.nanoTime() - t0 < 15_000_000_000L, "refused quickly");
		// the client stopped reading: the server got nowhere near the end (socket buffers hold a few MiB at most)
		assertTrue(written.get() < huge.length / 2, "server wrote " + written.get() + " bytes");
	}

	@Test
	void deepJsonIsAProtocolErrorNotAStackOverflow() {
		next.set(Answer.json("[".repeat(200_000)));
		CloudException e = assertThrows(CloudException.class, () -> cloud.hello());
		assertEquals(CloudException.Reason.PROTOCOL, e.reason);
	}

	Map<String, Object> entry(Object kind, Object name, Object version, Object changed) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("kind", kind);
		m.put("name", name);
		m.put("version", version);
		m.put("changed", changed);
		return m;
	}

	void listAnswer(List<Object> docs) {
		next.set(Answer.json(Json.write(Map.of("documents", docs), false)));
	}

	@Test
	void aListHoldsAtMostMaxListDocuments() throws Exception {
		List<Object> docs = new ArrayList<>();
		for (int i = 0; i < Api.MAX_LIST; i++) {
			docs.add(entry(Api.KIND_PROFILE, "P" + i, 1, "2026-12-08T00:00:00Z"));
		}
		listAnswer(docs);
		assertEquals(Api.MAX_LIST, cloud.list(Api.KIND_PROFILE).size());
		docs.add(entry(Api.KIND_PROFILE, "one more", 1, null));
		listAnswer(docs);
		assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.list(Api.KIND_PROFILE)).reason);
	}

	@Test
	void listEntriesWithOddFieldsAreRefused() throws Exception {
		List<Map<String, Object>> bad = List.of(
				entry(Api.KIND_PROFILE, 42, 1, null),                                  // name not a string
				entry(Api.KIND_PROFILE, "a/b", 1, null),                               // name not a valid file name
				entry(Api.KIND_PROFILE, "x".repeat(65), 1, null),                      // name too long
				entry(List.of(), "Main", 1, null),                                     // kind not a string
				entry(Api.KIND_PROFILE, "Main", "1", null),                            // version not a number
				entry(Api.KIND_PROFILE, "Main", -3, null),                             // negative version
				entry(Api.KIND_PROFILE, "Main", 1, "t".repeat(Api.MAX_FIELD + 1)),     // oversized text
				entry(Api.KIND_PROFILE, "Main", 1, Map.of("x", 1)));                   // text not a string
		for (Map<String, Object> e : bad) {
			listAnswer(List.of(e));
			assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.list(Api.KIND_PROFILE), e.toString()).reason);
		}
		listAnswer(List.of("not an object"));
		assertThrows(CloudException.class, () -> cloud.list(Api.KIND_PROFILE));
		// other kinds than the one asked for are left out
		listAnswer(List.of(entry("other.kind", "X", 1, null), entry(Api.KIND_PROFILE, "Main", 2, null)));
		assertEquals(List.of(new HttpCloud.DocInfo(Api.KIND_PROFILE, "Main", 2, null)), cloud.list(Api.KIND_PROFILE));
	}

	@Test
	void pairingKeepsOnlyACleanLabelAndAUsableToken() throws Exception {
		Map<String, Object> ok = new LinkedHashMap<>();
		ok.put("token", "b".repeat(64));
		ok.put("account", "0123456789abcdef01234567");
		ok.put("label", "§c§lRed\u0000 PCs\n\u202e" + "x".repeat(200));
		next.set(Answer.json(Json.write(ok, false)));
		HttpCloud.Pairing p = cloud.pair("ABCD-2345", "device-aaaa-0001");
		assertEquals("b".repeat(64), p.token());
		assertEquals(("Red PCs" + "x".repeat(200)).substring(0, Api.MAX_SHOWN), p.label());

		for (String[] bad : new String[][] {{"token", "short"}, {"token", "a b\r\nX-Evil: 1" + "c".repeat(20)}, {"account", "../x"},
				{"label", "y".repeat(Api.MAX_FIELD + 1)}}) {
			Map<String, Object> m = new LinkedHashMap<>(ok);
			m.put(bad[0], bad[1]);
			next.set(Answer.json(Json.write(m, false)));
			assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.pair("ABCD-2345", "device-aaaa-0001"),
					bad[0]).reason);
		}
		Map<String, Object> m = new LinkedHashMap<>(ok);
		m.put("label", 7);
		next.set(Answer.json(Json.write(m, false)));
		assertThrows(CloudException.class, () -> cloud.pair("ABCD-2345", "device-aaaa-0001"), "label not a string");
	}

	@Test
	void anErrorCodeFromTheServerIsCleanedBeforeItReachesTheLog() {
		next.set(new Answer(500, Json.write(Map.of("error", "§4boom\n" + "z".repeat(5000)), false).getBytes(StandardCharsets.UTF_8), false));
		CloudException e = assertThrows(CloudException.class, () -> cloud.hello());
		assertEquals(CloudException.Reason.PROTOCOL, e.reason);
		assertTrue(!e.getMessage().contains("\n") && !e.getMessage().contains("§") && e.getMessage().length() < 200, e.getMessage());
	}
}
