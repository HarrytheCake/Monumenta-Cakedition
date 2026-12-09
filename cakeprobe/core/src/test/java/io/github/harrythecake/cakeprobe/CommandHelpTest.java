package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CommandHelpTest {
	@Test
	void everyLineStartsWithTheRootAndHasItsOwnKey() {
		Set<String> keys = new HashSet<>();
		for (CommandHelp.Line l : CommandHelp.LINES) {
			assertTrue(l.usage().equals("/" + CommandHelp.ROOT) || l.usage().startsWith("/" + CommandHelp.ROOT + " "), l.usage());
			assertTrue(keys.add(l.key()), "duplicate key " + l.key());
			assertTrue(l.key().startsWith("cakeprobe.command.help."));
		}
		assertEquals("/cakeprobe help", CommandHelp.LINES.get(CommandHelp.LINES.size() - 1).usage());
	}
}
