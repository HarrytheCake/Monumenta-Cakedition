package io.github.harrythecake.caketext.translator.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.caketext.translator.CommandHelp;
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
 * Dev-client check of the Cake command standard, {@code -Dcaketext.translator.selftest=commands} in a world (smoke.py
 * {@code --world}): {@code /caketranslator} is a registered client command and every old root isn't, {@code help} prints
 * the title + one line per entry with every text translated, and each of {@link #STEPS} does what it should
 * ("screen" = a screen opens within 15 ticks, "ok" = it answers). Everything runs through Fabric's client dispatcher
 * (never chat, never the server). Logs one PASS/FAIL line per check, shoots
 * {@code screenshots/caketext.translator-commands-<n>.png}, then logs "caketext.translator command self-test done".
 */
final class CommandSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger("caketext.translator");
	private static final String[][] STEPS = {
			{"caketranslator reload", "ok"},
			{"caketranslator status", "ok"},
			{"caketranslator", "screen"}
	};
	private static int ticks = -1;
	private static int failures;

	private CommandSelfTest() {
	}

	static void registerIfAsked() {
		if ("commands".equals(System.getProperty("caketext.translator.selftest"))) {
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
			check(translated, "every help text has a translation");
			int lines = run(mc, CommandHelp.ROOT + " help");
			check(lines == CommandHelp.LINES.size() + 1, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
		} else if (ticks == 60) {
			shot(mc, 0);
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
				shot(mc, i + 1);
			} else if (phase == 30 && mc.screen != null) {
				mc.setScreen(null);
			}
		} else if (i == STEPS.length && phase == 0) {
			if (failures == 0) {
				LOG.info("caketext.translator command self-test: all PASS");
			} else {
				LOG.error("caketext.translator command self-test: {} FAIL", failures);
			}
			LOG.info("caketext.translator command self-test done");
		}
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("caketext.translator command self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("caketext.translator command self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("caketext.translator command self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, int n) {
		Screenshot.grab(mc.gameDirectory, "caketext.translator-commands-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
