package io.github.harrythecake.cakelua;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.Permission;
import io.github.harrythecake.cakelua.packs.Reason;
import io.github.harrythecake.cakelua.sandbox.Failure;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code /cakelua help} and every text the screens build from keys: in en_us, zh_cn and zh_tw, with the same %s. */
class LangTest {
	private static JsonObject lang(String code) throws Exception {
		try (InputStream in = LangTest.class.getResourceAsStream("/assets/cakelua/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void helpLinesUseTheRoot() {
		String root = "/" + CommandHelp.ROOT;
		assertEquals(root, CommandHelp.LINES.get(0).usage());
		assertTrue(CommandHelp.LINES.stream().anyMatch(l -> l.usage().equals(root + " help")));
		for (CommandHelp.Line l : CommandHelp.LINES) {
			assertTrue(l.usage().equals(root) || l.usage().startsWith(root + " "), l.usage());
		}
	}

	@Test
	void everyKeyInEveryLanguage() throws Exception {
		List<String> keys = new ArrayList<>();
		keys.add(CommandHelp.TITLE);
		CommandHelp.LINES.forEach(l -> keys.add(l.key()));
		Reason.keys().forEach(k -> keys.add("cakelua.reason." + k));
		for (Permission p : Permission.values()) keys.add(p.langKey());
		for (PackManager.State s : PackManager.State.values()) keys.add("cakelua.state." + s.name().toLowerCase(Locale.ROOT));
		for (Failure.Kind k : Failure.Kind.values()) keys.add("cakelua.failure." + k.name().toLowerCase(Locale.ROOT));
		JsonObject en = lang("en_us");
		for (String code : new String[]{"en_us", "zh_cn", "zh_tw"}) {
			JsonObject lang = lang(code);
			for (String key : keys) assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), code + " " + key);
			assertEquals(en.keySet(), lang.keySet(), code + " has the same keys as en_us");
			for (String key : en.keySet()) {
				assertEquals(args(en.get(key).getAsString()), args(lang.get(key).getAsString()), code + " " + key);
			}
		}
		// en_us says the same as the English the logs use (filling each %s with "%s" gives the template back)
		for (String k : Reason.keys()) {
			String text = en.get("cakelua.reason." + k).getAsString();
			Object[] same = new Object[args(text)];
			java.util.Arrays.fill(same, "%s");
			assertEquals(text, Reason.of(k, same).english(), k);
		}
		assertFalse(keys.isEmpty());
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) n++;
		return n;
	}
}
