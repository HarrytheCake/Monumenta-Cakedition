package io.github.harrythecake.cakeconfighub.api;

import io.github.harrythecake.cakeconfighub.configmap.ConfigReloads;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Storages;

/**
 * CakeConfighub's API for other mods (optional: a mod without a dependency names a reload class in its metadata
 * instead, key {@code cakeconfighub:reload} with {@code public static void cakeconfighubReloadConfig()}).
 */
public final class CakeConfighubApi {
	/**
	 * 1: {@link #registerConfigReload}. 2 (CakeConfighub 0.2.0, shared settings): {@link #registerStorage},
	 * {@link #addSharedSettingsAction}, {@link #requestPull}, {@link #cakeFolder}, {@link #folderStorage}, {@link #profileStorage}; {@code Profile.replaceWith}.
	 */
	public static final int API_VERSION = 2;

	private CakeConfighubApi() {
	}

	/**
	 * Lets the hub reload a mod's config right after it saved that mod's file (called on the render thread). Replaces
	 * the mod's {@code cakeconfighub:reload} metadata hook, if it has one.
	 */
	public static void registerConfigReload(String modId, Runnable reload) {
		ConfigReloads.register(modId, reload);
	}

	/**
	 * Adds a storage for profiles (ADR 0018, Q15: CakeCloud): an id ("cakecloud"), its name on the Shared settings page
	 * (text or a translation key), and how to open it. The page offers it next to the shared folder; an instance that
	 * picks it reads and writes its profiles through it. {@code open} gets the instance's picked Cake folder ("" =
	 * none) and may throw {@link io.github.harrythecake.cakeconfighub.shared.ProfileException} with a message for the
	 * player. A storage must lock per profile in {@link Storage#update} (read again, change, write) as the shared folder
	 * does, and keep profiles self-contained.
	 */
	public static void registerStorage(String id, String label, Storages.Opener open) {
		Storages.register(id, label, open);
	}

	/**
	 * Adds a button to the Shared settings page (e.g. CakeCloud's "Sync now"); {@code label} is text or a translation
	 * key, {@code action} runs on the game's thread when the player presses it.
	 */
	public static void addSharedSettingsAction(String modId, String label, Runnable action) {
		Storages.addAction(modId, label, action);
	}

	/** Applies the profile's newer values at the next game tick, as the page's Pull now does. */
	public static void requestPull() {
		SharedSettings.requestPull();
	}

	/**
	 * This instance's Cake folder (the one holding {@code device.json5} and {@code confighub/profiles/}):
	 * {@code -Dcakeconfighub.sharedDir}, else the folder the player picked on the Shared settings page, else the default
	 * ({@code %APPDATA%/.cake} on Windows).
	 */
	public static java.nio.file.Path cakeFolder() {
		return SharedSettings.cakeFolder().root();
	}

	/**
	 * The shared folder's storage in this instance's Cake folder ({@link #cakeFolder}), whatever storage the instance
	 * picked: for a mod that syncs the shared folder itself (CakeCloud).
	 */
	public static Storage folderStorage() throws io.github.harrythecake.cakeconfighub.shared.ProfileException {
		return Storages.open(Storages.FOLDER, SharedSettings.state().folder);
	}

	/**
	 * The storage this instance's profiles live in (the one picked on the Shared settings page; the shared folder by
	 * default). Reading and writing through it uses the same per-profile lock as CakeConfighub, so another mod never
	 * races it. Throws with a message for the player when that storage isn't installed or can't be opened.
	 */
	public static Storage profileStorage() throws io.github.harrythecake.cakeconfighub.shared.ProfileException {
		return SharedSettings.storage();
	}
}
