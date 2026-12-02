package io.github.harrythecake.cakeconfighub.shared;

import java.util.List;
import java.util.function.Consumer;

/**
 * Where profiles are read and written (glossary "Storage", Q15): the shared folder now ({@link FolderStorage}),
 * CakeCloud later through CakeConfighub's API. Every write takes the profile's lock, reads it again and changes that
 * fresh copy, so several games at once never lose each other's settings.
 */
public interface Storage {
	/** For the page and the log: where the profiles are (a folder, later a cloud account's name). */
	String describe();

	/** Every profile's name, sorted. */
	List<String> list() throws ProfileException;

	/** The profile, or null when there is none of that name. */
	Profile read(String name) throws ProfileException;

	/**
	 * Locks the profile, reads it again, lets {@code change} change that copy and writes it back in one step; returns
	 * what was written. Throws when the profile doesn't exist, can't be read or stays locked by another game.
	 */
	Profile update(String name, Consumer<Profile> change) throws ProfileException;

	/** Writes a new profile; throws when one of that name (case ignored) exists. */
	void create(Profile profile) throws ProfileException;

	/** Renames a profile (its name inside too); throws when the new name is taken or not allowed. */
	void rename(String from, String to) throws ProfileException;

	/** Deletes a profile. */
	void delete(String name) throws ProfileException;

	/** This device's id: random, made once per PC (glossary "Device-only"). */
	String deviceId() throws ProfileException;

	/** Why a profile name can't be used (empty, too long, characters a file name can't hold), or null when it's fine. */
	static String nameProblem(String name) {
		if (name == null || name.isBlank()) {
			return "empty";
		}
		if (name.length() > 64) {
			return "longer than 64 characters";
		}
		if (!name.equals(name.strip()) || name.endsWith(".")) {
			return "starts or ends with a space or ends with a dot";
		}
		for (char c : name.toCharArray()) {
			if (c < 0x20 || "<>:\"/\\|?*".indexOf(c) >= 0) {
				return "has a character a file name can't hold (< > : \" / \\ | ? *)";
			}
		}
		String stem = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
		if (stem.toUpperCase(java.util.Locale.ROOT).matches("CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]")) {
			return "is a name Windows keeps for itself";
		}
		return null;
	}
}
