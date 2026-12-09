package io.github.harrythecake.cakeconfighub.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.harrythecake.cakeconfighub.CommandHelp;
import io.github.harrythecake.cakeconfighub.JoinOfferClient;
import io.github.harrythecake.cakeconfighub.SharedSettingsScreen;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Dev-client check of the Cake command standard, {@code -Dcakeconfighub.selftest=commands} in a world (smoke.py
 * {@code --world}), with {@code -Dcakeconfighub.sharedDir=<scratch>} (the join offer part refuses the real Cake folder):
 * {@code /cakeconfighub} is a registered client command and every old root isn't, {@code help} prints the title + one
 * line per entry with every text translated, and each of {@link #STEPS} does what it should ("screen" = a screen opens
 * within 15 ticks, "ok" = it answers, "ran" = it ran, "off"/"on" = the join offer is off/on here, "shared" = the Shared
 * settings page opens). <b>Join offer</b>: a profile "Self Test 测试" is made in the scratch Cake folder before the world
 * loads, so the first join shows the offer line; its three buttons are then clicked in the chat screen the way a player
 * clicks them (Don't show again, Use favorite, Choose a profile…) and must work client-side, while a trap command
 * {@code cakeconfighub} registered on the integrated server counts anything that reached the server (must stay 0; a
 * second trap command sent on purpose shows the trap works). Typed commands run through Fabric's client dispatcher.
 * Logs one PASS/FAIL line per check, shoots {@code screenshots/cakeconfighub-commands-<n>.png}, then logs
 * "cakeconfighub command self-test done".
 */
final class CommandSelfTest {
	private static final Logger LOG = LoggerFactory.getLogger("cakeconfighub");
	static final String OFFER_PROFILE = "Self Test 测试";
	private static final String[][] STEPS = {
			{"cakeconfighub reload", "ok"},
			{"cakeconfighub status", "ok"},
			{"cakeconfighub sync", "ok"},
			{"cakeconfighub use", "ok"},
			{"cakeconfighub use \"No such 档案; x\"", "ran"},
			{"cakeconfighub offer", "ok"},
			{"cakeconfighub offer test", "ok"},
			{"cakeconfighub offer off", "off"},
			{"cakeconfighub offer on", "on"},
			{"cakeconfighub shared", "shared"},
			{"cakeconfighub", "screen"}
	};
	private static final AtomicInteger leaked = new AtomicInteger();
	private static final AtomicInteger control = new AtomicInteger();
	private static boolean scratch;
	private static int ticks = -1;
	private static int failures;

	private CommandSelfTest() {
	}

	static void registerIfAsked() {
		if ("commands".equals(System.getProperty("cakeconfighub.selftest"))) {
			ClientTickEvents.END_CLIENT_TICK.register(CommandSelfTest::tick);
			scratch = SharedSettings.cakeFolder().source() == SharedDirs.Source.PROPERTY;
			if (scratch) {
				try {
					if (SharedSettings.profileNamed(OFFER_PROFILE) == null) {
						SharedSettings.storage().create(new Profile(OFFER_PROFILE));
					}
				} catch (Exception e) {
					LOG.error("cakeconfighub command self-test: can't make the offer's profile: {}", e.toString());
				}
			}
		}
	}

	private static void tick(Minecraft mc) {
		if (ticks < 0) {
			if (ticks < -1 || mc.player == null || mc.getConnection() == null || mc.screen != null) {
				return;
			}
			ticks = 0;
		}
		ticks++;
		if (ticks == 5) {
			trapServer(mc);
		}
		if (ticks == 40) {
			CommandDispatcher<FabricClientCommandSource> d = ClientCommandManager.getActiveDispatcher();
			check(d != null && d.getRoot().getChild(CommandHelp.ROOT) != null, "/" + CommandHelp.ROOT + " is a client command");
			for (String old : CommandHelp.OLD_ROOTS) {
				check(d != null && d.getRoot().getChild(old) == null, "old /" + old + " is gone");
			}
			boolean translated = I18n.exists(CommandHelp.TITLE);
			for (CommandHelp.Line l : CommandHelp.withOffer()) {
				translated &= I18n.exists(l.key());
			}
			check(translated, "every help text has a translation");
			int lines = run(mc, CommandHelp.ROOT + " help");
			check(lines == CommandHelp.withOffer().size() + 1, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
		} else if (ticks == 60) {
			shot(mc, "0");
			check(scratch, "join offer: a scratch Cake folder (-D" + SharedDirs.PROPERTY + ") " + SharedSettings.cakeFolder().root());
			Component line = JoinOfferClient.lastShown();
			List<String> cmds = line == null ? List.of() : JoinOfferClient.commands(line);
			check(JoinOffer.available(), "join offer: /cakeconfighub is a client command now (the offer's own check)");
			check(JoinOfferClient.checked() && line != null && cmds.equals(List.of(JoinOffer.useCommand(OFFER_PROFILE), JoinOffer.CHOOSE_COMMAND,
					JoinOffer.OFF_COMMAND)), "join offer: line shown at the first join with Use \"" + OFFER_PROFILE + "\" / Choose / Don't show again " + cmds);
			mc.setScreen(new ChatScreen(""));
		} else if (ticks == 64) {
			shot(mc, "offer");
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
			String kind = STEPS[i][1];
			if (phase == 0) {
				if (mc.screen != null) {
					mc.setScreen(null);
				}
				int r = run(mc, command);
				switch (kind) {
					case "ok" -> check(r > 0, "/" + command + " answered");
					case "ran" -> check(r >= 0, "/" + command + " ran");
					case "off" -> check(r > 0 && !SharedSettings.state().joinOffer, "/" + command + " turned the offer off here");
					case "on" -> check(r > 0 && SharedSettings.state().joinOffer, "/" + command + " turned the offer on here");
					default -> {
					}
				}
			} else if (phase == 15 && (kind.equals("screen") || kind.equals("shared"))) {
				boolean open = kind.equals("shared") ? mc.screen instanceof SharedSettingsScreen : mc.screen != null && !(mc.screen instanceof ChatScreen);
				check(open, "/" + command + " opened " + (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()));
				shot(mc, Integer.toString(i + 1));
			} else if (phase == 30 && mc.screen != null) {
				mc.setScreen(null);
			}
			return;
		}
		clicks(mc, at - STEPS.length * 40);
	}

	/** The offer's buttons clicked in the chat screen, as a player does (the click runs the command as Minecraft does). */
	private static void clicks(Minecraft mc, int t) {
		Component line = JoinOfferClient.lastShown();
		if (!scratch || line == null) {
			check(false, "join offer clicks (no line shown or no scratch Cake folder)");
			done();
			return;
		}
		if (t == 0) {
			mc.setScreen(new ChatScreen(""));
		} else if (t == 2) {
			check(click(mc, line, JoinOffer.OFF_COMMAND), "click [Don't show again] ran");
		} else if (t == 6) {
			check(!SharedSettings.state().joinOffer && !SharedSettings.joinOffer().wouldShow(), "click [Don't show again]: offer off here");
			SharedSettings.setJoinOffer(true);
			check(click(mc, line, JoinOffer.useCommand(OFFER_PROFILE)), "click [Use favorite profile] ran");
		} else if (t == 16) {
			check(SharedSettings.enabled() && OFFER_PROFILE.equals(SharedSettings.state().profile) && "use".equals(SharedSettings.state().joinedAs),
					"click [Use favorite profile]: joined \"" + OFFER_PROFILE + "\" using its settings (" + SharedSettings.state().profile + ")");
			check(OFFER_PROFILE.equals(SharedSettings.device().favorite()), "joining made it the favorite on this PC");
			check(!SharedSettings.joinOffer().wouldShow(), "no offer after Use");
			shot(mc, "offer-used");
			check(click(mc, line, JoinOffer.CHOOSE_COMMAND), "click [Choose a profile…] ran");
		} else if (t == 26) {
			check(mc.screen instanceof SharedSettingsScreen, "click [Choose a profile…] opened "
					+ (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()));
			shot(mc, "offer-choose");
			mc.setScreen(null);
			// the trap's positive control: a command sent to the server on purpose is counted
			mc.player.connection.sendUnsignedCommand("cakeconfighubtrap control");
		} else if (t == 40) {
			check(control.get() == 1, "server trap works (control command counted " + control.get() + ")");
			check(leaked.get() == 0, "nothing of /cakeconfighub reached the server (" + leaked.get() + ")");
			SharedSettings.leave();
			done();
		}
	}

	/** Clicks the button with this command in a line, through the open screen's own click handling. */
	private static boolean click(Minecraft mc, Component line, String command) {
		Style[] found = {null};
		line.visit((style, text) -> {
			ClickEvent e = style.getClickEvent();
			if (found[0] == null && e != null && e.getAction() == ClickEvent.Action.RUN_COMMAND && e.getValue().equals(command)) {
				found[0] = style;
			}
			return Optional.empty();
		}, Style.EMPTY);
		if (found[0] == null || mc.screen == null) {
			return false;
		}
		return mc.screen.handleComponentClicked(found[0]);
	}

	/** Server-side commands on the integrated server that count what reaches it (only in this test's world). */
	private static void trapServer(Minecraft mc) {
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null) {
			check(false, "integrated server for the trap");
			return;
		}
		server.execute(() -> {
			var d = server.getCommands().getDispatcher();
			d.register(Commands.literal(CommandHelp.ROOT).executes(c -> leaked.incrementAndGet())
					.then(Commands.argument("rest", StringArgumentType.greedyString()).executes(c -> leaked.incrementAndGet())));
			d.register(Commands.literal("cakeconfighubtrap").then(Commands.argument("rest", StringArgumentType.greedyString())
					.executes(c -> control.incrementAndGet())));
		});
	}

	private static void done() {
		if (failures == 0) {
			LOG.info("cakeconfighub command self-test: all PASS");
		} else {
			LOG.error("cakeconfighub command self-test: {} FAIL", failures);
		}
		LOG.info("cakeconfighub command self-test done");
		ticks = -2;  // stop
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakeconfighub command self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakeconfighub command self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakeconfighub command self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, String n) {
		Screenshot.grab(mc.gameDirectory, "cakeconfighub-commands-" + n + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
