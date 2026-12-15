package io.github.harrythecake.cakeconfighub.api;

import io.github.harrythecake.cakeconfighub.configmap.ConfigReloads;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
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
	 * 3 (0.2.0, the join offer): {@link #joinOffer}, {@link #holdJoinOffer}. 4 (0.2.0, the welcome offer):
	 * {@link #welcomeOffer}; {@link #holdJoinOffer} holds it too.
	 */
	public static final int API_VERSION = 4;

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
	 * This instance's Cake folder (the one holding {@code confighub/profiles/}; this PC's {@code device.json5} is in
	 * {@code SharedDirs.deviceRoot}, never in a picked folder, since 2026-12-09):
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

	/**
	 * The join offer as it would be now (the chat line offering a shared-settings profile on the first join of a game
	 * start; glossary "Join offer"): whether it would show, the favorite profile its Use button would join (null =
	 * none), how many profiles this instance's storage lists, whether the player turned the offer off in this
	 * instance, whether this instance joined a profile (now or before), whether it is held this start, and a storage
	 * problem (null = none). Reads the files each call; never throws. For CakeUpdater's first-launch setup screen, so a
	 * new install shows one offer, not two.
	 */
	public static JoinOffer.Info joinOffer() {
		return SharedSettings.joinOffer();
	}

	/**
	 * The welcome offer as it would be now (the chat line on a PC with no profiles yet, offering to bring settings from
	 * another instance; glossary "Welcome offer"): whether it would show, how many profiles this instance's storage
	 * lists, this PC's stored state ({@code "done"}, {@code "off"}, null), whether this instance joined a profile,
	 * whether it is held or put off this start, and a storage problem (null = none). Reads the files each call; never
	 * throws. At most one of it and {@link #joinOffer} would show.
	 */
	public static io.github.harrythecake.cakeconfighub.shared.Welcome.Info welcomeOffer() {
		return SharedSettings.welcome();
	}

	/**
	 * Holds the chat join offer and the welcome offer for this game start (another mod offers shared settings its own
	 * way, e.g. a setup screen). Nothing is saved: they show again at the next start while their conditions hold. Has no
	 * effect once a line was shown.
	 */
	public static void holdJoinOffer() {
		JoinOffer.hold();
	}
}
