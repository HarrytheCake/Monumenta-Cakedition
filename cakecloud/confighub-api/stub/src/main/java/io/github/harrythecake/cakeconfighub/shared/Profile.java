package io.github.harrythecake.cakeconfighub.shared;

import java.time.Instant;
import java.util.Map;

/** COMPILE-ONLY STUB (see {@code CakeConfighubApi}'s stub). */
public final class Profile {
	public record Entry(Value value, Instant changed, String by) {
	}

	public String name;
	public final Map<Group, Boolean> groups = null;
	public final Map<String, Boolean> deviceOnly = null;
	public final Map<String, Entry> settings = null;
	public final Map<String, Map<String, Entry>> device = null;

	public Profile(String name) {
		throw new UnsupportedOperationException("stub");
	}

	public boolean put(String id, Entry e, String deviceId, boolean deviceOnlySetting) {
		throw new UnsupportedOperationException("stub");
	}

	public void replaceWith(Profile other) {
		throw new UnsupportedOperationException("stub");
	}

	public static Profile read(String text, String fileName) throws ProfileException {
		throw new UnsupportedOperationException("stub");
	}

	public String text() {
		throw new UnsupportedOperationException("stub");
	}
}
