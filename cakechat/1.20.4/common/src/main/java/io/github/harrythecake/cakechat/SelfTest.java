package io.github.harrythecake.cakechat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

/**
 * Development only, off unless the JVM runs with {@code -Dcakechat.selftest=true} (smoke.py passes it with
 * {@code --jvm}). In a world it adds made-up chat lines (never real players' lines), opens the chat, checks the text
 * under a point (click event), checks the window-editing lock (no grip by default; {@code /cakechat edit} typed
 * through the client command path turns it on and the grip shows, again turns it off), right-clicks a line (copy menu), opens the find bar and the settings screen, takes
 * screenshots ({@code run/screenshots/cakechat-selftest-*.png}) and logs "cakechat self-test done". Sends nothing to
 * a server.
 */
final class SelfTest {
	static final boolean ON = Boolean.getBoolean("cakechat.selftest");

	private static int ticks = -1;
	private static boolean editingAtStart;
	private static boolean gripBefore;
	private static boolean gripOn;
	/**
	 * Made-up tabs for the unread marks and the tab keys (the Monumenta tabs don't show off Monumenta): Quiet (matches
	 * nothing, selected while the lines arrive so they stay unread), Dot, Count, None; removed at the end.
	 */
	private static final java.util.List<ChatConfig.Tab> markTabs = new java.util.ArrayList<>();

	private SelfTest() {
	}

	static void tick(Minecraft client) {
		if (client.player == null) {
			return;
		}
		ticks++;
		switch (ticks) {
			case 38 -> {
				ChatConfig.Tab dot = ChatConfig.Tab.named("Dot", "test line");
				ChatConfig.Tab count = ChatConfig.Tab.named("Count", "compacted");
				count.unreadMark = ChatConfig.TabMark.NUMBER;
				ChatConfig.Tab none = ChatConfig.Tab.named("None", "wrapping");
				none.unreadMark = ChatConfig.TabMark.OFF;
				ChatConfig.Tab quiet = ChatConfig.Tab.named("Quiet", "^cakechat-selftest-nothing$");
				markTabs.addAll(java.util.List.of(dot, count, none));
				java.util.List<ChatConfig.Tab> tabs = CakeChat.config().windows.get(0).tabs;
				tabs.add(quiet);
				tabs.addAll(markTabs);
				CakeChat.saveConfig();
				CakeChat.config().windows.get(0).selectedTab = tabs.indexOf(quiet);
			}
			case 40 -> {
				for (int i = 1; i <= 12; i++) {
					client.gui.getChat().addMessage(Component.literal("<g> [ABC] Mock_Pl4yer » test line " + i));
				}
				for (int i = 0; i < 3; i++) {
					client.gui.getChat().addMessage(Component.literal("<lfg> [XY] qwertfox » same line (compacted)"));
				}
				// in both Dot and Count: reading it in Dot takes it off Count too
				client.gui.getChat().addMessage(Component.literal("<g> [ABC] Mock_Pl4yer » test line, not compacted"));
				client.gui.getChat().addMessage(Component.literal("<tr> a long line to see the wrapping in a narrow box: "
						+ "lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod tempor incididunt ut labore"));
				client.gui.getChat().addMessage(Component.literal("click me").withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/cakechat"))));
				CakeChat.LOGGER.info("cakechat self-test: {} entries in the store", CakeChat.store().entries().size());
			}
			case 60 -> {
				java.util.List<ChatConfig.Tab> tabs = CakeChat.config().windows.get(0).tabs;
				StringBuilder marks = new StringBuilder();
				boolean ok = true;
				ChatConfig.UnreadMark[] want = {CakeChat.config().unreadMark, ChatConfig.UnreadMark.NUMBER, ChatConfig.UnreadMark.OFF};
				for (int i = 0; i < markTabs.size(); i++) {
					int t = tabs.indexOf(markTabs.get(i));
					int unread = CakeChat.windows().unread(0, t);
					ChatConfig.UnreadMark mark = CakeChat.config().unreadMark(markTabs.get(i));
					ok &= unread > 0 && mark == want[i];
					marks.append(markTabs.get(i).name).append('=').append(unread).append('/').append(mark).append(' ');
				}
				CakeChat.LOGGER.info("cakechat self-test: unread marks {}(general {}) {}", marks, CakeChat.config().unreadMark, ok ? "PASS" : "FAIL");
				client.setScreen(new ChatScreen(""));
			}
			case 62 -> {
				// tab keys through the chat screen (empty input line): Right from Quiet = Dot, which reads its lines everywhere
				java.util.List<ChatConfig.Tab> tabs = CakeChat.config().windows.get(0).tabs;
				int dot = tabs.indexOf(markTabs.get(0));
				int count = tabs.indexOf(markTabs.get(1));
				int quiet = dot - 1;
				int countBefore = CakeChat.windows().unread(0, count);
				client.screen.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0);
				int afterRight = CakeChat.config().windows.get(0).selectedTab;
				int dotUnread = CakeChat.windows().unread(0, dot);
				int countAfter = CakeChat.windows().unread(0, count);
				client.screen.keyPressed(GLFW.GLFW_KEY_LEFT, 0, 0);
				int afterLeft = CakeChat.config().windows.get(0).selectedTab;
				// with text in the input line the arrows move the cursor, not the tab
				client.setScreen(new ChatScreen("abc"));
				client.screen.keyPressed(GLFW.GLFW_KEY_RIGHT, 0, 0);
				int withText = CakeChat.config().windows.get(0).selectedTab;
				boolean ok = afterRight == dot && dotUnread == 0 && countBefore == 2 && countAfter == 1
						&& afterLeft == quiet && withText == quiet;
				CakeChat.LOGGER.info("cakechat self-test: tab keys right={} left={} withText={} (quiet {}, dot {}), Count unread {} -> {} after reading Dot {}",
						afterRight, afterLeft, withText, quiet, dot, countBefore, countAfter, ok ? "PASS" : "FAIL");
				// back to All for the shots and clicks below, without reading anything (the marks stay drawn)
				CakeChat.config().windows.get(0).selectedTab = 0;
				CakeChat.windows().views().get(0).invalidate();
				client.setScreen(new ChatScreen(""));
			}
			case 80 -> shot(client, "open");
			case 90 -> {
				// right-click the newest line: the copy menu
				ChatView view = CakeChat.windows().views().get(0);
				double x = view.boxX() + 20;
				double y = view.boxBottom() - 4;
				Style clicked = client.gui.getChat().getClickedComponentStyleAt(x, y);
				CakeChat.LOGGER.info("cakechat self-test: click event under the newest line={}", clicked == null ? null : clicked.getClickEvent());
				boolean used = CakeChat.windows().mouseClicked(x, y, 1);
				CakeChat.LOGGER.info("cakechat self-test: right-click used={} menu open={}", used, CakeChat.windows().copyMenu().isOpen());
			}
			case 95 -> {
				ChatEntry first = CakeChat.store().entries().get(0);
				CakeChat.LOGGER.info("cakechat self-test: copy text={} codes={} json={}", ChatCopy.copy(first.content, ChatCopy.Format.TEXT),
						ChatCopy.copy(first.content, ChatCopy.Format.CODES), ChatCopy.copy(first.content, ChatCopy.Format.JSON));
			}
			case 100 -> shot(client, "copymenu");
			case 102 -> {
				CakeChat.windows().copyMenu().close();
				editingAtStart = CakeChat.config().windowEditing;
				gripBefore = inGrip();
				// the command as the player types it: a client command, never sent to the server
				client.player.connection.sendCommand("cakechat edit");
			}
			case 104 -> gripOn = CakeChat.config().windowEditing && inGrip();
			case 106 -> shot(client, "edit");
			case 108 -> client.player.connection.sendCommand("cakechat edit");
			case 109 -> {
				boolean gripAfter = inGrip();
				boolean ok = !editingAtStart && !gripBefore && gripOn && !CakeChat.config().windowEditing && !gripAfter;
				CakeChat.LOGGER.info("cakechat self-test: edit lock ok={} (start editing={} grip={}; after /cakechat edit grip={}; after again editing={} grip={})",
						ok, editingAtStart, gripBefore, gripOn, CakeChat.config().windowEditing, gripAfter);
			}
			case 110 -> {
				CakeChat.windows().copyMenu().close();
				if (client.screen != null) {
					CakeChat.windows().findBar().open(client.screen);
					CakeChat.windows().findBar().search("compacted");
				}
				CakeChat.LOGGER.info("cakechat self-test: find searching={} found={}", CakeChat.windows().findBar().searching(),
						CakeChat.windows().findBar().found());
			}
			case 130 -> shot(client, "find");
			case 140 -> client.setScreen(SettingsScreen.create(null));
			case 160 -> {
				CakeChat.LOGGER.info("cakechat self-test: settings screen {}", client.screen == null ? null : client.screen.getClass().getName());
				shot(client, "settings");
			}
			case 165 -> {
				// with CakeUI 3+ in the run (-Pcakeui_dir): the windows are movables; place one as the editor would
				if (CakeUIBridge.available()) {
					ChatView view = CakeChat.windows().views().get(0);
					int w = client.getWindow().getGuiScaledWidth();
					int h = client.getWindow().getGuiScaledHeight();
					try {
						Class<?> mv = Class.forName("io.github.harrythecake.cakeui.HudMovables");
						java.lang.reflect.Method all = mv.getDeclaredMethod("all");
						all.setAccessible(true);
						java.util.Map<?, ?> movables = (java.util.Map<?, ?>) all.invoke(null);
						Object m = movables.get("~cakechat:window1");
						m.getClass().getMethod("place", double.class, double.class, double.class, double.class, int.class, int.class)
								.invoke(m, 40.0, 30.0, 200.0, 80.0, w, h);
						boolean ok = view.boxX() == 40 && view.boxWidth() == 200 && view.boxTop() == 30
								&& CakeChat.config().windows.get(0).x == 40;
						CakeChat.LOGGER.info("cakechat self-test: CakeUI movables {}, window 1 placed at {} {} {} ({})", movables.keySet(),
								view.boxX(), view.boxTop(), view.boxWidth(), ok ? "PASS" : "FAIL");
					} catch (ReflectiveOperationException | RuntimeException e) {
						CakeChat.LOGGER.info("cakechat self-test: CakeUI movables FAIL {}", e.toString());
					}
				} else {
					CakeChat.LOGGER.info("cakechat self-test: no CakeUI 3 in this run, movables not checked");
				}
			}
			case 170 -> {
				// on Quiet (shows none of the lines), so the unread counts below aren't read by All being in view
				java.util.List<ChatConfig.Tab> tabs = CakeChat.config().windows.get(0).tabs;
				CakeChat.config().windows.get(0).selectedTab = tabs.indexOf(markTabs.get(0)) - 1;
				CakeChat.windows().views().get(0).invalidate();
				client.setScreen(new ChatScreen(""));
			}
			case 172 -> {
				// tab menu: right-click the Count tab, Mute
				boolean open = rightClickTab(markTabs.get(1));
				CakeChat.LOGGER.info("cakechat self-test: tab menu open on right-click={}", open);
			}
			case 175 -> shot(client, "tabmenu");
			case 180 -> {
				clickItem(TabMenu.Item.MUTE);
				ChatConfig.Tab count = markTabs.get(1);
				boolean ok = count.muted && CakeChat.config().unreadMark(count) == ChatConfig.UnreadMark.OFF
						&& !CakeChat.windows().tabMenu().isOpen();
				CakeChat.LOGGER.info("cakechat self-test: tab menu mute muted={} mark={} {}", count.muted, CakeChat.config().unreadMark(count), ok ? "PASS" : "FAIL");
			}
			case 182 -> {
				// Hide: out of the tab bar and out of routing; the other tabs keep their unread counts through the rebuild
				java.util.List<ChatConfig.Tab> tabs = CakeChat.config().windows.get(0).tabs;
				int none = tabs.indexOf(markTabs.get(2));
				int noneBefore = CakeChat.windows().unread(0, none);
				rightClickTab(markTabs.get(1));
				clickItem(TabMenu.Item.HIDE);
				int count = tabs.indexOf(markTabs.get(1));
				ChatView view = CakeChat.windows().views().get(0);
				boolean routed = CakeChat.windows().rules().route("compacted").get(CakeChat.windows().rules().index(0, count));
				int noneAfter = CakeChat.windows().unread(0, none);
				boolean ok = markTabs.get(1).hidden && !view.tabShown(count) && !routed && noneBefore > 0 && noneAfter == noneBefore;
				CakeChat.LOGGER.info("cakechat self-test: tab menu hide hidden={} shown={} routed={} None unread {} -> {} {}",
						markTabs.get(1).hidden, view.tabShown(count), routed, noneBefore, noneAfter, ok ? "PASS" : "FAIL");
			}
			case 184 -> shot(client, "tabhidden");
			case 186 -> {
				// Edit: the Dot tab's settings on a screen of their own
				rightClickTab(markTabs.get(0));
				clickItem(TabMenu.Item.EDIT);
			}
			case 196 -> {
				String page = client.screen instanceof dev.isxander.yacl3.gui.YACLScreen yacl && yacl.tabManager.getCurrentTab() != null
						? yacl.tabManager.getCurrentTab().getTabTitle().getString() : null;
				String want = Component.translatable("cakechat.config.tab", "Dot").getString();
				CakeChat.LOGGER.info("cakechat self-test: tab menu edit screen={} page={} {}", client.screen == null ? null : client.screen.getClass().getSimpleName(),
						page, want.equals(page) ? "PASS" : "FAIL");
				shot(client, "tabedit");
			}
			case 200 -> client.setScreen(new ChatScreen(""));
			case 202 -> {
				// the "+" tab: its screen refuses two words and a channel the window has, takes a new one
				ChatView view = CakeChat.windows().views().get(0);
				int[] plus = view.addTabButton();
				CakeChat.windows().mouseClicked(plus[0] + 2, view.boxBottom() + 4, 0);
				boolean open = client.screen instanceof AddTabScreen;
				boolean ok = open;
				if (open) {
					AddTabScreen add = (AddTabScreen) client.screen;
					add.fill("two words", false);
					boolean twoWords = add.canAdd();
					add.fill("tr", false);
					boolean exists = add.canAdd();
					// /join off: the self-test sends nothing to the server
					add.fill("party", false);
					ok = !twoWords && !exists && add.canAdd();
				}
				CakeChat.LOGGER.info("cakechat self-test: add tab screen open={} {}", open, ok ? "PASS" : "FAIL");
			}
			case 205 -> shot(client, "addtab");
			case 208 -> {
				if (client.screen instanceof AddTabScreen add) {
					add.confirm();
				}
				ChatConfig.Window w = CakeChat.config().windows.get(0);
				ChatConfig.Tab party = w.tabs.get(w.tabs.size() - 1);
				boolean ok = "party".equals(party.name) && "^<party> ".equals(party.pattern) && party.channel.isEmpty()
						&& w.selectedTab == w.tabs.size() - 1 && client.screen instanceof ChatScreen;
				CakeChat.LOGGER.info("cakechat self-test: add tab name={} pattern={} channel='{}' selected={} {}", party.name, party.pattern,
						party.channel, w.selectedTab == w.tabs.size() - 1, ok ? "PASS" : "FAIL");
			}
			case 212 -> {
				// drag the new tab in front of Quiet (window moving is off: a drag reorders at once)
				ChatView view = CakeChat.windows().views().get(0);
				java.util.List<ChatConfig.Tab> tabs = view.window().tabs;
				double y = view.boxBottom() + 4;
				double from = tabX(view, tabs.size() - 1);
				double to = tabX(view, tabs.indexOf(markTabs.get(0)) - 1);
				CakeChat.windows().mouseClicked(from, y, 0);
				CakeChat.windows().mouseDragged(from - 10, y, 0);
				CakeChat.windows().mouseDragged(to, y, 0);
				dropAt = to;
			}
			case 214 -> shot(client, "reorder");
			case 218 -> {
				ChatView view = CakeChat.windows().views().get(0);
				java.util.List<ChatConfig.Tab> tabs = view.window().tabs;
				int quietBefore = tabs.indexOf(markTabs.get(0)) - 1;
				CakeChat.windows().mouseReleased(dropAt, view.boxBottom() + 4, 0);
				int party = indexOfName(tabs, "party");
				int quiet = indexOfName(tabs, "Quiet");
				boolean ok = party == quietBefore && quiet == quietBefore + 1 && view.window().selectedTab == party;
				CakeChat.LOGGER.info("cakechat self-test: drag reorder party={} quiet={} (Quiet was {}), still selected={} {}",
						party, quiet, quietBefore, view.window().selectedTab == party, ok ? "PASS" : "FAIL");
			}
			case 230 -> {
				CakeChat.config().windows.get(0).tabs.removeIf(t -> markTabs.stream().anyMatch(m -> m == t)
						|| "Quiet".equals(t.name) || "party".equals(t.name));
				CakeChat.config().windows.get(0).selectedTab = 0;
				CakeChat.saveConfig();
				client.setScreen(null);
				CakeChat.LOGGER.info("cakechat self-test done");
			}
			default -> {
			}
		}
	}

	private static double dropAt;

	/** A point on the left part of a shown tab (scanning the tab bar), for drags. */
	private static double tabX(ChatView view, int tab) {
		double y = view.boxBottom() + 4;
		for (int x = view.boxX(); x < view.boxX() + 2000; x++) {
			if (view.tabAt(x, y) == tab) {
				return x + 1;
			}
		}
		return -1;
	}

	private static int indexOfName(java.util.List<ChatConfig.Tab> tabs, String name) {
		for (int i = 0; i < tabs.size(); i++) {
			if (name.equals(tabs.get(i).name)) {
				return i;
			}
		}
		return -1;
	}

	/** Right-clicks a main-window tab in the open chat (found by scanning its tab bar); true when the tab menu opened. */
	private static boolean rightClickTab(ChatConfig.Tab tab) {
		ChatView view = CakeChat.windows().views().get(0);
		int t = view.window().tabs.indexOf(tab);
		double y = view.boxBottom() + 4;
		for (int x = view.boxX(); x < view.boxX() + 2000; x++) {
			if (view.tabAt(x, y) == t) {
				return CakeChat.windows().mouseClicked(x, y, 1) && CakeChat.windows().tabMenu().isOpen();
			}
		}
		return false;
	}

	private static void clickItem(TabMenu.Item item) {
		double[] p = CakeChat.windows().tabMenu().itemPoint(item);
		CakeChat.windows().mouseClicked(p[0], p[1], 0);
	}

	/** Whether a press on the main window's resize corner would be taken as the grip. */
	private static boolean inGrip() {
		ChatView view = CakeChat.windows().views().get(0);
		return view.inGrip(view.boxX() + view.boxWidth() - 2, view.boxTop() + 2);
	}

	private static void shot(Minecraft client, String name) {
		Screenshot.grab(client.gameDirectory, "cakechat-selftest-" + name + ".png", client.getMainRenderTarget(),
				message -> CakeChat.LOGGER.info("cakechat self-test: screenshot {}", name));
	}
}
