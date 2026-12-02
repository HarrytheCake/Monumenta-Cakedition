package io.github.harrythecake.cakeconfighub.shared;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The storages profiles can live in (Q15 a): "folder" (the shared folder) is built in; other mods add theirs through
 * {@code CakeConfighubApi.registerStorage} (CakeCloud later). Each instance picks one in its state.
 */
public final class Storages {
	/**
	 * A kind of storage. {@code open} gets the instance's picked Cake folder ("" = none) and returns the storage, or
	 * throws {@link ProfileException} with a message for the page (e.g. "not signed in").
	 */
	public record Kind(String id, String label, Opener open) {
	}

	@FunctionalInterface
	public interface Opener {
		Storage open(String pickedFolder) throws ProfileException;
	}

	/** A button another mod adds to the Shared settings page (e.g. CakeCloud's "Sync now"); runs on the game's thread. */
	public record Action(String modId, String label, Runnable run) {
	}

	public static final String FOLDER = "folder";
	private static final Map<String, Kind> KINDS = new LinkedHashMap<>();
	private static final List<Action> ACTIONS = new ArrayList<>();

	static {
		KINDS.put(FOLDER, new Kind(FOLDER, "cakeconfighub.shared.storage.folder", picked -> new FolderStorage(SharedDirs.resolve(picked).root())));
	}

	private Storages() {
	}

	/** Adds (or replaces) a kind of storage; "folder" can't be replaced. */
	public static synchronized void register(String id, String label, Opener open) {
		if (id == null || id.isBlank() || FOLDER.equals(id)) {
			throw new IllegalArgumentException("a storage id other than \"folder\" is needed");
		}
		KINDS.put(id, new Kind(id, label, open));
	}

	public static synchronized List<Kind> kinds() {
		return List.copyOf(KINDS.values());
	}

	public static synchronized Kind kind(String id) {
		return KINDS.get(id);
	}

	/** Opens the storage the instance picked; one that isn't registered (its mod was removed) is an error. */
	public static Storage open(String id, String pickedFolder) throws ProfileException {
		Kind k = kind(id == null || id.isBlank() ? FOLDER : id);
		if (k == null) {
			throw new ProfileException("the storage \"" + id + "\" isn't installed (its mod is missing); pick another on the Shared settings page");
		}
		return k.open().open(pickedFolder);
	}

	public static synchronized void addAction(String modId, String label, Runnable run) {
		ACTIONS.removeIf(a -> a.modId().equals(modId) && a.label().equals(label));
		ACTIONS.add(new Action(modId, label, run));
	}

	public static synchronized List<Action> actions() {
		return List.copyOf(ACTIONS);
	}

	/** For tests: back to the built-in storage only. */
	static synchronized void reset() {
		KINDS.keySet().removeIf(k -> !k.equals(FOLDER));
		ACTIONS.clear();
	}

	/** For logs: every kind's id. */
	public static synchronized List<String> ids() {
		return new ArrayList<>(KINDS.keySet());
	}
}
