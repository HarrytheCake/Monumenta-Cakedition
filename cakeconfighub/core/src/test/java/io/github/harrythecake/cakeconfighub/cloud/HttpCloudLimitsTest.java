package io.github.harrythecake.cakeconfighub.cloud;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.harrythecake.cakeconfighub.json.Json;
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
	record Answer(int status, byte[] body, boolean chunked, String encoding) {
		Answer(int status, byte[] body, boolean chunked) {
			this(status, body, chunked, null);
		}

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
			if (a.encoding() != null) {
				ex.getResponseHeaders().set("Content-Encoding", a.encoding());
			}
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
		// {"service":"cakecloud","protocol":1,"pad":"aaa…"} of exactly totalBytes bytes
		String head = "{\"service\":\"" + Api.SERVICE + "\",\"protocol\":1,\"pad\":\"";
		return head + "a".repeat(totalBytes - head.length() - 2) + "\"}";
	}

	@Test
	void anAnswerUpToTheLimitIsRead() throws Exception {
		next.set(Answer.json(padded(Api.MAX_MESSAGE)));
		assertEquals(Api.Limits.OFFICIAL, cloud.hello().limits(), "no limits sent: the official ones");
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

	Map<String, Object> entry(Object slot, Object name, Object version, Object changed) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("slot", slot);
		m.put("name", name);
		m.put("version", version);
		m.put("changed", changed);
		return m;
	}

	void listAnswer(List<Object> slots, long max) {
		next.set(Answer.json(Json.write(Map.of("profiles", slots, "max", max), false)));
	}

	@Test
	void aListHoldsAtMostMaxListProfiles() throws Exception {
		List<Object> slots = new ArrayList<>();
		for (int i = 1; i <= Api.MAX_LIST; i++) {
			slots.add(entry(i, "P" + i, 1, "2026-12-08T00:00:00Z"));
		}
		listAnswer(slots, 100);
		assertEquals(Api.MAX_LIST, cloud.profiles().profiles().size());
		slots.add(entry(101, "one more", 1, null));
		listAnswer(slots, 100);
		assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.profiles()).reason);
	}

	@Test
	void slotEntriesWithOddFieldsAreRefused() throws Exception {
		List<List<Object>> bad = List.of(
				List.of(entry(1, 42, 1, null)),                                    // name not a string
				List.of(entry(1, "a/b", 1, null)),                                 // name not a valid file name
				List.of(entry(1, "x".repeat(65), 1, null)),                        // name too long
				List.of(entry("1", "Main", 1, null)),                              // slot not a number
				List.of(entry(4, "Main", 1, null)),                                // slot above max
				List.of(entry(0, "Main", 1, null)),                                // slot 0
				List.of(entry(1, "Main", 1, null), entry(1, "Other", 1, null)),    // two in one slot
				List.of(entry(1, "Main", 1, null), entry(2, "Main", 1, null)),     // one name twice
				List.of(entry(1, "Main", "1", null)),                              // version not a number
				List.of(entry(1, "Main", -3, null)),                               // negative version
				List.of(entry(1, "Main", 1, "t".repeat(Api.MAX_FIELD + 1))),       // oversized text
				List.of(entry(1, "Main", 1, Map.of("x", 1))));                     // text not a string
		for (List<Object> e : bad) {
			listAnswer(e, 3);
			assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.profiles(), e.toString()).reason);
		}
		listAnswer(List.of("not an object"), 3);
		assertThrows(CloudException.class, () -> cloud.profiles());
		listAnswer(List.of(), 0);
		assertThrows(CloudException.class, () -> cloud.profiles(), "max 0");
		listAnswer(List.of(entry(2, "Second", 4, null), entry(1, "Main", 2, null)), 3);
		HttpCloud.Slots s = cloud.profiles();
		assertEquals(List.of(1, 2), s.profiles().stream().map(HttpCloud.Slot::slot).toList(), "sorted by slot");
		assertEquals(3, s.max());
	}

	@Test
	void aWebLinkToAnotherSiteIsRefused() {
		next.set(Answer.json(Json.write(Map.of("url", "https://evil.example/#link=" + "a".repeat(64)), false)));
		assertEquals(CloudException.Reason.PROTOCOL, assertThrows(CloudException.class, () -> cloud.webLink()).reason);
	}

	@Test
	void aGzipBombIsRefused() {
		byte[] bomb = Gzip.pack(new byte[Api.MAX_MESSAGE * 4]);
		next.set(new Answer(200, bomb, false, "gzip"));
		assertEquals(CloudException.Reason.TOO_LARGE, assertThrows(CloudException.class, () -> cloud.me()).reason);
	}

	@Test
	void pairingKeepsOnlyACleanLabelAndAUsableToken() throws Exception {
		Map<String, Object> ok = new LinkedHashMap<>();
		ok.put("token", "b".repeat(64));
		ok.put("account", "0123456789abcdef01234567");
		ok.put("label", "§c§lRed\u0000 PCs\n\u202e" + "x".repeat(200));
		next.set(Answer.json(Json.write(ok, false)));
		HttpCloud.SignedIn p = cloud.pair("ABCD-2345", "device-aaaa-0001");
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
		CloudException e = assertThrows(CloudException.class, () -> cloud.me());
		assertEquals(CloudException.Reason.PROTOCOL, e.reason);
		assertTrue(!e.getMessage().contains("\n") && !e.getMessage().contains("§") && e.getMessage().length() < 200, e.getMessage());
	}
}
