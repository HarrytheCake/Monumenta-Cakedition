package io.github.harrythecake.cakesnapshot;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * A Cake mod's own folder outside {@code config/}: {@code <game>/cakeseries/<name>/} (Cakedition ADR 0026), where
 * {@code <name>} is the folder's old name directly in the game folder. Shared by every Cake mod: copy this file into a
 * mod's core and change only the package line.
 *
 * <p>Moving in, decided once per game start (so a mod may ask for its folder as often as it likes):
 * <ul>
 *   <li>Only the old folder exists: it is renamed into place in one step. If that fails (a file in use, another
 *       drive), the old folder stays in use and the move is tried again on the next start.</li>
 *   <li>Both exist (a pack install put files in the new folder first, or an old jar ran again): everything that is
 *       only in the old folder is moved over, one renamed item at a time; anything both have stays in the old folder
 *       untouched (the new one wins). Old folders left empty are removed.</li>
 * </ul>
 * Never copies, never overwrites, never deletes a file.
 */
public final class CakeSeriesDir {
	/** The folder in the game folder that holds every Cake mod's own folders. */
	public static final String ROOT = "cakeseries";

	private static final Map<Path, Path> DECIDED = new ConcurrentHashMap<>();

	private CakeSeriesDir() {}

	/**
	 * The folder to use for {@code name} (e.g. {@code "cakemap"}, {@code "cakemap-export"}). Creates only the
	 * {@code cakeseries} folder, and only when it moves something in.
	 *
	 * @param log gets one line when something was moved or had to stay
	 */
	public static Path of(Path gameDir, String name, Consumer<String> log) {
		Path key = gameDir.toAbsolutePath().normalize().resolve(ROOT).resolve(name);
		return DECIDED.computeIfAbsent(key, k -> decide(gameDir, name, log));
	}

	private static Path decide(Path gameDir, String name, Consumer<String> log) {
		Path dir = gameDir.resolve(ROOT).resolve(name);
		Path old = gameDir.resolve(name);
		if (!Files.isDirectory(old, LinkOption.NOFOLLOW_LINKS)) {
			return dir;
		}
		String where = name + "/ to " + ROOT + "/" + name + "/";
		if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
			try {
				Files.createDirectories(dir.getParent());
				Files.move(old, dir, StandardCopyOption.ATOMIC_MOVE);
				log.accept("Moved " + where);
				return dir;
			} catch (IOException | RuntimeException e) {
				log.accept("Couldn't move " + where + " (" + e + "); still using " + name + "/, will try again on the next start");
				return old;
			}
		}
		if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
			return dir; // a file where the folder should be: leave both alone, the mod reports its own error
		}
		int[] count = new int[2]; // moved, kept
		moveMissing(old, dir, count);
		removeIfEmpty(old);
		if (count[0] > 0) {
			log.accept("Moved " + count[0] + " item(s) from " + where);
		}
		if (count[1] > 0) {
			log.accept("Kept " + count[1] + " item(s) in " + name + "/ that " + ROOT + "/" + name + "/ already has (nothing overwritten)");
		}
		return dir;
	}

	/** Moves every child of {@code from} that {@code to} lacks; goes into folders both have. */
	private static void moveMissing(Path from, Path to, int[] count) {
		List<Path> children = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(from)) {
			stream.forEach(children::add);
		} catch (IOException | RuntimeException e) {
			count[1]++;
			return;
		}
		for (Path child : children) {
			Path target = to.resolve(child.getFileName().toString());
			if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
				try {
					Files.move(child, target, StandardCopyOption.ATOMIC_MOVE);
					count[0]++;
				} catch (IOException | RuntimeException e) {
					count[1]++;
				}
			} else if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS) && Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
				moveMissing(child, target, count);
				removeIfEmpty(child);
			} else {
				count[1]++;
			}
		}
	}

	private static void removeIfEmpty(Path folder) {
		try {
			Files.delete(folder); // only succeeds on an empty folder
		} catch (IOException | RuntimeException ignored) {
			// not empty (something stayed) or in use: leave it
		}
	}
}
