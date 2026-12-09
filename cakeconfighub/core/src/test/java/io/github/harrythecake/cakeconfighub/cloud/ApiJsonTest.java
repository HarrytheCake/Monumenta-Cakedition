package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiJsonTest {
	@Test
	void typedCodesAreNormalized() {
		assertEquals("ABCD2345", Api.normalizeCode(" abcd-2345 "));
		assertEquals("ABCD2345", Api.normalizeCode("ab cd 23 45"));
		assertNotEquals(Api.newToken(), Api.newToken());
		assertEquals(64, Api.newToken().length());
	}

	@Test
	void documentNamesBecomeFileNamesSafely() {
		assertTrue(Api.validName("Main"));
		assertTrue(Api.validName("Tech packs 科技"));
		for (String bad : new String[] {null, "", ".", "..", " Main", "Main ", "Main.", "a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a|b",
				"a\tb", "x".repeat(65)}) {
			assertFalse(Api.validName(bad), String.valueOf(bad));
		}
		assertTrue(Api.validDevice("123e4567-e89b-12d3-a456-426614174000"));
		assertFalse(Api.validDevice("short"));
	}

	@Test
	void segmentsRoundTrip() {
		for (String s : List.of("Main", "Tech packs 科技", "100%", "a+b&c=d", "~x_y-z.")) {
			String enc = Api.encodeSegment(s);
			assertTrue(enc.matches("[A-Za-z0-9._~%-]*"), enc);
			assertEquals(s, Api.decodeSegment(enc));
		}
		assertNull(Api.decodeSegment("%zz"));
		assertNull(Api.decodeSegment("%C3%28"), "not UTF-8");
	}

	@Test
	void serverAddresses() {
		assertTrue(Api.isLoopback("127.0.0.1"));
		assertTrue(Api.isLoopback("127.5.6.7"));
		assertTrue(Api.isLoopback("::1"));
		assertTrue(Api.isLoopback("[::1]"));
		assertTrue(Api.isLoopback("localhost"));
		assertFalse(Api.isLoopback("0.0.0.0"));
		assertFalse(Api.isLoopback("192.168.1.2"));
		assertFalse(Api.isLoopback("example.com"));
		assertFalse(Api.isLoopback("127.0.0.1.nip.io"));
		assertEquals("http://127.0.0.1:8253", String.valueOf(Api.parseServer("http://127.0.0.1:8253/")));
		assertEquals("http://localhost", String.valueOf(Api.parseServer(" http://localhost ")));
		assertEquals("http://[::1]:9000", String.valueOf(Api.parseServer("http://[::1]:9000")));
		assertEquals("https://cloud.example.org", String.valueOf(Api.parseServer("https://Cloud.Example.org:443/")));
		assertEquals("https://127.0.0.1:8253", String.valueOf(Api.parseServer("https://127.0.0.1:8253")), "https anywhere, this PC too");
		for (String bad : new String[] {"http://example.com:8253", "http://192.168.0.2:8253", "http://u:p@127.0.0.1:1", "https://u@example.org",
				"http://127.0.0.1:1/path", "https://example.org/v1", "http://127.0.0.1:1/?q=1", "https://example.org#x", "ftp://example.org",
				"127.0.0.1:8253", "https://exa mple.org", "", null}) {
			assertNull(Api.parseServer(bad), String.valueOf(bad));
		}
	}

	@Test
	void onlyALinkToTheServersOwnPageOpens() {
		var server = Api.parseServer("https://cloud.example.org");
		String code = "0123456789abcdef".repeat(4);
		assertTrue(Api.validWebLink(server, "https://cloud.example.org/#link=" + code));
		assertTrue(Api.validWebLink(server, "https://cloud.example.org#link=" + code));
		for (String bad : new String[] {"https://evil.example/#link=" + code, "http://cloud.example.org/#link=" + code,
				"https://cloud.example.org:444/#link=" + code, "https://cloud.example.org/x#link=" + code, "https://cloud.example.org/?a=1#link=" + code,
				"https://cloud.example.org/#link=" + code + "&x", "https://cloud.example.org/#link=short", "https://cloud.example.org/", null}) {
			assertFalse(Api.validWebLink(server, bad), String.valueOf(bad));
		}
	}

	@Test
	void serverLimitsStayInsideTheClientsOwn() {
		assertEquals(new Api.Limits(3, 1 << 20, 365), Api.Limits.of(3, 1 << 20, 365));
		assertEquals(Api.Limits.OFFICIAL, Api.Limits.of(0, 0, 0));
		assertEquals(Api.Limits.OFFICIAL.profileBytes(), Api.Limits.of(3, Api.MAX_PROFILE + 1L, 365).profileBytes(), "never above 8 MiB");
		assertEquals(Api.MAX_PROFILE, Api.Limits.of(3, Api.MAX_PROFILE, 365).profileBytes());
	}

	@Test
	void hashesCompareInConstantTimeAndOnlyWhenEqual() {
		String h = Api.hash("abc");
		assertEquals(64, h.length());
		assertTrue(Api.sameHash(h, Api.hash("abc")));
		assertFalse(Api.sameHash(h, Api.hash("abd")));
		assertFalse(Api.sameHash(null, h));
	}

	@Test
	void canonicalJsonIgnoresKeyOrderAndNumberForm() {
		Object a = Json.parse("{ b: 1, a: { y: [1, 2.5], x: \"t\" } }", "a");
		Object b = Json.parse("{\"a\":{\"x\":\"t\",\"y\":[1.0,2.5]},\"b\":1.0}", "b");
		assertEquals(Json.canonical(a), Json.canonical(b));
		assertNotEquals(Json.canonical(a), Json.canonical(Json.parse("{ b: 2, a: { y: [1, 2.5], x: \"t\" } }", "c")));
		Map<String, Object> m = Json.parseObject(Json.write(a, true), "again");
		assertEquals(Json.canonical(a), Json.canonical(m), "write + parse keeps the value");
		assertEquals(Json.canonical(Json.parse("\"a\\u00e9\\n\"", "s")), Json.canonical("aé\n"));
	}
}
