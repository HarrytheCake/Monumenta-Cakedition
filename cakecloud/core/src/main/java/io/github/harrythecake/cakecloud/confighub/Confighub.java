package io.github.harrythecake.cakecloud.confighub;

import io.github.harrythecake.cakecloud.CakeCloud;
import io.github.harrythecake.cakecloud.sync.LocalProfiles;

import java.io.IOException;
import java.nio.file.Path;

/**
 * CakeCloud's link to CakeConfighub (optional). This class never names a CakeConfighub type, so it loads without it;
 * {@link Linked} does, and is touched only after {@link #available()} said yes.
 * <ul>
 * <li>needs CakeConfighub's API version 2 or newer (0.2.0, shared settings);</li>
 * <li>the Cake folder: {@code CakeConfighubApi.cakeFolder()} (property, picked on the page, default);</li>
 * <li>profiles: {@code CakeConfighubApi.folderStorage()} (the shared folder there, with CakeConfighub's lock);</li>
 * <li>"Sync now" on the Shared settings page: {@code CakeConfighubApi.addSharedSettingsAction};</li>
 * <li>after a sync changed profiles: {@code CakeConfighubApi.requestPull()} (applied at the next tick).</li>
 * </ul>
 */
public final class Confighub {
	static final String API = "io.github.harrythecake.cakeconfighub.api.CakeConfighubApi";
	public static final int NEEDED_API = 2;

	private static volatile Integer apiVersion;

	private Confighub() {
	}

	/** CakeConfighub's API version, read by reflection (a compile-time constant would be baked in); -1 = not installed. */
	public static int apiVersion() {
		Integer v = apiVersion;
		if (v == null) {
			int found;
			try {
				Class<?> api = Class.forName(API, false, Confighub.class.getClassLoader());
				found = api.getField("API_VERSION").getInt(null);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				found = -1;
			}
			apiVersion = v = found;
		}
		return v;
	}

	public static boolean available() {
		return apiVersion() >= NEEDED_API;
	}

	/** For the log and the status line. */
	public static String describe() {
		int v = apiVersion();
		return v < 0 ? "not installed" : v < NEEDED_API ? "API " + v + " (too old, shared settings need API " + NEEDED_API + ")" : "API " + v;
	}

	/** This PC's profiles through CakeConfighub's shared-folder storage; throws when CakeConfighub (0.2.0+) isn't there. */
	public static LocalProfiles profiles() throws IOException {
		if (!available()) {
			throw new NoConfighub(describe());
		}
		try {
			return Linked.profiles();
		} catch (LinkageError | RuntimeException e) {
			throw new IOException("CakeConfighub's shared folder can't be opened: " + e, e);
		}
	}

	/**
	 * The Cake folder as CakeConfighub resolves it for this instance ({@code -Dcakeconfighub.sharedDir}, the folder
	 * picked on its Shared settings page, else the default), or null when CakeConfighub 0.2.0+ isn't there.
	 */
	public static Path cakeFolder() {
		if (!available()) {
			return null;
		}
		try {
			return Linked.cakeFolder();
		} catch (LinkageError | RuntimeException e) {
			CakeCloud.LOG.warn("[CakeCloud] CakeConfighub's cakeFolder() failed: {}", e.toString());
			return null;
		}
	}

	/** Adds CakeCloud's "Sync now" to CakeConfighub's Shared settings page (runs on the game's thread). */
	public static void addSyncAction(String label, Runnable action) {
		if (!available()) {
			return;
		}
		try {
			Linked.addAction(label, action);
		} catch (LinkageError | RuntimeException e) {
			CakeCloud.LOG.warn("[CakeCloud] can't add Sync now to CakeConfighub's page: {}", e.toString());
		}
	}

	/** Asks CakeConfighub to apply the profiles' newer values (at its next tick). */
	public static void requestPull() {
		if (!available()) {
			return;
		}
		try {
			Linked.requestPull();
		} catch (LinkageError | RuntimeException e) {
			CakeCloud.LOG.warn("[CakeCloud] CakeConfighub's requestPull failed: {}", e.toString());
		}
	}

	/** CakeConfighub 0.2.0 isn't installed. */
	public static final class NoConfighub extends IOException {
		public NoConfighub(String found) {
			super("CakeConfighub 0.2.0 or newer (shared settings) is needed; found: " + found);
		}
	}

	/** Everything that links against CakeConfighub. */
	private static final class Linked {
		static LocalProfiles profiles() throws IOException {
			return new ConfighubProfiles(io.github.harrythecake.cakeconfighub.api.CakeConfighubApi.folderStorage());
		}

		static Path cakeFolder() {
			return io.github.harrythecake.cakeconfighub.api.CakeConfighubApi.cakeFolder().toAbsolutePath().normalize();
		}

		static void addAction(String label, Runnable action) {
			io.github.harrythecake.cakeconfighub.api.CakeConfighubApi.addSharedSettingsAction(CakeCloud.MOD_ID, label, action);
		}

		static void requestPull() {
			io.github.harrythecake.cakeconfighub.api.CakeConfighubApi.requestPull();
		}
	}
}
