package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;

/** A named, ordered set of members shown together. {@link #showOnOpen} = the trigger: show it when a member (or a shulker member's parent) opens. */
public final class Group {
	public String name = "";
	public boolean showOnOpen;
	public List<Member> members = new ArrayList<>();

	public Group() {
	}

	public Group(String name) {
		this.name = name;
	}

	/** A deep copy (pick mode edits a copy; Cancel drops it). */
	public Group copy() {
		Group g = JsonFiles.GSON.fromJson(JsonFiles.GSON.toJsonTree(this), Group.class);
		if (g.members == null) {
			g.members = new ArrayList<>();
		}
		return g;
	}

	/** Adds {@code m} unless the group already has the same member; true when added. */
	public boolean add(Member m) {
		for (Member o : members) {
			if (o.sameAs(m)) {
				return false;
			}
		}
		members.add(m);
		return true;
	}

	/** Whether this group's trigger matches a live screen of {@code kind} (for shulkers: their parent opening counts). */
	public boolean triggeredBy(Member.Kind kind) {
		if (!showOnOpen) {
			return false;
		}
		for (Member m : members) {
			if (m.kind == kind) {
				return true;
			}
			if (m.kind == Member.Kind.SHULKER && m.parent != null
					&& (m.parent == Member.Parent.ENDER_CHEST ? kind == Member.Kind.ENDER_CHEST : kind == Member.Kind.INVENTORY)) {
				return true;
			}
		}
		return false;
	}
}
