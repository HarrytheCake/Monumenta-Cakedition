package io.github.harrythecake.cakeui.tab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The tab list's header/footer pieces. The texts follow Monumenta's format (no player names in them). */
class TabInfoTest {
	@Test
	void monumentasHeaderAndFooter() {
		TabInfo t = TabInfo.parse("Connected to proxy: <velocity-17> shard: <ring-4>",
				"The Impenetrable: 2m 03s | Total players: 34 |");
		assertEquals("velocity-17", t.proxy());
		assertEquals("ring-4", t.shard());
		assertEquals("The Impenetrable", t.timerName());
		assertEquals("2m 03s", t.timer());
		assertEquals(34, t.total());
	}

	@Test
	void otherShapes() {
		TabInfo t = TabInfo.parse("\n  Welcome!  \nshard: <valley-2>\n", "Total players: 7\nDaily reset: 1h 2m");
		assertEquals("", t.proxy());
		assertEquals("valley-2", t.shard());
		assertEquals("Daily reset", t.timerName());
		assertEquals("1h 2m", t.timer());
		assertEquals(7, t.total());
		// "Total players: 7" is a name + a number without a unit: not a timer
		assertEquals("", TabInfo.parse("", "Total players: 7").timer());
		assertEquals(TabInfo.NONE, TabInfo.parse(null, null));
		assertEquals(TabInfo.NONE, TabInfo.parse("Hello", "Have fun"));
	}

	@Test
	void linesDropTheServersPadding() {
		assertEquals(List.of("Connected", "", "Shard"), TabInfo.lines("\n\nConnected  \n\nShard\n\n"));
		assertEquals(List.of(), TabInfo.lines("  \n "));
		assertEquals(List.of(), TabInfo.lines(null));
	}
}
