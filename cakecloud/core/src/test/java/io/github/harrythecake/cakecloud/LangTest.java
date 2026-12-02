package io.github.harrythecake.cakecloud;

import io.github.harrythecake.cakecloud.client.CloudException;
import io.github.harrythecake.cakecloud.json.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The lang files (ADR 0015 help lines, every error message) and the command help. */
class LangTest {
	static final List<String> LANGS = List.of("en_us", "zh_cn", "zh_tw");

	static Map<String, Object> lang(String code) throws IOException {
		try (InputStream in = LangTest.class.getResourceAsStream("/assets/cakecloud/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8), code);
		}
	}

	@Test
	void everyLanguageHasTheSameKeys() throws IOException {
		Map<String, Object> en = lang("en_us");
		for (String l : LANGS) {
			assertEquals(new java.util.TreeSet<>(en.keySet()), new java.util.TreeSet<>(lang(l).keySet()), l);
		}
	}

	@Test
	void everyHelpLineAndErrorIsTranslated() throws IOException {
		for (String l : LANGS) {
			Map<String, Object> m = lang(l);
			assertTrue(m.containsKey(CommandHelp.TITLE), l);
			for (CommandHelp.Line line : CommandHelp.LINES) {
				assertTrue(m.containsKey(line.key()), l + " " + line.key());
			}
			for (CloudException.Reason r : CloudException.Reason.values()) {
				String key = new CloudException(r, "x").key();
				assertTrue(m.containsKey(key), l + " " + key);
			}
		}
	}

	@Test
	void helpFollowsTheCommandStandard() {
		assertEquals("cakecloud", CommandHelp.ROOT);
		assertEquals("/cakecloud", CommandHelp.LINES.get(0).usage());
		assertTrue(CommandHelp.LINES.stream().anyMatch(l -> l.usage().equals("/cakecloud help")));
		assertTrue(CommandHelp.LINES.stream().allMatch(l -> l.usage().startsWith("/cakecloud")));
	}

	@Test
	void everyKeyTheCodeUsesExists() throws IOException {
		Map<String, Object> en = lang("en_us");
		Path src = Path.of("src/main/java");
		Path mc = Path.of("../1.20.4");
		java.util.regex.Pattern key = java.util.regex.Pattern.compile("\"(cakecloud\\.[a-z_.]+)\"");
		try (Stream<Path> files = Stream.concat(Files.walk(src), Files.isDirectory(mc) ? Files.walk(mc) : Stream.empty())) {
			for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
				var m = key.matcher(Files.readString(f));
				while (m.find()) {
					String k = m.group(1);
					if (k.endsWith(".") || k.startsWith("cakecloud.selftest") || k.equals("cakecloud.dir") || k.equals("cakecloud.testserver")
							|| k.equals("cakecloud.testcode") || k.startsWith("cakecloud.error.") && k.equals("cakecloud.error.")) {
						continue;
					}
					assertTrue(en.containsKey(k), f + " uses " + k);
				}
			}
		}
	}
}
