package io.github.harrythecake.cakeconfighub.shared;

import java.util.List;
import java.util.function.Predicate;

/**
 * Export and import (Q15 d): a profile as one file to give another player, without device-only settings (the
 * device parts, and shared entries marked or known as device-only), hand marks, or the instance labels ({@code by}).
 * Pins live per instance and never were in a profile. Importing makes a new profile; it never merges into one.
 */
public final class ProfileTransfer {
	private ProfileTransfer() {
	}

	/** The export's text. {@code deviceByDefault}: whether a setting id is device-only by default (from the maps). */
	public static String export(Profile p, Predicate<String> deviceByDefault) {
		Profile out = p.copy();
		out.device.clear();
		out.unreadable.keySet().removeIf(k -> !k.equals("settings"));
		out.settings.keySet().removeIf(id -> p.isDeviceOnly(id, deviceByDefault.test(id)));
		out.deviceOnly.clear();
		out.settings.replaceAll((id, e) -> new Profile.Entry(e.value(), e.changed(), null));
		return out.text();
	}

	/** Reads an exported (or any) profile file as a new profile: no device parts or hand marks come along. */
	public static Profile importText(String text, String fileName) throws ProfileException {
		Profile p = Profile.read(text, fileName);
		p.device.clear();
		p.unreadable.keySet().removeIf(k -> !k.equals("settings"));
		p.deviceOnly.clear();
		return p;
	}

	/** {@code wanted}, or "wanted (2)", "wanted (3)", … whichever no profile has (case ignored). */
	public static String freeName(String wanted, List<String> taken) {
		String base = wanted == null || Storage.nameProblem(wanted) != null ? "Imported" : wanted;
		String name = base;
		for (int i = 2; contains(taken, name); i++) {
			name = base + " (" + i + ")";
		}
		return name;
	}

	private static boolean contains(List<String> names, String name) {
		return names.stream().anyMatch(n -> n.equalsIgnoreCase(name));
	}
}
