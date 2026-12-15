package io.github.harrythecake.cakeconfighub.shared;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The shared settings one instance has, on one side (files through maps: {@link MapSettings}; key bindings:
 * {@link KeySettings}), as the {@link SyncEngine} sees them: read each value, apply a value, then save once.
 */
public interface LocalSettings {
	/**
	 * One setting here.
	 *
	 * @param value     its value now (null = unreadable or missing: never put into the profile)
	 * @param changedAt when it last changed here at the latest (the file's time), or null when unknown
	 * @param device    device-only by default
	 * @param label     for the settings list (a translation key or text)
	 */
	record Local(String id, Group group, Value value, Instant changedAt, boolean device, String label) {
	}

	/** Every setting this side has. */
	List<Local> list();

	/**
	 * Where a setting of this side sits in the settings tree ({@link SettingTree}): its folders from the top, e.g.
	 * {@code ["minecraft", "keys", "key.categories.movement"]}. Empty = not known (the setting sits at the top).
	 */
	default List<String> folders(String id) {
		return List.of();
	}

	/** Applies a value (staged until {@link #finish}); null when done, else why it doesn't fit here (Q16). */
	String apply(String id, Value value);

	/** What {@link #finish} did: ids whose values couldn't be saved (with why), and problems for the log. */
	record Finish(Map<String, String> failed, List<String> problems, boolean restartNeeded) {
		public static final Finish OK = new Finish(Map.of(), List.of(), false);
	}

	/** Saves everything applied (each file once) and reloads what can be reloaded. */
	Finish finish();
}
