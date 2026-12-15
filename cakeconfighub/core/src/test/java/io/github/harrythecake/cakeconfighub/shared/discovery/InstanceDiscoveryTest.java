package io.github.harrythecake.cakeconfighub.shared.discovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstanceDiscoveryTest {
	@TempDir Path root;

	private Path played(String name) throws IOException {
		Path path = Files.createDirectories(root.resolve(name));
		Files.createDirectory(path.resolve("saves"));
		Files.createFile(path.resolve("options.txt"));
		return path;
	}

	@Test void portableInstallFindsNeighborsWithoutScanningOtherLaunchers() throws IOException {
		Path current = played("Portable Launcher/instances/我的世界/.minecraft");
		Path b = played("Portable Launcher/instances/B/minecraft");
		Path a = played("Portable Launcher/instances/A/.minecraft");
		played("Other/instances/C/.minecraft");
		played("Portable Launcher/instances/archives/copy/.minecraft");
		var result = InstanceDiscovery.discover(current.resolve("."), 20);
		assertEquals(new GameDirectory(current, true), result.current());
		assertEquals(List.of(new GameDirectory(a, true), new GameDirectory(b, true)), result.neighbors());
		assertFalse(result.incomplete());
	}

	@Test void directGameUnderProfilesIsNotRepeated() throws IOException {
		Path current = played("profiles/Current");
		Path neighbor = played("profiles/Other");
		var result = InstanceDiscovery.discover(current, 20);
		assertEquals(new GameDirectory(current, true), result.current());
		assertEquals(List.of(new GameDirectory(neighbor, true)), result.neighbors());
	}

	@Test void newGameIsIncludedBeforeAnySettingsExist() throws IOException {
		Path current = Files.createDirectories(root.resolve("Instances/New/minecraft"));
		Path neighbor = played("Instances/Old");
		var result = InstanceDiscovery.discover(current, 20);
		assertEquals(new GameDirectory(current, false), result.current());
		assertEquals(List.of(new GameDirectory(neighbor, true)), result.neighbors());
		assertTrue(Files.notExists(current.resolve("options.txt")));
	}

	@Test void standaloneGameDoesNotTriggerParentSearch() throws IOException {
		Path current = played("home/.minecraft");
		played("home/backup");
		played("home/instances/Other");
		var result = InstanceDiscovery.discover(current, 1);
		assertEquals(new GameDirectory(current, true), result.current());
		assertTrue(result.neighbors().isEmpty());
		assertFalse(result.incomplete());
	}

	@Test void capCountsNonGamesAndNeverLosesCurrent() throws IOException {
		Path current = played("instances/Current");
		Files.createFile(root.resolve("instances/notes"));
		Files.createDirectory(root.resolve("instances/empty"));
		var limited = InstanceDiscovery.discover(current, 2);
		assertTrue(limited.incomplete());
		assertEquals(new GameDirectory(current, true), limited.current());
		assertTrue(limited.neighbors().isEmpty());
		assertFalse(InstanceDiscovery.discover(current, 3).incomplete());
	}

	@Test void scanStopsAtDirectNeighborsEvenWhenFolderIsNamedInstances() throws IOException {
		Path current = played("instances/Pack/run");
		played("instances/Other");
		assertTrue(InstanceDiscovery.discover(current, 20).neighbors().isEmpty());
	}
}
