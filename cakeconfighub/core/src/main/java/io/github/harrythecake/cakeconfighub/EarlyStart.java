package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.HubSelfTestFiles;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;

/**
 * The start run, once per game start, as early as the loader allows (design Q13): pack defaults (ADR 0011), then the
 * shared settings' start sync of the files (ADR 0018), before Minecraft reads options.txt and before other mods read
 * their configs. Run points: Fabric's {@code preLaunch} entrypoint; on Forge and NeoForge (and as a second, no-op
 * call on Fabric) the {@code Options} constructor right before it reads options.txt (common {@code OptionsMixin}),
 * which comes before mod construction there. If neither ran (the mixin didn't apply), the first client tick calls
 * {@link #late}: pack defaults then take effect at the next start, and the tick's sync applies shared values live.
 * Loads no Minecraft class; never throws.
 */
public final class EarlyStart {
	private static String ranAt;

	private EarlyStart() {
	}

	/** The early run (only the first call does anything). {@code point} names the hook for the log and the self-test. */
	public static synchronized void run(String point) {
		if (ranAt != null) {
			return;
		}
		ranAt = point;
		CakeConfighub.LOGGER.info("CakeConfighub early start: {}", point);
		if (CakeConfighub.SELF_TEST_FILES) {
			try {
				// the self-test's made-up map, file and pack defaults, so it can check this run and the hub screen
				HubSelfTestFiles.write(Services.PLATFORM.configDir());
			} catch (Exception e) {
				CakeConfighub.LOGGER.warn("CakeConfighub self-test: hub files not written: {}", e.toString());
			}
		}
		if (io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.wanted()) {
			try {
				// the shared self-test's phase C: a nested and a too-big profile in the scratch Cake folder
				io.github.harrythecake.cakeconfighub.shared.HostileSelfTestFiles.write();
			} catch (Exception e) {
				CakeConfighub.LOGGER.warn("CakeConfighub shared self-test: phase C files not written: {}", e.toString());
			}
		}
		try {
			ConfigHub.applyPackDefaults();
			// shared settings (ADR 0018): after the pack defaults, before the game and mods read their files
			SharedSettings.preLaunch();
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// both say "never throws"; this is the last net, so a hostile file can never stop the game from starting
			CakeConfighub.LOGGER.error("CakeConfighub early start: skipped: {}", e.toString());
			SharedSettings.log(io.github.harrythecake.cakeconfighub.shared.SharedText.tr("cakeconfighub.log.startFailed",
					io.github.harrythecake.cakeconfighub.shared.Limits.errorText(e)));
		}
	}

	/**
	 * No early hook ran (first client tick): pack defaults are written for the next start; the shared files are left to
	 * the tick's own sync, which applies them live (a sync here would apply them without the live reload).
	 */
	public static synchronized void late() {
		if (ranAt != null) {
			return;
		}
		ranAt = "first tick (no early hook)";
		CakeConfighub.LOGGER.warn("CakeConfighub: no early hook ran; pack defaults apply from the next start, shared settings sync live now");
		try {
			ConfigHub.applyPackDefaults();
			SharedSettings.noteStart();
			SharedSettings.log(io.github.harrythecake.cakeconfighub.shared.SharedText.tr("cakeconfighub.log.noEarlyHook"));
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			CakeConfighub.LOGGER.error("CakeConfighub late start: skipped: {}", e.toString());
		}
	}

	/** Where the start run happened ("fabric preLaunch", "options", "first tick (no early hook)"), or null before it. */
	public static synchronized String ranAt() {
		return ranAt;
	}
}
