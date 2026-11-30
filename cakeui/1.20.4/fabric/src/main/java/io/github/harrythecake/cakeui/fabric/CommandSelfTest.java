package io.github.harrythecake.cakeui.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakeui.CommandHelp;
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
 * Dev-client check of the Cake command standard, {@code -Dcakeui.selftest=commands} in a world (smoke.py
 * {@code --world}): {@code /cakeui} is a registered client command and every old root isn't, {@code help} prints
 * the title + one line per entry with every text translated, and each of {@link #STEPS} does what it should
 * ("screen" = a screen opens within 15 ticks, "ok" = it answers). Everything runs through Fabric's client dispatcher
 * (never chat, never the server). Logs one PASS/FAIL line per check, shoots
 * {@code screenshots/cakeui-commands-<n>.png}, then logs "cakeui command self-test done".
 */
final class CommandSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger("cakeui");
	private static final String[][] STEPS = {
			{"cakeui reload", "ok"},
			{"cakeui", "screen"}
	};
	private static int ticks = -1;
	private static int failures;

	private CommandSelfTest() {
	}

	static void registerIfAsked() {
		if ("commands".equals(System.getProperty("cakeui.selftest"))) {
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
			check(lines == CommandHelp.LINES.size() + CommandHelp.LINES_1_20_4.size() + 1, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
		} else if (ticks == 50) {
			// /cakeui effects: made-up effects, the hide list (restored afterwards), clear
			java.util.Set<String> before = new java.util.LinkedHashSet<>(io.github.harrythecake.cakeui.EffectSettings.hidden());
			run(mc, CommandHelp.ROOT + " effects fake sample");
			int all = io.github.harrythecake.cakeui.EffectSources.current().size();
			check(all >= 9, "fake sample shows " + all + " effects");
			run(mc, CommandHelp.ROOT + " effects fake good 0 Made-up Buff +7%");
			check(io.github.harrythecake.cakeui.EffectSources.unfiltered().stream().anyMatch(e -> e.name().equals("Made-up Buff") && e.power().equals("+7%")),
					"fake good with a power");
			check(run(mc, CommandHelp.ROOT + " effects fake vanilla haste 30 3") == 1
					&& io.github.harrythecake.cakeui.EffectSources.unfiltered().stream().anyMatch(e -> "minecraft:haste".equals(e.icon())),
					"fake vanilla haste");
			run(mc, CommandHelp.ROOT + " effects hide Speed");
			run(mc, CommandHelp.ROOT + " effects hide Stasis");
			int shown = io.github.harrythecake.cakeui.EffectSources.current().size();
			int listed = run(mc, CommandHelp.ROOT + " effects");
			check(shown == listed - 2 && io.github.harrythecake.cakeui.EffectSettings.hidden().contains("minecraft:speed")
					&& io.github.harrythecake.cakeui.EffectSettings.hidden().contains("stasis"), "hide Speed + Stasis: " + shown + " of " + listed + " shown");
			shot(mc, 50);
			run(mc, CommandHelp.ROOT + " effects show stasis");
			check(io.github.harrythecake.cakeui.EffectSources.current().size() == shown + 1, "show stasis again");
			run(mc, CommandHelp.ROOT + " effects show all");
			for (String k : before) {
				run(mc, CommandHelp.ROOT + " effects hide " + k);
			}
			run(mc, CommandHelp.ROOT + " effects fake clear");
			check(io.github.harrythecake.cakeui.EffectSources.unfiltered().stream().noneMatch(e -> e.name().equals("Made-up Buff")), "fake clear");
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
				LOG.info("cakeui command self-test: all PASS");
			} else {
				LOG.error("cakeui command self-test: {} FAIL", failures);
			}
			LOG.info("cakeui command self-test done");
		}
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakeui command self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakeui command self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakeui command self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, int n) {
		Screenshot.grab(mc.gameDirectory, "cakeui-commands-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
