package io.github.harrythecake.cakewiki;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The shared {@code CakeSeriesDir} (every Cake mod has a copy; this test covers them all). */
class CakeSeriesDirTest {
	@TempDir
	Path game;

	private final List<String> log = new ArrayList<>();

	@Test
	void nothingThereGivesTheNewFolderAndCreatesNothing() {
		Path dir = CakeSeriesDir.of(game, "cakewiki", log::add);
		assertEquals(game.resolve("cakeseries").resolve("cakewiki"), dir);
		assertFalse(Files.exists(game.resolve("cakeseries")));
		assertEquals(List.of(), log);
	}

	@Test
	void oldFolderIsMovedOnceWithItsFiles() throws Exception {
		Path old = game.resolve("cakewiki").resolve("cache");
		Files.createDirectories(old);
		Files.writeString(old.resolve("page.json"), "{}");

		Path dir = CakeSeriesDir.of(game, "cakewiki", log::add);
		assertEquals("{}", Files.readString(dir.resolve("cache").resolve("page.json")));
		assertFalse(Files.exists(game.resolve("cakewiki")));
		assertEquals(1, log.size());

		assertEquals(dir, CakeSeriesDir.of(game, "cakewiki", log::add));
		assertEquals(1, log.size(), "asking again moves nothing and logs nothing");
	}

	@Test
	void bothFoldersMoveWhatIsMissingAndOverwriteNothing() throws Exception {
		// like CakeBook after a pack install: the pack's book is already in the new folder, the player's own book only in the old one
		Path oldBooks = game.resolve("cakebook").resolve("books");
		Files.createDirectories(oldBooks.resolve("mine"));
		Files.writeString(oldBooks.resolve("mine").resolve("page.md"), "my page");
		Files.createDirectories(oldBooks.resolve("cakedition"));
		Files.writeString(oldBooks.resolve("cakedition").resolve("index.md"), "old guide");
		Path newBooks = game.resolve("cakeseries").resolve("cakebook").resolve("books");
		Files.createDirectories(newBooks.resolve("cakedition"));
		Files.writeString(newBooks.resolve("cakedition").resolve("index.md"), "new guide");

		Path dir = CakeSeriesDir.of(game, "cakebook", log::add);
		assertEquals(game.resolve("cakeseries").resolve("cakebook"), dir);
		assertEquals("my page", Files.readString(newBooks.resolve("mine").resolve("page.md")));
		assertEquals("new guide", Files.readString(newBooks.resolve("cakedition").resolve("index.md")));
		assertEquals("old guide", Files.readString(oldBooks.resolve("cakedition").resolve("index.md")), "the clash stays where it was");
		assertFalse(Files.exists(oldBooks.resolve("mine")));
		assertEquals(2, log.size(), "one line for what moved, one for what stayed");
	}

	@Test
	void bothFoldersWithNothingLeftRemoveTheEmptyOldOnes() throws Exception {
		Files.createDirectories(game.resolve("cakesound").resolve("music"));
		Files.writeString(game.resolve("cakesound").resolve("music").resolve("a.ogg"), "a");
		Files.createDirectories(game.resolve("cakeseries").resolve("cakesound").resolve("music"));

		Path dir = CakeSeriesDir.of(game, "cakesound", log::add);
		assertEquals("a", Files.readString(dir.resolve("music").resolve("a.ogg")));
		assertFalse(Files.exists(game.resolve("cakesound")), "emptied old folders are removed");
	}

	@Test
	void aFileWithTheOldNameIsNotMoved() throws Exception {
		Files.writeString(game.resolve("cakewiki"), "not a folder");
		Path dir = CakeSeriesDir.of(game, "cakewiki", log::add);
		assertEquals(game.resolve("cakeseries").resolve("cakewiki"), dir);
		assertTrue(Files.isRegularFile(game.resolve("cakewiki")));
		assertEquals(List.of(), log);
	}

	@Test
	void folderNamesOtherThanTheModsKeepTheirName() throws Exception {
		Files.createDirectories(game.resolve("cakeupdater-backups").resolve("2026-12-11"));
		Path dir = CakeSeriesDir.of(game, "cakeupdater-backups", log::add);
		assertEquals(game.resolve("cakeseries").resolve("cakeupdater-backups"), dir);
		assertTrue(Files.isDirectory(dir.resolve("2026-12-11")));
		assertFalse(Files.exists(game.resolve("cakeupdater-backups")));
	}
}
