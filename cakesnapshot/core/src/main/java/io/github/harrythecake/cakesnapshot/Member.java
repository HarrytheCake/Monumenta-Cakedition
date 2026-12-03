package io.github.harrythecake.cakesnapshot;

import java.util.Objects;

/**
 * One screen in a {@link Group}. Plain fields so Gson writes it as is:
 * <ul>
 * <li>{@code SHULKER}: a shulker box in the ender chest or the player's inventory ({@link #parent}), found again by
 * {@link #slot} (index in the parent: ender chest top slot, or the player inventory index 0–35) or by its custom
 * {@link #name} ({@link #findBy}); {@link #itemId} is the box's item ("minecraft:red_shulker_box") for the slot check.</li>
 * <li>{@code COMMAND}: a server screen opened by {@link #command} (without "/"), recognised by {@link #title}.</li>
 * <li>{@code INVENTORY}: the player's own inventory (armor, offhand).</li>
 * <li>{@code ENDER_CHEST}: the ender chest (reachable with a portable ender item such as Remnant of the Rose).</li>
 * </ul>
 */
public final class Member {
	public enum Kind { SHULKER, COMMAND, INVENTORY, ENDER_CHEST }

	public enum Parent { ENDER_CHEST, INVENTORY }

	public enum FindBy { SLOT, NAME }

	public Kind kind = Kind.INVENTORY;
	public Parent parent;
	public int slot = -1;
	public FindBy findBy;
	public String name;
	public String itemId;
	public String command;
	public String title;

	public static Member shulker(Parent parent, int slot, String itemId, String customName) {
		Member m = new Member();
		m.kind = Kind.SHULKER;
		m.parent = parent;
		m.slot = slot;
		m.itemId = itemId;
		m.name = customName;
		m.findBy = customName != null && !customName.isEmpty() ? FindBy.NAME : FindBy.SLOT;
		return m;
	}

	public static Member command(String command, String title) {
		Member m = new Member();
		m.kind = Kind.COMMAND;
		m.command = normaliseCommand(command);
		m.title = title;
		return m;
	}

	public static Member of(Kind kind) {
		Member m = new Member();
		m.kind = kind;
		return m;
	}

	/** "/ps " → "ps": commands are stored and sent without the slash. */
	public static String normaliseCommand(String command) {
		String c = command == null ? "" : command.trim();
		while (c.startsWith("/")) {
			c = c.substring(1);
		}
		return c;
	}

	/** The key its snapshot is stored under, or null when it has no stored snapshot of its own (shulkers, inventory). */
	public String snapshotKey() {
		return switch (kind) {
			case COMMAND -> "cmd:" + normaliseCommand(command).toLowerCase(java.util.Locale.ROOT);
			case ENDER_CHEST -> Snapshots.ENDER_CHEST;
			default -> null;
		};
	}

	/** Whether this member is the same screen/box as {@code o} (used to refuse picking one twice). */
	public boolean sameAs(Member o) {
		if (o == null || kind != o.kind) {
			return false;
		}
		return switch (kind) {
			case SHULKER -> parent == o.parent && (findBy == FindBy.NAME && o.findBy == FindBy.NAME
					? Objects.equals(name, o.name) : slot == o.slot && findBy == o.findBy);
			case COMMAND -> Objects.equals(snapshotKey(), o.snapshotKey());
			default -> true;
		};
	}
}
