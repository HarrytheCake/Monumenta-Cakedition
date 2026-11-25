package io.github.harrythecake.cakemonu.quest;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.platform.Services;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * CakeBook, CakeMap and CakeWiki are optional and MIT; CakeMonu (GPL) reaches their small public APIs only by
 * reflection (no build dependency, no code of theirs in this jar), and only when the mod is loaded. CakeWiki has no
 * API: its own client command {@code /cakewiki page <site>:<page>} (CakeWiki 0.3.0 and older: {@code /wiki <site>:<page>})
 * runs through the client dispatcher (never the server).
 */
public final class Bridges {
	private static @Nullable Method bookRegister;
	private static @Nullable Method bookAction;
	private static @Nullable Method bookRefresh;
	private static @Nullable Method bookOpen;
	private static @Nullable Method mapTrack;
	private static boolean mapLooked;

	private Bridges() {
	}

	// ---------------------------------------------------------------- CakeBook (0.2.0+, API 1)

	/** Registers the quest book and CakeMonu's link actions; false when CakeBook isn't there or too old. */
	static boolean registerBook(String id, Supplier<Map<String, String>> files, String scheme, Consumer<String> action) {
		if (!Services.PLATFORM.isModLoaded("cakebook")) {
			return false;
		}
		try {
			Class<?> api = Class.forName("io.github.harrythecake.cakebook.CakeBookApi");
			if (api.getField("VERSION").getInt(null) < 1) {
				return false;
			}
			bookRegister = api.getMethod("registerBook", String.class, Supplier.class);
			bookAction = api.getMethod("registerAction", String.class, Consumer.class);
			bookRefresh = api.getMethod("refresh", String.class);
			bookOpen = api.getMethod("open", String.class);
			bookAction.invoke(null, scheme, action);
			bookRegister.invoke(null, id, files);
			return true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			CakeMonu.LOG.info("CakeMonu: CakeBook is older than 0.2.0 (no book API), quests open in CakeMonu's own list ({})", e.toString());
			bookRegister = null;
			bookOpen = null;
			return false;
		}
	}

	public static boolean bookAvailable() {
		return bookOpen != null;
	}

	static void refreshBook(String id) {
		if (bookRefresh != null) {
			try {
				bookRefresh.invoke(null, id);
			} catch (ReflectiveOperationException | RuntimeException e) {
				CakeMonu.LOG.warn("CakeMonu: CakeBook refresh failed: {}", e.toString());
			}
		}
	}

	/** Opens CakeBook at {@code link} ({@code book:<id>/<path>}); false without CakeBook's API. */
	public static boolean openBook(String link) {
		if (bookOpen == null) {
			return false;
		}
		try {
			return (Boolean) bookOpen.invoke(null, link);
		} catch (ReflectiveOperationException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: CakeBook open failed: {}", e.toString());
			return false;
		}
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
					if (api.getField("VERSION").getInt(null) >= 1) {
						mapTrack = api.getMethod("track", String.class, int.class, int.class, int.class, String.class, String.class);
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
