package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shulker boxes in a parent (ender chest or inventory): finding a member's boxes again, and the boxes CakeSnapshot never clicks. */
public final class Boxes {
	/**
	 * One shulker box item seen in a parent: its slot there, item id, custom name (null when it has none), plain
	 * display name, and its container lock string ("" when none).
	 */
	public record Box(int slot, String itemId, String customName, String displayName, String lock) {
	}

	/** What finding a member gave: the boxes (slot order) and whether a slot member found something else in its slot. */
	public record Found(List<Box> boxes, boolean moved) {
	}

	private Boxes() {
	}

	public static Found find(Member m, List<Box> inParent) {
		List<Box> out = new ArrayList<>();
		if (m.findBy == Member.FindBy.NAME && m.name != null && !m.name.isEmpty()) {
			for (Box b : inParent) {
				if (m.name.equals(b.customName())) {
					out.add(b);
				}
			}
			out.sort((a, b) -> Integer.compare(a.slot(), b.slot()));
			return new Found(out, false);
		}
		for (Box b : inParent) {
			if (b.slot() == m.slot) {
				if (m.itemId == null || m.itemId.equals(b.itemId())) {
					out.add(b);
					return new Found(out, false);
				}
				return new Found(out, true);
			}
		}
		return new Found(out, true);
	}

	/**
	 * Boxes Monumenta treats as restricted (a right click swaps gear, is refused, or does something else), mirroring
	 * its {@code ShulkerShortcutListener.isRestrictedShulker}: any container lock (Lockbox "AdminEquipmentTool",
	 * C.H.A.R.M. 2000 "CharmLockBox", Omnilockbox "PortalEpicBox", …), "Carrier of …" boxes, and an "Ender Chest
	 * Expansion" anywhere but inside the ender chest. Names are checked on the plain display name.
	 */
	public static boolean neverClick(Box b, boolean inEnderChest) {
		if (b.lock() != null && !b.lock().isEmpty()) {
			return true;
		}
		String n = b.displayName() == null ? "" : b.displayName().toLowerCase(Locale.ROOT);
		if (n.startsWith("carrier of ")) {
			return true;
		}
		if (n.contains("lockbox") || n.contains("c.h.a.r.m.") || n.contains("omnilockbox") || n.contains("lootbox")) {
			return true;
		}
		return n.contains("ender chest expansion") && !inEnderChest;
	}

	/** Whether an item's plain name is one of the portable ender chest items (settings.enderChestItems). */
	public static boolean isEnderChestItem(String displayName, List<String> names) {
		if (displayName == null) {
			return false;
		}
		String n = displayName.toLowerCase(Locale.ROOT);
		for (String s : names) {
			if (s != null && !s.isBlank() && n.contains(s.toLowerCase(Locale.ROOT).trim())) {
				return true;
			}
		}
		return false;
	}
}
