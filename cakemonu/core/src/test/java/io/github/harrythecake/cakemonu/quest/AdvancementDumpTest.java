package io.github.harrythecake.cakemonu.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdvancementDumpTest {
	@Test
	void writesSortedAndReadsBack(@TempDir Path dir) throws Exception {
		LocalDateTime when = LocalDateTime.of(2026, 11, 25, 14, 3, 12, 500);
		List<AdvancementInfo> list = List.of(
				new AdvancementInfo("test:quests/b", "Made-up Quest B", "Help someone", "test:quests/root", false, 1, 3, false, "task"),
				new AdvancementInfo("test:quests/a", "Made-up Quest A", "", null, true, 1, 1, true, "goal"),
				new AdvancementInfo("test:recipes/x", "", "", null, false, 0, 1, false, ""));
		Path file = AdvancementDump.write(dir, list, when);
		assertEquals("advancements-2026-11-25_14-03-12.json", file.getFileName().toString());
		String text = Files.readString(file);
		assertTrue(text.contains("\"written\": \"2026-11-25T14:03:12\""), text);
		assertTrue(text.contains("\"count\": 3"));
		assertTrue(text.contains("\"done\": 1"));
		assertTrue(text.indexOf("test:quests/a") < text.indexOf("test:quests/b"), "sorted by id");

		List<AdvancementInfo> back = AdvancementDump.read(file);
		assertEquals(3, back.size());
		assertEquals(list.get(1), back.get(0));
		assertEquals(list.get(0), back.get(1));
		assertEquals(list.get(2), back.get(2));
	}

	@Test
	void junkEntriesAreSkipped() {
		List<AdvancementInfo> back = AdvancementDump.parse("{\"advancements\": [1, {\"title\": \"no id\"}, {\"id\": \"a:b\"}]}");
		assertEquals(1, back.size());
		assertEquals("a:b", back.get(0).id());
		assertEquals("", back.get(0).title());
	}
}
