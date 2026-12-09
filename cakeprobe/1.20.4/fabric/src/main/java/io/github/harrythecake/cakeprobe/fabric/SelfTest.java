package io.github.harrythecake.cakeprobe.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.harrythecake.cakeprobe.CakeProbe;
import io.github.harrythecake.cakeprobe.Capture;
import io.github.harrythecake.cakeprobe.CaptureStore;
import io.github.harrythecake.cakeprobe.Kind;
import io.github.harrythecake.cakeprobe.mixin.AbstractContainerScreenAccessor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-client self-test, {@code -Dcakeprobe.selftest=world} in a single-player world (smoke.py {@code --world}). All
 * data is made up. Steps: a platform at y 200 and made-up items (a sword with the own name in its lore, a
 * CustomModelData and a made-up {@code Monumenta} compound; a player head with an owner name, id and skin texture; a
 * written book with an author; paper with an upper-case UUID in its lore); nothing read while recording is off;
 * capture hand + inventory; a chest opened through the game's own use action → hovered + container captures, then
 * {@code item container} from memory; frame times with recording off vs on and no reads while idle; then recording
 * catches a given item, a dropped item, an item frame, a zombie's and an armor stand's gear and a show_item chat
 * link; then the files are checked (no own name, owner, author or UUID left; {@code <player>} and {@code <uuid>}
 * present; the sword's line has its CustomModelData, Monumenta tier and model sprites; every source present; the
 * index counts match the lines). Logs one PASS/FAIL line per check, then "cakeprobe self-test done".
 */
final class SelfTest {
	private static final Logger LOG = LoggerFactory.getLogger("cakeprobe");
	static final boolean ENABLED = "world".equals(System.getProperty("cakeprobe.selftest"));
	private static final String UUID_UPPER = "0A1B2C3D-4E5F-6A7B-8C9D-0E1F2A3B4C5D";
	private static final int FRAMES = 120;
	private static final BlockPos CHEST = new BlockPos(2, 200, 0);

	private static int ticks = -1;
	private static int failures;
	private static int passes;
	private static String own = "";
	// frame timing: 0 = off, 1 = measuring with recording off, 2 = with recording on
	private static int timing;
	private static final List<Long> FRAME_NS = new ArrayList<>();
	private static long lastFrame;
	private static double avgOff;
	private static long convertedBeforeIdle;

	private SelfTest() {
	}

	static void registerIfAsked() {
		if (!ENABLED) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
		HudRenderCallback.EVENT.register((g, delta) -> frame());
	}

	private static void frame() {
		if (timing == 0) {
			return;
		}
		long now = System.nanoTime();
		if (lastFrame != 0 && FRAME_NS.size() < FRAMES) {
			FRAME_NS.add(now - lastFrame);
		}
		lastFrame = now;
	}

	private static double avgMs() {
		long sum = 0;
		for (long n : FRAME_NS) {
			sum += n;
		}
		return FRAME_NS.isEmpty() ? 0 : sum / 1e6 / FRAME_NS.size();
	}

	private static void tick(Minecraft mc) {
		if (ticks < 0) {
			if (mc.player == null || mc.getConnection() == null || mc.screen != null || mc.getSingleplayerServer() == null) {
				return;
			}
			ticks = 0;
		}
		ticks++;
		try {
			step(mc);
		} catch (Exception e) {
			LOG.error("cakeprobe self-test: step at tick {} threw", ticks, e);
			check(false, "step at tick " + ticks + " ran without an exception");
			finish(mc);
		}
	}

	private static void step(Minecraft mc) throws Exception {
		switch (ticks) {
			case 20 -> {
				own = mc.getUser().getName();
				LOG.info("cakeprobe self-test: start (own name has {} letters)", own.length());
				CakeProbe.resetStoreForSelfTest(mc);
				server(mc, setupCommands());
			}
			case 70 -> {
				check(!CakeProbe.recording(), "recording is off by default");
				check(CakeProbe.converted() == 0, "nothing read while not recording (read " + CakeProbe.converted() + ")");
				mc.player.getInventory().selected = 0;  // the sword
				CakeProbe.Result hand = CakeProbe.captureHand(mc);
				check(hand.total() == 1 && hand.fresh() == 1, "hand: 1 captured, 1 new (" + hand.total() + "/" + hand.fresh() + ")");
				CakeProbe.Result again = CakeProbe.captureHand(mc);
				check(again.total() == 1 && again.fresh() == 0, "hand again: known, not new");
				CakeProbe.Result inv = CakeProbe.captureInventory(mc);
				check(inv.total() == 4 && inv.fresh() == 3, "inventory: 4 captured, 3 new (" + inv.total() + "/" + inv.fresh() + ")");
			}
			case 80 -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(CHEST), Direction.UP, CHEST, false));
			case 100 -> {
				boolean open = mc.screen instanceof AbstractContainerScreen<?>;
				check(open, "the chest opened (" + (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()) + ")");
				if (open) {
					AbstractContainerScreen<?> scr = (AbstractContainerScreen<?>) mc.screen;
					AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) scr;
					acc.cakeprobe$setHoveredSlot(scr.getMenu().slots.get(0));
					CakeProbe.Result hov = CakeProbe.captureHovered(mc, acc.cakeprobe$hoveredSlot(), scr.getTitle().getString());
					check(hov.total() == 1 && hov.fresh() == 1, "hovered slot: 1 new (" + hov.total() + "/" + hov.fresh() + ")");
					CakeProbe.Result con = CakeProbe.captureContainer(mc);
					check(con.total() == 2 && con.fresh() == 1, "open container: 2 captured, 1 new (" + con.total() + "/" + con.fresh() + ")");
					shot(mc, "chest");
					mc.player.closeContainer();
				}
			}
			case 110 -> {
				check(mc.screen == null, "the chest closed");
				CakeProbe.Result mem = CakeProbe.captureContainer(mc);
				check(mem.total() == 2 && mem.fresh() == 0, "item container from memory: 2 known (" + mem.total() + "/" + mem.fresh() + ")");
				FRAME_NS.clear();
				lastFrame = 0;
				timing = 1;
			}
			case 260 -> {
				avgOff = avgMs();
				timing = 0;
				CakeProbe.startRecording(mc);
				check(CakeProbe.recording(), "recording started");
				convertedBeforeIdle = CakeProbe.converted();
				FRAME_NS.clear();
				lastFrame = 0;
				timing = 2;
			}
			case 410 -> {
				double avgOn = avgMs();
				timing = 0;
				LOG.info("cakeprobe self-test: frame time recording off {} ms, on {} ms ({} frames each)",
						String.format(Locale.ROOT, "%.2f", avgOff), String.format(Locale.ROOT, "%.2f", avgOn), FRAMES);
				check(FRAME_NS.size() >= FRAMES / 2, "frames measured while recording (" + FRAME_NS.size() + ")");
				check(avgOn <= avgOff * 1.5 + 2.0, "recording costs no frame time while idle");
				check(CakeProbe.converted() == convertedBeforeIdle,
						"nothing read per frame while recording and idle (" + (CakeProbe.converted() - convertedBeforeIdle) + ")");
				server(mc, recordCommands());
			}
			case 500 -> {
				String msg = CakeProbe.stopRecording().getString();
				LOG.info("cakeprobe self-test: {}", msg);
				check(!CakeProbe.recording(), "recording stopped");
				CakeProbe.flushNow();
				checkFiles(mc);
				finish(mc);
			}
			default -> {
			}
		}
	}

	private static String[] setupCommands() {
		String texJson = "{\"profileId\":\"" + UUID_UPPER.replace("-", "") + "\",\"profileName\":\"MadeUpHero\","
				+ "\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + "AB".repeat(32) + "\"}}}";
		String tex = Base64.getEncoder().encodeToString(texJson.getBytes(StandardCharsets.UTF_8));
		return new String[] {
				"gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule sendCommandFeedback false",
				"time set noon", "weather clear",
				"fill -6 199 -6 6 199 6 minecraft:smooth_stone", "fill -6 200 -6 6 206 6 minecraft:air",
				"tp @p 0.5 200 0.5 -90 20",
				"clear @p",
				"give @p minecraft:diamond_sword{CustomModelData:4242,display:{Name:'{\"text\":\"Probe Blade\",\"color\":\"gold\"}',"
						+ "Lore:['{\"text\":\"Forged for " + own + "\"}']},Monumenta:{Tier:\"rare\",Region:\"valley\",Location:\"probetest\","
						+ "Stock:{Enchantments:{Sharpness:{Level:3}}}},plain:{display:{Name:\"Probe Blade\"}}}",
				"give @p minecraft:player_head{SkullOwner:{Name:\"MadeUpHero\",Id:[I;11,22,33,44],Properties:{textures:[{Value:\""
						+ tex + "\"}]}}}",
				"give @p minecraft:written_book{title:\"Probe Diary\",author:\"MadeUpAuthor\",pages:['\"Hello\"']}",
				"give @p minecraft:paper{display:{Lore:['{\"text\":\"Ticket " + UUID_UPPER + "\"}']}}",
				"setblock " + CHEST.getX() + " " + CHEST.getY() + " " + CHEST.getZ() + " minecraft:chest{Items:["
						+ "{Slot:0b,id:\"minecraft:gold_ingot\",Count:3b,tag:{display:{Name:'\"Probe Ingot\"'}}},"
						+ "{Slot:1b,id:\"minecraft:apple\",Count:1b}]}",
		};
	}

	private static String[] recordCommands() {
		return new String[] {
				"give @p minecraft:emerald{CustomModelData:778}",
				"summon minecraft:item 1.5 200 3.5 {PickupDelay:32767,Item:{id:\"minecraft:emerald\",Count:1b,tag:{CustomModelData:780}}}",
				"summon minecraft:item_frame -2 200 3 {Facing:1b,Item:{id:\"minecraft:clock\",Count:1b,tag:{CustomModelData:779}}}",
				"summon minecraft:zombie 4.5 200 -3.5 {NoAI:1b,PersistenceRequired:1b,Silent:1b,"
						+ "HandItems:[{id:\"minecraft:iron_axe\",Count:1b,tag:{CustomModelData:781}},{}],"
						+ "ArmorItems:[{},{},{},{id:\"minecraft:golden_helmet\",Count:1b}]}",
				"summon minecraft:armor_stand -3.5 200 -3.5 {ShowArms:1b,HandItems:[{id:\"minecraft:stick\",Count:1b,tag:{CustomModelData:782}},{}]}",
				"tellraw @p {\"text\":\"[Probe Compass]\",\"hoverEvent\":{\"action\":\"show_item\",\"contents\":"
						+ "{\"id\":\"minecraft:compass\",\"count\":1,\"tag\":\"{CustomModelData:777}\"}}}",
		};
	}

	private static void checkFiles(Minecraft mc) throws Exception {
		CaptureStore s = CakeProbe.currentStore();
		check(s != null, "the store is open");
		if (s == null) {
			return;
		}
		String text = Files.readString(s.file(Kind.ITEM));
		String lower = text.toLowerCase(Locale.ROOT);
		check(own.length() >= 3 && !lower.contains(own.toLowerCase(Locale.ROOT)), "the own name is nowhere in items.jsonl");
		check(!text.contains("MadeUpHero"), "the skull owner's name is gone (also from the texture)");
		check(!text.contains("MadeUpAuthor"), "the book's author is gone");
		check(!lower.contains(UUID_UPPER.toLowerCase(Locale.ROOT)) && !lower.contains(UUID_UPPER.replace("-", "").toLowerCase(Locale.ROOT)),
				"the UUID strings are gone");
		check(!text.contains("[I;11,22,33,44]"), "the skull's int-array id is gone");
		check(text.contains("<player>"), "<player> is in the file");
		check(text.contains("<uuid>"), "<uuid> is in the file");
		check(!text.contains("\\u003c"), "no HTML escaping");

		List<String> lines = Files.readAllLines(s.file(Kind.ITEM));
		Set<String> sources = new TreeSet<>();
		boolean sword = false;
		boolean swordSeen = false;
		boolean head = false;
		for (String line : lines) {
			Capture c = Capture.fromLine(line);
			sources.add(c.source().id());
			JsonObject sum = c.summary();
			if (sum.has("customModelData") && sum.get("customModelData").getAsInt() == 4242) {
				JsonObject m = sum.getAsJsonObject("monumenta");
				JsonObject model = sum.getAsJsonObject("model");
				sword = m != null && "rare".equals(m.get("tier").getAsString()) && "Probe Blade".equals(sum.getAsJsonObject("name").get("plain").getAsString())
						&& model != null && model.getAsJsonArray("sprites").size() > 0 && model.has("particle")
						&& TextLore.first(sum).equals("Forged for <player>");
				swordSeen = c.seen() >= 2;
				LOG.info("cakeprobe self-test: sword model {}", model);
			}
			if ("minecraft:player_head".equals(sum.get("id").getAsString())) {
				head = c.raw().contains("Name:\"<player>\"") && c.raw().contains("Id:\"<uuid>\"");
			}
		}
		check(sword, "the sword's line has its CustomModelData, name, Monumenta tier, model sprites and a redacted lore");
		check(swordSeen, "the sword was seen twice (seen count rewritten by compaction)");
		check(head, "the head's owner name and id are redacted in raw");
		for (String src : List.of("hand", "hovered", "inventory", "container", "ground", "frame", "equipment", "chat")) {
			check(sources.contains(src), "source " + src + " captured");
		}
		JsonObject index = JsonParser.parseString(Files.readString(s.indexFile())).getAsJsonObject();
		int captures = index.getAsJsonObject("kinds").getAsJsonObject("item").get("captures").getAsInt();
		check(captures == lines.size(), "index captures (" + captures + ") = lines (" + lines.size() + ")");
		LOG.info("cakeprobe self-test: {} lines, sources {}", lines.size(), sources);
	}

	/** The first lore line's plain text, or "". */
	private static final class TextLore {
		static String first(JsonObject summary) {
			if (!summary.has("lore") || summary.getAsJsonArray("lore").isEmpty()) {
				return "";
			}
			return summary.getAsJsonArray("lore").get(0).getAsJsonObject().get("plain").getAsString();
		}
	}

	private static void server(Minecraft mc, String[] commands) {
		MinecraftServer server = mc.getSingleplayerServer();
		server.execute(() -> {
			CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
			for (String c : commands) {
				server.getCommands().performPrefixedCommand(source, c);
			}
		});
	}

	private static void finish(Minecraft mc) {
		if (ticks > 100000) {
			return;
		}
		ticks = 100001;
		if (failures == 0) {
			LOG.info("cakeprobe self-test: all PASS ({} checks)", passes);
		} else {
			LOG.error("cakeprobe self-test: {} FAIL, {} PASS", failures, passes);
		}
		LOG.info("cakeprobe self-test done");
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			passes++;
			LOG.info("cakeprobe self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakeprobe self-test: {} FAIL", what);
		}
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "cakeprobe-selftest-" + name + ".png", mc.getMainRenderTarget(), msg -> {
		});
	}
}
