package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Dev-client self-test ({@code -Dcakesnapshot.selftest=world}): in a single-player world, puts made-up shulker
 * boxes (two named "Potions", an unnamed one, a locked "C.H.A.R.M. 2000") and a "Remnant of the Rose" into the
 * inventory, adds a group with every member kind plus made-up /ps and ender chest snapshots, opens the inventory
 * with the group view (expects 6 tiles), checks the switch plans, pick mode (adds a box, refuses the locked one),
 * a command switch that never gets a screen (ends with a message), the list screens, then puts everything back.
 * Ends with the log line "cakesnapshot self-test done: PASS|FAIL".
 */
public final class SelfTest {
	public static final boolean ENABLED = System.getProperty("cakesnapshot.selftest") != null
			&& !"commands".equals(System.getProperty("cakesnapshot.selftest")); // "commands": fabric/CommandSelfTest
	private static final String GROUP = "Self-test";

	private static int ticks;
	private static int step;
	private static int wait;
	private static final List<String> failures = new ArrayList<>();

	private SelfTest() {
	}

	public static void tick(Minecraft mc) {
		if (step < 0 || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
			return;
		}
		ticks++;
		if (wait > 0) {
			wait--;
			return;
		}
		try {
			run(mc);
		} catch (Throwable e) {
			CakeSnapshot.LOG.error("cakesnapshot self-test crashed", e);
			failures.add("crash: " + e);
			finish(mc);
		}
	}

	private static void run(Minecraft mc) {
		switch (step) {
			case 0 -> {
				if (ticks < 60) {
					return;
				}
				giveItems(mc);
				step = 1;
				wait = 20;
			}
			case 1 -> {
				CakeSnapshot.groups.groups.removeIf(g -> GROUP.equals(g.name));
				Group g = new Group(GROUP);
				g.add(Member.shulker(Member.Parent.INVENTORY, 9, "minecraft:red_shulker_box", "Potions"));
				g.add(Member.shulker(Member.Parent.INVENTORY, 11, "minecraft:shulker_box", null));
				g.add(Member.command("ps", "Player Stats Calculator"));
				g.add(Member.of(Member.Kind.ENDER_CHEST));
				g.add(Member.shulker(Member.Parent.ENDER_CHEST, 4, "minecraft:lime_shulker_box", null));
				g.add(Member.of(Member.Kind.INVENTORY));
				CakeSnapshot.groups.groups.add(g);
				fakeSnapshots();
				mc.setScreen(new InventoryScreen(mc.player));
				CakeSnapshot.shownGroup = CakeSnapshot.groups.groups.size() - 1;
				step = 2;
				wait = 10;
			}
			case 2 -> {
				check(mc.screen instanceof InventoryScreen, "inventory open with the group view");
				check(CakeSnapshot.enderItem(mc.player.getInventory()) == 13, "Remnant of the Rose found in slot 13");
				Boxes.Box locked = io.github.harrythecake.cakesnapshot.Items.box(12, mc.player.getInventory().items.get(12));
				check(Boxes.neverClick(locked, false), "locked C.H.A.R.M. 2000 box is never-click (lock " + locked.lock() + ")");
				check(GroupView.lastTileCount == 6, "6 tiles drawn (2 Potions, 1 by slot, /ps, ender chest, its box); got " + GroupView.lastTileCount);
				Planner.Plan p = Planner.plan(CakeSnapshot.live(mc.screen),
						new Planner.Target(Member.Kind.SHULKER, Member.Parent.ENDER_CHEST, 4, null), CakeSnapshot.enderItem(mc.player.getInventory()));
				check(p.unreachable() == null && Planner.clicks(p) == 2, "box in the ender chest reachable through the Remnant (2 clicks)");
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-view.png", mc.getMainRenderTarget(), m -> {
				});
				check(GroupView.searchBox != null, "search box on the screen");
				GroupView.searchBox.setValue("iron");
				step = 20;
				wait = 5;
			}
			case 20 -> {
				// iron: ingot in the unnamed box (live slot 11 = box with it inside, and its tile), 8 chestplates on /ps
				check(GroupView.lastMatches >= 10, "search 'iron' frames matches in the live screen and tiles; got " + GroupView.lastMatches);
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-search.png", mc.getMainRenderTarget(), m -> {
				});
				mc.screen.setFocused(GroupView.searchBox);
				boolean passed = GroupView.keyPressed(mc.screen, com.mojang.blaze3d.platform.InputConstants.KEY_E, 0, 0);
				check(!passed && mc.screen instanceof InventoryScreen, "E while typing doesn't reach the screen");
				mc.screen.setFocused(null);
				GroupView.focusMode = true;
				step = 21;
				wait = 5;
			}
			case 21 -> {
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-focus.png", mc.getMainRenderTarget(), m -> {
				});
				GroupView.searchBox.setValue("zzqq");
				step = 22;
				wait = 3;
			}
			case 22 -> {
				check(GroupView.lastMatches == 0, "search 'zzqq' finds nothing; got " + GroupView.lastMatches);
				GroupView.searchBox.setValue("");
				GroupView.focusMode = false;
				step = 3;
				wait = 3;
			}
			case 3 -> {
				AbstractContainerScreen<?> cs = (AbstractContainerScreen<?>) mc.screen;
				CakeSnapshot.startPick();
				int before = CakeSnapshot.pickGroup.members.size();
				GroupView.pick(cs, slotFor(cs, 12));
				check(CakeSnapshot.pickGroup.members.size() == before, "pick refuses the locked box");
				GroupView.pick(cs, slotFor(cs, 10));
				check(CakeSnapshot.pickGroup.members.size() == before, "second Potions box: already in the group (by name)");
				GroupView.pick(cs, slotFor(cs, 14));
				check(CakeSnapshot.pickGroup.members.size() == before + 1, "pick adds the green box");
				step = 4;
				wait = 5;
			}
			case 4 -> {
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-pick.png", mc.getMainRenderTarget(), m -> {
				});
				CakeSnapshot.finishPick(false);
				check(!CakeSnapshot.pickMode, "pick mode cancelled");
				Group g = CakeSnapshot.groups.groups.get(CakeSnapshot.groups.groups.size() - 1);
				check(g.members.size() == 6, "cancel kept the group as it was");
				// a command switch that gets no screen back (single player has no /ps): ends with a message
				GroupView.Tile ps = null;
				for (GroupView.Tile t : GroupView.tiles(mc, mc.screen, g)) {
					if (t.target() != null && t.target().kind() == Member.Kind.COMMAND) {
						ps = t;
					}
				}
				check(ps != null, "a /ps tile exists");
				if (ps != null) {
					GroupView.switchTo(ps);
					check(CakeSnapshot.NAV.active(), "switch to /ps started");
				}
				step = 5;
				wait = 90;
			}
			case 5 -> {
				check(!CakeSnapshot.NAV.active(), "switch ended after no screen came");
				check(CakeSnapshot.message != null && CakeSnapshot.message.getContents().toString().contains("no_open"),
						"message says nothing opened");
				mc.setScreen(new GroupsScreen(null));
				step = 6;
				wait = 10;
			}
			case 6 -> {
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-groups.png", mc.getMainRenderTarget(), m -> {
				});
				mc.setScreen(new MembersScreen(mc.screen, CakeSnapshot.groups.groups.get(CakeSnapshot.groups.groups.size() - 1)));
				step = 7;
				wait = 10;
			}
			case 7 -> {
				Screenshot.grab(mc.gameDirectory, "cakesnapshot-selftest-members.png", mc.getMainRenderTarget(), m -> {
				});
				step = 8;
				wait = 5;
			}
			default -> finish(mc);
		}
	}

	private static Slot slotFor(AbstractContainerScreen<?> cs, int invIndex) {
		int idx = io.github.harrythecake.cakesnapshot.Items.menuSlotOf(cs.getMenu(), Minecraft.getInstance().player.getInventory(), invIndex);
		return cs.getMenu().slots.get(idx);
	}

	private static void giveItems(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		var uuid = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
			if (sp == null) {
				return;
			}
			var inv = sp.getInventory();
			inv.setItem(9, box(Items.RED_SHULKER_BOX, "Potions", null, new ItemStack(Items.POTION, 1), new ItemStack(Items.DIAMOND, 5)));
			inv.setItem(10, box(Items.BLUE_SHULKER_BOX, "Potions", null, new ItemStack(Items.APPLE, 12)));
			inv.setItem(11, box(Items.SHULKER_BOX, null, null, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 3)));
			inv.setItem(12, box(Items.PURPLE_SHULKER_BOX, "C.H.A.R.M. 2000", "CharmLockBox"));
			ItemStack remnant = new ItemStack(Items.PAPER);
			remnant.setHoverName(Component.literal("Remnant of the Rose"));
			inv.setItem(13, remnant);
			inv.setItem(14, box(Items.GREEN_SHULKER_BOX, null, null, new ItemStack(Items.BREAD, 8)));
		});
	}

	private static ItemStack box(net.minecraft.world.item.Item item, String name, String lock, ItemStack... contents) {
		ItemStack box = new ItemStack(item);
		ItemStack filled = io.github.harrythecake.cakesnapshot.Items.withContents(box, List.of(contents));
		if (lock != null) {
			CompoundTag tag = net.minecraft.world.item.BlockItem.getBlockEntityData(filled);
			tag = tag == null ? new CompoundTag() : tag.copy();
			tag.putString("Lock", lock);
			net.minecraft.world.item.BlockItem.setBlockEntityData(filled, net.minecraft.world.level.block.entity.BlockEntityType.SHULKER_BOX, tag);
		}
		if (name != null) {
			filled.setHoverName(Component.literal(name));
		}
		return filled;
	}

	private static void fakeSnapshots() {
		List<String> ps = new ArrayList<>();
		for (int i = 0; i < 54; i++) {
			ps.add(i % 7 == 0 ? io.github.harrythecake.cakesnapshot.Items.snbt(new ItemStack(Items.IRON_CHESTPLATE)) : "");
		}
		CakeSnapshot.snapshots.put("cmd:ps", new Snapshots.Snapshot(Component.Serializer.toJson(Component.literal("Player Stats Calculator")), 6, ps,
				System.currentTimeMillis() - 180_000));
		List<String> ec = new ArrayList<>();
		for (int i = 0; i < 27; i++) {
			ec.add("");
		}
		ec.set(0, io.github.harrythecake.cakesnapshot.Items.snbt(new ItemStack(Items.ENDER_PEARL, 16)));
		ec.set(4, io.github.harrythecake.cakesnapshot.Items.snbt(box(Items.LIME_SHULKER_BOX, null, null, new ItemStack(Items.EMERALD, 30))));
		CakeSnapshot.snapshots.put(Snapshots.ENDER_CHEST, new Snapshots.Snapshot(Component.Serializer.toJson(Component.translatable("container.enderchest")), 3, ec,
				System.currentTimeMillis() - 3_700_000));
	}

	private static void finish(Minecraft mc) {
		step = -1;
		CakeSnapshot.groups.groups.removeIf(g -> GROUP.equals(g.name));
		CakeSnapshot.saveGroups();
		CakeSnapshot.clearSnapshots();
		var server = mc.getSingleplayerServer();
		var uuid = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
			if (sp != null) {
				for (int i = 9; i <= 14; i++) {
					sp.getInventory().setItem(i, ItemStack.EMPTY);
				}
			}
		});
		mc.setScreen(null);
		CakeSnapshot.LOG.info("cakesnapshot self-test done: {}{}", failures.isEmpty() ? "PASS" : "FAIL ", failures.isEmpty() ? "" : failures);
	}

	private static void check(boolean ok, String what) {
		CakeSnapshot.LOG.info("cakesnapshot self-test: {} {}", ok ? "ok  " : "FAIL", what);
		if (!ok) {
			failures.add(what);
		}
	}
}
