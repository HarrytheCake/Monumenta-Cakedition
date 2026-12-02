package io.github.harrythecake.cakecloud;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;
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
	void codesAreEightUnambiguousCharacters() {
		for (int i = 0; i < 200; i++) {
			String c = Api.newCode();
			assertTrue(c.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}"), c);
			assertEquals(8, Api.normalizeCode(c).length());
		}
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
		assertTrue(Api.validKind("confighub.profile"));
		assertFalse(Api.validKind("Confighub"));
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
	void onlyThisPcIsAServer() {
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
		assertEquals("http://localhost:80", String.valueOf(Api.parseServer(" http://localhost ")));
		assertEquals("http://[::1]:9000", String.valueOf(Api.parseServer("http://[::1]:9000")));
		for (String bad : new String[] {"https://127.0.0.1:8253", "http://example.com:8253", "http://192.168.0.2:8253", "http://u:p@127.0.0.1:1",
				"http://127.0.0.1:1/path", "http://127.0.0.1:1/?q=1", "127.0.0.1:8253", "", null}) {
			assertNull(Api.parseServer(bad), String.valueOf(bad));
		}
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
