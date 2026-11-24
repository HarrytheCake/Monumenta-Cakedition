package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakedisplay.platform.Services;

/**
 * Is CakeUI there, new enough for designs (API version 5, CakeUI 0.5.0)? Touches no CakeUI class itself: the version is
 * read by reflection (the constant would be inlined at compile time), so CakeDisplay runs without CakeUI and with an
 * older one (the pack's 0.4.0) as if CakeUI weren't there.
 */
public final class CakeUILink {
	public static final int NEEDED_API = 5;
	private static Boolean ready;

	private CakeUILink() {
	}

	public static boolean ready() {
		if (ready == null) {
			ready = false;
			if (Services.PLATFORM.isModLoaded("cakeui")) {
				try {
					Class<?> api = Class.forName("io.github.harrythecake.cakeui.api.CakeUIApi");
					ready = api.getField("VERSION").getInt(null) >= NEEDED_API;
				} catch (ReflectiveOperationException | LinkageError e) {
					ready = false;
				}
			}
		}
		return ready;
	}
}
