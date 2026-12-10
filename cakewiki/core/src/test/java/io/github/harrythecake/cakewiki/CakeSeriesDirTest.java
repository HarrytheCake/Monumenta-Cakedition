package io.github.harrythecake.cakewiki;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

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
		assertEquals(1, log.size(), "the second start moves nothing");
	}

	@Test
	void bothFoldersKeepTheNewOneAndLeaveTheOldAlone() throws Exception {
		Files.createDirectories(game.resolve("cakewiki"));
		Files.writeString(game.resolve("cakewiki").resolve("old.txt"), "old");
		Path dir = game.resolve("cakeseries").resolve("cakewiki");
		Files.createDirectories(dir);

		assertEquals(dir, CakeSeriesDir.of(game, "cakewiki", log::add));
		assertEquals("old", Files.readString(game.resolve("cakewiki").resolve("old.txt")));
		assertFalse(Files.exists(dir.resolve("old.txt")));
		assertEquals(List.of(), log);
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
	void anOldNameOtherThanTheModsIsMoved() throws Exception {
		Files.createDirectories(game.resolve("cakeupdater-backups"));
		Path dir = CakeSeriesDir.of(game, "cakeupdater", "cakeupdater-backups", log::add);
		assertEquals(game.resolve("cakeseries").resolve("cakeupdater"), dir);
		assertTrue(Files.isDirectory(dir));
		assertFalse(Files.exists(game.resolve("cakeupdater-backups")));
	}
}
