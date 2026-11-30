package io.github.harrythecake.cakemonu.quest;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.platform.Services;
import java.lang.reflect.Method;
import org.jetbrains.annotations.Nullable;

/**
 * CakeMap and CakeWiki are optional and MIT; CakeMonu (GPL) reaches CakeMap's small public API only by reflection (no
 * build dependency, no code of theirs in this jar), and only when the mod is loaded. CakeWiki has no API: its own client
 * command {@code /cakewiki page <site>:<page>} (CakeWiki 0.3.0 and older: {@code /wiki <site>:<page>}) runs through the
 * client dispatcher (never the server). (Until 2026-12-01 the quests were also a CakeBook book through CakeBook's API;
 * the flowchart replaced it, author's choice.)
 */
public final class Bridges {
	private static @Nullable Method mapTrack;
	private static @Nullable Method mapUntrack;
	private static boolean mapLooked;

	private Bridges() {
	}

	// ---------------------------------------------------------------- CakeMap (0.2.0+, API 1)

	public static boolean mapAvailable() {
		return mapMethod() != null;
	}

	private static @Nullable Method mapMethod() {
		if (!mapLooked) {
			mapLooked = true;
			if (Services.PLATFORM.isModLoaded("cakemap")) {
				try {
					Class<?> api = Class.forName("io.github.harrythecake.cakemap.CakeMapApi");
					int version = api.getField("VERSION").getInt(null);
					if (version >= 1) {
						mapTrack = api.getMethod("track", String.class, int.class, int.class, int.class, String.class, String.class);
					}
					if (version >= 2) {
						mapUntrack = api.getMethod("untrack");
					}
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					CakeMonu.LOG.info("CakeMonu: CakeMap is older than 0.2.0 (no tracking API); Track shows coordinates in chat ({})", e.toString());
				}
			}
		}
		return mapTrack;
	}

	/** CakeMap's {@code track}: "builtin", "temporary", or "" (no map open / no CakeMap). */
	public static String mapTrack(String dimension, int x, int y, int z, String name, String builtinId) {
		Method m = mapMethod();
		if (m == null) {
			return "";
		}
		try {
			Object r = m.invoke(null, dimension, x, y, z, name, builtinId);
			return r == null ? "" : r.toString();
		} catch (ReflectiveOperationException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: CakeMap track failed: {}", e.toString());
			return "";
		}
	}

	/** CakeMap's {@code untrack} (API 2, CakeMap 0.2.0 from 2026-12-01): true when it removed or untracked something. */
	public static boolean mapUntrack() {
		mapMethod();
		if (mapUntrack == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(mapUntrack.invoke(null));
		} catch (ReflectiveOperationException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: CakeMap untrack failed: {}", e.toString());
			return false;
		}
	}

	// ---------------------------------------------------------------- CakeWiki (its client command)

	public static boolean wikiAvailable() {
		return Services.PLATFORM.isModLoaded("cakewiki");
	}

	/**
	 * {@code /cakewiki page monumenta:<page>} through the client dispatcher; false when CakeWiki isn't there. CakeWiki
	 * 0.3.0 and older only know {@code /wiki monumenta:<page>}: used only when {@code cakewiki} isn't a registered
	 * client command (so a newer CakeWiki never gets the old name, and a CakeWiki that has neither gets nothing).
	 */
	static boolean openWiki(String page) {
		String command = Services.PLATFORM.hasClientCommand("cakewiki") ? "cakewiki page" : "wiki";
		return Services.PLATFORM.runClientCommand("cakewiki", command + " monumenta:" + page);
	}

	// ---------------------------------------------------------------- CakeUI

	/** The HUD tracker needs CakeUI (it is moved in CakeUI's HUD editor and gives layouts its values). */
	public static boolean hudAvailable() {
		return Services.PLATFORM.isModLoaded("cakeui");
	}
}
