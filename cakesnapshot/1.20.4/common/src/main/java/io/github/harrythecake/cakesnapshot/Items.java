package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Item helpers: shulker boxes and their contents (vanilla BlockEntityTag.Items, which Monumenta sends), SNBT for snapshots. */
final class Items {
	private static final Map<Snapshots.Snapshot, ItemStack[]> PARSED = new WeakHashMap<>();

	private Items() {
	}

	static boolean isShulker(ItemStack s) {
		return !s.isEmpty() && s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
	}

	static Boxes.Box box(int slot, ItemStack s) {
		CompoundTag tag = BlockItem.getBlockEntityData(s);
		String lock = tag != null ? tag.getString("Lock") : "";
		return new Boxes.Box(slot, BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),
				s.hasCustomHoverName() ? s.getHoverName().getString() : null, s.getHoverName().getString(), lock);
	}

	/** The 27 slots of a shulker box item. */
	static ItemStack[] contents(ItemStack box) {
		NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
		CompoundTag tag = BlockItem.getBlockEntityData(box);
		if (tag != null && tag.contains("Items", 9)) {
			ContainerHelper.loadAllItems(tag, items);
		}
		return items.toArray(new ItemStack[0]);
	}

	/** A copy of {@code box} holding {@code items} (when CakeSnapshot saw the box open and changed). */
	static ItemStack withContents(ItemStack box, List<ItemStack> items) {
		ItemStack copy = box.copy();
		CompoundTag tag = BlockItem.getBlockEntityData(copy);
		tag = tag == null ? new CompoundTag() : tag.copy();
		NonNullList<ItemStack> list = NonNullList.withSize(27, ItemStack.EMPTY);
		for (int i = 0; i < Math.min(27, items.size()); i++) {
			list.set(i, items.get(i));
		}
		ContainerHelper.saveAllItems(tag, list, true);
		BlockItem.setBlockEntityData(copy, BlockEntityType.SHULKER_BOX, tag);
		return copy;
	}

	static String snbt(ItemStack s) {
		return s.isEmpty() ? "" : s.save(new CompoundTag()).toString();
	}

	static ItemStack parse(String snbt) {
		if (snbt == null || snbt.isEmpty()) {
			return ItemStack.EMPTY;
		}
		try {
			return ItemStack.of(TagParser.parseTag(snbt));
		} catch (Exception e) {
			return ItemStack.EMPTY;
		}
	}

	/** A snapshot's items, parsed once per snapshot object. */
	static ItemStack[] of(Snapshots.Snapshot s) {
		return PARSED.computeIfAbsent(s, k -> k.items.stream().map(Items::parse).toArray(ItemStack[]::new));
	}

	static void forget(Snapshots.Snapshot s) {
		PARSED.remove(s);
	}

	// ---------------------------------------------------------------- search

	/** Per stack (by identity): the tag it was worked out from, then the cached value. A new tag = work it out again. */
	private record Cached<T>(CompoundTag tag, T value) {
	}

	private static final Map<ItemStack, Cached<String>> TEXT = new WeakHashMap<>();
	private static final Map<ItemStack, Cached<ItemStack[]>> CONTENTS = new WeakHashMap<>();

	/** No match / the item itself matches / a shulker box with a matching item inside. */
	enum Match { NONE, SELF, INSIDE }

	static Match match(ItemStack s, List<String> words) {
		if (s.isEmpty() || words.isEmpty()) {
			return Match.NONE;
		}
		if (Search.matches(searchText(s), words)) {
			return Match.SELF;
		}
		if (isShulker(s)) {
			for (ItemStack in : contentsCached(s)) {
				if (!in.isEmpty() && Search.matches(searchText(in), words)) {
					return Match.INSIDE;
				}
			}
		}
		return Match.NONE;
	}

	/** Name, lore lines and item id, cleaned for {@link Search}. Read from the item's NBT only (no tooltip callbacks). */
	static String searchText(ItemStack s) {
		Cached<String> c = TEXT.get(s);
		if (c != null && c.tag() == s.getTag()) {
			return c.value();
		}
		StringBuilder b = new StringBuilder(s.getHoverName().getString());
		CompoundTag display = s.getTagElement("display");
		if (display != null && display.contains("Lore", 9)) {
			ListTag lore = display.getList("Lore", 8);
			for (int i = 0; i < lore.size(); i++) {
				try {
					Component line = Component.Serializer.fromJson(lore.getString(i));
					if (line != null) {
						b.append('\n').append(line.getString());
					}
				} catch (RuntimeException e) {
					b.append('\n').append(lore.getString(i));
				}
			}
		}
		b.append('\n').append(Search.idWords(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()));
		String text = Search.clean(b.toString());
		TEXT.put(s, new Cached<>(s.getTag(), text));
		return text;
	}

	/** {@link #contents} kept while the box item and its tag stay the same (tiles are drawn every frame). */
	static ItemStack[] contentsCached(ItemStack box) {
		Cached<ItemStack[]> c = CONTENTS.get(box);
		if (c != null && c.tag() == box.getTag()) {
			return c.value();
		}
		ItemStack[] items = contents(box);
		CONTENTS.put(box, new Cached<>(box.getTag(), items));
		return items;
	}

	/** The open menu's own slots (not the player's inventory part), in order. */
	static List<Slot> topSlots(AbstractContainerMenu menu, Inventory inv) {
		List<Slot> out = new ArrayList<>();
		for (Slot s : menu.slots) {
			if (s.container != inv) {
				out.add(s);
			}
		}
		return out;
	}

	/** The menu slot index showing player-inventory index {@code invIndex} (0–35), or -1. */
	static int menuSlotOf(AbstractContainerMenu menu, Inventory inv, int invIndex) {
		for (Slot s : menu.slots) {
			if (s.container == inv && s.getContainerSlot() == invIndex) {
				return s.index;
			}
		}
		return -1;
	}
}
