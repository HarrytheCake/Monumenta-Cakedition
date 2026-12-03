package io.github.harrythecake.cakesnapshot;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Runs one switch (a {@link Planner.Plan}) a step per tick. This is the only place CakeSnapshot sends anything to
 * the server, and only because the player pressed something (ADR 0012): closing a screen, a command, and plain right
 * clicks with an empty cursor on a shulker box or the portable ender item, checked again right before each click.
 * It never moves items. Clicks wait out the lockout after a screen it opened; a screen that doesn't come within
 * 3 seconds ends the switch with a message.
 */
final class Navigator {
	private static final int WAIT_TICKS = 60;

	private List<Planner.Step> steps = List.of();
	private int pos;
	private int stepStart;
	private int lastOpenTick = -1000;
	private int waitFromContainer = -1;
	private CakeSnapshot.BoxRef targetBox;
	private boolean active;

	boolean active() {
		return active;
	}

	void cancel() {
		active = false;
		steps = List.of();
	}

	void start(Planner.Plan plan, CakeSnapshot.BoxRef box) {
		steps = plan.steps();
		pos = 0;
		stepStart = CakeSnapshot.ticks;
		targetBox = box;
		active = !steps.isEmpty();
	}

	private void next() {
		pos++;
		stepStart = CakeSnapshot.ticks;
		if (pos >= steps.size()) {
			active = false;
			CakeSnapshot.liveBox = targetBox;
		}
	}

	private void fail(String key) {
		active = false;
		CakeSnapshot.say(Component.translatable(key));
		CakeSnapshot.LOG.info("Switch stopped at step {} ({}): {}", pos, steps.get(Math.min(pos, steps.size() - 1)), key);
	}

	void tick(Minecraft mc) {
		if (!active) {
			return;
		}
		if (mc.player == null || mc.gameMode == null) {
			active = false;
			return;
		}
		Planner.Step st = steps.get(pos);
		int now = CakeSnapshot.ticks;
		switch (st.op()) {
			case CLOSE -> {
				if (mc.screen instanceof AbstractContainerScreen<?> cs && !(cs instanceof InventoryScreen)) {
					if (!cs.getMenu().getCarried().isEmpty()) {
						fail("cakesnapshot.msg.cursor");
						return;
					}
					mc.player.closeContainer();
				}
				next();
			}
			case OPEN_INVENTORY -> {
				mc.setScreen(new InventoryScreen(mc.player));
				next();
			}
			case COMMAND -> {
				waitFromContainer = mc.screen instanceof AbstractContainerScreen<?> cs ? cs.getMenu().containerId : -1;
				CakeSnapshot.noteCommand(st.text());
				mc.player.connection.sendCommand(st.text());
				next();
			}
			case CLICK_INVENTORY, CLICK_TOP -> {
				if (!(mc.screen instanceof AbstractContainerScreen<?> cs)) {
					fail("cakesnapshot.msg.no_screen");
					return;
				}
				if (now - lastOpenTick < CakeSnapshot.settings.lockoutTicks) {
					return; // Monumenta refuses opens right after one: wait, never send to bounce
				}
				AbstractContainerMenu menu = cs.getMenu();
				if (!menu.getCarried().isEmpty()) {
					fail("cakesnapshot.msg.cursor");
					return;
				}
				Inventory inv = mc.player.getInventory();
				int slotIndex;
				if (st.op() == Planner.Op.CLICK_INVENTORY) {
					slotIndex = Items.menuSlotOf(menu, inv, st.arg());
				} else {
					List<Slot> top = Items.topSlots(menu, inv);
					slotIndex = st.arg() >= 0 && st.arg() < top.size() ? top.get(st.arg()).index : -1;
				}
				if (slotIndex < 0) {
					fail("cakesnapshot.msg.moved");
					return;
				}
				ItemStack there = menu.slots.get(slotIndex).getItem();
				boolean enderItem = st.op() == Planner.Op.CLICK_INVENTORY && !there.isEmpty()
						&& Boxes.isEnderChestItem(there.getHoverName().getString(), CakeSnapshot.settings.enderChestItems);
				boolean okBox = Items.isShulker(there) && !Boxes.neverClick(Items.box(st.arg(), there), CakeSnapshot.isEnderChest(cs));
				if (!(enderItem || okBox)) {
					fail(Items.isShulker(there) ? "cakesnapshot.msg.never_click" : "cakesnapshot.msg.moved");
					return;
				}
				waitFromContainer = menu.containerId;
				mc.gameMode.handleInventoryMouseClick(menu.containerId, slotIndex, 1, ClickType.PICKUP, mc.player);
				next();
			}
			case WAIT_SCREEN -> {
				if (mc.screen instanceof AbstractContainerScreen<?> cs && !(cs instanceof InventoryScreen)
						&& cs.getMenu().containerId != waitFromContainer) {
					lastOpenTick = now;
					next();
				} else if (now - stepStart > WAIT_TICKS) {
					fail("cakesnapshot.msg.no_open");
				}
			}
			default -> next();
		}
	}
}
