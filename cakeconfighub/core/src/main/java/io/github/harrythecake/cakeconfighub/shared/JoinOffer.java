package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.CommandHelp;

import java.time.Instant;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * The join offer (author, 2026-12-08; glossary "Join offer"): a local chat line on the first world/server join of a
 * game start, offering a shared-settings profile to an instance that has never joined one while the shared folder
 * holds profiles. Its buttons run client commands ({@code /cakeconfighub use "<favorite>"}, {@code shared},
 * {@code offer off}); nothing goes to the server and nothing happens without a press (ADR 0012). This class is the
 * loader-free part: whether it shows, which profile is the favorite, and the commands' text.
 *
 * <p>It shows only when all hold: this instance has never joined a profile ({@link InstanceState#joinedAs} empty and
 * shared settings off), the instance's storage lists at least one profile, the offer isn't turned off here
 * ({@link InstanceState#joinOffer}), no other mod held it this start ({@link #hold}), and the client can run the
 * buttons' commands as client commands ({@link #setCommandCheck}: Fabric with Fabric API's command module).
 */
public final class JoinOffer {
	/**
	 * What the offer would do now (also {@code CakeConfighubApi.joinOffer()}): whether it would show, the profile its
	 * Use button would join (null = none, the button is left out), how many profiles the storage lists, whether the
	 * player turned it off here, whether this instance joined a profile (now or before), whether another mod held it
	 * this start, and why the storage couldn't be read (null = it could).
	 */
	public record Info(boolean wouldShow, String favorite, int profileCount, boolean offerOff, boolean instanceJoined, boolean held,
			String problem) {
	}

	private static volatile boolean held;
	private static volatile BooleanSupplier commandRegistered = () -> false;

	private JoinOffer() {
	}

	/** Holds the chat offer for this game start (another mod shows its own choice, e.g. CakeUpdater's setup screen). */
	public static void hold() {
		held = true;
	}

	public static boolean held() {
		return held;
	}

	/**
	 * The loader part tells how to see whether {@code /cakeconfighub} is a registered <b>client</b> command right now
	 * (Fabric: in Fabric API's client dispatcher). Asked each time the offer is checked: a RUN_COMMAND button whose
	 * command isn't a client command goes to the server as a command line, profile name and all, so without it the
	 * offer never shows.
	 */
	public static void setCommandCheck(BooleanSupplier registered) {
		commandRegistered = registered == null ? () -> false : registered;
	}

	/** The check {@link #setCommandCheck} set (a self-test puts it back after replacing it). */
	public static BooleanSupplier commandCheck() {
		return commandRegistered;
	}

	/** For tests: as if the command were (or weren't) registered. */
	public static void setAvailable(boolean registered) {
		setCommandCheck(() -> registered);
	}

	/** Whether {@code /cakeconfighub} is a registered client command now. */
	public static boolean available() {
		try {
			return commandRegistered.getAsBoolean();
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** For tests: a new game start. */
	static void resetForTest() {
		held = false;
		setCommandCheck(null);
	}

	/** The rule: shows only when every condition holds (see the class comment). */
	public static boolean shows(boolean available, boolean instanceJoined, int profileCount, boolean offerOff, boolean held) {
		return available && !instanceJoined && profileCount > 0 && !offerOff && !held;
	}

	/** Whether this instance has joined a profile, now or before (Turn off and Restore keep {@code joinedAs}). */
	public static boolean instanceJoined(InstanceState s) {
		return s.enabled || !s.joinedAs.isBlank();
	}

	/**
	 * The favorite profile among {@code profiles} (the storage's names): the only one when there is one; else the stored
	 * favorite (case ignored, the storage's spelling returned); else, when the stored one is gone or none was stored,
	 * the most recently changed profile ({@code lastChanged}, null = no time; ties go to the first in the list); null
	 * when no profile has a time to tell them apart.
	 */
	public static String pickFavorite(String stored, List<String> profiles, Function<String, Instant> lastChanged) {
		if (profiles.isEmpty()) {
			return null;
		}
		if (profiles.size() == 1) {
			return profiles.get(0);
		}
		if (stored != null) {
			for (String p : profiles) {
				if (p.equalsIgnoreCase(stored)) {
					return p;
				}
			}
		}
		String best = null;
		Instant bestTime = null;
		for (String p : profiles) {
			Instant t;
			try {
				t = lastChanged.apply(p);
			} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
				t = null;
			}
			if (t != null && (bestTime == null || t.isAfter(bestTime))) {
				best = p;
				bestTime = t;
			}
		}
		return best;
	}

	/**
	 * Everything the offer needs, read now: the instance's state, its storage (profiles; their last change for the
	 * fallback) and the Cake folder's device file (the stored favorite). Never throws: a storage that can't be read
	 * counts as no profiles, with the reason in {@link Info#problem}.
	 */
	public static Info info(InstanceState s, StorageSource storage, DeviceFile device) {
		boolean joined = instanceJoined(s);
		boolean off = !s.joinOffer;
		boolean isHeld = held;
		List<String> profiles;
		Storage st;
		try {
			st = storage.open();
			profiles = st.list();
		} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
			return new Info(false, null, 0, off, joined, isHeld, Limits.errorText(e));
		}
		Storage opened = st;
		String favorite = pickFavorite(device.favorite(), profiles, name -> {
			try {
				Profile p = opened.read(name);
				return p == null ? null : p.lastChanged();
			} catch (ProfileException | RuntimeException | StackOverflowError | OutOfMemoryError e) {
				return null;  // a broken profile has no time: it isn't picked, and it stays as it is
			}
		});
		if (favorite != null && useCommand(favorite) == null) {
			favorite = null;  // a name a chat click can't carry: the Use button is left out
		}
		return new Info(shows(available(), joined, profiles.size(), off, isHeld), favorite, profiles.size(), off, joined, isHeld, null);
	}

	/** Opens the instance's storage (it may throw: a storage whose mod is missing). */
	@FunctionalInterface
	public interface StorageSource {
		Storage open() throws ProfileException;
	}

	// ---- the commands behind the buttons ----

	/** {@code /cakeconfighub shared}: the Shared settings page, on the part that joins a profile. */
	public static final String CHOOSE_COMMAND = "/" + CommandHelp.ROOT + " shared";
	/** {@code /cakeconfighub offer off}: "Don't show again". */
	public static final String OFF_COMMAND = "/" + CommandHelp.ROOT + " offer off";

	/**
	 * {@code /cakeconfighub use "<profile>"}: the name Brigadier-quoted ({@link #quote}; spaces, any letters, ';' are
	 * fine), or null when a chat click couldn't carry it unchanged (Minecraft strips control characters and the section
	 * sign from click commands). Profile names come from files another PC or a cloud may have made: untrusted text.
	 */
	public static String useCommand(String profile) {
		return command("use", profile);
	}

	/**
	 * {@code /cakeconfighub <sub> "<profile>"} (e.g. {@code put}, {@code favorite}, {@code profile delete}) with the
	 * name Brigadier-quoted, or null when a chat click couldn't carry the name unchanged (see {@link #useCommand}).
	 */
	public static String command(String sub, String profile) {
		if (profile == null || profile.isBlank()) {
			return null;
		}
		for (char c : profile.toCharArray()) {
			if (c == '§' || c < 0x20 || c == 0x7f) {
				return null;
			}
		}
		return "/" + CommandHelp.ROOT + " " + sub + " " + quote(profile);
	}

	/** A profile name as a Brigadier quoted string: in double quotes, with {@code \} and {@code "} escaped. */
	public static String quote(String profile) {
		StringBuilder sb = new StringBuilder("\"");
		for (char c : profile.toCharArray()) {
			if (c == '\\' || c == '"') {
				sb.append('\\');
			}
			sb.append(c);
		}
		return sb.append('"').toString();
	}

	/**
	 * The profile name typed after {@code /cakeconfighub use} (the rest of the line), surrounding spaces dropped: a
	 * Brigadier quoted string ({@code "My \"best\" profile"}) when the whole rest is exactly one, else the text as
	 * typed (unquoted names with spaces work too).
	 */
	public static String profileArgument(String typed) {
		String t = typed == null ? "" : typed.strip();
		if (t.length() >= 2 && t.charAt(0) == '"') {
			StringBuilder out = new StringBuilder();
			boolean escaped = false;
			for (int i = 1; i < t.length(); i++) {
				char c = t.charAt(i);
				if (escaped) {
					if (c != '\\' && c != '"') {
						return t;  // not a Brigadier escape: as typed
					}
					out.append(c);
					escaped = false;
				} else if (c == '\\') {
					escaped = true;
				} else if (c == '"') {
					return i == t.length() - 1 ? out.toString().strip() : t;
				} else {
					out.append(c);
				}
			}
		}
		return t;
	}

	/**
	 * Untrusted text (a profile name, a summary holding one) for chat or a screen: formatting codes ({@code §x}) and
	 * control characters removed, so a name from another PC can't restyle or fake a chat line. Show it as a literal.
	 * Same as {@link SafeText#display}.
	 */
	public static String display(String text) {
		return SafeText.display(text);
	}

	/** The storage's spelling of a typed profile name (case ignored), or null when there is none. */
	public static String findProfile(String typed, List<String> profiles) {
		for (String p : profiles) {
			if (p.equals(typed)) {
				return p;
			}
		}
		for (String p : profiles) {
			if (p.equalsIgnoreCase(typed)) {
				return p;
			}
		}
		return null;
	}
}
