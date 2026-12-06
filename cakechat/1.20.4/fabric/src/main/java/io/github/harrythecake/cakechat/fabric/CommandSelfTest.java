package io.github.harrythecake.cakechat.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakechat.CakeChat;
import io.github.harrythecake.cakechat.ChatConfig;
import io.github.harrythecake.cakechat.CommandHelp;
import io.github.harrythecake.cakechat.EditCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-client check of the Cake command standard, {@code -Dcakechat.selftest=commands} in a world (smoke.py
 * {@code --world}): {@code /cakechat} is a registered client command and every old root isn't, {@code help} prints
 * the title + one line per entry with every text translated, and each of {@link #STEPS} does what it should
 * ("screen" = a screen opens within 15 ticks, "ok" = it answers). The edit commands (0.5.0) change and restore the
 * config: get/set with refusals, a window and a tab added, a pattern set and a bad one refused, a non-ASCII tab name,
 * a tab moved there and back, then tab and window removed through [Confirm]; the tab's confirm goes the way a chat click
 * does ({@code sendUnsignedCommand}), so it only takes effect if Fabric keeps it on the client. Everything else runs
 * through Fabric's client dispatcher (never chat, never the server). Logs one PASS/FAIL line per check, shoots
 * {@code screenshots/cakechat-commands-<n>.png}, then logs "cakechat command self-test done".
 */
final class CommandSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger("cakechat");
	private static final String[][] STEPS = {
			{"cakechat reload", "ok"},
			{"cakechat tablist", "ok"},
			{"cakechat", "screen"}
	};
	private static int ticks = -1;
	private static int failures;

	private CommandSelfTest() {
	}

	static void registerIfAsked() {
		if ("commands".equals(System.getProperty("cakechat.selftest"))) {
			ClientTickEvents.END_CLIENT_TICK.register(CommandSelfTest::tick);
		}
	}

	private static void tick(Minecraft mc) {
		if (ticks < 0) {
			if (mc.player == null || mc.getConnection() == null || mc.screen != null) {
				return;
			}
			ticks = 0;
		}
		ticks++;
		if (ticks == 40) {
			CommandDispatcher<FabricClientCommandSource> d = ClientCommandManager.getActiveDispatcher();
			check(d != null && d.getRoot().getChild(CommandHelp.ROOT) != null, "/" + CommandHelp.ROOT + " is a client command");
			for (String old : CommandHelp.OLD_ROOTS) {
				check(d != null && d.getRoot().getChild(old) == null, "old /" + old + " is gone");
			}
			boolean translated = I18n.exists(CommandHelp.TITLE);
			for (CommandHelp.Line l : CommandHelp.LINES) {
				translated &= I18n.exists(l.key());
			}
			for (CommandHelp.Line l : CommandHelp.EDIT_LINES) {
				translated &= I18n.exists(l.key());
			}
			check(translated, "every help text has a translation");
			int lines = run(mc, CommandHelp.ROOT + " help");
			int expected = CommandHelp.LINES.size() + CommandHelp.EDIT_LINES.size() + 1;
			check(lines == expected, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
		} else if (ticks == 50) {
			editChecks(mc);
		} else if (ticks == 60) {
			shot(mc, "0");
		} else if (ticks == 70) {
			mc.setScreen(new ChatScreen(""));
		} else if (ticks == 75) {
			shot(mc, "edit");
			mc.setScreen(null);
		}
		int at = ticks - 80;
		if (at < 0) {
			return;
		}
		int i = at / 40;
		int phase = at % 40;
		if (i < STEPS.length) {
			String command = STEPS[i][0];
			if (phase == 0) {
				if (mc.screen != null) {
					mc.setScreen(null);
				}
				int r = run(mc, command);
				if (STEPS[i][1].equals("ok")) {
					check(r > 0, "/" + command + " answered");
				}
			} else if (phase == 15 && STEPS[i][1].equals("screen")) {
				boolean open = mc.screen != null && !(mc.screen instanceof ChatScreen);
				check(open, "/" + command + " opened " + (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()));
				shot(mc, Integer.toString(i + 1));
			} else if (phase == 30 && mc.screen != null) {
				mc.setScreen(null);
			}
		} else if (i == STEPS.length && phase == 0) {
			if (failures == 0) {
				LOG.info("cakechat command self-test: all PASS");
			} else {
				LOG.error("cakechat command self-test: {} FAIL", failures);
			}
			LOG.info("cakechat command self-test done");
		}
	}

	/** The edit commands, all at once; the config ends as it started (same windows, tabs, values). */
	private static void editChecks(Minecraft mc) {
		ChatConfig c = CakeChat.config();
		int windows = c.windows.size();
		int mainTabs = c.windows.get(0).tabs.size();
		int seconds = c.compact.seconds;
		check(run(mc, "cakechat get") > 0, "/cakechat get answered");
		check(run(mc, "cakechat get compact.seconds") == 1, "/cakechat get compact.seconds answered");
		check(run(mc, "cakechat set compact.seconds 30") == 1 && CakeChat.config().compact.seconds == 30, "set compact.seconds 30");
		check(run(mc, "cakechat set compact.seconds 0") == 0 && CakeChat.config().compact.seconds == 30, "set compact.seconds 0 refused");
		check(run(mc, "cakechat set nope.nothing 1") == 0, "unknown setting refused");
		check(run(mc, "cakechat set compact.format \" [x{count}]\"") == 1 && CakeChat.config().compact.format.equals(" [x{count}]"),
				"quoted value keeps its leading space");
		run(mc, "cakechat set compact.format \" (x{count})\"");
		run(mc, "cakechat set compact.seconds " + seconds);

		check(run(mc, "cakechat window add") == 1 && CakeChat.config().windows.size() == windows + 1, "window add");
		int n = CakeChat.config().windows.size();
		check(run(mc, "cakechat window list") == n, "window list");
		check(run(mc, "cakechat window " + n + " set bottom 160") == 1 && CakeChat.config().windows.get(n - 1).bottom == 160, "window set bottom");
		check(run(mc, "cakechat tab " + n + " add Party Chat") == 1, "tab add");
		ChatConfig.Window w = CakeChat.config().windows.get(n - 1);
		check(w.tabs.size() == 2 && w.tabs.get(1).name.equals("Party Chat"), "tab added with its name");
		check(run(mc, "cakechat tab " + n + " \"Party Chat\" set pattern ^<party> ") == 1 && w.tabs.get(1).pattern.equals("^<party>"),
				"tab set pattern by quoted name");
		check(run(mc, "cakechat tab " + n + " 2 set pattern ([") == 0 && w.tabs.get(1).pattern.equals("^<party>"), "bad regex refused");
		check(run(mc, "cakechat tab main 中文 get") == 1, "tab found by a non-ASCII name");
		ChatConfig.Tab trade = CakeChat.config().windows.get(0).tabs.get(3);
		check(run(mc, "cakechat tab 1 trade move right") == 1 && CakeChat.config().windows.get(0).tabs.get(4) == trade, "tab move right");
		check(run(mc, "cakechat tab 1 trade move left") == 1 && CakeChat.config().windows.get(0).tabs.get(3) == trade, "tab move left");

		check(run(mc, "cakechat tab " + n + " 2 remove") == 1 && w.tabs.size() == 2, "tab remove asks first");
		mc.getConnection().sendUnsignedCommand("cakechat confirm " + EditCommands.lastAskId());
		check(w.tabs.size() == 1, "[Confirm] clicked the chat's way removed the tab on the client");
		check(run(mc, "cakechat tab " + n + " 1 remove") == 0, "a window's last tab stays");
		check(run(mc, "cakechat window 1 remove") == 0, "the main window stays");
		check(run(mc, "cakechat window " + n + " remove") == 1 && CakeChat.config().windows.size() == windows + 1, "window remove asks first");
		check(run(mc, "cakechat confirm " + EditCommands.lastAskId()) == 1 && CakeChat.config().windows.size() == windows, "window removed on confirm");
		check(run(mc, "cakechat confirm " + EditCommands.lastAskId()) == 0, "a confirm works once");
		check(CakeChat.config().windows.get(0).tabs.size() == mainTabs && CakeChat.config().compact.seconds == seconds,
				"config back as it started");
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakechat command self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakechat command self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakechat command self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, String n) {
		Screenshot.grab(mc.gameDirectory, "cakechat-commands-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
