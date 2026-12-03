package io.github.harrythecake.cakesnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The search bar's matching: words, case, formatting codes, item ids, CJK. */
class SearchTest {
	@Test
	void emptyQuerySearchesNothing() {
		assertTrue(Search.words("").isEmpty());
		assertTrue(Search.words("   ").isEmpty());
		assertTrue(Search.words(null).isEmpty());
		assertFalse(Search.matches("anything", Search.words("")));
	}

	@Test
	void everyWordMustMatchInAnyOrder() {
		String text = Search.clean("Flask of Healing\nKing's Valley : Rare");
		assertTrue(Search.matches(text, Search.words("heal")));
		assertTrue(Search.matches(text, Search.words("RARE flask")));
		assertFalse(Search.matches(text, Search.words("flask epic")));
	}

	@Test
	void formattingCodesAndCaseAreIgnored() {
		assertEquals("gold ring", Search.clean("§6§lGold §rRing"));
		assertEquals(List.of("ring"), Search.words("§cRing"));
		assertTrue(Search.matches(Search.clean("§6Gold Ring"), Search.words("gold ring")));
	}

	@Test
	void itemIdsBecomeWords() {
		assertEquals("diamond sword", Search.idWords("minecraft:diamond_sword"));
		assertEquals("red shulker box", Search.idWords("red_shulker_box"));
		assertTrue(Search.matches(Search.idWords("minecraft:ender_pearl"), Search.words("ender pearl")));
	}

	@Test
	void cjkMatchesInsideWords() {
		assertTrue(Search.matches(Search.clean("治疗药水"), Search.words("药水")));
	}
}
