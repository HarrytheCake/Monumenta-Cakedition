package io.github.harrythecake.cakeconfighub.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** S5: the sync log, status lines and summaries in en_us, zh_cn and zh_tw (same keys, same arguments). */
class SharedTextTest {
	private static final String[] CODES = {"en_us", "zh_cn", "zh_tw"};
	private static final Pattern ARG = Pattern.compile("%(?:(\\d+)\\$)?s");
	private static final Pattern USED = Pattern.compile("\"(cakeconfighub\\.log\\.[A-Za-z.]+)\"");

	@AfterEach
	void englishAgain() {
		SharedText.setLanguage(null);
	}

	@Test
	void everyLanguageHasTheSameKeysAndArguments() {
		Map<String, String> en = SharedText.lang("en_us");
		assertTrue(en.size() > 200, "en_us read: " + en.size());
		for (String code : CODES) {
			Map<String, String> lang = SharedText.lang(code);
			assertEquals(new TreeSet<>(en.keySet()), new TreeSet<>(lang.keySet()), code);
			for (Map.Entry<String, String> e : lang.entrySet()) {
				assertFalse(e.getValue().isBlank() && !e.getKey().endsWith("separator"), code + " " + e.getKey());
				assertEquals(args(en.get(e.getKey())), args(e.getValue()), code + " " + e.getKey());
				Object[] dummy = new Object[args(e.getValue()).size()];
				Arrays.fill(dummy, "X");
				String out = SharedText.in(code, e.getKey(), dummy);
				assertFalse(out.contains("%s") || out.contains("$s"), code + " " + e.getKey() + " -> " + out);
			}
		}
	}

	/** Every {@code cakeconfighub.log.*} key the code uses (core and the 1.20.4 common, which the others copy) is there. */
	@Test
	void everyKeyTheCodeUsesExists() throws IOException {
		Set<String> used = new TreeSet<>();
		for (Path dir : new Path[] {Path.of("src/main/java"), Path.of("../1.20.4/common/src/main/java")}) {
			assertTrue(Files.isDirectory(dir), dir.toAbsolutePath().toString());
			try (Stream<Path> files = Files.walk(dir)) {
				for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
					Matcher m = USED.matcher(Files.readString(f));
					while (m.find()) {
						used.add(m.group(1));
					}
				}
			}
		}
		assertTrue(used.size() > 80, "keys found: " + used.size());
		Set<String> missing = new TreeSet<>(used);
		missing.removeAll(SharedText.lang("en_us").keySet());
		assertEquals(Set.of(), missing);
	}

	@Test
	void englishIsTheOldText() {
		assertEquals("a: 1 -> 2 (from B)", SharedText.en("cakeconfighub.log.item.applied", "a", "1", "2", "B"));
		assertEquals("x: 3 from B doesn't fit here (why); kept (none)",
				SharedText.en("cakeconfighub.log.item.notFit", "x", "3", "B", "why", SharedText.en("cakeconfighub.log.item.none")));
		assertEquals("pull now: nothing to do with Main", SharedText.en("cakeconfighub.log.result", "pull now",
				SharedText.en("cakeconfighub.log.summary.nothing", "Main")));
		assertEquals("2 h ago", SharedText.en("cakeconfighub.log.ago.hours", 2L));
		assertEquals("there is no profile \"Main\"", SharedText.en("cakeconfighub.log.noProfile", "Main"));
	}

	@Test
	void summaryFollowsTheGameLanguage() {
		SyncEngine.Result r = new SyncEngine.Result();
		r.profile = "Main";
		r.applied.add("a");
		r.applied.add("b");
		r.pushed.add("c");
		SharedText.setLanguage(() -> "en_us");
		assertEquals("2 applied from Main, 1 put into Main", r.summary());
		SharedText.setLanguage(() -> "zh_cn");
		assertEquals("从 Main 应用了 2 项，1 项放入了 Main", r.summary());
		SharedText.setLanguage(() -> "ZH_TW");
		assertEquals("從 Main 套用了 2 項，1 項放入了 Main", r.summary());
		assertEquals("結束", SharedText.why("exit"));
		assertEquals("something else", SharedText.why("something else"));
		SharedText.setLanguage(() -> "fr_fr");
		assertEquals("2 applied from Main, 1 put into Main", r.summary());
	}

	@Test
	void positionalArgumentsKeepTheirPlace() {
		assertEquals("Main 中没有配置档案“Gone”", SharedText.in("zh_cn", "cakeconfighub.log.noProfileIn", "Gone", "Main"));
		assertEquals("x: 來自 B 的 3 不適用於這裡（why）；保留 1",
				SharedText.in("zh_tw", "cakeconfighub.log.item.notFit", "x", "3", "B", "why", "1"));
	}

	@Test
	void unknownKeysAndLanguagesFallBack() {
		assertEquals("cakeconfighub.log.nope", SharedText.in("zh_cn", "cakeconfighub.log.nope"));
		assertEquals("just now", SharedText.in("../en_us", "cakeconfighub.log.ago.now"));
		SharedText.setLanguage(() -> {
			throw new IllegalStateException("no game");
		});
		assertEquals("en_us", SharedText.language());
	}

	/** The argument numbers a pattern uses ({@code %s} counts on, {@code %2$s} names one). */
	private static Set<Integer> args(String s) {
		Set<Integer> out = new TreeSet<>();
		Matcher m = ARG.matcher(s);
		int next = 1;
		while (m.find()) {
			out.add(m.group(1) == null ? next++ : Integer.parseInt(m.group(1)));
		}
		return out;
	}
}
