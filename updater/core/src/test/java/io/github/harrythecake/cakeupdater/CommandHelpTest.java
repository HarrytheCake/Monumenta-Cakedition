package io.github.harrythecake.cakeupdater;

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

/** {@code /cakeupdater help}: every line under the root, help listed, every text in en_us, zh_cn and zh_tw. */
class CommandHelpTest {
	private static JsonObject lang(String code) throws Exception {
		try (InputStream in = CommandHelpTest.class.getResourceAsStream("/assets/cakeupdater/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void linesUseTheRoot() {
		String root = "/" + CommandHelp.ROOT;
		assertEquals(root, CommandHelp.LINES.get(0).usage());
		assertTrue(CommandHelp.LINES.stream().anyMatch(l -> l.usage().equals(root + " help")));
		for (CommandHelp.Line l : CommandHelp.LINES) {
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
		CommandHelp.linesWithMusic().forEach(l -> keys.add(l.key()));
		JsonObject en = lang("en_us");
		for (String code : new String[] {"en_us", "zh_cn", "zh_tw"}) {
			JsonObject lang = lang(code);
			for (String key : keys) {
				assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), code + " " + key);
				assertEquals(args(en.get(key).getAsString()), args(lang.get(key).getAsString()), code + " " + key);
			}
		}
	}

	@Test
	void musicLinesFollowResourcePacks() {
		List<CommandHelp.Line> lines = CommandHelp.linesWithMusic();
		assertEquals(CommandHelp.LINES.size() + CommandHelp.MUSIC_LINES.size(), lines.size());
		int rp = lines.indexOf(new CommandHelp.Line("/cakeupdater resourcepacks", "cakeupdater.command.help.resourcepacks"));
		assertEquals(CommandHelp.MUSIC_LINES, lines.subList(rp + 1, rp + 1 + CommandHelp.MUSIC_LINES.size()));
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) {
			n++;
		}
		return n;
	}
}
