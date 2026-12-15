package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.shared.Limits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static io.github.harrythecake.cakeconfighub.shared.discovery.LauncherDiscovery.Layout.*;
import static org.junit.jupiter.api.Assertions.*;

class LauncherDiscoveryTest {
	@TempDir Path root;
	private LauncherLocations loc;
	private Path current;

	@BeforeEach void setup() throws IOException {
		loc = LauncherLocations.of("Windows 11", root, Map.of("APPDATA", root.resolve("Roaming").toString()));
		current = Files.createDirectory(root.resolve("New game"));
	}

	private Path game(String name) throws IOException {
		Path dir = Files.createDirectories(root.resolve(name));
		Files.createDirectory(dir.resolve("logs"));
		Files.createFile(dir.resolve("options.txt"));
		return dir;
	}

	private LauncherDiscovery.Result discover() {
		return LauncherDiscovery.discover(current, loc);
	}

	private LauncherDiscovery.Candidate check(LauncherDiscovery.Result result, Path path, LauncherDiscovery.Layout expected) {
		var matches = result.candidates().stream().filter(c -> c.game().path().equals(path)).toList();
		assertEquals(1, matches.size(), path.toString());
		assertEquals(expected, matches.get(0).layout());
		return matches.get(0);
	}

	@Test void defaultAndCustomOfficialProfilesAreDeduplicated() throws IOException {
		Path vanilla = game("Roaming/.minecraft");
		current = game("Custom/我的世界");
		String path = current.toString().replace('\\', '/');
		Files.writeString(vanilla.resolve("launcher_profiles.json"), """
				{"profiles":{"default":{},"a":{"gameDir":"%s"},"b":{"gameDir":"%s/."},"old":{"gameDir":"relative"}}}
				""".formatted(path, path));
		var result = discover();
		assertFalse(result.incomplete());
		assertEquals(2, result.candidates().size());
		assertTrue(check(result, current, VANILLA).current());
		assertFalse(check(result, vanilla, VANILLA).current());
	}

	@Test void neighboringPortablePrismAndOtherLaunchersCoexist() throws IOException {
		current = game("Portable/instances/Active/.minecraft");
		Files.createFile(current.getParent().resolve("instance.cfg"));
		Files.createFile(current.getParent().resolve("mmc-pack.json"));
		Files.createFile(root.resolve("Portable/prismlauncher.cfg"));
		Path multi = game("Roaming/MultiMC/instances/M/minecraft");
		Path curse = game("curseforge/minecraft/Instances/C");
		Path modrinth = game("Roaming/ModrinthApp/profiles/M");
		Path legacy = game("Roaming/com.modrinth.theseus/profiles/L");
		Path at = game("Roaming/ATLauncher/instances/AT");
		Path gd = game("Roaming/gdlauncher_carbon/data/instances/G/instance");
		Files.createFile(gd.getParent().resolve("instance.json"));
		Path oldGd = game("Roaming/gdlauncher_next/instances/Legacy");
		var result = discover();
		assertEquals(8, result.candidates().size());
		assertTrue(check(result, current, PRISM).current());
		check(result, multi, MULTIMC);
		check(result, curse, CURSEFORGE);
		check(result, modrinth, MODRINTH);
		check(result, legacy, MODRINTH);
		check(result, at, ATLAUNCHER);
		check(result, gd, GDLAUNCHER);
		check(result, oldGd, GDLAUNCHER);
	}

	@Test void prismAndMultiMcRespectInstanceDirOverrides() throws IOException {
		Path prism = game("Roaming/PrismLauncher/My packs/A/.minecraft");
		game("Roaming/PrismLauncher/instances/Unused/.minecraft");
		Files.writeString(loc.data().resolve("PrismLauncher/prismlauncher.cfg"), "[General]\nInstanceDir=My packs\n");
		Path multi = game("Another path/B/minecraft");
		Files.writeString(Files.createDirectories(loc.data().resolve("MultiMC")).resolve("multimc.cfg"),
				"InstanceDir=" + root.resolve("Another path") + "\n");
		var result = discover();
		assertEquals(3, result.candidates().size());
		check(result, prism, PRISM);
		check(result, multi, MULTIMC);
	}

	@Test void isolatedAndSharedVersionsInPortableRoot() throws IOException {
		Path shared = game("Portable/.minecraft");
		current = game("Portable/.minecraft/versions/Isolated");
		Files.createDirectory(current.resolve(".hmcl"));
		Path pcl = game("Portable/.minecraft/versions/另一个");
		Files.createFile(Files.createDirectory(pcl.resolve("PCL")).resolve("Setup.ini"));
		Files.createDirectories(shared.resolve("versions/Shared/PCL"));
		var result = discover();
		assertEquals(3, result.candidates().size());
		check(result, shared, VANILLA);
		check(result, current, HMCL);
		check(result, pcl, PCL2);
		assertEquals(3, LauncherDiscovery.browse(root.resolve("Portable")).candidates().size());
	}

	@Test void currentVersionInDefaultRootAppearsOnlyOnce() throws IOException {
		current = game("Roaming/.minecraft/versions/Standalone");
		var result = discover();
		assertEquals(1, result.candidates().size());
		assertTrue(check(result, current, ISOLATED).current());
	}

	@Test void manualSelectionDoesNotFollowExternalProfileRedirectsOrRecurse() throws IOException {
		Path inside = game("Selected/My instance/.minecraft");
		Path outside = game("Outside");
		Files.writeString(root.resolve("Selected/launcher_profiles.json"),
				"{profiles:{one:{gameDir:'" + outside.toString().replace('\\', '/') + "'}}}");
		game("Selected/Archive/Copy/.minecraft");
		for (String selection : new String[]{"Selected", "Selected/My instance", "Selected/My instance/.minecraft"}) {
			var result = LauncherDiscovery.browse(root.resolve(selection));
			assertEquals(1, result.candidates().size());
			assertEquals(inside, result.candidates().get(0).game().path());
		}
	}

	@Test void malformedAndOversizeProfilesDoNotPreventOtherLaunchers() throws IOException {
		Path vanilla = game("Roaming/.minecraft");
		Files.writeString(vanilla.resolve("launcher_profiles.json"), "{invalid");
		Files.writeString(vanilla.resolve("launcher_profiles_microsoft_store.json"), " ".repeat((int) Limits.STATE_BYTES + 1));
		Path pack = game("Roaming/ModrinthApp/profiles/Other");
		var result = discover();
		assertTrue(result.incomplete());
		check(result, pack, MODRINTH);
		check(result, vanilla, VANILLA);
	}

	@Test void linuxAndMacLocationsAndOverrides() throws IOException {
		loc = LauncherLocations.of("Linux", root, Map.of("XDG_DATA_HOME", root.resolve("data").toString(),
				"THESEUS_CONFIG_DIR", root.resolve("custom").toString()));
		Path prism = game(".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances/P/.minecraft");
		Path modrinth = game("custom/profiles/M");
		Path multi = game("data/multimc/instances/M/.minecraft");
		Path vanilla = game(".minecraft");
		var result = discover();
		check(result, prism, PRISM);
		check(result, modrinth, MODRINTH);
		check(result, multi, MULTIMC);
		check(result, vanilla, VANILLA);
		loc = LauncherLocations.of("Mac OS X", root, Map.of());
		Path macGame = game("Library/Application Support/minecraft");
		check(discover(), macGame, VANILLA);
	}

	@Test void portableSelectionHonorsOnlyLocalInstanceDir() throws IOException {
		Path launcher = Files.createDirectory(root.resolve("Selected"));
		Path inside = game("Selected/Custom/Pack/.minecraft");
		game("Other/Pack/.minecraft");
		Path config = Files.writeString(launcher.resolve("prismlauncher.cfg"), "InstanceDir=Custom");
		check(LauncherDiscovery.browse(launcher), inside, PRISM);
		Files.writeString(config, "InstanceDir=../Other");
		var blocked = LauncherDiscovery.browse(launcher);
		assertTrue(blocked.incomplete());
		assertTrue(blocked.candidates().isEmpty());
	}

	@Test void sameGameInNeighborAndDefaultAndProfileListsKeepsCurrentFlag() throws IOException {
		current = game("Roaming/ModrinthApp/profiles/Active");
		Path other = game("Roaming/ModrinthApp/profiles/Other");
		Files.createDirectories(loc.vanilla());
		Files.writeString(loc.vanilla().resolve("launcher_profiles.json"),
				"{profiles:{a:{gameDir:'" + current.toString().replace('\\', '/') + "'}}}");
		var result = discover();
		assertEquals(2, result.candidates().size());
		assertTrue(check(result, current, MODRINTH).current());
		check(result, other, MODRINTH);
	}

	@Test void gdLauncherCurrentDiscoversPortableSibling() throws IOException {
		current = game("Portable/instances/Current/instance");
		Path sibling = game("Portable/instances/Sibling/instance");
		Files.createFile(current.getParent().resolve("instance.json"));
		Files.createFile(sibling.getParent().resolve("instance.json"));
		var result = discover();
		assertTrue(check(result, current, GDLAUNCHER).current());
		check(result, sibling, GDLAUNCHER);
	}

	@Test void manualSearchHasAnEntryBudget() throws IOException {
		Path folder = Files.createDirectory(root.resolve("Manual"));
		for (int i = 0; i < 513; i++) Files.createFile(folder.resolve("empty" + i));
		assertTrue(LauncherDiscovery.browse(folder).incomplete());
	}
}
