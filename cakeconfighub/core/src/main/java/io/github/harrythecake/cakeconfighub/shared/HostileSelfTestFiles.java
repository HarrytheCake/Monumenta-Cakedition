package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.CakeConfighub;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The shared self-test's phase C (security fixes 2026-12-08; {@code -Dcakeconfighub.selftest=shared
 * -Dcakeconfighub.sharedPhase=C}, only with {@code -Dcakeconfighub.sharedDir}): before the start run, a deeply nested
 * profile ("Hostile", joined in this instance) and one over the size cap ("Huge") are written into the scratch Cake
 * folder. The client part then checks the game started, the sync log names both problems and both files are unchanged.
 */
public final class HostileSelfTestFiles {
	public static final String NESTED = "Hostile";
	public static final String HUGE = "Huge";

	private HostileSelfTestFiles() {
	}

	public static boolean wanted() {
		return CakeConfighub.SHARED_SELF_TEST && "C".equals(System.getProperty("cakeconfighub.sharedPhase"))
				&& System.getProperty(SharedDirs.PROPERTY) != null;
	}

	/** The nested profile: ~200 KB of '[' as a setting's value. */
	public static String nestedText() {
		return "{ format: 1, name: \"" + NESTED + "\", settings: { \"minecraft:fov\": { type: \"number\", value: " + "[".repeat(200_000) + " } } }";
	}

	/** A profile file just over {@link Limits#PROFILE_BYTES}. */
	public static String hugeText() {
		return "{ format: 1, name: \"" + HUGE + "\" }\n//" + "x".repeat((int) Limits.PROFILE_BYTES);
	}

	public static Path file(String name) {
		return SharedDirs.resolve("").root().resolve("confighub").resolve("profiles").resolve(name + ".json5");
	}

	/** Writes both profiles and joins this instance to the nested one (shared.json5). */
	public static void write() throws IOException {
		Files.createDirectories(file(NESTED).getParent());
		Files.writeString(file(NESTED), nestedText(), StandardCharsets.UTF_8);
		Files.writeString(file(HUGE), hugeText(), StandardCharsets.UTF_8);
		Path state = SharedSettings.stateFile();
		Files.createDirectories(state.getParent());
		Files.writeString(state, "{ format: 1, enabled: true, profile: \"" + NESTED + "\", storage: \"folder\", joined: { as: \"use\" } }\n",
				StandardCharsets.UTF_8);
		SharedSettings.forget();
	}
}
