package io.github.harrythecake.cakeconfighub.shared.discovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

class GameDirectoryTest {
	@TempDir Path root;

	private Path game(String name) throws IOException {
		Path game = Files.createDirectories(root.resolve(name));
		Files.createDirectory(game.resolve("logs"));
		Files.writeString(game.resolve("options.txt"), "fov:0.5\n");
		return game;
	}

	@Test void directGameHasNoRequiredNameOrLoader() throws IOException {
		Path dir = game("游戏 1");
		assertEquals(List.of(new GameDirectory(dir, true)), GameDirectory.detect(dir));
		assertEquals("fov:0.5\n", Files.readString(dir.resolve("options.txt")));
	}

	@Test void keepsBothWrappersWithoutChoosingForThePlayer() throws IOException {
		Path plain = game("minecraft");
		Path dotted = game(".minecraft");
		assertEquals(List.of(new GameDirectory(dotted, true), new GameDirectory(plain, true)), GameDirectory.detect(root));
	}

	@Test void clientWithOnlyModSettingsCanStillBeListed() throws IOException {
		Files.createDirectory(root.resolve("resourcepacks"));
		Files.createDirectory(root.resolve("config"));
		assertEquals(List.of(new GameDirectory(root, false)), GameDirectory.detect(root));
		assertTrue(Files.notExists(root.resolve("options.txt")));
	}

	@Test void rejectsServerAndWrongMarkerTypes() throws IOException {
		for (String name : List.of("mods", "config", "logs", "options.txt")) Files.createDirectory(root.resolve(name));
		Files.createFile(root.resolve("saves"));
		assertTrue(GameDirectory.detect(root).isEmpty());
	}

	@Test void noRecursiveSearchOrLooseOptionsBackup() throws IOException {
		Files.createFile(root.resolve("options.txt"));
		game("backup/.minecraft");
		assertTrue(GameDirectory.detect(root).isEmpty());
	}

	@Test void missingAndEmptyFoldersAreNotInstances() throws IOException {
		Path missing = root.resolve(".minecraft");
		assertTrue(GameDirectory.detect(missing).isEmpty());
		Files.createDirectory(missing);
		assertTrue(GameDirectory.detect(root).isEmpty());
	}

	@Test void skipsLinkedFoldersAndOptions() throws IOException {
		Path outside = game("other");
		Path selected = Files.createDirectory(root.resolve("selected"));
		Files.createDirectory(selected.resolve("logs"));
		try {
			Files.createSymbolicLink(selected.resolve("minecraft"), outside);
			Files.createSymbolicLink(selected.resolve("options.txt"), outside.resolve("options.txt"));
		} catch (IOException | UnsupportedOperationException unavailable) {
			abort("Cannot create symbolic links: " + unavailable);
		}
		assertTrue(GameDirectory.detect(selected).isEmpty());
		assertTrue(GameDirectory.detect(selected.resolve("minecraft")).isEmpty());
	}
}
