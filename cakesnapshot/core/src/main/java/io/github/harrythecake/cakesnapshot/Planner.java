package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * The steps of one switch (one press, ADR 0012): from the live screen to a target member. Screen changes may chain
 * (close, open the inventory, the portable ender item, then the box in the ender chest); every click is a plain
 * right click with an empty cursor on a box or the ender item, never a move of items.
 */
public final class Planner {
	/** What is live now. OTHER = a container CakeSnapshot doesn't know (a command screen counts as COMMAND). */
	public enum Live { NONE, INVENTORY, ENDER_CHEST, SHULKER, COMMAND, OTHER }

	public enum Op {
		/** close the live container screen (what Esc sends) */
		CLOSE,
		/** open the inventory screen (client only) */
		OPEN_INVENTORY,
		/** right click the player-inventory slot {@code arg} (0–35) in the live screen */
		CLICK_INVENTORY,
		/** right click the live container's own slot {@code arg} */
		CLICK_TOP,
		/** send the command {@code text} */
		COMMAND,
		/** wait until the server opens a new screen */
		WAIT_SCREEN
	}

	public record Step(Op op, int arg, String text) {
		static Step of(Op op) {
			return new Step(op, -1, null);
		}

		static Step of(Op op, int arg) {
			return new Step(op, arg, null);
		}
	}

	/** Steps to run, or the lang key of why the target can't be reached from here (steps empty, {@link #alreadyLive} false). */
	public record Plan(List<Step> steps, String unreachable, boolean alreadyLive) {
		static Plan of(List<Step> steps) {
			return new Plan(steps, null, false);
		}

		static Plan no(String why) {
			return new Plan(List.of(), why, false);
		}

		static Plan live() {
			return new Plan(List.of(), null, true);
		}
	}

	/** A switch target: a member kind, for shulkers the parent and slot of the one box, for commands the command. */
	public record Target(Member.Kind kind, Member.Parent parent, int slot, String command) {
	}

	private Planner() {
	}

	/**
	 * @param live        what is live now
	 * @param target      where to go
	 * @param enderItem   player-inventory index (0–35) of a portable ender item, or -1
	 */
	public static Plan plan(Live live, Target target, int enderItem) {
		List<Step> s = new ArrayList<>();
		switch (target.kind()) {
			case INVENTORY -> {
				if (live == Live.INVENTORY) {
					return Plan.live();
				}
				toInventory(live, s);
				return Plan.of(s);
			}
			case COMMAND -> {
				if (live != Live.NONE && live != Live.INVENTORY) {
					s.add(Step.of(Op.CLOSE));
				}
				s.add(new Step(Op.COMMAND, -1, target.command()));
				s.add(Step.of(Op.WAIT_SCREEN));
				return Plan.of(s);
			}
			case ENDER_CHEST -> {
				if (live == Live.ENDER_CHEST) {
					return Plan.live();
				}
				if (enderItem < 0) {
					return Plan.no("cakesnapshot.unreachable.ender_chest");
				}
				toInventory(live, s);
				s.add(Step.of(Op.CLICK_INVENTORY, enderItem));
				s.add(Step.of(Op.WAIT_SCREEN));
				return Plan.of(s);
			}
			case SHULKER -> {
				if (target.parent() == Member.Parent.INVENTORY) {
					// a box in the bottom (player) part may be clicked from the inventory, the ender chest or another
					// box; command screens use clicks on the inventory for themselves (/ps compares the clicked item)
					if (live == Live.NONE || live == Live.COMMAND || live == Live.OTHER) {
						toInventory(live, s);
					}
					s.add(Step.of(Op.CLICK_INVENTORY, target.slot()));
					s.add(Step.of(Op.WAIT_SCREEN));
					return Plan.of(s);
				}
				if (live != Live.ENDER_CHEST) {
					if (enderItem < 0) {
						return Plan.no("cakesnapshot.unreachable.box_in_ender_chest");
					}
					toInventory(live, s);
					s.add(Step.of(Op.CLICK_INVENTORY, enderItem));
					s.add(Step.of(Op.WAIT_SCREEN));
				}
				s.add(Step.of(Op.CLICK_TOP, target.slot()));
				s.add(Step.of(Op.WAIT_SCREEN));
				return Plan.of(s);
			}
			default -> {
				return Plan.no("cakesnapshot.unreachable.unknown");
			}
		}
	}

	private static void toInventory(Live live, List<Step> s) {
		if (live == Live.INVENTORY) {
			return;
		}
		if (live != Live.NONE) {
			s.add(Step.of(Op.CLOSE));
		}
		s.add(Step.of(Op.OPEN_INVENTORY));
	}

	/** Number of clicks a plan sends (for the log and tests): every click is a navigation click, never an item move. */
	public static int clicks(Plan p) {
		return (int) p.steps().stream().filter(st -> st.op() == Op.CLICK_INVENTORY || st.op() == Op.CLICK_TOP).count();
	}
}
