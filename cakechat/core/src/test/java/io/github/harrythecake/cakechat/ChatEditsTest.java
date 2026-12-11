package io.github.harrythecake.cakechat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** The edit commands' changes to the config: finding, adding, removing, moving, and the window/tab specs. */
class ChatEditsTest {
	/** Shown names as in English: the default tabs' keys become words. */
	private static final Function<ChatConfig.Tab, String> SHOWN = t -> switch (t.name) {
		case "cakechat.tab.all" -> "All";
		case "cakechat.tab.trade" -> "Trade";
		case "cakechat.tab.zh" -> "中文";
		default -> t.name;
	};

	@Test
	void findWindows() {
		ChatConfig c = new ChatConfig();
		ChatEdits.addWindow(c);
		assertEquals(0, ChatEdits.window(c, "1"));
		assertEquals(0, ChatEdits.window(c, "Main"));
		assertEquals(1, ChatEdits.window(c, "2"));
		assertEquals(-1, ChatEdits.window(c, "3"));
		assertEquals(-1, ChatEdits.window(c, "0"));
		assertEquals(-1, ChatEdits.window(c, "two"));
	}

	@Test
	void findTabs() {
		ChatConfig.Window w = ChatConfig.Window.main();
		assertEquals(0, ChatEdits.tab(w, "1", SHOWN));
		assertEquals(3, ChatEdits.tab(w, "trade", SHOWN), "shown name, any case");
		assertEquals(3, ChatEdits.tab(w, "cakechat.tab.trade", SHOWN), "saved key");
		assertEquals(4, ChatEdits.tab(w, "中文", SHOWN));
		assertEquals(4, ChatEdits.tab(w, "zh", SHOWN), "key word");
		ChatEdits.addTab(w, "My tab");
		assertEquals(w.tabs.size() - 1, ChatEdits.tab(w, "\"my tab\"", SHOWN));
		assertEquals(-1, ChatEdits.tab(w, "99", SHOWN));
		assertEquals(-1, ChatEdits.tab(w, "nope", SHOWN));
	}

	@Test
	void addTabShowsEverythingUntilItHasAPattern() {
		ChatConfig.Window w = ChatConfig.Window.main();
		int i = ChatEdits.addTab(w, "  Party  ");
		ChatConfig.Tab t = w.tabs.get(i);
		assertEquals("Party", t.name);
		assertEquals("", t.pattern);
		assertEquals("", t.channel);
		assertEquals("", t.server);
	}

	@Test
	void mainWindowAndLastTabStay() {
		ChatConfig c = new ChatConfig();
		assertFalse(ChatEdits.removeWindow(c, c.windows.get(0)));
		int i = ChatEdits.addWindow(c);
		ChatConfig.Window extra = c.windows.get(i);
		assertEquals(1, extra.tabs.size());
		assertFalse(ChatEdits.removeTab(extra, extra.tabs.get(0)), "a window keeps one tab");
		assertTrue(ChatEdits.removeWindow(c, extra));
		assertEquals(1, c.windows.size());
		assertFalse(ChatEdits.removeWindow(c, extra), "already gone");
	}

	@Test
	void moveTabToSlotKeepsTheSelection() {
		ChatConfig.Window w = ChatConfig.Window.main();
		ChatConfig.Tab all = w.tabs.get(0);
		ChatConfig.Tab trade = w.tabs.get(3);
		w.selectedTab = 0;
		assertEquals(0, ChatEdits.moveTabTo(w, 3, 0), "Trade in front of All");
		assertSame(trade, w.tabs.get(0));
		assertSame(all, w.tabs.get(w.selectedTab), "All stays selected");
		assertEquals(-1, ChatEdits.moveTabTo(w, 0, 0), "its own slot: no move");
		assertEquals(-1, ChatEdits.moveTabTo(w, 0, 1), "the slot right after it: no move");
		int last = w.tabs.size() - 1;
		assertEquals(last, ChatEdits.moveTabTo(w, 0, w.tabs.size()), "to the end");
		assertSame(trade, w.tabs.get(last));
		assertEquals(-1, ChatEdits.moveTabTo(w, 0, w.tabs.size() + 1));
	}

	@Test
	void channelTabs() {
		assertTrue(ChatEdits.validChannel(" party "));
		assertFalse(ChatEdits.validChannel(""));
		assertFalse(ChatEdits.validChannel("two words"));
		assertFalse(ChatEdits.validChannel("<g>"));
		assertFalse(ChatEdits.validChannel("x".repeat(ChatEdits.MAX_CHANNEL + 1)));
		ChatConfig.Tab party = ChatEdits.channelTab(" party ", true, "");
		assertEquals("party", party.name);
		assertEquals("^<party> ", party.pattern);
		assertEquals("party", party.channel);
		TabRules rules = TabRules.of(List.of(windowOf(party)));
		assertTrue(rules.route("<party> [ABC] qwertfox » hi").get(0));
		assertFalse(rules.route("<g> [ABC] qwertfox » party").get(0));
		ChatConfig.Tab quiet = ChatEdits.channelTab("a.b+", false, "x");
		assertEquals("^<a\\.b\\+> ", quiet.pattern, "regex characters are escaped");
		assertEquals("", quiet.channel, "no /join");
		assertEquals("x", quiet.server);
		ChatConfig.Window main = ChatConfig.Window.main();
		assertTrue(ChatEdits.hasChannelTab(main, "TR"), "Trade already joins tr");
		assertFalse(ChatEdits.hasChannelTab(main, "party"));
	}

	private static ChatConfig.Window windowOf(ChatConfig.Tab... tabs) {
		ChatConfig.Window w = new ChatConfig.Window();
		w.tabs = new java.util.ArrayList<>(List.of(tabs));
		return w;
	}

	@Test
	void removeTabKeepsTheSelection() {
		ChatConfig.Window w = ChatConfig.Window.main();
		w.selectedTab = 4;
		ChatConfig.Tab selected = w.tabs.get(4);
		assertTrue(ChatEdits.removeTab(w, w.tabs.get(1)));
		assertSame(selected, w.tabs.get(w.selectedTab));
		ChatConfig.Tab removed = w.tabs.get(w.selectedTab);
		assertTrue(ChatEdits.removeTab(w, removed));
		assertTrue(w.selectedTab >= 0 && w.selectedTab < w.tabs.size());
		assertFalse(ChatEdits.removeTab(w, removed), "by identity: a removed tab isn't found again");
	}

	@Test
	void moveTab() {
		ChatConfig.Window w = ChatConfig.Window.main();
		w.selectedTab = 3;
		ChatConfig.Tab trade = w.tabs.get(3);
		assertEquals(2, ChatEdits.moveTab(w, 3, -1));
		assertSame(trade, w.tabs.get(2));
		assertEquals(2, w.selectedTab, "the selected tab moved with it");
		assertEquals(-1, ChatEdits.moveTab(w, 0, -1));
		assertEquals(-1, ChatEdits.moveTab(w, w.tabs.size() - 1, 1));
		ChatEdits.moveTab(w, 1, 1);
		assertEquals(1, w.selectedTab, "the tab it swapped with keeps the selection");
		assertSame(trade, w.tabs.get(1));
	}

	@Test
	void tabSpecChecksPatterns() {
		ChatConfig.Tab t = new ChatConfig.Tab();
		assertEquals(ConfigPaths.Status.REFUSED, ConfigPaths.set(t, ChatEdits.TAB, "pattern", "^<g ([").status());
		assertEquals(ConfigPaths.Status.REFUSED, ConfigPaths.set(t, ChatEdits.TAB, "server", "(").status());
		assertEquals(ConfigPaths.Status.REFUSED, ConfigPaths.set(t, ChatEdits.TAB, "name", "\"  \"").status());
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "pattern", "^<party> ").ok());
		assertEquals("^<party>", t.pattern, "a value's trailing space goes unless it's quoted");
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "pattern", "\"^<party> \"").ok());
		assertEquals("^<party> ", t.pattern);
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "channel", "party").ok());
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "skipOthers", "yes").ok());
		assertTrue(t.skipOthers);
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "unreadMark", "off").ok());
		assertEquals(ChatConfig.TabMark.OFF, t.unreadMark);
		// muted and hidden (the tab menu's Mute and Hide) can be set by command too
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "muted", "on").ok());
		assertTrue(ConfigPaths.set(t, ChatEdits.TAB, "hidden", "true").ok());
		assertTrue(t.muted && t.hidden);
		assertEquals(11, ConfigPaths.paths(t, ChatEdits.TAB).size());
	}

	@Test
	void windowSpec() {
		ChatConfig.Window w = ChatConfig.Window.extra(1);
		assertFalse(ConfigPaths.paths(w, ChatEdits.WINDOW).contains("selectedTab"));
		assertTrue(ConfigPaths.set(w, ChatEdits.WINDOW, "width", "-1").ok());
		assertEquals(ConfigPaths.Status.OUT_OF_RANGE, ConfigPaths.set(w, ChatEdits.WINDOW, "width", "-2").status());
		assertEquals(ConfigPaths.Status.OUT_OF_RANGE, ConfigPaths.set(w, ChatEdits.WINDOW, "x", "-5").status());
		assertTrue(ConfigPaths.set(w, ChatEdits.WINDOW, "bottom", "200").ok());
		assertEquals(200, w.bottom);
	}

	@Test
	void backgroundSettings() {
		ChatConfig.Window w = ChatConfig.Window.extra(1);
		assertEquals(ChatConfig.Background.DEFAULT, w.background);
		assertTrue(ConfigPaths.set(w, ChatEdits.WINDOW, "background", "file").ok());
		assertTrue(ConfigPaths.set(w, ChatEdits.WINDOW, "backgroundFile", "sunset.png").ok());
		assertEquals("sunset.png", w.backgroundFile);
		for (String bad : new String[] {"../options.txt", "sub/a.png", "C:\\x.png", "notes.txt"}) {
			assertEquals(ConfigPaths.Status.REFUSED, ConfigPaths.set(w, ChatEdits.WINDOW, "backgroundFile", bad).status(), bad);
		}
		assertEquals("sunset.png", w.backgroundFile);
		ChatConfig c = new ChatConfig();
		assertEquals(85, c.backgroundOpacity);
		assertEquals(ConfigPaths.Status.OUT_OF_RANGE, ConfigPaths.set(c, ChatEdits.CONFIG, "backgroundOpacity", "101").status());
	}

	@Test
	void unreadMarkSettings() {
		ChatConfig c = new ChatConfig();
		assertTrue(ConfigPaths.set(c, ChatEdits.CONFIG, "unreadMark", "number").ok());
		assertEquals(ChatConfig.UnreadMark.NUMBER, c.unreadMark);
		assertEquals(ConfigPaths.Status.NOT_CHOICE, ConfigPaths.set(c, ChatEdits.CONFIG, "unreadMark", "default").status(),
				"the general setting has no 'default'");
	}

	@Test
	void argumentQuoting() {
		assertEquals("Trade", ChatEdits.argument("Trade"));
		assertEquals("中文", ChatEdits.argument("中文"));
		assertEquals("\"My tab\"", ChatEdits.argument("My tab"));
	}
}
