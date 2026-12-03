package io.github.harrythecake.cakeconfighub.api;

import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.Storage;

import java.nio.file.Path;

/**
 * COMPILE-ONLY STUB of CakeConfighub 0.2.0's API (see confighub-api/build.gradle): only the members CakeCloud uses,
 * with the real signatures. Never shipped and never run; the game uses CakeConfighub's own jar. The local build checks
 * every member against the real sources ({@code checkConfighubStub}).
 */
public final class CakeConfighubApi {
	public static final int API_VERSION = 2;

	private CakeConfighubApi() {
	}

	public static void addSharedSettingsAction(String modId, String label, Runnable action) {
		throw new UnsupportedOperationException("stub");
	}

	public static void requestPull() {
		throw new UnsupportedOperationException("stub");
	}

	public static Path cakeFolder() {
		throw new UnsupportedOperationException("stub");
	}

	public static Storage folderStorage() throws ProfileException {
		throw new UnsupportedOperationException("stub");
	}
}
