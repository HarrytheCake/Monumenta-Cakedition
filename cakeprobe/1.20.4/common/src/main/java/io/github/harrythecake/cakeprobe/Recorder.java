package io.github.harrythecake.cakeprobe;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Recording mode's hooks (packet handlers and chat), client thread only. Each one returns at once while recording is
 * off, so the game pays nothing then; only the container memory for {@code item container} is kept (a copy of the
 * container's stacks when its contents arrive).
 */
public final class Recorder {
	private Recorder() {
	}

	public static void onContainerContent(int containerId, List<ItemStack> items) {
		Minecraft mc = Minecraft.getInstance();
		CakeProbe.rememberContainer(mc, containerId, items);
		if (!CakeProbe.recording()) {
			return;
		}
		ProbeConfig c = CakeProbe.config();
		CakeProbe.Where where = new CakeProbe.Where(CakeProbe.lastContainerTitle(), null, null);
		for (int i = 0; i < items.size() && CakeProbe.recording(); i++) {
			Source source = CakeProbe.playerSlot(mc, containerId, i) ? Source.INVENTORY : Source.CONTAINER;
			if (c.records(source)) {
				CakeProbe.capture(mc, items.get(i), source, source == Source.CONTAINER ? where : CakeProbe.Where.NONE);
			}
		}
	}

	public static void onContainerSlot(int containerId, int slot, ItemStack stack) {
		CakeProbe.rememberSlot(containerId, slot, stack);
		if (!CakeProbe.recording()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		// -2 = a player inventory slot; -1 = the stack on the cursor (the player's own)
		Source source = containerId < 0 || CakeProbe.playerSlot(mc, containerId, slot) ? Source.INVENTORY : Source.CONTAINER;
		if (CakeProbe.config().records(source)) {
			CakeProbe.capture(mc, stack, source, source == Source.CONTAINER
					? new CakeProbe.Where(CakeProbe.lastContainerTitle(), null, null) : CakeProbe.Where.NONE);
		}
	}

	public static void onEntityData(int entityId, List<SynchedEntityData.DataValue<?>> values) {
		if (!CakeProbe.recording()) {
			return;
		}
		boolean hasItem = false;
		for (SynchedEntityData.DataValue<?> v : values) {
			if (v.value() instanceof ItemStack) {
				hasItem = true;
				break;
			}
		}
		Minecraft mc = Minecraft.getInstance();
		if (!hasItem || mc.level == null) {
			return;
		}
		Entity e = mc.level.getEntity(entityId);
		if (e instanceof ItemEntity item && CakeProbe.config().records(Source.GROUND)) {
			CakeProbe.capture(mc, item.getItem(), Source.GROUND, new CakeProbe.Where(null, type(e), null));
		} else if (e instanceof ItemFrame frame && CakeProbe.config().records(Source.FRAME)) {
			CakeProbe.capture(mc, frame.getItem(), Source.FRAME, new CakeProbe.Where(null, type(e), null));
		}
	}

	public static void onEquipment(int entityId, List<Pair<EquipmentSlot, ItemStack>> slots) {
		if (!CakeProbe.recording() || !CakeProbe.config().records(Source.EQUIPMENT)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Entity e = mc.level == null ? null : mc.level.getEntity(entityId);
		String type = e == null ? null : type(e);
		for (Pair<EquipmentSlot, ItemStack> p : slots) {
			CakeProbe.capture(mc, p.getSecond(), Source.EQUIPMENT, new CakeProbe.Where(null, type, p.getFirst().getName()));
		}
	}

	/** Item links in a chat or system message: every show_item hover in it. */
	public static void onChat(Component message) {
		if (!CakeProbe.recording() || !CakeProbe.config().records(Source.CHAT) || message == null) {
			return;
		}
		Map<HoverEvent.ItemStackInfo, Boolean> seen = new IdentityHashMap<>();
		List<ItemStack> stacks = new ArrayList<>();
		message.visit((Style style, String text) -> {
			HoverEvent h = style.getHoverEvent();
			HoverEvent.ItemStackInfo info = h == null ? null : h.getValue(HoverEvent.Action.SHOW_ITEM);
			if (info != null && seen.put(info, Boolean.TRUE) == null) {
				stacks.add(info.getItemStack());
			}
			return Optional.empty();
		}, Style.EMPTY);
		Minecraft mc = Minecraft.getInstance();
		for (ItemStack s : stacks) {
			CakeProbe.capture(mc, s, Source.CHAT, CakeProbe.Where.NONE);
		}
	}

	private static String type(Entity e) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
	}
}
