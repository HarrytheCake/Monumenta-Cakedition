package io.github.harrythecake.cakeconfighub.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.harrythecake.cakeconfighub.CommandHelp;
import io.github.harrythecake.cakeconfighub.JoinOfferClient;
import io.github.harrythecake.cakeconfighub.SharedChatCommands;
import io.github.harrythecake.cakeconfighub.SharedSettingsScreen;
import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.SharedChat;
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
 * <b>Chat commands</b> (2026-12-09, {@link #chat}): {@code off}, {@code profile new}, {@code use} of an unknown name (its
 * suggestion clicked fills the chat box), {@code put} of a new name (its [Confirm] clicked; a second confirm is refused),
 * [Open page] clicked, {@code use} while on, {@code favorite}, {@code restore} ([Restore] then [Confirm] clicked),
 * {@code profile delete} ([Confirm] clicked), and mistyped subcommands sent the chat's way; the trap must still be 0.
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
			{"cakeconfighub use", "said"},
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
			// the cloud's lines too while the pack switch has it on (ADR 0025)
			java.util.List<CommandHelp.Line> help = io.github.harrythecake.cakeconfighub.cloud.Cloud.enabled()
					? CommandHelp.withCloud(CommandHelp.withOffer()) : CommandHelp.withOffer();
			check(d != null && (d.getRoot().getChild(CommandHelp.ROOT).getChild("cloud") != null) == io.github.harrythecake.cakeconfighub.cloud.Cloud.enabled(),
					"/" + CommandHelp.ROOT + " cloud registered exactly while the cloud is on");
			boolean translated = I18n.exists(CommandHelp.TITLE);
			for (CommandHelp.Line l : help) {
				translated &= I18n.exists(l.key());
			}
			check(translated, "every help text has a translation");
			int lines = run(mc, CommandHelp.ROOT + " help");
			check(lines == help.size() + 1, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
		} else if (ticks == 60) {
			shot(mc, "0");
			check(scratch, "join offer: a scratch Cake folder (-D" + SharedDirs.PROPERTY + ") " + SharedSettings.cakeFolder().root());
			Component line = JoinOfferClient.lastShown();
			List<String> cmds = line == null ? List.of() : JoinOfferClient.commands(line);
			check(JoinOffer.available(), "join offer: /cakeconfighub is a client command now (the offer's own check)");
			check(JoinOfferClient.checked() && line != null && cmds.equals(List.of(JoinOffer.useCommand(OFFER_PROFILE), JoinOffer.CHOOSE_COMMAND,
					JoinOffer.OFF_COMMAND)), "join offer: line shown at the first join with Use \"" + OFFER_PROFILE + "\" / Choose / Don't show again " + cmds);
			check(io.github.harrythecake.cakeconfighub.WelcomeClient.checked() && io.github.harrythecake.cakeconfighub.WelcomeClient.lastShown() == null,
					"welcome offer: not shown beside the join offer (a profile exists)");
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
				int before = SharedChatCommands.recent().size();
				int r = run(mc, command);
				switch (kind) {
					case "ok" -> check(r > 0, "/" + command + " answered");
					case "said" -> check(r >= 0 && SharedChatCommands.recent().size() > before, "/" + command + " answered in chat");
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
		} else if (t > 40) {
			chat(mc, t - 41);
		}
	}

	// ---- shared settings from chat (2026-12-09): every subcommand, its buttons clicked as a player clicks them ----

	static final String CHAT_PROFILE = "Chat 测试 two";
	static final String NEW_PROFILE = "Brand new";
	private static final int CHAT_STEP = 12;
	private static String pendingConfirm;

	/** One step every {@link #CHAT_STEP} ticks (joins and restores run on the next tick). */
	private static void chat(Minecraft mc, int t) {
		if (t % CHAT_STEP != 0) {
			return;
		}
		switch (t / CHAT_STEP) {
			case 0 -> {
				// joined "Self Test 测试" by the offer's Use button: Turn off from chat
				SharedChatCommands.clearRecent();
				check(SharedSettings.enabled(), "chat: joined before /cakeconfighub off");
				run(mc, CommandHelp.ROOT + " off");
				ChatReply.Line l = lastLine();
				check(!SharedSettings.enabled() && l != null && "cakeconfighub.shared.left".equals(l.key())
						&& l.commands().equals(List.of(SharedChat.PAGE_COMMAND, SharedChat.RESTORE_COMMAND)) && allClicks(l, ChatReply.Click.RUN),
						"chat: off turned sharing off; [Turn on again…] [Backups…] " + l);
				check(translated(lastComponent()), "chat: off's answer translated: " + lastComponent().getString());
			}
			case 1 -> {
				run(mc, CommandHelp.ROOT + " profile new \"" + CHAT_PROFILE + "\"");
				ChatReply.Line l = lastLine();
				check(profileExists(CHAT_PROFILE) && l != null && "cakeconfighub.shared.made".equals(l.key())
						&& l.commands().equals(List.of(JoinOffer.command("put", CHAT_PROFILE))) && allClicks(l, ChatReply.Click.SUGGEST),
						"chat: profile new made \"" + CHAT_PROFILE + "\"; [Put…] only fills the chat box " + l);
			}
			case 2 -> {
				SharedChatCommands.clearRecent();
				run(mc, CommandHelp.ROOT + " use nosuch");
				List<ChatReply.Line> ls = SharedChatCommands.recentLines();
				ChatReply.Line list = ls.isEmpty() ? null : ls.get(ls.size() - 1);
				check(ls.size() == 2 && "cakeconfighub.chat.noProfile".equals(ls.get(0).key()) && list.commands().contains(JoinOffer.useCommand(CHAT_PROFILE))
						&& list.commands().contains(JoinOffer.useCommand(OFFER_PROFILE)) && allClicks(list, ChatReply.Click.SUGGEST),
						"chat: use of an unknown name lists the profiles as use suggestions " + ls);
				// a suggestion clicked in the chat screen fills the chat box and sends nothing
				mc.setScreen(new ChatScreen(""));
				boolean clicked = click(mc, lastComponent(), JoinOffer.useCommand(CHAT_PROFILE));
				String box = chatBox(mc);
				check(clicked && JoinOffer.useCommand(CHAT_PROFILE).equals(box) && !SharedSettings.enabled(),
						"chat: clicking a suggestion put " + box + " into the chat box, nothing joined");
				shot(mc, "chat-suggest");
			}
			case 3 -> {
				mc.setScreen(null);
				SharedChatCommands.clearRecent();
				run(mc, CommandHelp.ROOT + " put \"" + NEW_PROFILE + "\"");
				List<ChatReply.Line> ls = SharedChatCommands.recentLines();
				ChatReply.Line ask = ls.isEmpty() ? null : ls.get(0);
				pendingConfirm = confirmOf(ask);
				check(ask != null && "cakeconfighub.chat.put.new".equals(ask.key()) && pendingConfirm != null && allClicks(ask, ChatReply.Click.RUN)
						&& !profileExists(NEW_PROFILE) && ls.size() == 2 && ls.get(1).commands().contains(JoinOffer.command("put", CHAT_PROFILE)),
						"chat: put with a new name asks first ([Confirm]) and lists the profiles " + ls);
				mc.setScreen(new ChatScreen(""));
				shot(mc, "chat-confirm");
				check(click(mc, SharedChatCommands.recent().get(0), pendingConfirm == null ? "-" : pendingConfirm), "chat: click [Confirm] (put) ran");
			}
			case 4 -> {
				ChatReply.Line l = lastLine();
				check(SharedSettings.enabled() && NEW_PROFILE.equals(SharedSettings.state().profile) && "put".equals(SharedSettings.state().joinedAs)
						&& l != null && "cakeconfighub.shared.joined".equals(l.key())
						&& l.commands().equals(List.of(SharedChat.PAGE_COMMAND, SharedChat.STATUS_COMMAND)) && allClicks(l, ChatReply.Click.RUN),
						"chat: [Confirm] made \"" + NEW_PROFILE + "\" and put this instance's settings in; [Open page] [Status] " + l);
				Component joined = lastComponent();
				run(mc, CommandHelp.ROOT + " confirm " + (pendingConfirm == null ? "-" : pendingConfirm.substring(pendingConfirm.lastIndexOf(' ') + 1)));
				check("cakeconfighub.chat.confirm.gone".equals(lastKey()), "chat: a [Confirm] works once " + lastLine());
				check(click(mc, joined, SharedChat.PAGE_COMMAND), "chat: click [Open page] ran");
			}
			case 5 -> {
				check(mc.screen instanceof SharedSettingsScreen, "chat: [Open page] opened " + (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()));
				mc.setScreen(null);
				run(mc, CommandHelp.ROOT + " use \"" + OFFER_PROFILE + "\"");
				ChatReply.Line l = lastLine();
				check(l != null && "cakeconfighub.use.already".equals(l.key()) && l.commands().equals(List.of(SharedChat.OFF_COMMAND, SharedChat.PAGE_COMMAND))
						&& l.buttons().get(0).click() == ChatReply.Click.SUGGEST && NEW_PROFILE.equals(SharedSettings.state().profile),
						"chat: use while on is refused; [Turn off…] only fills the chat box " + l);
			}
			case 6 -> {
				run(mc, CommandHelp.ROOT + " favorite \"chat 测试 TWO\"");
				check(CHAT_PROFILE.equals(SharedSettings.device().favorite()) && "cakeconfighub.shared.favorite.made".equals(lastKey()),
						"chat: favorite (case ignored) made \"" + CHAT_PROFILE + "\" this PC's favorite: " + SharedSettings.device().favorite());
				SharedChatCommands.clearRecent();
				run(mc, CommandHelp.ROOT + " favorite");
				List<ChatReply.Line> ls = SharedChatCommands.recentLines();
				check(ls.size() == 2 && "cakeconfighub.shared.favorite".equals(ls.get(0).key()), "chat: bare favorite names it " + ls);
			}
			case 7 -> {
				SharedChatCommands.clearRecent();
				run(mc, CommandHelp.ROOT + " restore");
				List<ChatReply.Line> ls = SharedChatCommands.recentLines();
				check(ls.size() >= 3 && "cakeconfighub.chat.restore.title".equals(ls.get(0).key())
						&& ls.get(1).commands().equals(List.of(SharedChat.RESTORE_COMMAND + " 1")) && allClicks(ls.get(1), ChatReply.Click.RUN),
						"chat: restore lists the backups, newest first, each with [Restore] (" + ls.size() + " lines)");
				mc.setScreen(new ChatScreen(""));
				check(ls.size() >= 2 && click(mc, SharedChatCommands.recent().get(1), SharedChat.RESTORE_COMMAND + " 1"), "chat: click [Restore] ran");
			}
			case 8 -> {
				ChatReply.Line ask = lastLine();
				pendingConfirm = confirmOf(ask);
				check(ask != null && "cakeconfighub.shared.restore.confirm".equals(ask.key()) && pendingConfirm != null && SharedSettings.enabled(),
						"chat: [Restore] only asks ([Confirm]); still joined " + ask);
				check(click(mc, lastComponent(), pendingConfirm == null ? "-" : pendingConfirm), "chat: click [Confirm] (restore) ran");
			}
			case 9 -> {
				ChatReply.Line l = lastLine();
				check(!SharedSettings.enabled() && l != null && "cakeconfighub.shared.restored".equals(l.key()),
						"chat: [Confirm] restored the backup and turned sharing off here " + l);
				SharedChatCommands.clearRecent();
				run(mc, CommandHelp.ROOT + " profile delete \"brand NEW\"");
				ChatReply.Line ask = lastLine();
				pendingConfirm = confirmOf(ask);
				check(ask != null && "cakeconfighub.shared.delete.confirm".equals(ask.key()) && pendingConfirm != null && profileExists(NEW_PROFILE),
						"chat: profile delete asks first " + ask);
				check(click(mc, lastComponent(), pendingConfirm == null ? "-" : pendingConfirm), "chat: click [Confirm] (delete) ran");
			}
			case 10 -> {
				check(!profileExists(NEW_PROFILE) && "cakeconfighub.shared.deleted".equals(lastKey()), "chat: [Confirm] deleted \"" + NEW_PROFILE + "\"");
				shot(mc, "chat");
				mc.setScreen(null);
				// sent the way the chat sends them (Fabric's client command path, not the dispatcher directly): a mistyped
				// subcommand with a profile name and one under "profile" (Fabric API answers those itself: the server trap
				// below must stay 0), and text after a subcommand that takes nothing (answered by us)
				SharedChatCommands.clearRecent();
				mc.player.connection.sendCommand(CommandHelp.ROOT + " frobnicate \"" + CHAT_PROFILE + "\"");
				mc.player.connection.sendCommand(CommandHelp.ROOT + " profile rename \"" + CHAT_PROFILE + "\" x");
				mc.player.connection.sendCommand(CommandHelp.ROOT + " off now");
				List<ChatReply.Line> ls = SharedChatCommands.recentLines();
				check(ls.size() == 1 && "cakeconfighub.chat.unknown".equals(ls.get(0).key()), "chat: \"off now\" answered on the client " + ls);
			}
			case 11 -> {
				check(leaked.get() == 0, "chat: nothing of /cakeconfighub reached the server (" + leaked.get() + ")");
				SharedSettings.leave();
				done();
			}
			default -> {
			}
		}
	}

	private static String confirmOf(ChatReply.Line l) {
		return l == null ? null : l.commands().stream().filter(c -> c.startsWith(SharedChat.ROOT + " " + SharedChat.CONFIRM + " ")).findFirst().orElse(null);
	}

	private static ChatReply.Line lastLine() {
		List<ChatReply.Line> ls = SharedChatCommands.recentLines();
		return ls.isEmpty() ? null : ls.get(ls.size() - 1);
	}

	private static String lastKey() {
		ChatReply.Line l = lastLine();
		return l == null ? null : l.key();
	}

	private static Component lastComponent() {
		List<Component> cs = SharedChatCommands.recent();
		return cs.isEmpty() ? Component.empty() : cs.get(cs.size() - 1);
	}

	private static boolean allClicks(ChatReply.Line l, ChatReply.Click click) {
		return !l.buttons().isEmpty() && l.buttons().stream().allMatch(b -> b.click() == click);
	}

	private static boolean profileExists(String name) {
		try {
			return SharedSettings.profileNamed(name) != null;
		} catch (Exception e) {
			return false;
		}
	}

	/** No raw lang key left in the shown text. */
	private static boolean translated(Component c) {
		return c != null && !c.getString().isBlank() && !c.getString().contains("cakeconfighub.");
	}

	/** The chat screen's input box (a protected field: found by type). */
	private static String chatBox(Minecraft mc) {
		if (!(mc.screen instanceof ChatScreen chat)) {
			return null;
		}
		try {
			for (java.lang.reflect.Field f : ChatScreen.class.getDeclaredFields()) {
				if (f.getType() == net.minecraft.client.gui.components.EditBox.class) {
					f.setAccessible(true);
					return ((net.minecraft.client.gui.components.EditBox) f.get(chat)).getValue();
				}
			}
		} catch (ReflectiveOperationException e) {
			return null;
		}
		return null;
	}

	/** Clicks the button with this command in a line, through the open screen's own click handling. */
	private static boolean click(Minecraft mc, Component line, String command) {
		Style[] found = {null};
		line.visit((style, text) -> {
			ClickEvent e = style.getClickEvent();
			if (found[0] == null && e != null && (e.getAction() == ClickEvent.Action.RUN_COMMAND || e.getAction() == ClickEvent.Action.SUGGEST_COMMAND)
					&& e.getValue().equals(command)) {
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
