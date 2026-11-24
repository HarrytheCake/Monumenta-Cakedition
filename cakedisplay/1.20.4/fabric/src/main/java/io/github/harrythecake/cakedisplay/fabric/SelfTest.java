package io.github.harrythecake.cakedisplay.fabric;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.SelfTestAccess;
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
 * health bar mod in run/mods).
 */
final class SelfTest {
	static final String MODE = System.getProperty("cakedisplay.selftest", "");
	static final boolean ENABLED = !MODE.isEmpty();

	private static int ticks = -1;
	private static int waited;
	private static int problems;
	private static long builtBefore;
	private static long sightBefore;
	private static final List<String> lines = new ArrayList<>();

	private SelfTest() {
	}

	static void tick(Minecraft mc) {
		if (ticks == -2 || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
			return;
		}
		if (ticks == -1) {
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
			// 20 ticks, 3 husks drawn (they don't burn) with an unchanged health: no new text; wall checks ~ 4 mobs x 20 / 5 (+ the hidden ones)
			report("text built only on change", built == 0, built + " texts built in 20 ticks");
			report("wall check every 5 ticks", sight > 0 && sight <= 30, sight + " checks in 20 ticks for 6 mobs");
			report("time per bar", true, SelfTestAccess.microsPerBar() + " us over 20 ticks (render thread, dev client)");
		} else if (ticks == 85) {
			shot(mc, MODE.equals("reference") ? "cakedisplay-reference.png" : "cakedisplay-selftest.png");
		} else if (ticks == 95) {
			mc.options.hideGui = false;
			CakeDisplay.LOGGER.info("CakeDisplay self-test done ({} problems)", problems);
			lines.forEach(l -> CakeDisplay.LOGGER.info("  {}", l));
			ticks = -2;
		}
	}

	private static void start(Minecraft mc) {
		CakeDisplay.LOGGER.info("CakeDisplay self-test ({})", MODE);
		if (MODE.equals("reference")) {
			CakeDisplay.config().enabled = false;
		}
		String[] commands = {
				"gamerule doDaylightCycle false", "gamerule doMobSpawning false", "time set noon", "weather clear",
				"fill 0 199 0 20 199 20 minecraft:smooth_stone", "fill 0 200 0 20 206 20 minecraft:air",
				"fill 3 200 14 9 203 14 minecraft:stone",  // the wall in front of the skeleton
				"tp @p 10.5 200 2.5 0 12",
				"summon minecraft:husk 8.5 200 9.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\"]}",  // damaged
				"summon minecraft:husk 12.5 200 9.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\"]}",  // full
				"summon minecraft:husk 10.5 200 6.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\",\"cd_abs\"]}",
				"summon minecraft:husk 14.5 200 6.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"cd\",\"cd_inv\"]}",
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
