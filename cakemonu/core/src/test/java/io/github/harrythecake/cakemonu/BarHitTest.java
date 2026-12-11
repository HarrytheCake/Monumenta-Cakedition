package io.github.harrythecake.cakemonu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BarHitTest {
	@Test
	void horizontalBarFindsTheIconUnderThePoint() {
		double[] bar = {100, 200, 3 * 32 + 2 * 4, 32}; // three 32 px icons, 4 px apart
		assertEquals(0, BarHit.index(bar, 3, 32, 4, true, 101, 210));
		assertEquals(0, BarHit.index(bar, 3, 32, 4, true, 135, 210)); // in the gap after the first: still the first
		assertEquals(1, BarHit.index(bar, 3, 32, 4, true, 136, 210));
		assertEquals(2, BarHit.index(bar, 3, 32, 4, true, 203, 231));
	}

	@Test
	void verticalBarCountsDownwards() {
		double[] bar = {10, 50, 16, 2 * 16};
		assertEquals(0, BarHit.index(bar, 2, 16, 0, false, 12, 60));
		assertEquals(1, BarHit.index(bar, 2, 16, 0, false, 12, 70));
	}

	@Test
	void offTheBarIsNothing() {
		double[] bar = {100, 200, 64, 32};
		assertEquals(-1, BarHit.index(bar, 2, 32, 0, true, 99, 210));
		assertEquals(-1, BarHit.index(bar, 2, 32, 0, true, 164, 210));
		assertEquals(-1, BarHit.index(bar, 2, 32, 0, true, 120, 232));
		assertEquals(-1, BarHit.index(null, 2, 32, 0, true, 120, 210));
		assertEquals(-1, BarHit.index(bar, 0, 32, 0, true, 120, 210));
	}

	@Test
	void aBarOfAnotherLengthIsSplitEvenly() {
		double[] bar = {0, 0, 90, 30}; // 3 icons said to be 20 px, but the bar is 90 long
		assertEquals(0, BarHit.index(bar, 3, 20, 0, true, 29, 5));
		assertEquals(1, BarHit.index(bar, 3, 20, 0, true, 30, 5));
		assertEquals(2, BarHit.index(bar, 3, 20, 0, true, 89, 5));
	}
}
