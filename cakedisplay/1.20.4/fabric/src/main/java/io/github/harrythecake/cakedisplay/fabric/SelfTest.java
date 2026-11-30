package io.github.harrythecake.cakedisplay.fabric;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.Config;
import io.github.harrythecake.cakedisplay.Look;
import io.github.harrythecake.cakedisplay.SelfTestAccess;
import io.github.harrythecake.cakedisplay.SettingsScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * Development only: -Dcakedisplay.selftest=world (smoke.py --world). In the single-player world it builds a small scene
 * with commands (made-up mobs on a platform at y 200), checks which mobs got a bar, that the text was not rebuilt while
 * health stayed the same and how often the wall check ran, takes screenshots and logs "CakeDisplay self-test done".
 * "=reference" builds the same scene with CakeDisplay's bars off and only takes a screenshot (to compare with another
 * health bar mod in run/mods). After the checks "=world" shoots every style in the scene (cakedisplay-style-<id>.png),
 * the classic style raised (cakedisplay-offset.png) and the settings screen with each style's preview
 * (cakedisplay-settings-<id>.png); the config file is not touched.
 */
final class SelfTest {
	static final String MODE = System.getProperty("cakedisplay.selftest", "");
	static final boolean ENABLED = !MODE.isEmpty() && !MODE.equals("commands"); // "commands": CommandSelfTest

	private static int ticks = -1;
	private static int waited;
	private static int problems;
	private static long builtBefore;
	private static long sightBefore;
	private static final List<String> lines = new ArrayList<>();
	private static Config original;
	/** Ticks after the first screenshot: styles in the world, the raised bar, then the settings screen per style. */
	private static final int STYLES_AT = 90;
	private static final int OFFSET_AT = STYLES_AT + 10 * 6;
	private static final int SCREENS_AT = OFFSET_AT + 10;
	/** With CakeUI 0.5+: Classic as a design, a made-up design with rules, the editor, CakeUI's HUD editor. */
	private static final int DESIGN_AT = SCREENS_AT + 10 * 6 + 15;
	private static final int DONE_AT = DESIGN_AT + 100;

	private SelfTest() {
	}

	static void tick(Minecraft mc) {
		if (ticks == -2 || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
			return;
		}
		if (MODE.equals("shot")) {
			// "=shot": no scene of its own, only pictures of the world as it is (e.g. the CakeDisplay Test world)
			mc.options.pauseOnLostFocus = false;
			if (mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) {
				mc.setScreen(null);
			}
			waited++;
			if (waited == 140) {
				shot(mc, "cakedisplay-shot-1.png");
			} else if (waited == 150 && mc.player != null) {
				mc.player.setXRot(4);
				mc.player.setYRot(0);
			} else if (waited == 170) {
				shot(mc, "cakedisplay-shot-2.png");
			} else if (waited == 190) {
				CakeDisplay.LOGGER.info("CakeDisplay self-test done (shot)");
				ticks = -2;
			}
			return;
		}
		if (ticks == -1) {
			mc.options.pauseOnLostFocus = false;  // a window in the background must not stop the test at the pause menu
			if (mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) {
				mc.setScreen(null);
			}
			if (mc.screen == null && ++waited >= 60) {
				ticks = 0;
				start(mc);
			}
			return;
		}
		ticks++;
		if (ticks == 60) {
			check(mc);
		} else if (ticks == 61) {
			builtBefore = SelfTestAccess.textsBuilt();
			sightBefore = SelfTestAccess.sightChecks();
			SelfTestAccess.timing(true);  // only the steady 20 ticks, not the first frames (fonts, JIT)
		} else if (ticks == 81) {
			long built = SelfTestAccess.textsBuilt() - builtBefore;
			long sight = SelfTestAccess.sightChecks() - sightBefore;
			// 20 ticks, 5 husks drawn (they don't burn) with an unchanged health: no new text; wall checks ~ 4 mobs x 20 / 5 (+ the hidden ones)
			report("text built only on change", built == 0, built + " texts built in 20 ticks");
			report("wall check every 5 ticks", sight > 0 && sight <= 40, sight + " checks in 20 ticks for 8 mobs");
			report("time per bar", true, SelfTestAccess.microsPerBar() + " us over 20 ticks (render thread, dev client)");
		} else if (ticks == 85) {
			shot(mc, MODE.equals("reference") ? "cakedisplay-reference.png" : "cakedisplay-selftest.png");
		} else if (!MODE.equals("reference") && ticks >= STYLES_AT && ticks < DESIGN_AT) {
			moreShots(mc);
		} else if (!MODE.equals("reference") && ticks >= DESIGN_AT && ticks < DONE_AT) {
			if (io.github.harrythecake.cakedisplay.design.CakeUILink.ready()) {
				DesignTest.tick(mc, ticks - DESIGN_AT);
			} else if (ticks == DESIGN_AT) {
				report("designs", true, "CakeUI 0.5+ not installed: skipped (CakeDisplay alone)");
			}
		} else if (ticks == (MODE.equals("reference") ? 95 : DONE_AT)) {
			mc.options.hideGui = false;
			CakeDisplay.LOGGER.info("CakeDisplay self-test done ({} problems)", problems);
			lines.forEach(l -> CakeDisplay.LOGGER.info("  {}", l));
			ticks = -2;
		}
	}

	/** Every style in the world, the raised bar, and the settings screen per style (10 ticks apart, shot at +5). */
	private static void moreShots(Minecraft mc) {
		int t = ticks;
		if (t == STYLES_AT) {
			original = CakeDisplay.config();
		}
		if (t < OFFSET_AT) {
			String id = Look.STYLES.get((t - STYLES_AT) / 10);
			if ((t - STYLES_AT) % 10 == 0) {
				use(id, original.offsetY);
			} else if ((t - STYLES_AT) % 10 == 5) {
				shot(mc, "cakedisplay-style-" + id + ".png");
			}
		} else if (t < SCREENS_AT) {
			if (t == OFFSET_AT) {
				use(Look.CLASSIC, 0.8);
			} else if (t == OFFSET_AT + 5) {
				shot(mc, "cakedisplay-offset.png");
			}
		} else if (t < SCREENS_AT + 60) {
			String id = Look.STYLES.get((t - SCREENS_AT) / 10);
			if ((t - SCREENS_AT) % 10 == 0) {
				use(id, original.offsetY);
				mc.setScreen(new SettingsScreen(null));
			} else if ((t - SCREENS_AT) % 10 == 5) {
				shot(mc, "cakedisplay-settings-" + id + ".png");
			}
		} else if (t == SCREENS_AT + 60) {
			mc.setScreen(new io.github.harrythecake.cakedisplay.MobsScreen(null, original.copy()));
		} else if (t == SCREENS_AT + 65) {
			shot(mc, "cakedisplay-settings-mobs.png");
		} else if (t == SCREENS_AT + 70) {
			mc.setScreen(null);  // not onClose: that would save the screen's copy to the file
			CakeDisplay.setConfig(original);
			report("styles and settings screens shot", true, Look.STYLES.size() + " styles + the mobs page");
		}
	}

	private static void use(String style, double offsetY) {
		Config c = original.copy();
		c.style = style;
		c.offsetY = offsetY;
		CakeDisplay.setConfig(c);
	}

	private static void start(Minecraft mc) {
		CakeDisplay.LOGGER.info("CakeDisplay self-test ({})", MODE);
		if (MODE.equals("reference")) {
			CakeDisplay.config().enabled = false;
		}
		CakeDisplay.config().hideNames = new ArrayList<>(List.of("*Decoy"));  // in memory only, never saved
		String[] commands = {
				"gamerule doDaylightCycle false", "gamerule doMobSpawning false", "time set noon", "weather clear",
				"fill 0 199 0 20 199 20 minecraft:smooth_stone", "fill 0 200 0 20 206 20 minecraft:air",
				"fill 3 200 14 9 203 14 minecraft:stone",  // the wall in front of the skeleton
				"tp @p 10.5 200 2.5 0 12",
				"summon minecraft:husk 8.5 200 9.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\"]}",  // damaged
				"summon minecraft:husk 12.5 200 9.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\"]}",  // full
				"summon minecraft:husk 10.5 200 6.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\",\"cd_abs\"]}",
				"summon minecraft:husk 14.5 200 6.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,ArmorItems:[{},{},{},{}],HandItems:[{},{}],Tags:[\"cd\",\"cd_inv\"]}",
				// invisible but wearing a helmet: a bar (marked); invisible but glowing: a bar; a hidden name: no bar
				"summon minecraft:husk 15.5 200 11.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\",Count:1b}],HandItems:[{},{}],Tags:[\"cd\",\"cd_inv\"]}",
				"summon minecraft:husk 5.5 200 11.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Glowing:1b,ArmorItems:[{},{},{},{}],HandItems:[{},{}],Tags:[\"cd\",\"cd_inv\"]}",
				"summon minecraft:husk 10.5 200 12.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,CustomName:'\"Practice Decoy\"',Tags:[\"cd\"]}",
				"summon minecraft:skeleton 6.5 200 16.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\"]}",
				"summon minecraft:armor_stand 6.5 200 7.5 {Tags:[\"cd\"]}",
				"damage @e[type=minecraft:husk,x=8,y=200,z=9,distance=..1,limit=1] 5",
				"effect give @e[tag=cd_abs] minecraft:absorption infinite 1 true",
				"effect give @e[tag=cd_inv] minecraft:invisibility infinite 0 true",
		};
		MinecraftServer server = mc.getSingleplayerServer();
		server.execute(() -> {
			CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
			for (String c : commands) {
				server.getCommands().performPrefixedCommand(source, c);
			}
		});
	}

	private static void check(Minecraft mc) {
		long since = mc.level.getGameTime() - 2;
		expect(mc, EntityType.HUSK, 8.5, 9.5, true, "damaged husk", since);
		expect(mc, EntityType.HUSK, 12.5, 9.5, true, "full-health husk", since);
		expect(mc, EntityType.HUSK, 10.5, 6.5, true, "husk with absorption (not synced for mobs: shown as full health)", since);
		expect(mc, EntityType.HUSK, 14.5, 6.5, false, "invisible husk", since);
		expect(mc, EntityType.HUSK, 15.5, 11.5, true, "invisible husk with a helmet", since);
		expect(mc, EntityType.HUSK, 5.5, 11.5, true, "invisible glowing husk", since);
		expect(mc, EntityType.HUSK, 10.5, 12.5, false, "husk named on the hide list (*Decoy)", since);
		expect(mc, EntityType.SKELETON, 6.5, 16.5, false, "skeleton behind the wall", since);
		expect(mc, EntityType.ARMOR_STAND, 6.5, 7.5, false, "armor stand", since);
	}

	private static void expect(Minecraft mc, EntityType<?> type, double x, double z, boolean bar, String what, long since) {
		Entity found = null;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e.getType() == type && Math.abs(e.getX() - x) < 0.6 && Math.abs(e.getZ() - z) < 0.6) {
				found = e;
			}
		}
		if (found == null) {
			report(what, false, "not found on the client");
			return;
		}
		boolean drawn = SelfTestAccess.drawnSince(found.getId(), since);
		if (MODE.equals("reference")) {
			lines.add(what + ": found");
			return;
		}
		report(what + (bar ? " has a bar" : " has no bar"), drawn == bar, "drawn=" + drawn);
	}

	static void reportFrom(String what, boolean ok, String detail) {
		report(what, ok, detail);
	}

	static void shotFrom(Minecraft mc, String name) {
		shot(mc, name);
	}

	private static void report(String what, boolean ok, String detail) {
		if (!ok) {
			problems++;
		}
		String line = what + ": " + detail + (ok ? " (PASS)" : " (FAIL)");
		lines.add(line);
		CakeDisplay.LOGGER.info("CakeDisplay self-test: {}", line);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(),
				text -> CakeDisplay.LOGGER.info("CakeDisplay self-test: {}", text.getString()));
	}
}
