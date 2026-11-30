package io.github.harrythecake.cakeui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@code /cakeui help}: every line under the root, help listed, every text in en_us, zh_cn and zh_tw. */
class CommandHelpTest {
	private static JsonObject lang(String code) throws Exception {
		try (InputStream in = CommandHelpTest.class.getResourceAsStream("/assets/cakeui/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void linesUseTheRoot() {
		String root = "/" + CommandHelp.ROOT;
		assertEquals(root, CommandHelp.LINES.get(0).usage());
		assertTrue(CommandHelp.LINES.stream().anyMatch(l -> l.usage().equals(root + " help")));
		List<CommandHelp.Line> all = new ArrayList<>(CommandHelp.LINES);
		all.addAll(CommandHelp.LINES_1_20_4);
		for (CommandHelp.Line l : all) {
			assertTrue(l.usage().equals(root) || l.usage().startsWith(root + " "), l.usage());
			for (String old : CommandHelp.OLD_ROOTS) {
				assertFalse(l.usage().equals("/" + old) || l.usage().startsWith("/" + old + " "), l.usage());
			}
		}
	}

	@Test
	void everyTextTranslated() throws Exception {
		List<String> keys = new ArrayList<>();
		keys.add(CommandHelp.TITLE);
		keys.add("cakeui.command.reloaded");
		CommandHelp.LINES.forEach(l -> keys.add(l.key()));
		CommandHelp.LINES_1_20_4.forEach(l -> keys.add(l.key()));
		for (String k : new String[] {"now", "none", "hiddenTag", "hiddenList", "hidden", "alreadyHidden", "shown", "notHidden", "shownAll",
				"fake", "fakeSample", "fakeClear", "unknown", "note"}) {
			keys.add("cakeui.command.effects." + k);
		}
		JsonObject en = lang("en_us");
		for (String code : new String[] {"en_us", "zh_cn", "zh_tw"}) {
			JsonObject lang = lang(code);
			for (String key : keys) {
				assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), code + " " + key);
				assertEquals(args(en.get(key).getAsString()), args(lang.get(key).getAsString()), code + " " + key);
			}
		}
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) {
			n++;
		}
		return n;
	}
}
