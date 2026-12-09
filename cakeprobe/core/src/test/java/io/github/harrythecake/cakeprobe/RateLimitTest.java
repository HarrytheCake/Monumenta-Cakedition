package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RateLimitTest {
	@Test
	void slidingWindow() {
		RateLimit r = new RateLimit(3);
		assertTrue(r.allow(0));
		assertTrue(r.allow(10_000));
		assertTrue(r.allow(20_000));
		assertFalse(r.allow(30_000));
		assertEquals(3, r.inWindow(30_000));
		assertTrue(r.allow(60_001), "the first one left the window");
		assertFalse(r.allow(60_002));
		r.reset();
		assertTrue(r.allow(60_003));
	}

	@Test
	void zeroMeansNoLimit() {
		RateLimit r = new RateLimit(0);
		for (int i = 0; i < 10_000; i++) {
			assertTrue(r.allow(i));
		}
	}
}
