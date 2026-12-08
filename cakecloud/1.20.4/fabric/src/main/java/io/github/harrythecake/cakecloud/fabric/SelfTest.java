package io.github.harrythecake.cakecloud.fabric;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakecloud.CloudService;
import io.github.harrythecake.cakecloud.CommandHelp;
import io.github.harrythecake.cakecloud.client.HttpCloud;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.confighub.Confighub;
import io.github.harrythecake.cakecloud.local.CakePaths;
import io.github.harrythecake.cakecloud.local.CloudConfig;
import io.github.harrythecake.cakecloud.mc.CakeCloudClient;
import io.github.harrythecake.cakecloud.mc.CloudScreen;
import io.github.harrythecake.cakecloud.protocol.Api;
import io.github.harrythecake.cakeconfighub.api.CakeConfighubApi;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Storages;
import io.github.harrythecake.cakeconfighub.shared.Value;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-client self-test, {@code -Dcakecloud.selftest=commands|pcA|pcB|pcA2}, in a world (quick play), against a local
 * test server ({@code -Dcakecloud.testserver=http://127.0.0.1:<port>}, {@code -Dcakecloud.testcode=<pairing code>}) and
 * scratch folders ({@code -Dcakeconfighub.sharedDir=<scratch Cake folder>}, {@code -Dcakecloud.dir}); never the real
 * {@code .cake}. The "player's changes" are made the way CakeConfighub makes them: through its storage API. The dev
 * client runs CakeConfighub's real Fabric mod (run/mods/cakeconfighub-dev.jar, from confighub-api's git ref); its
 * internal classes (the page, join) are reached by reflection here only.
 * <ul>
 * <li>{@code commands}: {@code /cakecloud} is a client command, help prints title + one line each, every text is
 * translated, {@code /cakecloud} opens the screen, {@code /cakecloud status} answers, "Sync now" is on CakeConfighub's
 * Shared settings page (its action list).</li>
 * <li>{@code pcA}: the commands checks; makes profile "Main" with this PC's device-only render distance; pairs through
 * the screen; changes {@code minecraft:fov}; presses Sync now on the screen; checks the server got the change and no
 * device-only values.</li>
 * <li>{@code pcB} (another Cake folder = another PC): makes its own "Main" with its own device-only value and an own
 * change ({@code minecraft:guiScale}); pairs; runs {@code /cakecloud sync}; checks A's change arrived, B's own device
 * section is untouched, A's never came, B's change reached the server. Then B joins "Main" in CakeConfighub ("use"),
 * a third "PC" changes {@code minecraft:fov} to 100 on the server, {@code /cakecloud sync} brings it, and CakeConfighub's
 * tick takes CakeCloud's {@code requestPull()} and applies FOV 100 live.</li>
 * <li>{@code pcA2} (A's folders again, already paired): presses "Sync now" on CakeConfighub's real Shared settings
 * page; checks B's change arrived on A and A's device-only value is still A's.</li>
 * </ul>
 * Logs one PASS/FAIL line per check, shoots {@code screenshots/cakecloud-<mode>-<n>.png}, then
 * "cakecloud self-test done: PASS|FAIL".
 */
final class SelfTest {
	static final String MODE = System.getProperty("cakecloud.selftest");
	private static final Logger LOG = LoggerFactory.getLogger("cakecloud");
	private static final String PROFILE = "Main";
	static final String FOV = "minecraft:fov";
	static final double FOV_FROM_A = 95;
	static final String GUI = "minecraft:guiScale";
	static final double GUI_FROM_B = 2;  // fits the small dev window (scale 3 would be clamped to 2 there and pushed back)
	static final int FOV_FROM_C = 100;
	private static final String PAGE = "io.github.harrythecake.cakeconfighub.SharedSettingsScreen";
	private static final String SHARED_CLIENT = "io.github.harrythecake.cakeconfighub.SharedSettingsClient";
	static final String RENDER = "minecraft:renderDistance";

	private interface Step {
		/** @return true when the step is finished (called every tick, {@code t} = ticks since the step began) */
		boolean tick(Minecraft mc, int t);
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int index;
	private static int stepTicks;
	private static int waitTicks = -1;
	private static int failures;
	private static int shots;
	private static String deviceBefore;
	private static boolean finished;

	private SelfTest() {
	}

	static void tick(Minecraft mc) {
		if (finished) {
			return;
		}
		if (waitTicks < 0) {
			if (mc.player == null || mc.getConnection() == null || mc.screen != null) {
				return;
			}
			waitTicks = 0;
			build();
		}
		if (waitTicks < 40) {
			waitTicks++;
			return;
		}
		if (index >= STEPS.size()) {
			finish(mc);
			return;
		}
		boolean done;
		try {
			done = STEPS.get(index).tick(mc, stepTicks++);
		} catch (RuntimeException e) {
			check(false, "step " + index + " threw " + e);
			done = true;
		}
		if (done) {
			index++;
			stepTicks = 0;
		}
	}

	private static void build() {
		if (System.getProperty(CakePaths.PROP_CLOUD, "").isBlank() || System.getProperty(CakePaths.PROP_SHARED, "").isBlank()) {
			// CakeCloud's own files would otherwise go to the real %APPDATA%/.cake/cloud
			check(false, "the self-test runs only with scratch folders: -D" + CakePaths.PROP_CLOUD + " and -D" + CakePaths.PROP_SHARED);
			return;
		}
		boolean pc = "pcA".equals(MODE) || "pcB".equals(MODE);
		STEPS.add((mc, t) -> {
			CommandDispatcher<FabricClientCommandSource> d = ClientCommandManager.getActiveDispatcher();
			check(d != null && d.getRoot().getChild(CommandHelp.ROOT) != null, "/" + CommandHelp.ROOT + " is a client command");
			boolean translated = I18n.exists(CommandHelp.TITLE) && I18n.exists("cakecloud.screen.title") && I18n.exists("cakecloud.error.unreachable")
					&& I18n.exists("cakecloud.action.sync") && I18n.exists("cakecloud.error.no_confighub");
			for (CommandHelp.Line l : CommandHelp.LINES) {
				translated &= I18n.exists(l.key());
			}
			check(translated, "every help text has a translation");
			int lines = run(mc, CommandHelp.ROOT + " help");
			check(lines == CommandHelp.LINES.size() + 1, "/" + CommandHelp.ROOT + " help printed " + lines + " lines");
			check(Confighub.available(), "CakeConfighub's storage API is there: " + Confighub.describe());
			check(pageAction() != null, "\"Sync now\" is in CakeConfighub's page action list (addSharedSettingsAction)");
			String cake = System.getProperty(CakePaths.PROP_SHARED, "");
			check(!cake.isBlank() && CakeCloudClient.service().paths().cakeRoot().equals(java.nio.file.Path.of(cake).toAbsolutePath().normalize()),
					"the Cake folder is the scratch one from -D" + CakePaths.PROP_SHARED);
			check(CakeCloudClient.service().paths().cloudDir().equals(java.nio.file.Path.of(System.getProperty(CakePaths.PROP_CLOUD)).toAbsolutePath().normalize()),
					"CakeCloud's own files are in the scratch folder from -D" + CakePaths.PROP_CLOUD);
			return true;
		});
		STEPS.add((mc, t) -> {
			if (t == 0) {
				try {
					mc.setScreen(sharedPage());
				} catch (ReflectiveOperationException | RuntimeException e) {
					check(false, "CakeConfighub's Shared settings page opens: " + e);
					return true;
				}
				return false;
			}
			if (t < 10) {
				return false;
			}
			check(mc.screen != null && mc.screen.getClass().getName().equals(PAGE), "CakeConfighub's Shared settings page is open");
			Button b = mc.screen == null ? null : syncButton(mc.screen);
			check(b != null, "the page shows the button \"" + I18n.get("cakecloud.action.sync") + "\"");
			shot(mc);
			mc.setScreen(null);
			return true;
		});
		String server = System.getProperty("cakecloud.testserver");
		if (server != null) {
			STEPS.add((mc, t) -> {
				CloudService.Message m = CakeCloudClient.service().setServer(server);
				check(m.ok(), "server set to " + server);
				return true;
			});
		}
		if ("pcA".equals(MODE)) {
			STEPS.add((mc, t) -> {
				seed(null, 0, 10);
				return true;
			});
		}
		if ("pcB".equals(MODE)) {
			STEPS.add((mc, t) -> {
				seed(GUI, GUI_FROM_B, 6);
				deviceBefore = ownDeviceSection();
				check(deviceBefore != null, "this PC has its own device-only values before syncing");
				return true;
			});
		}
		STEPS.add((mc, t) -> {
			if (t == 0) {
				run(mc, CommandHelp.ROOT);
				return false;
			}
			if (t < 15) {
				return false;
			}
			check(mc.screen instanceof CloudScreen, "/" + CommandHelp.ROOT + " opened " + (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()));
			shot(mc);
			return true;
		});
		if (pc) {
			String code = System.getProperty("cakecloud.testcode", "");
			STEPS.add((mc, t) -> {
				if (t == 0) {
					if (!(mc.screen instanceof CloudScreen s)) {
						check(false, "the screen is open for pairing");
						return true;
					}
					s.testPair(code);
					return false;
				}
				if (CakeCloudClient.busy() && t < 400) {
					return false;
				}
				CloudService.Message m = CakeCloudClient.last();
				check(m != null && m.ok() && m.key().equals("cakecloud.pair.done"), "paired through the screen: " + (m == null ? "no answer" : m.key() + m.args()));
				check(CakeCloudClient.service().config().paired(), "this PC keeps a token in " + CloudConfig.FILE);
				return true;
			});
		}
		if ("pcA".equals(MODE)) {
			STEPS.add((mc, t) -> {
				changeLocally(FOV, FOV_FROM_A, "PC A (self-test)");
				return true;
			});
			STEPS.add((mc, t) -> {
				if (t == 0) {
					((CloudScreen) mc.screen).testSync();
					return false;
				}
				if (CakeCloudClient.busy() && t < 400) {
					return false;
				}
				if (t < 5) {
					return false; // let the screen show the answer for the screenshot
				}
				CloudService.Message m = CakeCloudClient.last();
				check(m != null && m.ok() && m.key().startsWith("cakecloud.sync."), "Sync now on the screen: " + (m == null ? "no answer" : m.key() + m.args()));
				shot(mc);
				checkServerHas(FOV, FOV_FROM_A);
				return true;
			});
		}
		if ("pcB".equals(MODE)) {
			STEPS.add((mc, t) -> {
				if (t == 0) {
					mc.setScreen(null);
					int r = run(mc, CommandHelp.ROOT + " sync");
					check(r > 0, "/" + CommandHelp.ROOT + " sync started");
					return false;
				}
				if (CakeCloudClient.busy() && t < 400) {
					return false;
				}
				CloudService.Message m = CakeCloudClient.last();
				check(m != null && m.ok() && m.key().equals("cakecloud.sync.done"), "/cakecloud sync: " + (m == null ? "no answer" : m.key() + m.args()));
				checkArrived(FOV, FOV_FROM_A, "PC A");
				checkServerHas(GUI, GUI_FROM_B);
				shot(mc);
				return true;
			});
			// join "Main" in this instance ("use"), as the page's button does: A's FOV is applied
			STEPS.add((mc, t) -> {
				if (t == 0) {
					try {
						Object r = Class.forName(SHARED_CLIENT).getMethod("join", Minecraft.class, String.class, boolean.class).invoke(null, mc, PROFILE, true);
						Object problems = r.getClass().getField("problems").get(r);
						check(problems instanceof List<?> l && l.isEmpty(), "joined " + PROFILE + " in CakeConfighub (use): problems " + problems);
					} catch (ReflectiveOperationException | RuntimeException e) {
						check(false, "joining " + PROFILE + " in CakeConfighub: " + e);
					}
					return false;
				}
				if (t < 10) {
					return false;
				}
				check(mc.options.fov().get() == (int) FOV_FROM_A, "joining applied A's FOV here: " + mc.options.fov().get());
				// joining put this instance's other device-only values into B's device section: the next sync must keep them
				deviceBefore = ownDeviceSection();
				return true;
			});
			// a third PC changes FOV on the server; /cakecloud sync brings it, CakeConfighub's tick applies it live
			STEPS.add((mc, t) -> {
				if (t == 0) {
					changeOnServer(FOV, FOV_FROM_C, "PC C (self-test, through the server)");
					int r = run(mc, CommandHelp.ROOT + " sync");
					check(r > 0, "/" + CommandHelp.ROOT + " sync started (after the server change)");
					return false;
				}
				if (CakeCloudClient.busy() && t < 400) {
					return false;
				}
				// requestPull() goes through the render thread's queue, then CakeConfighub's next client tick pulls
				if (mc.options.fov().get() != FOV_FROM_C && t < 200) {
					return false;
				}
				CloudService.Message m = CakeCloudClient.last();
				check(m != null && m.ok() && m.key().equals("cakecloud.sync.done"), "/cakecloud sync: " + (m == null ? "no answer" : m.key() + m.args()));
				checkArrived(FOV, FOV_FROM_C, "PC C through the server");
				check(mc.options.fov().get() == FOV_FROM_C, "CakeConfighub took requestPull() and applied FOV " + FOV_FROM_C + " live: " + mc.options.fov().get());
				return true;
			});
			STEPS.add((mc, t) -> {
				if (t == 0) {
					mc.setScreen(new CloudScreen(null));
					return false;
				}
				if (t < 10) {
					return false;
				}
				shot(mc);
				return true;
			});
		}
		if ("pcA2".equals(MODE)) {
			STEPS.add((mc, t) -> {
				if (t == 0) {
					deviceBefore = ownDeviceSection();
					check(CakeCloudClient.service().config().paired(), "this PC is still paired from the first run");
					try {
						mc.setScreen(sharedPage());
					} catch (ReflectiveOperationException | RuntimeException e) {
						check(false, "CakeConfighub's Shared settings page opens: " + e);
					}
					return false;
				}
				if (t < 10) {
					return false;
				}
				if (t == 10) {
					Button b = mc.screen == null ? null : syncButton(mc.screen);
					check(b != null, "the page's \"Sync now\" button is there to press");
					if (b != null) {
						b.onPress();  // a click on CakeConfighub's page (game thread)
					}
					return false;
				}
				if (CakeCloudClient.busy() && t < 400) {
					return false;
				}
				if (t < 15) {
					return false;
				}
				CloudService.Message m = CakeCloudClient.last();
				check(m != null && m.ok() && m.key().equals("cakecloud.sync.done"), "Sync now from CakeConfighub's page: " + (m == null ? "no answer" : m.key() + m.args()));
				checkArrived(GUI, GUI_FROM_B, "PC B");
				shot(mc);
				return true;
			});
		}
		STEPS.add((mc, t) -> {
			int r = run(mc, CommandHelp.ROOT + " status");
			check(r > 0, "/" + CommandHelp.ROOT + " status answered");
			return true;
		});
	}

	private static Storages.Action pageAction() {
		return Storages.actions().stream().filter(a -> a.modId().equals("cakecloud")).findFirst().orElse(null);
	}

	/** CakeConfighub's shared folder in this instance's Cake folder, through its public API. */
	private static Storage storage() throws Exception {
		return CakeConfighubApi.folderStorage();
	}

	/** CakeConfighub's Shared settings page (internal class, by reflection: test only). */
	private static Screen sharedPage() throws ReflectiveOperationException {
		return (Screen) Class.forName(PAGE).getConstructor(Screen.class).newInstance((Object) null);
	}

	/** The page's button for CakeCloud's action, found by its label. */
	private static Button syncButton(Screen page) {
		String label = I18n.get("cakecloud.action.sync");
		for (GuiEventListener l : page.children()) {
			if (l instanceof Button b && b.getMessage().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	/** Another PC's change, written straight to the server with this PC's token (same account). */
	private static void changeOnServer(String id, int value, String by) {
		try {
			CloudConfig c = CakeCloudClient.service().config();
			HttpCloud h = new HttpCloud(c.server, c.token);
			HttpCloud.Doc d = h.get(Api.KIND_PROFILE, PROFILE);
			Map<String, Object> body = new LinkedHashMap<>(d.body());
			Map<String, Object> settings = new LinkedHashMap<>(Json.obj(body.get("settings")));
			Map<String, Object> e = new LinkedHashMap<>();
			e.put("type", "number");
			e.put("value", value);
			e.put("changed", Instant.now().toString());
			e.put("by", by);
			settings.put(id, e);
			body.put("settings", settings);
			HttpCloud.Put put = h.put(Api.KIND_PROFILE, PROFILE, d.version(), body);
			check(!put.conflict(), "a third PC put " + id + " = " + value + " on the server (version " + put.version() + ")");
		} catch (Exception ex) {
			check(false, "changing the server's copy: " + ex);
		}
	}

	/**
	 * Makes profile "Main" here as CakeConfighub would (if missing): this PC's device-only render distance and, when
	 * {@code id} is given, an own shared change made an hour ago (older than the other PC's, but new to it).
	 */
	private static void seed(String id, double value, int render) {
		try {
			Storage st = storage();
			String dev = st.deviceId();
			if (st.read(PROFILE) == null) {
				Profile p = new Profile(PROFILE);
				p.put(RENDER, new Profile.Entry(Value.number(render), Instant.now(), MODE + " (self-test)"), dev, true);
				if (id != null) {
					p.put(id, new Profile.Entry(Value.number(value), Instant.now().minusSeconds(3600), MODE + " (self-test)"), dev, false);
				}
				st.create(p);
			}
			check(st.read(PROFILE) != null, "profile " + PROFILE + " is in the scratch Cake folder (device " + dev + ")");
		} catch (Exception e) {
			check(false, "making profile " + PROFILE + ": " + e);
		}
	}

	/** What CakeConfighub does when the player changes a setting: newest value with its time, under its lock. */
	private static void changeLocally(String id, double value, String by) {
		try {
			Storage st = storage();
			String dev = st.deviceId();
			st.update(PROFILE, p -> p.put(id, new Profile.Entry(Value.number(value), Instant.now(), by), dev, false));
			check(true, "changed " + id + " to " + value + " in the local profile (CakeConfighub's storage)");
		} catch (Exception e) {
			check(false, "changing the local profile: " + e);
		}
	}

	private static void checkServerHas(String id, double value) {
		try {
			CloudConfig c = CakeCloudClient.service().config();
			HttpCloud.Doc doc = new HttpCloud(c.server, c.token).get(Api.KIND_PROFILE, PROFILE);
			check(doc != null, "the server has profile " + PROFILE);
			if (doc == null) {
				return;
			}
			Map<String, Object> entry = Json.obj(Json.obj(doc.body().get("settings")).get(id));
			check(entry != null && entry.get("value") instanceof Number n && n.doubleValue() == value, "the server got " + id + " = " + value);
			check(!doc.body().containsKey("device"), "the server got no device-only values");
			check(ownDeviceSection() != null, "this PC kept its own device-only values");
		} catch (Exception e) {
			check(false, "reading the server's copy: " + e);
		}
	}

	private static void checkArrived(String id, double value, String from) {
		try {
			Storage st = storage();
			Profile p = st.read(PROFILE);
			Profile.Entry e = p == null ? null : p.settings.get(id);
			check(e != null && e.value().asNumber() == value, id + " = " + value + " arrived from " + from + " (read through CakeConfighub)");
			String own = st.deviceId();
			check(p != null && p.device.keySet().equals(java.util.Set.of(own)), "only this PC's device section is here: " + (p == null ? "none" : p.device.keySet()));
			check(deviceBefore != null && deviceBefore.equals(ownDeviceSection()), "this PC's device-only values are unchanged");
			check(p != null && !p.settings.containsKey(RENDER), "no device-only setting came in as a shared one");
		} catch (Exception e) {
			check(false, "reading the local profile: " + e);
		}
	}

	private static String ownDeviceSection() {
		try {
			Storage st = storage();
			Profile p = st.read(PROFILE);
			Map<String, Profile.Entry> own = p == null ? null : p.device.get(st.deviceId());
			return own == null ? null : own.toString();
		} catch (Exception e) {
			return null;
		}
	}

	private static void finish(Minecraft mc) {
		finished = true;
		if (mc.screen != null) {
			mc.setScreen(null);
		}
		if (failures == 0) {
			LOG.info("cakecloud self-test ({}): all PASS", MODE);
		} else {
			LOG.error("cakecloud self-test ({}): {} FAIL", MODE, failures);
		}
		LOG.info("cakecloud self-test done: {}", failures == 0 ? "PASS" : "FAIL");
	}

	/** Runs a command (without the slash) through Fabric's client dispatcher, as the chat would; -1 on an error. */
	private static int run(Minecraft mc, String command) {
		try {
			return ClientCommandManager.getActiveDispatcher().execute(command,
					(FabricClientCommandSource) mc.getConnection().getSuggestionsProvider());
		} catch (Exception e) {
			LOG.error("cakecloud self-test: /{} threw {}", command, e.toString());
			return -1;
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakecloud self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakecloud self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc) {
		Screenshot.grab(mc.gameDirectory, "cakecloud-" + MODE + "-" + (++shots) + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
