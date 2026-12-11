package io.github.harrythecake.cakechat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatConfigTest {
	@TempDir
	Path dir;

	@Test
	void missingFileGivesDefaults() {
		ChatConfig config = ChatConfig.load(dir.resolve("config.json"));
		assertEquals(0, config.history.maxMessages);
		assertTrue(config.history.keepOnDisconnect);
		assertTrue(config.compact.enabled);
	}

	@Test
	void resetTargetIsTheShippedTab() {
		List<ChatConfig.Tab> shipped = ChatConfig.Window.main().tabs;
		// a default tab the player edited: reset brings back its own pattern and channel, not a blank "All" tab
		ChatConfig.Tab trade = shipped.get(3).copy();
		trade.channel = "x";
		trade.pattern = "changed";
		ChatConfig.Tab target = trade.resetTarget();
		assertEquals(shipped.get(3).name, target.name);
		assertEquals("^<tr> ", target.pattern);
		assertEquals("tr", target.channel);
		assertEquals(shipped.get(3).server, target.server);
		// renamed but pattern unchanged: still found
		ChatConfig.Tab lfg = shipped.get(2).copy();
		lfg.name = "Groups";
		lfg.channel = "";
		assertEquals("lfg", lfg.resetTarget().channel);
		assertEquals(shipped.get(2).name, lfg.resetTarget().name);
		// a tab the player added: reset keeps it as it is
		ChatConfig.Tab own = ChatConfig.Tab.named("Mine", "^<mine> ");
		own.channel = "mine";
		ChatConfig.Tab ownTarget = own.resetTarget();
		assertEquals("Mine", ownTarget.name);
		assertEquals("^<mine> ", ownTarget.pattern);
		assertEquals("mine", ownTarget.channel);
	}

	@Test
	void roundTrip() throws IOException {
		Path file = dir.resolve("cakechat").resolve("config.json");
		ChatConfig config = new ChatConfig();
		config.history.maxMessages = 5000;
		config.compact.mode = ChatConfig.Compact.Mode.WITHIN_SECONDS;
		config.timestamps.placement = ChatConfig.Timestamps.Placement.BEFORE;
		config.save(file);

		ChatConfig back = ChatConfig.load(file);
		assertEquals(5000, back.history.maxMessages);
		assertEquals(ChatConfig.Compact.Mode.WITHIN_SECONDS, back.compact.mode);
		assertEquals(ChatConfig.Timestamps.Placement.BEFORE, back.timestamps.placement);
		assertFalse(Files.exists(file.resolveSibling("config.json.tmp")));
	}

	@Test
	void partialFileKeepsOtherDefaults() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"compact\": {\"enabled\": false, \"mode\": \"NO_SUCH_MODE\"}, \"timestamps\": null}", StandardCharsets.UTF_8);

		ChatConfig config = ChatConfig.load(file);
		assertFalse(config.compact.enabled);
		assertEquals(ChatConfig.Compact.Mode.LATEST, config.compact.mode);
		assertEquals(" (x{count})", config.compact.format);
		assertEquals("HH:mm", config.timestamps.pattern);
		assertTrue(config.history.keepOnDisconnect);
	}

	@Test
	void windowsAreRepaired() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"windows\": [{\"tabs\": [], \"selectedTab\": 4}, null, {\"x\": 300, \"tabs\": [{\"name\": \"Trade\", \"pattern\": null, \"prefix\": \"/tr \"}], \"selectedTab\": 3}]}",
				StandardCharsets.UTF_8);

		ChatConfig config = ChatConfig.load(file);
		assertEquals(2, config.windows.size());
		assertEquals("cakechat.tab.all", config.windows.get(0).tabs.get(0).name);
		assertEquals(0, config.windows.get(0).selectedTab);
		ChatConfig.Window trade = config.windows.get(1);
		assertEquals(300, trade.x);
		assertEquals("", trade.tabs.get(0).pattern);
		assertEquals("/tr ", trade.tabs.get(0).prefix);
		assertEquals(0, trade.selectedTab);
	}

	@Test
	void noWindowsGivesTheMainOne() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"windows\": []}", StandardCharsets.UTF_8);
		ChatConfig.Window main = ChatConfig.load(file).windows.get(0);
		assertEquals(-1, main.width);
		assertEquals(40, main.bottom);
	}

	@Test
	void version1GetsTheChineseTabAfterTrade() throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig old = new ChatConfig();
		old.configVersion = 1;
		old.windows.get(0).tabs.removeIf(t -> t.name.equals("cakechat.tab.zh"));
		old.windows.get(0).selectedTab = 5;
		old.save(file);

		ChatConfig config = ChatConfig.load(file);
		assertEquals(5, config.configVersion);
		List<ChatConfig.Tab> tabs = config.windows.get(0).tabs;
		assertEquals("cakechat.tab.trade", tabs.get(3).name);
		assertEquals("cakechat.tab.zh", tabs.get(4).name);
		assertEquals("zh", tabs.get(4).channel);
		assertEquals(6, config.windows.get(0).selectedTab, "still on the same tab");
	}

	@Test
	void version2GuildTabGetsTheGuildChannel() throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig old = new ChatConfig();
		old.configVersion = 2;
		old.windows.get(0).tabs.get(5).channel = "";
		old.save(file);

		ChatConfig config = ChatConfig.load(file);
		assertEquals(5, config.configVersion);
		assertEquals("cakechat.tab.guild", config.windows.get(0).tabs.get(5).name);
		assertEquals(GuildTag.PLACEHOLDER, config.windows.get(0).tabs.get(5).channel);
	}

	@Test
	void version2KeepsAGuildChannelThePlayerSet() throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig old = new ChatConfig();
		old.configVersion = 2;
		old.windows.get(0).tabs.get(5).channel = "XYZ";
		old.save(file);

		assertEquals("XYZ", ChatConfig.load(file).windows.get(0).tabs.get(5).channel);
	}

	/** A version-3 file whose main window is the shipped one with tabs 1..n replaced by what the old reset wrote. */
	private Path blankedFile(String shownAll, int... blanked) throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig old = new ChatConfig();
		old.configVersion = 3;
		for (int i : blanked) {
			old.windows.get(0).tabs.set(i, ChatConfig.Tab.named(shownAll, ""));
		}
		old.save(file);
		return file;
	}

	@Test
	void version3RepairsTabsTheOldResetBlanked() throws IOException {
		Path file = blankedFile("All", 1, 2, 3, 4, 5, 6);
		ChatConfig config = ChatConfig.load(file);
		assertEquals(5, config.configVersion);
		List<ChatConfig.Tab> shipped = ChatConfig.Window.main().tabs;
		List<ChatConfig.Tab> tabs = config.windows.get(0).tabs;
		assertEquals(shipped.size(), tabs.size());
		for (int i = 0; i < shipped.size(); i++) {
			assertEquals(shipped.get(i).name, tabs.get(i).name);
			assertEquals(shipped.get(i).pattern, tabs.get(i).pattern);
			assertEquals(shipped.get(i).channel, tabs.get(i).channel);
			assertEquals(shipped.get(i).server, tabs.get(i).server);
		}
		// and the repaired file stays repaired
		config.save(file);
		assertEquals("cakechat.tab.guild", ChatConfig.load(file).windows.get(0).tabs.get(5).name);
	}

	@Test
	void version3RepairsChineseBlankedTabs() throws IOException {
		List<ChatConfig.Tab> tabs = ChatConfig.load(blankedFile("全部", 2, 3)).windows.get(0).tabs;
		assertEquals("cakechat.tab.global", tabs.get(1).name);
		assertEquals("lfg", tabs.get(2).channel);
		assertEquals("tr", tabs.get(3).channel);
	}

	@Test
	void version3KeepsAllTabsThatAreNotTheOldResets() throws IOException {
		Path file = dir.resolve("config.json");
		// a ChatPlus import: its own "All" tab first, then an "All" tab the player kept on purpose
		Files.writeString(file, "{\"configVersion\": 3, \"windows\": [{\"tabs\": [{\"name\": \"All\"}, {\"name\": \"All\"}]}]}",
				StandardCharsets.UTF_8);
		List<ChatConfig.Tab> imported = ChatConfig.load(file).windows.get(0).tabs;
		assertEquals("All", imported.get(0).name);
		assertEquals("All", imported.get(1).name);

		// shipped first tab, but the "All" tab has a setting of its own, or its shipped tab is still there elsewhere
		Files.writeString(file, "{\"configVersion\": 3, \"windows\": [{\"tabs\": [{\"name\": \"cakechat.tab.all\"},"
				+ " {\"name\": \"All\", \"alwaysAdd\": true}, {\"name\": \"All\"}, {\"name\": \"cakechat.tab.lfg\", \"pattern\": \"^<lfg> \"}]}]}",
				StandardCharsets.UTF_8);
		List<ChatConfig.Tab> tabs = ChatConfig.load(file).windows.get(0).tabs;
		assertEquals("All", tabs.get(1).name, "has a setting of its own");
		assertEquals("All", tabs.get(2).name, "the LFG tab is already in the window");
		assertEquals("cakechat.tab.lfg", tabs.get(3).name);
	}

	@Test
	void currentVersionIsNotRepairedAgain() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"configVersion\": 5, \"windows\": [{\"tabs\": [{\"name\": \"cakechat.tab.all\"}, {\"name\": \"All\"}]}]}",
				StandardCharsets.UTF_8);
		assertEquals("All", ChatConfig.load(file).windows.get(0).tabs.get(1).name);
	}

	/** A version-4 file: the shipped main window as 0.4.0 had it (no Runestone), plus a tab the player added after Whisper. */
	private Path version4File(int selected) throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig old = new ChatConfig();
		old.configVersion = 4;
		old.windows.get(0).tabs.removeIf(t -> t.name.equals(ChatConfig.Tab.RUNESTONE));
		old.windows.get(0).tabs.add(ChatConfig.Tab.named("Party", "^<party> "));
		old.windows.get(0).selectedTab = selected;
		old.save(file);
		return file;
	}

	@Test
	void version4GetsRunestoneAfterWhisper() throws IOException {
		ChatConfig config = ChatConfig.load(version4File(7));
		assertEquals(5, config.configVersion);
		List<ChatConfig.Tab> tabs = config.windows.get(0).tabs;
		assertEquals(9, tabs.size());
		assertEquals("cakechat.tab.whisper", tabs.get(6).name);
		ChatConfig.Tab rs = tabs.get(7);
		assertEquals("Runestone", rs.name, "plain name, not a translation key");
		assertEquals("^\\[RS\\]", rs.pattern);
		assertEquals("", rs.channel, "no Runestone channel to join");
		assertEquals(ChatConfig.Tab.MONUMENTA, rs.server);
		assertEquals("Party", tabs.get(8).name);
		assertEquals(8, config.windows.get(0).selectedTab, "still on Party");
	}

	@Test
	void version4SelectionBeforeRunestoneStays() throws IOException {
		assertEquals(3, ChatConfig.load(version4File(3)).windows.get(0).selectedTab);
	}

	@Test
	void version4KeepsARunestoneTabThePlayerMade() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"configVersion\": 4, \"windows\": [{\"tabs\": [{\"name\": \"cakechat.tab.all\"},"
				+ " {\"name\": \"cakechat.tab.global\", \"pattern\": \"^<g> \"}, {\"name\": \"RS\", \"pattern\": \"^\\\\[RS\\\\]\"}]}]}",
				StandardCharsets.UTF_8);
		List<ChatConfig.Tab> tabs = ChatConfig.load(file).windows.get(0).tabs;
		assertEquals(3, tabs.size(), "same pattern already there");
		assertEquals("RS", tabs.get(2).name);
	}

	@Test
	void version4LeavesSetupsWithoutShippedTabsAlone() throws IOException {
		Path file = dir.resolve("config.json");
		// a ChatPlus import: its own plain-text tabs
		Files.writeString(file, "{\"configVersion\": 4, \"windows\": [{\"tabs\": [{\"name\": \"All\"}, {\"name\": \"Trade\", \"pattern\": \"^<tr> \"}]}]}",
				StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		assertEquals(2, config.windows.get(0).tabs.size());
		assertEquals(5, config.configVersion);
	}

	@Test
	void backgroundFieldsDefaultAndUnsafeFileNamesDrop() throws IOException {
		Path file = dir.resolve("config.json");
		// a 0.4.0 window without the fields, and a hand-edited one pointing outside the backgrounds folder
		Files.writeString(file, "{\"configVersion\": 5, \"windows\": [{\"tabs\": [{\"name\": \"Mine\"}]},"
				+ " {\"background\": \"FILE\", \"backgroundFile\": \"../../options.txt\", \"tabs\": [{\"name\": \"B\"}]}]}",
				StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		assertEquals(ChatConfig.Background.DEFAULT, config.windows.get(0).background);
		assertEquals("", config.windows.get(0).backgroundFile);
		assertEquals(ChatConfig.Background.FILE, config.windows.get(1).background);
		assertEquals("", config.windows.get(1).backgroundFile);
	}

	@Test
	void unreadMarkDefaultsToDotAndTabsCanChooseTheirOwn() throws IOException {
		Path file = dir.resolve("config.json");
		// a 0.4.0 file without the fields, one tab with its own choice and one with a name this version doesn't know
		Files.writeString(file, "{\"configVersion\": 5, \"windows\": [{\"tabs\": [{\"name\": \"A\"},"
				+ " {\"name\": \"B\", \"unreadMark\": \"NUMBER\"}, {\"name\": \"C\", \"unreadMark\": \"BLINK\"}]}]}",
				StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		List<ChatConfig.Tab> tabs = config.windows.get(0).tabs;
		assertEquals(ChatConfig.UnreadMark.DOT, config.unreadMark);
		assertEquals(ChatConfig.TabMark.DEFAULT, tabs.get(0).unreadMark);
		assertEquals(ChatConfig.UnreadMark.DOT, config.unreadMark(tabs.get(0)));
		assertEquals(ChatConfig.UnreadMark.NUMBER, config.unreadMark(tabs.get(1)));
		assertEquals(ChatConfig.TabMark.DEFAULT, tabs.get(2).unreadMark, "an unknown name reads as the general setting");
		config.unreadMark = ChatConfig.UnreadMark.OFF;
		assertEquals(ChatConfig.UnreadMark.OFF, config.unreadMark(tabs.get(0)), "DEFAULT follows the general setting");
		assertEquals(ChatConfig.UnreadMark.NUMBER, config.unreadMark(tabs.get(1)), "a tab's own choice wins");
		assertEquals(ChatConfig.TabMark.NUMBER, tabs.get(1).copy().unreadMark, "copies keep it");
		tabs.get(1).muted = true;
		assertEquals(ChatConfig.UnreadMark.OFF, config.unreadMark(tabs.get(1)), "a muted tab shows no mark");
	}

	@Test
	void mutedAndHiddenDefaultOffAndSurviveCopyAndSave() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"windows\": [{\"tabs\": [{\"name\": \"A\"}, {\"name\": \"B\", \"muted\": true, \"hidden\": true}]}]}",
				StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		List<ChatConfig.Tab> tabs = config.windows.get(0).tabs;
		assertFalse(tabs.get(0).muted, "missing field = not muted");
		assertFalse(tabs.get(0).hidden, "missing field = not hidden");
		assertTrue(tabs.get(1).copy().muted);
		assertTrue(tabs.get(1).copy().hidden);
		config.save(file);
		ChatConfig again = ChatConfig.load(file);
		assertTrue(again.windows.get(0).tabs.get(1).muted);
		assertTrue(again.windows.get(0).tabs.get(1).hidden);
	}

	@Test
	void migrationLeavesCustomTabsAlone() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"configVersion\": 1, \"windows\": [{\"tabs\": [{\"name\": \"Mine\"}]}]}", StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		assertEquals(1, config.windows.get(0).tabs.size());
		assertTrue(config.channelMemory.isEmpty());
	}

	@Test
	void brokenFileIsKeptAside() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{ not json", StandardCharsets.UTF_8);

		ChatConfig config = ChatConfig.load(file);
		assertTrue(config.compact.enabled);
		assertTrue(Files.exists(dir.resolve("config.json.broken")));
		assertFalse(Files.exists(file));
	}

	@Test
	void windowEditingIsOffByDefault() {
		assertFalse(new ChatConfig().windowEditing);
		assertFalse(ChatConfig.load(dir.resolve("config.json")).windowEditing);
	}

	@Test
	void olderFileWithoutWindowEditingLoadsLocked() throws IOException {
		Path file = dir.resolve("config.json");
		// a 0.3.0 file: config version 3, moved main window, no windowEditing field
		Files.writeString(file, "{\"configVersion\": 3, \"windows\": [{\"x\": 12, \"bottom\": 60, \"tabs\": [{\"name\": \"Mine\"}]}]}",
				StandardCharsets.UTF_8);
		ChatConfig config = ChatConfig.load(file);
		assertFalse(config.windowEditing);
		assertEquals(12, config.windows.get(0).x);
		assertEquals(5, config.configVersion);
	}

	@Test
	void windowEditingIsSaved() throws IOException {
		Path file = dir.resolve("config.json");
		ChatConfig config = new ChatConfig();
		config.windowEditing = true;
		config.save(file);
		assertTrue(ChatConfig.load(file).windowEditing);
	}

	@Test
	void timestampPatternCheck() {
		assertTrue(ChatConfig.Timestamps.validPattern("HH:mm:ss"));
		assertFalse(ChatConfig.Timestamps.validPattern("HH:mm{"));
	}
}
