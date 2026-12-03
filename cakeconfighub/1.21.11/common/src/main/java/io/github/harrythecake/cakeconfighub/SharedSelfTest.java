package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.api.CakeConfighubApi;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.FolderStorage;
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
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
 * storage registration, then runs the exit sync and checks what reached the profile.
 * <li><b>B</b>: pins key.drop and changes it to X, joins "SelfTest" using the profile's settings, then checks J and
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
		Screenshot.grab(mc.gameDirectory, "cakeconfighub-shared-" + phase() + "-" + name + ".png", mc.getMainRenderTarget(), 1, t -> {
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
				b.onPress(new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0));
			}
			check("API action button on the page runs", b != null && actionRan, b == null ? "no button" : "pressed");
			page.showTab(SharedSettingsScreen.Tab.PROFILES);
		} else if (ticks == 30) {
			shot(mc, "profiles");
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
			SyncEngine.Result r = SharedSettingsClient.join(mc, PROFILE, true);
			check("joined using the profile", SharedSettings.enabled() && r.problems.isEmpty(), r.summary() + " " + r.problems);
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
		} else if (ticks == 5) {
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
			mc.setScreen(new TitleScreen());
			finish();
		}
	}

	// ---- helpers ----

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
