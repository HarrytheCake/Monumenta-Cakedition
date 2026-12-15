package io.github.harrythecake.cakeconfighub;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * CakeConfighub: the config hub (one screen for the UI/HUD options of many mods, written into each mod's own file
 * through config maps) and pack defaults (the pack's values, patched in at startup while the player hasn't changed
 * them). ADR 0011 and 0013. Standalone: needs no other mod, and no mod needs it.
 */
public final class CakeConfighub {
	public static final String MOD_ID = "cakeconfighub";
	public static final Logger LOGGER = LoggerFactory.getLogger("CakeConfighub");
	/**
	 * -Dcakeconfighub.selftest=…: the self-test (see ConfigHubSelfTest). "1": the dev client's run with a made-up map, file
	 * and pack defaults (title screen), plus the key and commands when it starts in a world; "world": only the key and
	 * commands; "list": read-only look at the real hub (writes nothing, so it can run in a real instance).
	 */
	public static final String SELF_TEST_MODE = System.getProperty("cakeconfighub.selftest", "");
	/** "shared": the shared settings' two-run self-test (1.20.4 SharedSelfTest), phase from -Dcakeconfighub.sharedPhase=A|B. */
	public static final boolean SHARED_SELF_TEST = SELF_TEST_MODE.equals("shared");
	/** "ui": the redesigned pages' walk-through with screenshots (1.20.4 UiSelfTest; needs -Dcakeconfighub.sharedDir). */
	public static final boolean UI_SELF_TEST = SELF_TEST_MODE.equals("ui");
	/** "import": the first-profile import walk-through (1.20.4 ImportSelfTest; needs -Dcakeconfighub.sharedDir). */
	public static final boolean IMPORT_SELF_TEST = SELF_TEST_MODE.equals("import");
	public static final boolean SELF_TEST = !SELF_TEST_MODE.isEmpty() && !SELF_TEST_MODE.equals("commands") && !SHARED_SELF_TEST
			&& !UI_SELF_TEST && !IMPORT_SELF_TEST && !SELF_TEST_MODE.equals("cloud") && !SELF_TEST_MODE.equals("welcome"); // "commands"/"welcome": fabric/CommandSelfTest, WelcomeSelfTest; "cloud": 1.20.4 CloudSelfTest
	/** The "1" and "ui" modes write (and later remove) made-up files, which replace config/cakeconfighub/pack-defaults.json5. */
	public static final boolean SELF_TEST_FILES = SELF_TEST && !SELF_TEST_MODE.equals("list") && !SELF_TEST_MODE.equals("world")
			|| UI_SELF_TEST;

	private CakeConfighub() {
	}
}
