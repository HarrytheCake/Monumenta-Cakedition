package io.github.harrythecake.cakelua;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The in-game self-test passes outside the game too, and runs every check it names. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class EngineSelfTestTest {
	@Test
	void passesWithEveryCheck() {
		EngineSelfTest.Result r = EngineSelfTest.run();
		assertTrue(r.pass(), r.lines()::toString);
		assertEquals(7, r.lines().size(), r.lines()::toString);
		for (String line : r.lines()) assertTrue(line.startsWith("PASS "), line);
	}
}
