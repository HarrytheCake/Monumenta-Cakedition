package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.CommandHelp;
import io.github.harrythecake.cakeconfighub.json.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cloud's strings (ADR 0025: CakeCloud's moved in as {@code cakeconfighub.cloud.*}): every key the code uses, every error, the command help. */
class CloudLangTest {
	static final List<String> LANGS = List.of("en_us", "zh_cn", "zh_tw");

	static Map<String, Object> lang(String code) throws IOException {
		try (InputStream in = CloudLangTest.class.getResourceAsStream("/assets/cakeconfighub/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8), code);
		}
	}

	static long args(String s) {
		Matcher m = Pattern.compile("%(\\d+\\$)?s").matcher(s);
		long n = 0;
		while (m.find()) {
			n++;
		}
		return n;
	}

	@Test
	void everyLanguageHasTheSameCloudKeysAndArguments() throws IOException {
		Map<String, Object> en = lang("en_us");
		Set<String> cloud = new TreeSet<>();
		for (String k : en.keySet()) {
			if (k.startsWith(CloudService.KEYS)) {
				cloud.add(k);
			}
		}
		assertTrue(cloud.size() > 50, "the cloud's strings are there");
		for (String l : LANGS) {
			Map<String, Object> m = lang(l);
			assertEquals(new TreeSet<>(en.keySet()), new TreeSet<>(m.keySet()), l);
			for (String k : cloud) {
				assertFalse(String.valueOf(m.get(k)).isBlank(), l + " " + k);
				assertEquals(args(String.valueOf(en.get(k))), args(String.valueOf(m.get(k))), l + " " + k);
			}
			assertTrue(m.keySet().stream().noneMatch(k -> k.startsWith("cakecloud.")), l + ": no old CakeCloud keys");
		}
	}

	@Test
	void everyErrorAndHelpLineIsTranslated() throws IOException {
		for (String l : LANGS) {
			Map<String, Object> m = lang(l);
			for (CloudException.Reason r : CloudException.Reason.values()) {
				String key = new CloudException(r, "x").key();
				assertTrue(key.startsWith(CloudService.KEYS + "error."), key);
				assertTrue(m.containsKey(key), l + " " + key);
			}
			for (CommandHelp.Line line : CommandHelp.CLOUD_LINES) {
				assertTrue(m.containsKey(line.key()), l + " " + line.key());
				assertTrue(line.usage().startsWith("/cakeconfighub cloud"), line.usage());
			}
		}
	}

	/**
	 * Every key the cloud's code names exists in en_us (and so in all three): full {@code "cakeconfighub.cloud.…"}
	 * strings, {@code K + "…"} / {@code KEYS + "…"}, and {@code button("x", …)} in {@link CloudChat} (= {@code chat.x}
	 * + {@code chat.x.hover}). Also every version's common code (the Cloud tab, its glue) when it is next to core.
	 */
	@Test
	void everyKeyTheCodeUsesExists() throws IOException {
		Map<String, Object> en = lang("en_us");
		Pattern full = Pattern.compile("\"(cakeconfighub\\.cloud\\.[a-z_.]+)\"");
		Pattern prefixed = Pattern.compile("\\b(?:K|KEYS) \\+ \"([a-z_.]+)\"(?!\\s*\\+)");
		Pattern button = Pattern.compile("\\bbutton\\(\"([a-z_]+)\"");
		Path cloudSrc = Path.of("src/main/java/io/github/harrythecake/cakeconfighub/cloud");
		List<Path> versions = new java.util.ArrayList<>();
		for (String v : List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11", "26.1.2")) {
			Path src = Path.of("..", v, "common/src");
			if (Files.isDirectory(src)) {
				versions.add(src);
			}
		}
		int checked = 0;
		Stream<Path> all = Files.walk(cloudSrc);
		for (Path v : versions) {
			all = Stream.concat(all, Files.walk(v));
		}
		try (Stream<Path> files = all) {
			for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
				String text = Files.readString(f);
				Matcher m = full.matcher(text);
				while (m.find()) {
					String k = m.group(1);
					if (!k.endsWith(".")) {
						assertTrue(en.containsKey(k), f + " uses " + k);
						checked++;
					}
				}
				m = prefixed.matcher(text);
				while (m.find()) {
					String k = CloudService.KEYS + m.group(1);
					if (!k.endsWith(".")) {
						assertTrue(en.containsKey(k), f + " uses " + k);
						checked++;
					}
				}
				if (f.getFileName().toString().equals("CloudChat.java")) {
					m = button.matcher(text);
					while (m.find()) {
						for (String k : List.of(CloudService.KEYS + "chat." + m.group(1), CloudService.KEYS + "chat." + m.group(1) + ".hover")) {
							assertTrue(en.containsKey(k), f + " uses " + k);
							checked++;
						}
					}
				}
			}
		}
		assertTrue(checked > 40, "found the keys (" + checked + ")");
	}
}
