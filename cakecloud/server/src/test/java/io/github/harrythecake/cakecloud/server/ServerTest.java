package io.github.harrythecake.cakecloud.server;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The test server over real HTTP on 127.0.0.1, port 0 (a free one), data in a temporary folder. */
class ServerTest {
	@TempDir
	Path dir;
	CakeCloudServer server;
	final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

	@BeforeEach
	void start() throws IOException {
		server = CakeCloudServer.start("127.0.0.1", 0, dir.resolve("data"), Clock.systemUTC());
	}

	@AfterEach
	void stop() throws IOException {
		server.close();
	}

	record Answer(int status, Map<String, Object> body) {
	}

	Answer call(String method, String path, String token, Object body) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(server.baseUrl() + Api.PREFIX + path));
		if (token != null) {
			b.header("Authorization", "Bearer " + token);
		}
		b.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
				: HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : Json.write(body, false)));
		HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
		return new Answer(r.statusCode(), Json.parseObject(r.body(), "answer"));
	}

	String pairNew(String label) throws Exception {
		Store.Account a = server.store().createAccount(label);
		String code = server.store().newCode(a.id());
		Answer r = call("POST", "/pair", null, Map.of("code", code, "device", "device-aaaa-0001"));
		assertEquals(200, r.status());
		return (String) r.body().get("token");
	}

	Map<String, Object> put(long base, Object value) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("base", base);
		m.put("body", Map.of("format", 1, "settings", Map.of("minecraft:fov", Map.of("type", "number", "value", value))));
		return m;
	}

	@Test
	void helloNeedsNoToken() throws Exception {
		Answer r = call("GET", "/hello", null, null);
		assertEquals(200, r.status());
		assertEquals(Api.SERVICE, r.body().get("service"));
	}

	@Test
	void aPairingCodeWorksOnceOnly() throws Exception {
		Store.Account a = server.store().createAccount("My PCs");
		String code = server.store().newCode(a.id());
		Answer first = call("POST", "/pair", null, Map.of("code", code.toLowerCase().replace("-", " "), "device", "device-aaaa-0001"));
		assertEquals(200, first.status(), "typed in lower case with a space instead of the dash");
		assertEquals(a.id(), first.body().get("account"));
		Answer again = call("POST", "/pair", null, Map.of("code", code, "device", "device-bbbb-0002"));
		assertEquals(403, again.status());
		assertEquals("bad_code", again.body().get("error"));
	}

	@Test
	void tenWrongCodesAMinuteAreEnough() throws Exception {
		for (int i = 0; i < 10; i++) {
			assertEquals(403, call("POST", "/pair", null, Map.of("code", "AAAA-AAAA", "device", "device-aaaa-0001")).status());
		}
		assertEquals(429, call("POST", "/pair", null, Map.of("code", "AAAA-AAAA", "device", "device-aaaa-0001")).status());
	}

	@Test
	void documentsNeedAToken() throws Exception {
		assertEquals(401, call("GET", "/documents", null, null).status());
		assertEquals(401, call("GET", "/documents", "not-a-token", null).status());
		assertEquals(401, call("PUT", "/documents/confighub.profile/Main", "x", put(0, 80)).status());
	}

	@Test
	void putWithStaleBaseIsAConflict() throws Exception {
		String t = pairNew("A");
		Answer first = call("PUT", "/documents/confighub.profile/Main", t, put(0, 80));
		assertEquals(200, first.status());
		long v1 = ((Number) first.body().get("version")).longValue();
		Answer second = call("PUT", "/documents/confighub.profile/Main", t, put(v1, 90));
		assertEquals(200, second.status());
		Answer stale = call("PUT", "/documents/confighub.profile/Main", t, put(v1, 100));
		assertEquals(409, stale.status());
		assertEquals(((Number) second.body().get("version")).longValue(), ((Number) stale.body().get("version")).longValue(), "a conflict tells the current version");
		Answer newAgain = call("PUT", "/documents/confighub.profile/Main", t, put(0, 100));
		assertEquals(409, newAgain.status(), "base 0 = \"it doesn't exist yet\"");
		Answer got = call("GET", "/documents/confighub.profile/Main", t, null);
		assertEquals(200, got.status());
		assertTrue(Json.canonical(got.body().get("body")).contains("\"value\":90"));
	}

	@Test
	void accountsDontSeeEachOther() throws Exception {
		String a = pairNew("A");
		String b = pairNew("B");
		assertEquals(200, call("PUT", "/documents/confighub.profile/Main", a, put(0, 80)).status());
		assertEquals(404, call("GET", "/documents/confighub.profile/Main", b, null).status());
		Answer listB = call("GET", "/documents", b, null);
		assertEquals(0, ((java.util.List<?>) listB.body().get("documents")).size());
	}

	@Test
	void namesAreEncodedAndChecked() throws Exception {
		String t = pairNew("A");
		String name = "Tech packs 科技";
		assertEquals(200, call("PUT", "/documents/confighub.profile/" + Api.encodeSegment(name), t, put(0, 80)).status());
		Answer list = call("GET", "/documents?kind=confighub.profile", t, null);
		assertTrue(Json.canonical(list.body()).contains(name));
		assertEquals(400, call("GET", "/documents/confighub.profile/" + Api.encodeSegment("a:b"), t, null).status());
		assertEquals(400, call("GET", "/documents/Bad%20Kind/Main", t, null).status());
	}

	@Test
	void tooLargeBodiesAreRefused() throws Exception {
		String t = pairNew("A");
		String big = "{\"base\":0,\"body\":{\"x\":\"" + "a".repeat(Api.MAX_BODY + 8192) + "\"}}";
		Answer r = call("PUT", "/documents/confighub.profile/Main", t, big);
		assertEquals(413, r.status());
	}

	@Test
	void deeplyNestedBodiesAreABadRequestNotAHang() throws Exception {
		// ~200 KB of '[' used to throw StackOverflowError on a pool thread: no answer, the request hung
		String deep = "{\"base\":0,\"body\":{\"x\":" + "[".repeat(200_000) + "}}";
		Answer r = call("POST", "/pair", null, deep);
		assertEquals(400, r.status());
		String t = pairNew("A");
		assertEquals(400, call("PUT", "/documents/confighub.profile/Main", t, deep).status());
		// the server still answers afterwards (no pool thread lost)
		for (int i = 0; i < 6; i++) {
			assertEquals(200, call("GET", "/hello", null, null).status());
		}
		assertEquals(404, call("GET", "/documents/confighub.profile/Main", t, null).status(), "nothing was stored");
	}

	@Test
	void unpairStopsTheToken() throws Exception {
		String t = pairNew("A");
		assertEquals(200, call("GET", "/me", t, null).status());
		assertEquals(200, call("POST", "/unpair", t, Map.of()).status());
		assertEquals(401, call("GET", "/me", t, null).status());
	}

	@Test
	void dataSurvivesARestart() throws Exception {
		String t = pairNew("A");
		assertEquals(200, call("PUT", "/documents/confighub.profile/Main", t, put(0, 80)).status());
		server.close();
		server = CakeCloudServer.start("127.0.0.1", 0, dir.resolve("data"), Clock.systemUTC());
		Answer got = call("GET", "/documents/confighub.profile/Main", t, null);
		assertEquals(200, got.status());
		assertFalse(Files.readString(dir.resolve("data").resolve("accounts.json")).contains(t), "only the token's hash is stored");
	}

	@Test
	void oneServerPerDataFolder() {
		assertThrows(IOException.class, () -> CakeCloudServer.start("127.0.0.1", 0, dir.resolve("data"), Clock.systemUTC()));
	}

	@Test
	void aHostHeaderNotNamingThisPcIsRefused() throws Exception {
		assertEquals(403, rawStatus("evil.example.com"));
		assertEquals(403, rawStatus("192.168.1.10:" + server.port()));
		assertEquals(200, rawStatus("127.0.0.1:" + server.port()));
		assertEquals(200, rawStatus("localhost:" + server.port()));
	}

	/** GET /v1/hello over a plain socket with a chosen Host header (Java's HttpClient won't set one). */
	int rawStatus(String host) throws IOException {
		try (Socket s = new Socket(InetAddress.getLoopbackAddress(), server.port())) {
			OutputStream out = s.getOutputStream();
			out.write(("GET /v1/hello HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
			out.flush();
			InputStream in = s.getInputStream();
			ByteArrayOutputStream buf = new ByteArrayOutputStream();
			in.transferTo(buf);
			String first = buf.toString(StandardCharsets.US_ASCII).lines().findFirst().orElse("");
			return Integer.parseInt(first.split(" ")[1]);
		}
	}

	@Test
	void onlyLoopbackAddressesAreBound() {
		assertThrows(IllegalArgumentException.class, () -> CakeCloudServer.start("0.0.0.0", 0, dir.resolve("other"), Clock.systemUTC()));
		assertThrows(IllegalArgumentException.class, () -> CakeCloudServer.start("192.168.1.10", 0, dir.resolve("other"), Clock.systemUTC()));
		assertThrows(IllegalArgumentException.class, () -> CakeCloudServer.start("::", 0, dir.resolve("other"), Clock.systemUTC()));
		assertThrows(IllegalArgumentException.class, () -> CakeCloudServer.start("example.com", 0, dir.resolve("other"), Clock.systemUTC()));
		assertNotNull(server.baseUrl());
		assertTrue(server.baseUrl().startsWith("http://127.0.0.1:"));
	}

	@Test
	void consoleCommandsWork() {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		java.io.PrintStream out = new java.io.PrintStream(bytes, true, StandardCharsets.UTF_8);
		assertTrue(server.command("pair \"My PCs\"", out));
		assertTrue(server.command("accounts", out));
		assertTrue(server.command("code My PCs", out));
		assertFalse(server.command("stop", out));
		String text = bytes.toString(StandardCharsets.UTF_8);
		assertTrue(text.contains("Pairing code"), text);
		assertTrue(text.contains("\"My PCs\""), text);
		assertTrue(text.contains("pairing code for \"My PCs\""), text);
	}
}
