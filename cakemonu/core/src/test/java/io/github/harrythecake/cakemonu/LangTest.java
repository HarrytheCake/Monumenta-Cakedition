package io.github.harrythecake.cakemonu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** en_us, zh_cn and zh_tw have the same keys, and the same number of %s in each text. */
class LangTest {
	static JsonObject lang(String code) throws Exception {
		try (InputStream in = LangTest.class.getResourceAsStream("/assets/cakemonu/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void sameKeysAndArguments() throws Exception {
		JsonObject en = lang("en_us");
		for (String code : new String[] {"zh_cn", "zh_tw"}) {
			JsonObject other = lang(code);
			assertEquals(new TreeSet<>(en.keySet()), new TreeSet<>(other.keySet()), code);
			for (Map.Entry<String, com.google.gson.JsonElement> e : en.entrySet()) {
				assertEquals(args(e.getValue().getAsString()), args(other.get(e.getKey()).getAsString()), code + " " + e.getKey());
			}
		}
		Set<String> keys = en.keySet();
		assertTrue(keys.size() > 10);
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) {
			n++;
		}
		return n;
	}
}
