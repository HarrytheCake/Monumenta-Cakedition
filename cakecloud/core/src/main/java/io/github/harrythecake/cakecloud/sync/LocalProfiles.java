package io.github.harrythecake.cakecloud.sync;

import io.github.harrythecake.cakecloud.client.CloudException;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * This PC's CakeConfighub profiles, as {@link Sync} sees them: plain JSON maps in CakeConfighub's profile format.
 * The game's implementation is {@code confighub.ConfighubProfiles}, over CakeConfighub's own storage API (its lock,
 * its file format); CakeCloud never touches the profile files itself.
 */
public interface LocalProfiles {
	/** For the log: where the profiles are. */
	String describe();

	/** Every profile's name. */
	List<String> names() throws IOException;

	/** This PC's device id (CakeConfighub's {@code device.json5}). */
	String deviceId() throws IOException;

	/** The profile, or null when there is none (no lock: for checks and tests). */
	Map<String, Object> read(String name) throws IOException;

	/**
	 * Locks the profile, reads it again and gives that fresh copy (null = there is none yet) to {@code change}; a
	 * non-null answer is written (as a new profile when there was none), all under the lock. When {@code change} throws,
	 * nothing is written and the exception comes out of here.
	 *
	 * @throws Raced when a profile of that name appeared while a new one was being made (the caller tries again)
	 */
	void update(String name, Change change) throws IOException, CloudException;

	@FunctionalInterface
	interface Change {
		/** The profile as it should be now, or null to leave it as it is. */
		Map<String, Object> apply(Map<String, Object> current) throws CloudException;
	}

	/** Another game made the profile at the same moment: read it again and merge again. */
	final class Raced extends IOException {
		public Raced(String message) {
			super(message);
		}
	}
}
