package io.github.harrythecake.cakewiki;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;

/**
 * A Cake mod's own folder outside {@code config/}: {@code <game>/cakeseries/<mod>/} (Cakedition ADR 0026).
 * Shared by every Cake mod: copy this file into a mod's core and change only the package line.
 *
 * <p>The first time, a folder at the old place ({@code <game>/<old name>/}) is moved there in one rename. Never a
 * copy, never a merge, never a delete: when the rename can't be done (another drive, a file in use) the old folder
 * stays in use and the move is tried again on the next start; when both folders exist the new one is used and the
 * old one is left alone.
 */
public final class CakeSeriesDir {
	/** The folder in the game folder that holds every Cake mod's own folder. */
	public static final String ROOT = "cakeseries";

	private CakeSeriesDir() {}

	/** {@link #of(Path, String, String, Consumer)} for a mod whose old folder had the mod's name. */
	public static Path of(Path gameDir, String mod, Consumer<String> log) {
		return of(gameDir, mod, mod, log);
	}

	/**
	 * The folder to use for {@code mod}. Creates nothing but the {@code cakeseries} folder (only when it moves one in).
	 *
	 * @param oldName the folder's old name directly in the game folder
	 * @param log     gets one line when a folder was moved or couldn't be
	 */
	public static Path of(Path gameDir, String mod, String oldName, Consumer<String> log) {
		Path dir = gameDir.resolve(ROOT).resolve(mod);
		Path old = gameDir.resolve(oldName);
		if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(old, LinkOption.NOFOLLOW_LINKS)) {
			return dir;
		}
		try {
			Files.createDirectories(dir.getParent());
			Files.move(old, dir, StandardCopyOption.ATOMIC_MOVE);
			log.accept("Moved " + oldName + "/ to " + ROOT + "/" + mod + "/");
			return dir;
		} catch (AtomicMoveNotSupportedException e) {
			log.accept("Couldn't move " + oldName + "/ to " + ROOT + "/" + mod + "/ in one step; still using " + oldName + "/");
		} catch (IOException | RuntimeException e) {
			log.accept("Couldn't move " + oldName + "/ to " + ROOT + "/" + mod + "/ (" + e + "); still using " + oldName + "/, will try again on the next start");
		}
		return old;
	}
}
