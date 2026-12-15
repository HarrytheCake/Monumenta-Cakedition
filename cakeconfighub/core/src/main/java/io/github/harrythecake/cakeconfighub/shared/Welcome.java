package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.CommandHelp;

import java.util.List;

/**
 * The welcome offer (first-profile import M8, author 2026-12-16): on a PC where CakeConfighub has no profiles yet, a
 * local chat line on the first world/server join of a game start offers to set shared settings up: find the settings
 * of another instance (the import), make a profile from this instance's settings, or (signed in to a cloud only) get
 * a profile from CakeCloud. Nothing is searched or written until the player presses one of them (ADR 0012). This class
 * is the loader-free part: whether it shows, and the commands behind its buttons.
 *
 * <p>It shows only when all hold: this instance's storage lists no profile (and can be read), this instance has never
 * joined one, this PC's welcome isn't {@link #DONE} or {@link #OFF} ({@link DeviceFile#welcome}, per PC: every instance
 * here shares it), the player didn't press "Set up later" this start ({@link #later}), no other mod held the join
 * offer this start ({@link JoinOffer#hold}: one hold for both lines), and the buttons' commands are client commands
 * ({@link JoinOffer#available}). Profiles and the welcome exclude each other with the join offer: that one needs a
 * profile, this one needs none. Once a profile exists here the welcome is marked done ({@link #shouldMarkDone}), so
 * deleting the last profile later doesn't bring it back.
 */
public final class Welcome {
	/** The field in {@code device.json5}. */
	public static final String FIELD = "welcome";
	/** A profile existed or was made on this PC: the welcome has done its job. */
	public static final String DONE = "done";
	/** The player pressed "Don't show again". */
	public static final String OFF = "off";

	/** {@code /cakeconfighub welcome}: the Welcome screen. */
	public static final String OPEN_COMMAND = "/" + CommandHelp.ROOT + " welcome";
	/** {@code /cakeconfighub welcome off}: "Don't show again" (this PC). */
	public static final String OFF_COMMAND = "/" + CommandHelp.ROOT + " welcome off";

	/**
	 * What the welcome would do now (also {@code CakeConfighubApi.welcomeOffer()}): whether it would show, how many
	 * profiles the storage lists, this PC's stored state ({@link #DONE}, {@link #OFF}, null), whether this instance
	 * joined a profile <b>that its storage still lists</b> (a copied instance or a moved shared folder can name one that
	 * isn't there: that counts as not joined, so the welcome still shows and isn't marked done), whether it was held or
	 * put off this start, and why the storage couldn't be read (null = it could).
	 */
	public record Info(boolean wouldShow, int profileCount, String state, boolean instanceJoined, boolean held, boolean later,
			String problem) {
	}

	private static volatile boolean later;

	private Welcome() {
	}

	/** "Set up later": not again this game start (it shows at the next one while its conditions hold). */
	public static void later() {
		later = true;
	}

	public static boolean isLater() {
		return later;
	}

	/** For tests: a new game start. */
	static void resetForTest() {
		later = false;
	}

	/** The rule (see the class comment). */
	public static boolean shows(boolean available, boolean instanceJoined, int profileCount, String state, boolean held, boolean later,
			boolean readable) {
		return available && readable && !instanceJoined && profileCount == 0 && state == null && !held && !later;
	}

	/** Whether to write {@link #DONE} now: profiles exist (or this instance joined one) and nothing is stored yet. */
	public static boolean shouldMarkDone(Info info) {
		return info.state() == null && info.problem() == null && (info.profileCount() > 0 || info.instanceJoined());
	}

	/**
	 * Everything the welcome needs, read now: the instance's state, its storage's profile names and this PC's device
	 * file. Never throws: a storage that can't be read means it doesn't show (the problem is in {@link Info#problem}).
	 */
	public static Info info(InstanceState s, JoinOffer.StorageSource storage, DeviceFile device) {
		String state = device.welcome();
		boolean held = JoinOffer.held();
		boolean isLater = later;
		List<String> names;
		try {
			names = storage.open().list();
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			return new Info(false, 0, state, JoinOffer.instanceJoined(s), held, isLater, Limits.errorText(e));
		}
		boolean joined = joinedHere(s, names);
		int count = names.size();
		return new Info(shows(JoinOffer.available(), joined, count, state, held, isLater, true), count, state, joined, held, isLater, null);
	}

	/**
	 * Whether this instance joined a profile that {@code names} (its storage's list) still has, case ignored. A joined
	 * state naming a missing profile (the instance was copied from another PC or from another shared folder) doesn't
	 * count: the player has nothing to share with here yet.
	 */
	static boolean joinedHere(InstanceState s, List<String> names) {
		if (!JoinOffer.instanceJoined(s) || s.profile == null || s.profile.isBlank()) {
			return false;
		}
		for (String n : names) {
			if (n.equalsIgnoreCase(s.profile)) {
				return true;
			}
		}
		return false;
	}
}
