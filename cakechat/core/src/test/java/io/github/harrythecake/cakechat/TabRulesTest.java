package io.github.harrythecake.cakechat;

import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class TabRulesTest {
	private static ChatConfig.Tab tab(String pattern, int priority, boolean skipOthers, boolean alwaysAdd) {
		ChatConfig.Tab t = ChatConfig.Tab.named(pattern, pattern);
		t.priority = priority;
		t.skipOthers = skipOthers;
		t.alwaysAdd = alwaysAdd;
		return t;
	}

	private static ChatConfig.Window window(ChatConfig.Tab... tabs) {
		ChatConfig.Window w = new ChatConfig.Window();
		w.tabs = List.of(tabs);
		return w;
	}

	private static String bits(BitSet set, int size) {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < size; i++) {
			s.append(set.get(i) ? '1' : '0');
		}
		return s.toString();
	}

	@Test
	void emptyPatternTakesEverythingAndPatternsAreFound() {
		TabRules rules = TabRules.of(List.of(window(tab("", 0, false, false), tab("^<g> ", 0, false, false), tab("lfg", 0, false, false))));
		assertEquals("110", bits(rules.route("<g> qwertfox » hi"), 3));
		assertEquals("101", bits(rules.route("<lfg> [AB] qwertfox » omw"), 3));
		assertEquals("100", bits(rules.route("You found a chest"), 3));
	}

	@Test
	void hiddenTabTakesNothingAndHoldsNothingBack() {
		ChatConfig.Tab global = tab("^<g> ", 10, true, false);
		global.hidden = true;
		TabRules rules = TabRules.of(List.of(window(tab("", 0, false, false), global, tab("lfg", 0, false, false))));
		assertEquals(3, rules.size(), "a hidden tab keeps its index");
		assertEquals("100", bits(rules.route("<g> qwertfox » hi"), 3));
		assertEquals("101", bits(rules.route("<g> qwertfox » lfg?"), 3));
	}

	@Test
	void skipOthersStopsLowerTabsButNotAlwaysAdd() {
		// tab order: All (0), Global (priority 10, skip), Spy (always add)
		TabRules rules = TabRules.of(List.of(window(
				tab("", 0, false, false),
				tab("^<g> ", 10, true, false),
				tab("", -5, false, true))));
		assertEquals("011", bits(rules.route("<g> zxcvbnm » hi."), 3));
		assertEquals("101", bits(rules.route("Welcome back"), 3));
	}

	@Test
	void equalPrioritiesKeepTabOrder() {
		TabRules rules = TabRules.of(List.of(window(tab("a", 0, true, false), tab("a", 0, true, false))));
		assertEquals("10", bits(rules.route("a"), 2));
	}

	@Test
	void windowsAreIndependent() {
		TabRules rules = TabRules.of(List.of(
				window(tab("", 0, true, false), tab("", 0, false, false)),
				window(tab("trade", 0, false, false))));
		assertEquals(3, rules.size());
		assertEquals(2, rules.index(1, 0));
		assertEquals("101", bits(rules.route("<tr> [AbC] Mock_Pl4yer » trade?"), 3));
	}

	@Test
	void invalidPatternMatchesNothing() {
		TabRules rules = TabRules.of(List.of(window(tab("(oops", 0, false, false), tab("", 0, false, false))));
		assertEquals("01", bits(rules.route("(oops"), 2));
		assertNotNull(TabRules.patternError("(oops"));
		assertNull(TabRules.patternError("^<(g|lfg)> "));
	}

	/** The shipped main window: All, Global, LFG, Trade, 中文, Guild, Whisper, Runestone (made-up players and guilds). */
	@Test
	void defaultMonumentaTabs() {
		TabRules rules = TabRules.of(List.of(ChatConfig.Window.main()));
		assertEquals(8, rules.size());
		assertEquals("11000000", bits(rules.route("<g> qwertfox » hi."), 8));
		assertEquals("11000000", bits(rules.route("<g> [AB] qwertfox » hi."), 8));
		assertEquals("10100000", bits(rules.route("<lfg> [AB] zxcvbnm » omw arr"), 8));
		assertEquals("10010000", bits(rules.route("<tr> [AbC] Mock_Pl4yer » wts [Salazar's Greed] 5%"), 8));
		assertEquals("10001000", bits(rules.route("<zh> [CKE] testcrafter » 你好"), 8));
		assertEquals("10000100", bits(rules.route("<Cakes> [CKE] testcrafter » anyone up?"), 8));
		assertEquals("10000010", bits(rules.route("qwertfox whispers to you: hey"), 8));
		assertEquals("10000010", bits(rules.route("You whisper to qwertfox: hey"), 8));
		assertEquals("10000000", bits(rules.route("You found a chest!"), 8));
		// Runestone: the game's "[RS]" lines, decorative and empty ones too; never a player's chat that mentions [RS]
		assertEquals("10000001", bits(rules.route("[RS] You are now spectating qwertfox vs Mock_Pl4yer."), 8));
		assertEquals("10000001", bits(rules.route("[RS] testcrafter added Ⓝ Runestone."), 8));
		assertEquals("10000001", bits(rules.route("[RS] "), 8));
		assertEquals("11000000", bits(rules.route("<g> [AB] qwertfox » anyone for [RS] later?"), 8));
		assertEquals("10000000", bits(rules.route("Ready? Set. Go!"), 8), "R or S alone isn't [RS]");
		for (ChatConfig.Tab tab : ChatConfig.Window.main().tabs) {
			assertNull(TabRules.patternError(tab.pattern), tab.name);
			assertNull(TabRules.patternError(tab.server), tab.name);
		}
	}

	@Test
	void monumentaServerPattern() {
		java.util.regex.Pattern server = java.util.regex.Pattern.compile(ChatConfig.Tab.MONUMENTA, java.util.regex.Pattern.CASE_INSENSITIVE);
		assertEquals(true, server.matcher("server.playmonumenta.com").find());
		assertEquals(true, server.matcher("PlayMonumenta.com:25565").find());
		assertEquals(false, server.matcher("notplaymonumenta.com").find());
		assertEquals(false, server.matcher("").find());
	}

	@Test
	void routingTextDropsCakeTextIcons() {
		assertEquals("<g> testcrafter » full", TabRules.routingText(" <g> testcrafter » full"));
		assertEquals("plain", TabRules.routingText("plain"));
	}
}
