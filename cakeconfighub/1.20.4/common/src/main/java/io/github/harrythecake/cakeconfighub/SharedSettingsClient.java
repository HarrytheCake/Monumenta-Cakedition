package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.configmap.ConfigReloads;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.KeySettings;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedText;
import io.github.harrythecake.cakeconfighub.shared.Storages;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared settings in the running game (ADR 0018), on the game thread: the first sync once the game has loaded (files
 * again plus key bindings; the files had their sync at preLaunch already), Pull now (the page, {@code /cakeconfighub
 * sync}, {@code CakeConfighubApi.requestPull}), the exit sync (only puts this instance's changes in), joining and
 * Restore. Applied values take effect live: options.txt through {@code Options.load()} (with the GUI scale and language
 * redone when they changed), other mods through their reload hook, else after a restart. The game never restarts
 * itself.
 */
public final class SharedSettingsClient {
	private static boolean started;
	private static boolean keysWithoutTickLogged;

	private SharedSettingsClient() {
	}

	/** Every client tick: the first sync once the game has loaded, then any Pull asked for through the API. */
	static {
		// the sync log and status follow the running game's language (a joined profile can change it live)
		SharedText.setLanguage(() -> {
			Minecraft mc = Minecraft.getInstance();
			return mc == null || mc.getLanguageManager() == null ? null : mc.getLanguageManager().getSelected();
		});
	}

	public static void tick(Minecraft mc) {
		if (!started) {
			if (mc.getOverlay() != null) {
				return;  // still loading resources: a language change would reload them twice
			}
			started = true;
			boolean late = EarlyStart.ranAt() == null;
			if (late) {
				EarlyStart.late();  // no early hook ran (the Options mixin didn't apply): the sync below is the start sync
			}
			if (SharedSettings.enabled()) {
				// options.txt as the game has it now: values it couldn't use (GUI scale too big for the window) show up
				saveKeepingTime(mc);
				SharedSettings.afterGameLoaded();
				SharedSettings.sync(late ? SyncEngine.Mode.START : SyncEngine.Mode.FULL, sides(mc, true, SharedSettings.optionsTimeAtStart()),
						"start (key bindings, live)");
			}
		}
		if (SharedSettings.takePullRequest()) {
			pullNow(mc);
		}
	}

	/** Without Fabric API there is no tick: key bindings aren't shared (files still are, at the start run). */
	public static void noTick() {
		if (!keysWithoutTickLogged && SharedSettings.enabled()) {
			keysWithoutTickLogged = true;
			SharedSettings.log(SharedText.tr("cakeconfighub.log.noFabricApi"));
		}
	}

	/** Pull now: saves the game's options first so this instance's own changes are seen, then a full sync. */
	public static SyncEngine.Result pullNow(Minecraft mc) {
		mc.options.save();
		return SharedSettings.sync(SyncEngine.Mode.FULL, sides(mc, true, optionsTime(mc)), "pull now");
	}

	/** Game exit: saves the options, then puts this instance's changes into the profile (nothing is applied). */
	public static void exit(Minecraft mc) {
		if (!SharedSettings.enabled()) {
			return;
		}
		try {
			mc.options.save();
			SharedSettings.sync(SyncEngine.Mode.PUSH_ONLY, sides(mc, false, optionsTime(mc)), "exit");
		} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
			// a broken or hostile file never stops the game from closing: skipped, and the log says why
			SharedSettings.log(SharedText.tr("cakeconfighub.log.exitFailed", io.github.harrythecake.cakeconfighub.shared.Limits.errorText(e)));
		}
	}

	/** Joins a profile: "use" its settings here, or "put" this instance's into it (Q6). Backs up the touched files first. */
	public static SyncEngine.Result join(Minecraft mc, String profile, boolean use) {
		mc.options.save();
		MapSettings files = SharedSettings.files(live(mc));
		List<LocalSettings> sides = List.of(files, keys(mc, optionsTime(mc)));
		started = true;
		return SharedSettings.join(profile, use, sides, files.existingFiles());
	}

	/** Puts a backup back (shared settings turn off here) and reloads what was restored. True when all of it is live. */
	public static boolean restore(Minecraft mc, Backups.Backup backup) throws IOException {
		List<Path> done = SharedSettings.restore(backup);
		MapSettings.Reloader reloader = live(mc);
		boolean allLive = true;
		Set<Path> seen = new LinkedHashSet<>();
		Path game = mc.gameDirectory.toPath();
		for (MapSettings.Spec s : SharedSettings.specs()) {
			Path p = game.resolve(s.map().file).normalize();
			if (done.stream().anyMatch(d -> d.toAbsolutePath().normalize().equals(p.toAbsolutePath().normalize())) && seen.add(p)) {
				allLive &= reloader.reload(s);
			}
		}
		return allLive;
	}

	/** The sides of a sync: the files through maps and the key bindings. */
	static List<LocalSettings> sides(Minecraft mc, boolean liveReload, Instant keysChangedAt) {
		List<LocalSettings> out = new ArrayList<>();
		out.add(SharedSettings.files(liveReload ? live(mc) : null));
		out.add(keys(mc, keysChangedAt));
		return out;
	}

	static KeySettings keys(Minecraft mc, Instant changedAt) {
		return new KeySettings(new SharedKeyAccess(mc), SharedSettings.keyAliases(), changedAt, SharedSettings.keysLedByMaps());
	}

	/**
	 * Saves options.txt but keeps its time: the save only shows what the game read (no change of the player's), and a
	 * newer time would let unsynced older edits beat newer profile values.
	 */
	private static void saveKeepingTime(Minecraft mc) {
		Path options = mc.gameDirectory.toPath().resolve("options.txt");
		java.nio.file.attribute.FileTime before = null;
		try {
			before = Files.exists(options) ? Files.getLastModifiedTime(options) : null;
		} catch (IOException ignored) {
			// no time to keep
		}
		mc.options.save();
		if (before != null) {
			try {
				Files.setLastModifiedTime(options, before);
			} catch (IOException ignored) {
				// the save's own time stays
			}
		}
	}

	/** options.txt's time now (after a save it is "now"): when key bindings changed here at the latest. */
	private static Instant optionsTime(Minecraft mc) {
		try {
			return Files.getLastModifiedTime(mc.gameDirectory.toPath().resolve("options.txt")).toInstant();
		} catch (IOException e) {
			return Instant.now();
		}
	}

	/** Reloads a file after a live apply: options.txt into the running game, other mods through their reload hook. */
	static MapSettings.Reloader live(Minecraft mc) {
		return spec -> {
			if ("minecraft".equals(spec.modId())) {
				return reloadVanilla(mc);
			}
			return ConfigReloads.reload(spec.modId());
		};
	}

	/** options.txt → the running game: every option's own callback runs; GUI scale and language are redone. */
	private static boolean reloadVanilla(Minecraft mc) {
		Options o = mc.options;
		int gui = o.guiScale().get();
		String lang = o.languageCode;
		o.load();
		o.save();  // the file as the game took it (a value it clamped shows up for SyncEngine.noteHeld)
		KeyMapping.resetMapping();
		if (o.guiScale().get() != gui) {
			mc.resizeDisplay();
		}
		if (!o.languageCode.equals(lang)) {
			mc.getLanguageManager().setSelected(o.languageCode);
			mc.reloadResourcePacks();
		}
		o.broadcastOptions();
		return true;
	}

	/** The storages' labels, for the page (a translation key or text). */
	static List<Storages.Kind> storageKinds() {
		return Storages.kinds();
	}
}
