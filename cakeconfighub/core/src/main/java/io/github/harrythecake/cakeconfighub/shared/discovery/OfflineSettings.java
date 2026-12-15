package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.KeySettings;
import io.github.harrythecake.cakeconfighub.shared.Limits;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * First-profile import, M5: the vanilla options and key bindings of a game folder that isn't running, as the same
 * {@link LocalSettings.Local} entries (ids, groups, values, device-only marks) a live sync of that folder would list.
 * Vanilla options go through this version's built-in {@code minecraft} maps, key bindings through {@link KeySettings}.
 *
 * <p>Reads only: options.txt and Amecs's modifier file, each capped, no link followed; nothing is written, no value is
 * logged. Instance state the maps never share (last server, resource packs, window size) is never read into a setting.
 * Mods' own files come in M6. Run on the discovery worker, never the render thread.
 */
public final class OfflineSettings {
	/** options.txt is about 10 KiB; a bigger file than this isn't a game's. */
	static final long CAP = 1024 * 1024;

	/** Where key modifiers came from: none set, the loader's (Forge/NeoForge), Amecs's file. */
	public enum Modifiers { NONE, LOADER, AMECS }

	/** Why a key binding was left out: a key name this Minecraft doesn't know, a modifier it can't hold. */
	public enum Why { KEY, MODIFIER }

	public record Skipped(String binding, Why why) {}

	/** Why nothing (or only part) could be read; the UI translates it. */
	public enum Problem { NONE, NO_FOLDER, NO_OPTIONS, TOO_BIG, UNREADABLE }

	/**
	 * What one folder holds. {@code settings}: only entries with a value. {@code dataVersion}: options.txt's
	 * {@code version:} (the game's data version, -1 = none), for the preview to say "from another Minecraft version".
	 * {@code skippedKeys}: bindings left out (a key name this Minecraft doesn't know, a modifier it can't hold).
	 */
	public record Read(Path game, Problem problem, List<LocalSettings.Local> settings, int dataVersion, Instant optionsTime,
			Modifiers modifiers, List<Skipped> skippedKeys, List<String> mapProblems) {
		public long count(Group group) {
			return settings.stream().filter(l -> l.group() == group).count();
		}

		public boolean otherVersion(int runningDataVersion) {
			return dataVersion >= 0 && runningDataVersion >= 0 && dataVersion != runningDataVersion;
		}

		static Read failed(Path game, Problem problem) {
			return new Read(game, problem, List.of(), -1, null, Modifiers.NONE, List.of(), List.of());
		}
	}

	private OfflineSettings() {
	}

	/** With this game's maps and key aliases. JEI's bindings are read under their cross-mod ids (M6 sees EMI/REI). */
	public static Read read(Path game) {
		return read(game, SharedSettings.specs(), SharedSettings.keyAliases());
	}

	static Read read(Path game, List<MapSettings.Spec> specs, Map<String, String> keyAliases) {
		if (!LauncherDiscovery.safeDirectory(game) || !GameDirectory.directory(game)) {
			return Read.failed(game, Problem.NO_FOLDER);
		}
		Path options = game.resolve("options.txt");
		String text;
		Instant time;
		try {
			BasicFileAttributes attrs = Files.readAttributes(options, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			if (!attrs.isRegularFile()) {
				return Read.failed(game, Problem.NO_OPTIONS);
			}
			time = attrs.lastModifiedTime().toInstant();
			text = Limits.read(options, CAP);
		} catch (Limits.TooBig big) {
			return Read.failed(game, Problem.TOO_BIG);
		} catch (java.nio.file.NoSuchFileException missing) {
			return Read.failed(game, Problem.NO_OPTIONS);  // a game folder that never started
		} catch (IOException | SecurityException e) {
			return Read.failed(game, Problem.UNREADABLE);
		}
		if (text.startsWith("﻿")) {
			text = text.substring(1);
		}

		List<LocalSettings.Local> out = new ArrayList<>();
		List<MapSettings.Spec> vanilla = specs.stream()
				.filter(s -> "minecraft".equals(s.modId()) && "options.txt".equals(s.map().file)).toList();
		MapSettings files = MapSettings.open(vanilla, game, null);
		for (LocalSettings.Local l : files.list()) {
			if (l.value() != null) {
				out.add(l);
			}
		}

		Problem problem = Problem.NONE;
		String amecs = null;
		try {
			amecs = amecs(game);
		} catch (Limits.TooBig big) {
			problem = Problem.TOO_BIG;
		} catch (IOException | SecurityException e) {
			problem = Problem.UNREADABLE;
		}
		OfflineKeys keys = new OfflineKeys(text, amecs);
		if (problem == Problem.NONE) {
			// without the modifier file, Shift+G would come in as G: no key binding then
			for (LocalSettings.Local l : new KeySettings(keys, keyAliases, time, Set.of()).list()) {
				if (l.value() != null) {
					out.add(l);
				}
			}
		}
		return new Read(game, problem, List.copyOf(out), dataVersion(text), time, keys.modifiers(), keys.skipped(),
				List.copyOf(files.problems));
	}

	/** Amecs reads its old file first when it exists. Null = neither file. */
	private static String amecs(Path game) throws IOException {
		for (String name : List.of(OfflineKeys.AMECS_OLD, OfflineKeys.AMECS)) {
			Path file = game.resolve(name);
			if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
				if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
					throw new IOException(name + " isn't a file");
				}
				return Limits.read(file, CAP);
			}
		}
		return null;
	}

	static int dataVersion(String options) {
		for (String line : options.split("\r?\n")) {
			if (line.startsWith("version:")) {
				String v = line.substring("version:".length()).strip();
				return v.matches("\\d{1,9}") ? Integer.parseInt(v) : -1;
			}
		}
		return -1;
	}
}
