package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.configmap.HubModel;
import io.github.harrythecake.cakeconfighub.configmap.HubSelfTestFiles;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Value;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Walk-through of the redesigned pages (UI redesign 2026-12-09; {@code -Dcakeconfighub.selftest=ui}, title screen of the
 * dev client, needs {@code -Dcakeconfighub.sharedDir=<scratch folder>}): first open (Join tab), joined page with a dashed
 * folder (This PC column hidden), the folder click, new settings following their folder through Pull now, the This PC
 * column once another PC's part is in the profile, the hub and a mod page with and without sharing. Screenshots go to
 * {@code screenshots/cakeconfighub-ui-<language>-<step>.png}; run it once per language (the run folder's options.txt
 * {@code lang:}). Logs "CakeConfighub ui self-test: … (PASS|FAIL)" lines and ends with "CakeConfighub ui self-test done".
 */
final class UiSelfTest {
	private static final String MAIN = "Main";
	private static final String TECH = "Tech packs";
	private static final String OTHER_PC = "0123456789abcdef-other-pc";
	/** A long profile name, as a Prism copy gets ("Monumenta Cakedition 2.0.0Test(1)"): the Profiles tab must not overlap. */
	private static final String LONG = "Monumenta Cakedition 2.0.0Test(1) 长名字";
	private static boolean started;
	private static boolean finished;
	private static int waited;
	private static int ticks;
	private static int failures;
	private static SharedSettingsScreen page;
	private static ConfigHubScreen hub;
	private static ConfigHubModScreen modPage;
	private static final List<String> NEW_KEYS = List.of("minecraft:key.jump");

	private UiSelfTest() {
	}

	private static void check(String what, boolean ok, Object detail) {
		if (!ok) {
			failures++;
		}
		CakeConfighub.LOGGER.info("CakeConfighub ui self-test: {} {} ({})", what, detail, ok ? "PASS" : "FAIL");
	}

	private static void shot(Minecraft mc, String step) {
		String name = "cakeconfighub-ui-" + mc.options.languageCode + "-" + step + ".png";
		Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), t -> {
		});
		CakeConfighub.LOGGER.info("CakeConfighub ui self-test: screenshot {}", name);
	}

	static void tick(Minecraft mc) {
		if (!CakeConfighub.UI_SELF_TEST || finished) {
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
				finish(mc);
				return;
			}
		}
		ticks++;
		try {
			step(mc);
		} catch (Exception | AssertionError e) {
			check("no exception", false, e.toString());
			CakeConfighub.LOGGER.error("CakeConfighub ui self-test", e);
			finish(mc);
		}
	}

	private static Storage storage() throws Exception {
		return SharedSettings.storage();
	}

	private static void step(Minecraft mc) throws Exception {
		switch (ticks) {
			case 1 -> {
				// two profiles on this PC, "Main" the favorite, one setting in each so the list says when they changed
				SharedSettings.createProfile(MAIN);
				SharedSettings.createProfile(TECH);
				Instant earlier = Instant.now().minusSeconds(3 * 86400);
				storage().update(MAIN, p -> p.put("minecraft:fov", new Profile.Entry(Value.number(80), Instant.now().minusSeconds(600), "Other instance"), "", false));
				storage().update(TECH, p -> p.put("minecraft:fov", new Profile.Entry(Value.number(90), earlier, "Other instance"), "", false));
				SharedSettings.setFavorite(MAIN);
				page = SharedSettingsScreen.forJoining(new TitleScreen());
				mc.setScreen(page);
			}
			case 20 -> {
				shot(mc, "1-first-open");
				Component use = Component.translatable("cakeconfighub.ui.join.use", MAIN);
				check("first open: Join tab with the favorite picked", button(page, use.getString()) != null, use.getString());
				check("first open: Backups greyed", tabButton(page, Component.translatable("cakeconfighub.shared.tab.backups").getString()) instanceof CakeWidgets.PageTabButton b && !b.active, "");
				check("first open: Join tab title", tabButton(page, Component.translatable("cakeconfighub.ui.tab.join").getString()) != null, "");
				// join putting this instance's settings in, then pin two key bindings so "Key bindings" shows a dash
				SharedSettingsClient.join(mc, MAIN, false);
				check("joined", SharedSettings.enabled(), SharedSettings.state().profile);
				SharedSettings.setPinned(List.of("minecraft:key.sneak", "minecraft:key.drop"), true);
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
			}
			case 22 -> {
				SettingTree.Node keys = keysFolder();
				check("Key bindings folder in the tree", keys != null, "");
				if (keys != null) {
					page.setOpen(keys, true);
					// the movement keys too, so the shot shows an unticked setting (Sneak) under a dashed folder
					SettingTree.Node movement = keys.folder("key.categories.movement");
					if (movement != null) {
						page.setOpen(movement, true);
					}
					page.tree().refill();
				}
			}
			case 40 -> {
				shot(mc, "2-joined");
				SettingTree.Node keys = keysFolder();
				check("This PC column hidden (one PC, no cloud)", !page.deviceColumn() && !SharedSettings.marks().showThisPc(), "");
				check("Key bindings box is a dash", keys != null && SettingTree.check(keys, page::ticked) == SettingTree.Check.SOME, "");
				// the folder click: dash -> all ticked -> none -> all
				SettingTreeList.Row row = page.tree().row(keys.id);
				check("Key bindings row listed", row != null, keys.id);
				row.check.onPress();
				check("click on a dashed folder ticks all inside", SettingTree.check(keys, page::ticked) == SettingTree.Check.ALL, pins());
				row.check.onPress();
				check("click on a ticked folder unticks all inside", SettingTree.check(keys, page::ticked) == SettingTree.Check.NONE, pins().size() + " pins");
				row.check.onPress();
				check("click on an empty folder ticks all inside", SettingTree.check(keys, page::ticked) == SettingTree.Check.ALL, pins());
				// new settings follow their folder: Video all unticked, then a "new" video setting and a "new" key binding
				List<String> video = page.rowsForTest().stream().filter(r -> r.folders().equals(List.of(SettingTree.MINECRAFT, SettingTree.VIDEO)))
						.map(r -> r.local().id()).toList();
				check("Video folder has settings", video.size() > 3, video.size());
				SharedSettings.setPinned(video, true);
				String newVideo = video.get(0);
				SharedSettings.setPinned(List.of(newVideo), false);
				SharedSettings.state().seen.remove(newVideo);
				NEW_KEYS.forEach(SharedSettings.state().seen::remove);
				SharedSettings.saveState();
				SharedSettingsClient.pullNow(mc);
				check("a new setting in an unticked folder starts unticked", SharedSettings.state().pins.contains(newVideo), newVideo);
				check("a new setting in a ticked folder starts ticked", NEW_KEYS.stream().noneMatch(SharedSettings.state().pins::contains), "");
				check("the follow is in the sync log", SharedSettings.logTail(50).stream().anyMatch(l -> l.contains(newVideo)), "");
				SharedSettings.setPinned(video, false);
				SharedSettings.setPinned(List.of("minecraft:key.sneak", "minecraft:key.drop"), true);
				// another PC uses the profile: its own part of the device-only settings is in the file
				storage().update(MAIN, p -> {
					Map<String, Profile.Entry> part = new TreeMap<>();
					part.put("minecraft:renderDistance", new Profile.Entry(Value.number(8), Instant.now(), "Laptop"));
					p.device.put(OTHER_PC, part);
				});
				page.reload();
			}
			case 60 -> {
				shot(mc, "3-this-pc");
				check("This PC column shown (another PC's part in the profile)", page.deviceColumn(), "");
				SettingTree.Node keys = keysFolder();
				SettingTreeList.Row row = page.tree().row(keys.id);
				check("Key bindings row has its This PC button", row != null && page.tree().children().contains(row) && row.children().contains(row.device), "");
				row.device.onPress();
				String jump = "minecraft:key.jump";
				check("This PC on a folder marks the ticked settings inside", page.deviceOnly(jump) && profileMain().isDeviceOnly(jump, false), "");
				row.device.onPress();
				check("a second click shares them again", !page.deviceOnly(jump), "");
				// a search filters the tree
				page.searchFor("jump");
				check("search keeps the matching setting", page.tree().row(jump) != null && page.tree().row("minecraft:fov") == null, "");
				page.searchFor("");
			}
			case 62 -> {
				hub = new ConfigHubScreen(new TitleScreen());
				mc.setScreen(hub);
			}
			case 80 -> {
				shot(mc, "4-hub");
				check("hub lists mods", hub.shownMods().size() >= 2, hub.shownMods().size());
				hub.searchFor("zzzz-nothing");
				check("hub search filters", hub.shownMods().isEmpty(), "");
				hub.searchFor("");
				modPage = new ConfigHubModScreen(hub, hub.model, mod(HubSelfTestFiles.MAP_ID));
				mc.setScreen(modPage);
			}
			case 100 -> {
				shot(mc, "5-mod-shared");
				check("mod page has the box column while sharing", modPage.checks(), "");
				mc.setScreen(new ConfigHubModScreen(hub, hub.model, mod("minecraft")));
			}
			case 120 -> {
				shot(mc, "6-minecraft-shared");
				SharedSettings.leave();
				hub = new ConfigHubScreen(new TitleScreen());
				modPage = new ConfigHubModScreen(hub, hub.model, mod(HubSelfTestFiles.MAP_ID));
				mc.setScreen(modPage);
			}
			case 140 -> {
				shot(mc, "7-mod-off");
				check("mod page without sharing has no box column", !modPage.checks(), "");
				mc.setScreen(hub);
			}
			case 160 -> {
				shot(mc, "8-hub-off");
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
			}
			case 180 -> {
				shot(mc, "9-join-after-leaving");
				check("Backups open again after a join", tabButton(page, Component.translatable("cakeconfighub.shared.tab.backups").getString()) instanceof CakeWidgets.PageTabButton b && b.active, "");
				// the Profiles tab with a long favorite profile (the 2026-12-16 real-instance overlap)
				SharedSettings.createProfile(LONG);
				SharedSettings.setFavorite(LONG);
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
				page.showTab(SharedSettingsScreen.Tab.PROFILES);
			}
			case 200 -> {
				shot(mc, "10-profiles-long");
				Button is = button(page, Component.translatable("cakeconfighub.shared.favorite.is").getString());
				check("the long favorite is picked and its button says so (greyed)", is != null && !is.active, "");
				Button from = button(page, Component.translatable("cakeconfighub.import.button").getString());
				check("From another instance… beside it, not overlapping", is != null && from != null && is.getX() + is.getWidth() <= from.getX(),
						is == null || from == null ? "missing" : is.getX() + "+" + is.getWidth() + " / " + from.getX());
				boolean overlap = false;
				List<net.minecraft.client.gui.components.AbstractWidget> ws = page.children().stream()
						.filter(l -> l instanceof net.minecraft.client.gui.components.AbstractWidget w && w.visible)
						.map(l -> (net.minecraft.client.gui.components.AbstractWidget) l).toList();
				for (int i = 0; i < ws.size(); i++) {
					for (int j = i + 1; j < ws.size(); j++) {
						var a = ws.get(i); var b = ws.get(j);
						if (a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth() && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight()) {
							overlap = true;
							CakeConfighub.LOGGER.info("CakeConfighub ui self-test: overlap {} / {}", ws.get(i).getMessage().getString(), ws.get(j).getMessage().getString());
						}
					}
				}
				check("no two widgets on the Profiles tab overlap", !overlap, ws.size() + " widgets");
				finish(mc);
			}
			default -> {
			}
		}
	}

	private static SettingTree.Node keysFolder() {
		return SettingTree.find(page.root(), List.of(SettingTree.MINECRAFT, SettingTree.KEYS));
	}

	private static java.util.Set<String> pins() {
		return SharedSettings.state().pins;
	}

	private static Profile profileMain() throws Exception {
		return storage().read(MAIN);
	}

	private static HubModel.Mod mod(String id) {
		return hub.model.mods.stream().filter(m -> m.id.equals(id) || m.modId.equals(id)).findFirst().orElseThrow();
	}

	private static Button button(Screen s, String label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof Button b && b.getMessage().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	private static Object tabButton(Screen s, String label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof CakeWidgets.PageTabButton b && b.tab().getTabTitle().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	private static void finish(Minecraft mc) {
		finished = true;
		try {
			HubSelfTestFiles.remove(Services.PLATFORM.configDir());
		} catch (Exception e) {
			CakeConfighub.LOGGER.warn("CakeConfighub ui self-test: hub files not removed: {}", e.toString());
		}
		mc.setScreen(new TitleScreen());
		if (failures == 0) {
			CakeConfighub.LOGGER.info("CakeConfighub ui self-test: all PASS");
		} else {
			CakeConfighub.LOGGER.error("CakeConfighub ui self-test: {} FAIL", failures);
		}
		CakeConfighub.LOGGER.info("CakeConfighub ui self-test done");
	}
}
