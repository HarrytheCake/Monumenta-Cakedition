package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.shared.FolderStorage;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.Value;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** M7: the preview of a folder's settings and the new profile made from the ticked ones. */
class FirstImportTest {
	private static final String VANILLA = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options", hub: false, shareAs: "minecraft",
			  sections: [ { title: "Video", options: [ { key: "fov", type: "float", min: -1, max: 1, scale: 40, offset: 70 } ] },
			              { title: "Controls", options: [ { key: "autoJump", type: "bool" } ] } ] }
			""";
	private static final String ZOOM = """
			{ mod: "zoommod", title: "Zoom Mod", versions: ">=2 <3", file: "config/zoommod.json", type: "json",
			  options: [ { key: "zoom", type: "int" }, { key: "energy", type: "int", gameplay: true },
			             { key: "fps", type: "int", device: true }, { key: "motd", type: "string" } ] }
			""";
	private static final Instant OPTIONS_TIME = Instant.parse("2026-12-01T10:00:00Z");
	private static final Instant ZOOM_TIME = Instant.parse("2026-12-02T10:00:00Z");
	private static final Instant NOW = Instant.parse("2026-12-15T12:00:00Z");

	@TempDir Path root;

	private Path game;
	private Path cake;

	private static Map<String, ConfigMap> maps() {
		List<ConfigMaps.Source> sources = List.of(new ConfigMaps.Source("minecraft-shared", "minecraft-shared.json5", VANILLA),
				new ConfigMaps.Source("zoommod", "zoommod.json5", ZOOM));
		var loaded = ConfigMaps.load(sources);
		assertEquals(List.of(), loaded.problems());
		return loaded.maps();
	}

	private void file(String rel, String text, Instant time) throws IOException {
		Path p = game.resolve(rel);
		Files.createDirectories(p.getParent());
		Files.writeString(p, text);
		Files.setLastModifiedTime(p, FileTime.from(time));
	}

	/** A Prism-style instance "Tech Pack" with options, a key binding, zoommod 2.4 and its config. */
	private OfflineSettings.Read source() throws IOException {
		Path instance = root.resolve("instances/TechPack");
		Files.createDirectories(instance);
		Files.writeString(instance.resolve("instance.cfg"), "InstanceType=OneSix\nname=Tech Pack\n");
		game = instance.resolve(".minecraft");
		cake = root.resolve("cake");
		file("options.txt", "version:3700\nautoJump:false\nfov:0.25\nkey_key.jump:key.keyboard.space\nkey_key.zoommod.zoom:key.keyboard.c\n",
				OPTIONS_TIME);
		file("config/zoommod.json", "{ \"zoom\": 4, \"energy\": 9000, \"fps\": 60, \"motd\": \"" + "x".repeat(300) + "\" }", ZOOM_TIME);
		Jars.fabric("zoommod", "2.4").write(game.resolve("mods/zoommod.jar"));
		return OfflineSettings.read(game, maps(), "1.20.4");
	}

	private static FirstImport.Preview preview(OfflineSettings.Read r) {
		// this instance: vanilla options and the jump key, no Zoom Mod
		return FirstImport.preview(r, InstanceName.of(r.game()), Set.of("minecraft:autoJump", "minecraft:fov", "minecraft:key.jump"),
				name -> name.equals("key.jump") ? "key.categories.movement" : null);
	}

	/** Every file under the folder with its bytes and time, to show the import changed nothing there. */
	private static Map<String, String> snapshot(Path dir) throws IOException {
		Map<String, String> out = new TreeMap<>();
		try (Stream<Path> s = Files.walk(dir)) {
			for (Path p : s.filter(Files::isRegularFile).toList()) {
				out.put(dir.relativize(p).toString(), java.util.Arrays.hashCode(Files.readAllBytes(p)) + "@" + Files.getLastModifiedTime(p));
			}
		}
		return out;
	}

	@Test void thePreviewListsWhatTheFolderBringsAndWhatThisInstanceLacks() throws IOException {
		var p = preview(source());
		assertEquals("Tech Pack", p.source(), "the launcher's own name, not the folder's");
		assertEquals("Tech Pack (Fabric)", p.by());
		var items = p.byId();
		assertEquals(Set.of("minecraft:autoJump", "minecraft:fov", "minecraft:key.jump", "minecraft:key.zoommod.zoom", "zoommod:zoom",
				"zoommod:fps", "zoommod:motd"), items.keySet(), "gameplay (energy) never read");
		assertTrue(items.get("minecraft:autoJump").here());
		assertFalse(items.get("zoommod:zoom").here(), "Zoom Mod isn't in this instance: kept for the others");
		assertFalse(items.get("minecraft:key.zoommod.zoom").here());
		assertEquals(4, p.notHere());
		assertEquals(2, p.count(Group.KEYS));
		assertEquals(2, p.count(Group.VANILLA));
		assertEquals(3, p.count(Group.MODS));
		assertEquals(List.of("minecraft", "keys", "key.categories.movement"), items.get("minecraft:key.jump").folders(),
				"a binding gets this game's category");
		assertEquals(List.of("minecraft", "keys"), items.get("minecraft:key.zoommod.zoom").folders(), "unknown here: at the top");
		assertEquals("minecraft", items.get("minecraft:fov").folders().get(0));
		assertEquals(List.of("mods", "zoommod"), items.get("zoommod:zoom").folders().subList(0, 2));
		assertTrue(items.get("zoommod:fps").local().device());
	}

	@Test void createMakesAnOrdinaryProfileFromTheTickedSettingsAndLeavesTheSourceAlone() throws IOException {
		var p = preview(source());
		var before = snapshot(game.getParent());
		FolderStorage storage = new FolderStorage(cake);
		List<String> chosen = new ArrayList<>(p.byId().keySet());
		chosen.remove("minecraft:autoJump");  // unticked by the player

		var made = FirstImport.create(storage, p, chosen, "Tech Pack", NOW);

		assertEquals("Tech Pack", made.name());
		assertEquals(List.of("zoommod:motd"), made.left(), "a text over 256 characters is left out");
		assertEquals(4, made.shared());
		assertEquals(1, made.device());
		Profile saved = storage.read("Tech Pack");
		assertNotNull(saved);
		assertEquals(Set.of("minecraft:fov", "minecraft:key.jump", "minecraft:key.zoommod.zoom", "zoommod:zoom"), saved.settings.keySet());
		assertEquals(Value.number(80), saved.settings.get("minecraft:fov").value(), "vanilla values in the profile's units");
		Profile.Entry zoom = saved.settings.get("zoommod:zoom");
		assertEquals(Value.number(4), zoom.value());
		assertEquals(ZOOM_TIME, zoom.changed(), "the source file's time");
		assertEquals("Tech Pack (Fabric)", zoom.by());
		assertEquals(OPTIONS_TIME, saved.settings.get("minecraft:key.jump").changed());
		assertEquals(Map.of("zoommod:fps", saved.device.get(storage.deviceId()).get("zoommod:fps")), saved.device.get(storage.deviceId()),
				"device-only by default: this PC's part");
		assertTrue(saved.deviceOnly.isEmpty(), "no hand marks");
		for (Group g : Group.values()) {
			assertTrue(saved.group(g));
		}
		assertEquals(before, snapshot(game.getParent()), "the source folder is never written");
	}

	@Test void aNameTakenOrNotAllowedMakesNothing() throws IOException {
		var p = preview(source());
		FolderStorage storage = new FolderStorage(cake);
		storage.create(new Profile("Main"));
		var ids = p.byId().keySet();
		assertThrows(ProfileException.class, () -> FirstImport.create(storage, p, ids, "main", NOW), "names are unique, case ignored");
		assertThrows(ProfileException.class, () -> FirstImport.create(storage, p, ids, "a/b", NOW));
		assertThrows(ProfileException.class, () -> FirstImport.create(storage, p, ids, " ", NOW));
		assertEquals(List.of("Main"), storage.list());
		assertEquals(0, storage.read("Main").settingCount(), "never merged into a profile that exists");
	}

	@Test void aFileTimeInTheFutureBecomesNow() throws IOException {
		var r = source();
		Files.setLastModifiedTime(game.resolve("config/zoommod.json"), FileTime.from(NOW.plusSeconds(86400)));
		var p = preview(OfflineSettings.read(game, maps(), "1.20.4"));
		FolderStorage storage = new FolderStorage(cake);
		FirstImport.create(storage, p, List.of("zoommod:zoom"), "X", NOW);
		assertEquals(NOW, storage.read("X").settings.get("zoommod:zoom").changed());
		assertNotNull(r);
	}

	@Test void nothingChosenMakesAnEmptyProfile() throws IOException {
		var p = preview(source());
		FolderStorage storage = new FolderStorage(cake);
		var made = FirstImport.create(storage, p, List.of(), "Empty", NOW);
		assertEquals(0, made.count());
		assertEquals(0, storage.read("Empty").settingCount());
	}

	@Test void theDefaultNameIsTheSourcesMadeFitForAFile() {
		assertEquals("Tech Pack", FirstImport.defaultName("Tech Pack", List.of()));
		assertEquals("Tech Pack (2)", FirstImport.defaultName("Tech Pack", List.of("tech pack")));
		assertEquals("Tech Pack (3)", FirstImport.defaultName("Tech Pack", List.of("Tech Pack", "Tech Pack (2)")));
		assertEquals("A B C", FirstImport.defaultName("A:B/C", List.of()));
		assertEquals("Pack", FirstImport.defaultName("  Pack...  ", List.of()));
		assertEquals("Imported", FirstImport.defaultName("???", List.of()));
		assertEquals("Imported", FirstImport.defaultName("CON", List.of()), "a name Windows keeps");
		assertEquals("Imported", FirstImport.defaultName(null, List.of()));
		String longName = FirstImport.defaultName("x".repeat(100), List.of("x".repeat(58)));
		assertTrue(longName.length() <= 64, longName);
		assertNull(io.github.harrythecake.cakeconfighub.shared.Storage.nameProblem(longName));
	}

	@Test void byNamesTheLoaderOnlyWhenTheScanCouldTell() {
		assertEquals("Pack", FirstImport.by("Pack", null));
		var unknown = new OfflineMods.Scan(true, Map.of(), OfflineMods.Loader.UNKNOWN, 0, List.of(), false, List.of());
		assertEquals("Pack", FirstImport.by("Pack", unknown));
		var neo = new OfflineMods.Scan(true, Map.of(), OfflineMods.Loader.NEOFORGE, 3, List.of(), false, List.of());
		assertEquals("Pack (NeoForge)", FirstImport.by("Pack", neo));
	}

	@Test void progressCountsJarsAndBackStopsTheScan() throws IOException {
		game = root.resolve("g");
		Files.createDirectories(game);
		Files.writeString(game.resolve("options.txt"), "autoJump:true\n");
		for (int i = 0; i < 5; i++) {
			Jars.fabric("mod" + i, "1.0").write(game.resolve("mods/mod" + i + ".jar"));
		}
		Progress progress = new Progress();
		var r = OfflineSettings.read(game, maps(), "1.20.4", progress);
		assertEquals(5, progress.total());
		assertEquals(5, progress.done());
		assertEquals(Progress.Stage.SETTINGS, progress.stage());
		assertFalse(r.mods().incomplete());

		Progress back = new Progress();
		back.cancel();
		var cut = OfflineMods.scan(game, back);
		assertTrue(cut.incomplete());
		assertEquals(List.of("cancelled"), cut.problems());
		assertEquals(0, back.done());
	}

	@Test void instanceNamesFromLaunchersAndFolders() throws IOException {
		Path prism = root.resolve("instances/Folder Name");
		Files.createDirectories(prism.resolve(".minecraft"));
		Files.writeString(prism.resolve("instance.cfg"), "[General]\nname=§cRed §lPack‮\n");
		assertEquals("Red Pack", InstanceName.of(prism.resolve(".minecraft")), "formatting codes and bidi overrides removed");

		Path curse = root.resolve("curseforge/Instances/All the Mods");
		Files.createDirectories(curse);
		Files.writeString(curse.resolve("minecraftinstance.json"), "{ \"name\": \"All the Mods 9\", \"gameVersion\": \"1.20.1\" }");
		assertEquals("All the Mods 9", InstanceName.of(curse));

		Path modrinth = root.resolve("ModrinthApp/profiles/Fabulously Optimized");
		Files.createDirectories(modrinth);
		assertEquals("Fabulously Optimized", InstanceName.of(modrinth));

		Path official = root.resolve("Roaming/.minecraft");
		Files.createDirectories(official);
		assertEquals("Minecraft", InstanceName.of(official), "never the folder around the official launcher's .minecraft");

		Path gd = root.resolve("gdlauncher/instances/Carbon Pack/instance");
		Files.createDirectories(gd);
		assertEquals("Carbon Pack", InstanceName.of(gd));

		Path broken = root.resolve("instances/Broken");
		Files.createDirectories(broken.resolve("minecraft"));
		Files.writeString(broken.resolve("instance.cfg"), "name=\n");
		assertEquals("Broken", InstanceName.of(broken.resolve("minecraft")), "an empty name falls back to the folder");

		Path longOne = root.resolve("instances/L");
		Files.createDirectories(longOne.resolve(".minecraft"));
		Files.writeString(longOne.resolve("instance.cfg"), "name=" + "n".repeat(200) + "\n");
		assertEquals(InstanceName.MAX, InstanceName.of(longOne.resolve(".minecraft")).length());
	}

	@Test void countsLine() throws IOException {
		assertEquals("2 keys, 2 vanilla, 3 mods", FirstImport.counts(preview(source())));
	}

	static Set<String> ids(List<FirstImport.Item> items) {
		return items.stream().map(FirstImport.Item::id).collect(Collectors.toSet());
	}
}
