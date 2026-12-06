package io.github.harrythecake.cakechat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The shared {@code get|set} helper, on CakeChat's real config and spec. */
class ConfigPathsTest {
	private final ChatConfig c = new ChatConfig();
	private final ConfigPaths.Spec spec = ChatEdits.CONFIG;

	@Test
	void pathsAreTheFilesFieldNames() {
		List<String> paths = ConfigPaths.paths(c, spec);
		assertTrue(paths.containsAll(List.of("history.maxMessages", "history.keepOnDisconnect", "compact.enabled", "compact.format",
				"compact.mode", "compact.searchLines", "compact.seconds", "compact.compareStyle", "timestamps.enabled",
				"timestamps.pattern", "timestamps.placement", "scroll.linesPerNotch", "scroll.invert", "scroll.scrollbar",
				"find.regex", "find.matchCase", "windowEditing", "editHudButton")), paths.toString());
		assertFalse(paths.contains("configVersion"), "hidden");
		assertFalse(paths.stream().anyMatch(p -> p.startsWith("windows") || p.startsWith("channelMemory")), "lists and maps aren't settings");
	}

	@Test
	void valuesInFieldOrder() {
		Map<String, String> v = ConfigPaths.values(c, spec);
		assertEquals("60", v.get("compact.seconds"));
		assertEquals("latest", v.get("compact.mode"));
		assertEquals("false", v.get("windowEditing"));
		assertEquals("history.maxMessages", v.keySet().iterator().next());
	}

	@Test
	void setEachType() {
		assertTrue(ConfigPaths.set(c, spec, "compact.seconds", "30").ok());
		assertEquals(30, c.compact.seconds);
		ConfigPaths.Result r = ConfigPaths.set(c, spec, "WINDOWEDITING", "on");
		assertTrue(r.ok());
		assertEquals("windowEditing", r.path());
		assertEquals("false", r.before());
		assertEquals("true", r.after());
		assertTrue(c.windowEditing);
		assertTrue(ConfigPaths.set(c, spec, "timestamps.placement", "Before").ok());
		assertEquals(ChatConfig.Timestamps.Placement.BEFORE, c.timestamps.placement);
		assertTrue(ConfigPaths.set(c, spec, "compact.format", "\" [x{count}]\"").ok());
		assertEquals(" [x{count}]", c.compact.format, "quotes keep the leading space");
		assertTrue(ConfigPaths.set(c, spec, "compact.format", "\"\"").ok());
		assertEquals("", c.compact.format);
	}

	@Test
	void refusalsChangeNothing() {
		ChatConfig.Timestamps.Placement before = c.timestamps.placement;
		assertEquals(ConfigPaths.Status.UNKNOWN, ConfigPaths.set(c, spec, "compact.nope", "1").status());
		assertEquals(ConfigPaths.Status.UNKNOWN, ConfigPaths.set(c, spec, "configVersion", "1").status());
		assertEquals(ConfigPaths.Status.NOT_BOOLEAN, ConfigPaths.set(c, spec, "scroll.invert", "maybe").status());
		assertEquals(ConfigPaths.Status.NOT_WHOLE, ConfigPaths.set(c, spec, "compact.seconds", "1.5").status());
		ConfigPaths.Result range = ConfigPaths.set(c, spec, "compact.seconds", "0");
		assertEquals(ConfigPaths.Status.OUT_OF_RANGE, range.status());
		assertEquals("1..3600", range.detail());
		ConfigPaths.Result choice = ConfigPaths.set(c, spec, "timestamps.placement", "middle");
		assertEquals(ConfigPaths.Status.NOT_CHOICE, choice.status());
		assertTrue(choice.detail().contains("hover"), choice.detail());
		assertEquals(ConfigPaths.Status.REFUSED, ConfigPaths.set(c, spec, "timestamps.pattern", "HH:mm '").status());
		assertEquals(60, c.compact.seconds);
		assertEquals(before, c.timestamps.placement);
		assertEquals("HH:mm", c.timestamps.pattern);
		assertEquals(new ChatConfig().configVersion, c.configVersion, "configVersion is hidden");
	}

	@Test
	void hints() {
		assertEquals(List.of("true", "false"), ConfigPaths.hints(c, spec, "scroll.invert"));
		assertTrue(ConfigPaths.hints(c, spec, "compact.mode").contains("latest"));
		assertEquals(List.of("60"), ConfigPaths.hints(c, spec, "compact.seconds"));
		assertEquals(List.of("\" (x{count})\""), ConfigPaths.hints(c, spec, "compact.format"));
		assertTrue(ConfigPaths.hints(c, spec, "nope").isEmpty());
		assertNull(ConfigPaths.get(c, spec, "nope"));
	}

	@Test
	void quoting() {
		assertEquals("\"\"", ConfigPaths.quoteIfNeeded(""));
		assertEquals("\" a\"", ConfigPaths.quoteIfNeeded(" a"));
		assertEquals("a b", ConfigPaths.quoteIfNeeded("a b"));
		assertEquals("abc", ConfigPaths.unquote("\"abc\""));
		assertEquals("\"", ConfigPaths.unquote("\""));
	}
}
