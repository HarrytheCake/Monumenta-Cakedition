package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.api.CakeConfighubApi;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.FolderStorage;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedText;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Storages;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import io.github.harrythecake.cakeconfighub.shared.Value;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import com.mojang.brigadier.CommandDispatcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Two-run self-test of shared settings (ADR 0018; {@code -Dcakeconfighub.selftest=shared}, phase from
 * {@code -Dcakeconfighub.sharedPhase=A|B}), on the title screen of the dev client. Both runs need
 * {@code -Dcakeconfighub.sharedDir=<scratch folder>} (it refuses to run on the real Cake folder) and run B needs a fresh
 * run folder (another instance).
 * <ul>
 * <li><b>A</b>: joins "SelfTest" putting this instance's settings in (backup made), changes key.jump to J and the FOV
 * to 95, pins key.sneak and changes it to K, writes two values "another instance" made that won't fit (Shift+left
 * click without Amecs, mouse sensitivity 5), checks the page (rows, an API action button, the tabs) and the API's
 * storage registration, then runs the exit sync and checks what reached the profile. Join offer: joining made
 * "SelfTest" the favorite, no offer in a joined instance, a renamed favorite follows its profile, a deleted one falls
 * back to the most recently changed profile (B finds "SelfTest" that way), the Profiles tab has "Make favorite".
 * <li><b>B</b>: pins key.drop and changes it to X; the join offer would show (fresh instance, two profiles), its line
 * has the Use / Choose / Don't show again buttons with hover text, "offer off" hides it (kept in shared.json5) and
 * "offer on" brings it back; then runs the line's Use command (through the real command tree) to join "SelfTest" using
 * the profile's settings, and the offer is gone after that; then checks J and
 * 95 arrived live, the pin kept X, the two values didn't fit and were kept out; a change "another instance" makes
 * arrives through {@code CakeConfighubApi.requestPull}; status; Turn off keeps values; Restore puts the join's backup
 * back.
 * </ul>
 * Logs "CakeConfighub shared self-test: … (PASS|FAIL)" lines and ends with "CakeConfighub shared self-test &lt;phase&gt;
 * done".
 */
final class SharedSelfTest {
	static final String PROFILE = "SelfTest";
	private static final String ACTION = "Self-test action";
	private static boolean started;
	private static boolean finished;
	private static int waited;
	private static int ticks;
	private static int failures;
	private static boolean actionRan;
	private static SharedSettingsScreen page;
	private static Instant pullAt;
	static final String OTHER = "Other profile 其他";
	private static final List<Component> said = new ArrayList<>();

	private SharedSelfTest() {
	}

	private static String phase() {
		return System.getProperty("cakeconfighub.sharedPhase", "A");
	}

	private static void check(String what, boolean ok, Object detail) {
		if (!ok) {
			failures++;
		}
		CakeConfighub.LOGGER.info("CakeConfighub shared self-test: {}: {} {} ({})", phase(), what, detail, ok ? "PASS" : "FAIL");
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "cakeconfighub-shared-" + phase() + "-" + name + ".png", mc.getMainRenderTarget(), t -> {
		});
	}

	static void tick(Minecraft mc) {
		if (!CakeConfighub.SHARED_SELF_TEST || finished) {
			return;
		}
		if (!started) {
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen) || ++waited < 60) {
				return;
			}
			started = true;
			SharedDirs.Resolved where = SharedSettings.cakeFolder();
			if (where.source() != SharedDirs.Source.PROPERTY) {
				check("a scratch Cake folder (-D" + SharedDirs.PROPERTY + ")", false, where.root());
				finish();
				return;
			}
			check("scratch Cake folder", true, where.root());
		}
		ticks++;
		try {
			if (phase().equals("B")) {
				tickB(mc);
			} else if (phase().equals("C")) {
				tickC(mc);
			} else {
				tickA(mc);
			}
		} catch (Exception e) {
			check("no exception", false, e.toString());
			CakeConfighub.LOGGER.error("CakeConfighub shared self-test", e);
			finish();
		}
	}

	// ---- run A ----

	private static void tickA(Minecraft mc) throws Exception {
		if (ticks == 1) {
			CakeConfighubApi.registerStorage("cakeconfighub-selftest", "Self-test storage", picked -> new FolderStorage(SharedSettings.cakeFolder().root()));
			check("API storage registered", Storages.kinds().size() == 2 && Storages.kind("cakeconfighub-selftest") != null, Storages.ids());
			CakeConfighubApi.addSharedSettingsAction(CakeConfighub.MOD_ID, ACTION, () -> actionRan = true);
			check("off before joining", !SharedSettings.enabled(), SharedSettings.state().profile);
			SyncEngine.Result r = SharedSettingsClient.join(mc, PROFILE, false);
			Profile p = profile();
			check("joined putting this instance in", SharedSettings.enabled() && p != null && r.problems.isEmpty(), r.summary() + " " + r.problems);
			check("profile holds key bindings and options", p != null && keyOf(p, "minecraft:key.jump").equals("key.keyboard.space")
					&& p.settings.containsKey("minecraft:fov") && p.settings.size() > 60, p == null ? "none" : p.settings.size() + " settings");
			check("profile is self-contained (no game path)", p != null && !p.text().contains(mc.gameDirectory.getAbsolutePath().replace('\\', '/'))
					&& !p.text().contains(mc.gameDirectory.getAbsolutePath()), "");
			List<Backups.Backup> bk = SharedSettings.backups().list();
			check("backup made before joining", !bk.isEmpty() && bk.get(0).files().stream().anyMatch(f -> f.endsWith("options.txt")), bk.isEmpty() ? "none" : bk.get(0).files());
			// the join offer's favorite profile
			check("joining made SelfTest the favorite on this PC", PROFILE.equals(SharedSettings.device().favorite()), SharedSettings.device().favorite());
			JoinOffer.Info joinedInfo = CakeConfighubApi.joinOffer();
			check("no join offer in a joined instance", !joinedInfo.wouldShow() && joinedInfo.instanceJoined(), joinedInfo);
			SharedSettings.createProfile(OTHER);
			SharedSettings.setFavorite(OTHER);
			SharedSettings.renameProfile(OTHER, OTHER + " 2");
			check("renaming the favorite moved it", (OTHER + " 2").equals(SharedSettings.device().favorite()), SharedSettings.device().favorite());
			SharedSettings.createProfile("Gone");
			SharedSettings.setFavorite("Gone");
			SharedSettings.deleteProfile("Gone");
			String fallback = SharedSettings.favorite(storage().list());
			check("deleted favorite falls back to the most recently changed profile", PROFILE.equals(fallback) && "Gone".equals(SharedSettings.device().favorite()), fallback);
			// this instance's own changes, made as Controls / Options would
			setKey(mc.options.keyJump, "key.keyboard.j");
			mc.options.fov().set(95);
			SharedSettings.setPinned("minecraft:key.sneak", true);
			setKey(mc.options.keyShift, "key.keyboard.k");
			mc.options.save();
			// values "another instance" put in that don't fit here (two modifiers: no Amecs on Fabric, one native modifier on Forge/NeoForge; out of range)
			Instant later = Instant.now().plusSeconds(1);
			storage().update(PROFILE, pr -> {
				pr.put("minecraft:key.attack", new Profile.Entry(Value.key("key.mouse.left", List.of("control", "shift")), later, "Self-test other (Fabric 1.20.4)"), "", false);
				pr.put("minecraft:mouseSensitivity", new Profile.Entry(Value.number(5), later, "Self-test other (Fabric 1.20.4)"), "", false);
			});
			page = new SharedSettingsScreen(mc.screen);
			mc.setScreen(page);
		} else if (ticks == 20) {
			shot(mc, "settings");
			List<SharedSettings.Row> rows = page.rowsForTest();
			check("page lists the shared settings", rows.stream().anyMatch(r -> r.local().id().equals("minecraft:key.jump"))
					&& rows.stream().anyMatch(r -> r.local().id().equals("minecraft:key.sneak") && r.pinned()), rows.size() + " rows");
			Button b = button(page, ACTION);
			if (b != null) {
				b.onPress();
			}
			check("API action button on the page runs", b != null && actionRan, b == null ? "no button" : "pressed");
			page.showTab(SharedSettingsScreen.Tab.PROFILES);
		} else if (ticks == 30) {
			shot(mc, "profiles");
			// the stored favorite was deleted above, so the joined profile is the favorite only as the fallback: the
			// button still offers to make it the favorite (it reads "★ Favorite", greyed, once one is stored)
			Button favorite = button(page, Component.translatable("cakeconfighub.shared.favorite.make").getString());
			check("Profiles tab offers Make favorite for a fallback favorite", favorite != null && favorite.active, "");
			page.showTab(SharedSettingsScreen.Tab.BACKUPS);
		} else if (ticks == 40) {
			shot(mc, "backups");
			page.showTab(SharedSettingsScreen.Tab.LOG);
		} else if (ticks == 50) {
			shot(mc, "log");
			// the exit sync, as when the game closes
			SharedSettingsClient.exit(mc);
			Profile p = profile();
			check("exit put key.jump = J in", p != null && keyOf(p, "minecraft:key.jump").equals("key.keyboard.j"), p == null ? "" : keyOf(p, "minecraft:key.jump"));
			Profile.Entry fov = p == null ? null : p.settings.get("minecraft:fov");
			check("exit put FOV 95 in", fov != null && Math.abs(fov.value().asNumber() - 95) < 1e-6, fov == null ? "none" : fov.value().display());
			check("pinned key.sneak stayed out", p != null && keyOf(p, "minecraft:key.sneak").equals("key.keyboard.left.shift"), p == null ? "" : keyOf(p, "minecraft:key.sneak"));
			mc.setScreen(new TitleScreen());
			finish();
		}
	}

	// ---- run B ----

	private static void tickB(Minecraft mc) throws Exception {
		if (ticks == 1) {
			check("off in the new instance", !SharedSettings.enabled() && profile() != null, "profile " + (profile() != null));
			check("fresh key.jump = space", mc.options.keyJump.saveString().equals("key.keyboard.space"), mc.options.keyJump.saveString());
			SharedSettings.setPinned("minecraft:key.drop", true);
			setKey(mc.options.keyDrop, "key.keyboard.x");
			mc.options.save();
			// the join offer, as on the first join of a game start. Fabric's client dispatcher exists only in a world, so on
			// this title screen the "client command registered" check is stood in for (the commands self-test, in a
			// world, checks the real one and that a click sends nothing to the server)
			var realCheck = JoinOffer.commandCheck();
			savedCheck = realCheck;
			JoinOffer.setCommandCheck(() -> false);
			check("no offer while /cakeconfighub isn't a client command", !CakeConfighubApi.joinOffer().wouldShow(), "");
			JoinOffer.setCommandCheck(() -> true);
			JoinOffer.Info info = CakeConfighubApi.joinOffer();
			check("join offer would show in a fresh instance", info.wouldShow() && !info.instanceJoined() && !info.offerOff() && !info.held()
					&& info.profileCount() == 2, info);
			check("favorite = SelfTest (the stored one was deleted: most recently changed)", PROFILE.equals(info.favorite()), info.favorite());
			boolean shown = JoinOfferClient.maybeShow(mc);
			Component line = JoinOfferClient.lastShown();
			List<String> commands = line == null ? List.of() : JoinOfferClient.commands(line);
			check("offer line in chat with Use / Choose / Don't show again", shown && commands.equals(List.of(JoinOffer.useCommand(PROFILE),
					JoinOffer.CHOOSE_COMMAND, JoinOffer.OFF_COMMAND)), commands);
			check("each button has hover text, the line is translated", line != null && JoinOfferClient.hovers(line) == 3
					&& !line.getString().contains("cakeconfighub.offer"), line == null ? "" : line.getString());
			said.clear();
			command("cakeconfighub offer off");
			String state = Files.readString(SharedSettings.stateFile(), StandardCharsets.UTF_8);
			check("Don't show again turns it off here (shared.json5) and says where to find it", !CakeConfighubApi.joinOffer().wouldShow()
					&& CakeConfighubApi.joinOffer().offerOff() && !JoinOfferClient.maybeShow(mc) && state.contains("joinOffer: false") && said.size() == 1, said);
			command("cakeconfighub offer on");
			check("offer on brings it back", CakeConfighubApi.joinOffer().wouldShow(), CakeConfighubApi.joinOffer());
			// the line's Use button: joins on the next frame
			said.clear();
			int ran = command(commands.isEmpty() ? "cakeconfighub use" : commands.get(0).substring(1));
			check("Use button's command runs", ran == 1, commands.isEmpty() ? "" : commands.get(0));
			JoinOffer.setCommandCheck(realCheck);
		} else if (ticks == 3) {
			SyncEngine.Result r = JoinOfferClient.lastUse();
			if (r == null) {
				check("Use joined by now", false, "no result");
				finish();
				return;
			}
			check("joined the favorite using the profile (Use button)", SharedSettings.enabled() && r.problems.isEmpty()
					&& PROFILE.equals(SharedSettings.state().profile) && "use".equals(SharedSettings.state().joinedAs), r.summary() + " " + r.problems);
			check("Use printed the joined summary", said.size() == 1 && said.get(0).getString().contains(PROFILE), said);
			JoinOffer.Info after = CakeConfighubApi.joinOffer();
			check("no offer after Use", !after.wouldShow() && after.instanceJoined() && !JoinOfferClient.maybeShow(mc), after);
			check("key.jump = J arrived live", mc.options.keyJump.saveString().equals("key.keyboard.j"), mc.options.keyJump.saveString());
			check("FOV 95 arrived live", mc.options.fov().get() == 95, mc.options.fov().get());
			String options = Files.readString(mc.gameDirectory.toPath().resolve("options.txt"), StandardCharsets.UTF_8);
			check("options.txt saved with both", options.contains("key_key.jump:key.keyboard.j") && options.contains("fov:0.625"), "");
			check("pinned key.drop kept X", mc.options.keyDrop.saveString().equals("key.keyboard.x"), mc.options.keyDrop.saveString());
			check("Ctrl+Shift+click didn't fit: kept its own", mc.options.keyAttack.saveString().equals("key.mouse.left")
					&& r.notFit.stream().anyMatch(l -> l.startsWith("minecraft:key.attack")), r.notFit);
			check("sensitivity 5 didn't fit: kept its own", mc.options.sensitivity().get() <= 1
					&& r.notFit.stream().anyMatch(l -> l.startsWith("minecraft:mouseSensitivity")), mc.options.sensitivity().get());
			String log = String.join("\n", SharedSettings.logTail(200));
			check("sync log says why (" + SharedText.language() + ")", !r.notFit.isEmpty()
					&& r.notFit.stream().allMatch(log::contains), r.notFit);
			// "another instance" changes key.chat; the API's requestPull brings it at the next tick
			pullAt = Instant.now().plusSeconds(2);
			storage().update(PROFILE, pr -> pr.put("minecraft:key.chat", new Profile.Entry(Value.key("key.keyboard.y", List.of()), pullAt,
					"Self-test other (Fabric 1.20.4)"), "", false));
			CakeConfighubApi.requestPull();
		} else if (ticks == 6) {
			check("requestPull applied key.chat = Y", mc.options.keyChat.saveString().equals("key.keyboard.y"), mc.options.keyChat.saveString());
			List<Component> status = SharedCommands.status();
			String all = status.stream().map(Component::getString).reduce("", (a, b) -> a + " | " + b);
			check("status names the profile", status.size() > 2 && all.contains(PROFILE), all);
			check("status in the game's language (" + SharedText.language() + ")",
					all.contains(SharedText.tr("cakeconfighub.log.status.storage", "").trim()), all);
			page = new SharedSettingsScreen(mc.screen);
			mc.setScreen(page);
		} else if (ticks == 25) {
			shot(mc, "settings");
			SharedSettings.leave();
			check("Turn off keeps the values", !SharedSettings.enabled() && mc.options.keyJump.saveString().equals("key.keyboard.j"), mc.options.keyJump.saveString());
			List<Backups.Backup> bk = SharedSettings.backups().list();
			check("join backup listed", !bk.isEmpty(), bk.size());
			if (!bk.isEmpty()) {
				boolean live = SharedSettingsClient.restore(mc, bk.get(0));
				check("Restore put the old key.jump back live", live && mc.options.keyJump.saveString().equals("key.keyboard.space")
						&& mc.options.fov().get() == 70, mc.options.keyJump.saveString() + " fov " + mc.options.fov().get());
				check("Restore left shared settings off", !SharedSettings.enabled(), "");
			}
			page.showTab(SharedSettingsScreen.Tab.BACKUPS);
		} else if (ticks == 35) {
			shot(mc, "backups");
			JoinOffer.setCommandCheck(() -> true);
			CakeConfighubApi.holdJoinOffer();
			JoinOffer.Info held = CakeConfighubApi.joinOffer();
			JoinOffer.setCommandCheck(realCheck());
			check("another mod can hold the offer this start", held.held() && !held.wouldShow(), held);
			mc.setScreen(new TitleScreen());
			finish();
		}
	}

	// ---- run C (security fixes 2026-12-08): hostile profiles in the scratch folder ----

	private static void tickC(Minecraft mc) throws Exception {
		if (ticks == 1) {
			// getting here at all = the game started with a joined, deeply nested profile and a too-big one in the folder
			check("game reached the title screen after the start run", EarlyStart.ranAt() != null, EarlyStart.ranAt());
			String log = String.join("\n", SharedSettings.logTail(400));
			check("sync log names the nested profile", log.contains("nested") || log.contains("Hostile"), SharedSettings.logTail(3));
			SyncEngine.Result r = SharedSettingsClient.pullNow(mc);
			check("Pull now reports it, no crash", !r.problems.isEmpty(), r.problems);
			List<String> status = SharedSettings.status();
			check("status names the problem", String.join(" ", status).contains("nested"), status);
			io.github.harrythecake.cakeconfighub.shared.ProfileException huge = null;
			try {
				SharedSettings.storage().read(io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.HUGE);
			} catch (io.github.harrythecake.cakeconfighub.shared.ProfileException e) {
				huge = e;
			}
			check("the too-big profile is refused unread", huge instanceof io.github.harrythecake.cakeconfighub.shared.Limits.TooBig, huge);
			SharedSettings.leave();
			SyncEngine.Result use = SharedSettingsClient.join(mc, io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.HUGE, true);
			check("joining the too-big profile fails with a reason", !use.problems.isEmpty() && !SharedSettings.enabled(), use.problems);
			JoinOffer.setCommandCheck(() -> true);
			check("join offer reads the folder without a crash", CakeConfighubApi.joinOffer().problem() == null, CakeConfighubApi.joinOffer());
			JoinOffer.setCommandCheck(realCheck());
		} else if (ticks == 5) {
			mc.setScreen(new SharedSettingsScreen(new TitleScreen()));
		} else if (ticks == 25) {
			shot(mc, "settings");
			String nested = io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.nestedText();
			String huge = io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.hugeText();
			check("nested profile file untouched", nested.equals(java.nio.file.Files.readString(
					io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.file(io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.NESTED))), "");
			check("too-big profile file untouched", huge.equals(java.nio.file.Files.readString(
					io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.file(io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.HUGE))), "");
			mc.setScreen(new TitleScreen());
			finish();
		}
	}

	// ---- helpers ----

	private static java.util.function.BooleanSupplier savedCheck;

	private static java.util.function.BooleanSupplier realCheck() {
		return savedCheck == null ? JoinOffer.commandCheck() : savedCheck;
	}

	/** Runs a command (without the slash) through the real /cakeconfighub tree, as the client dispatcher would; feedback to {@link #said}. */
	private static int command(String command) {
		CommandDispatcher<Object> d = new CommandDispatcher<>();
		d.register(CakeConfighubCommand.<Object>build((source, c) -> said.add(c)));
		try {
			return d.execute(command, new Object());
		} catch (Exception e) {
			check("/" + command, false, e.toString());
			return -1;
		}
	}

	private static Storage storage() throws ProfileException {
		return SharedSettings.storage();
	}

	private static Profile profile() {
		try {
			return storage().read(PROFILE);
		} catch (ProfileException e) {
			return null;
		}
	}

	private static String keyOf(Profile p, String id) {
		Profile.Entry e = p.settings.get(id);
		return e == null || e.value().type() != Value.Type.KEY ? "" : e.value().asKey().key();
	}

	private static void setKey(KeyMapping k, String key) {
		k.setKey(InputConstants.getKey(key));
		KeyMapping.resetMapping();
	}

	private static Button button(SharedSettingsScreen s, String label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof Button b && b.getMessage().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	private static void finish() {
		finished = true;
		if (failures == 0) {
			CakeConfighub.LOGGER.info("CakeConfighub shared self-test: {}: all PASS", phase());
		} else {
			CakeConfighub.LOGGER.error("CakeConfighub shared self-test: {}: {} FAIL", phase(), failures);
		}
		CakeConfighub.LOGGER.info("CakeConfighub shared self-test {} done", phase());
	}
}
