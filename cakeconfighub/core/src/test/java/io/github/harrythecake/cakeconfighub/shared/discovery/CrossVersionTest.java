package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.shared.FolderStorage;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.Value;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * M9: folders written by other Minecraft versions, read with this version's maps. The rules ({@link CrossVersion}) and
 * the misfits (values this version can't take) come from reading every local instance, 1.8.9–26.1.2; the option lines
 * are this version's own (minecraft-shared.json5 / minecraft.json5).
 */
class CrossVersionTest {
	private static final String MAP = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options", hub: false, shareAs: "minecraft",
			  options: [
			    { key: "soundDevice", type: "string", pattern: "\\"[^\\\\p{Cntrl}\\u00a7]{0,250}\\"", device: true },
			    { key: "lang", type: "string", pattern: "[a-z]{2,4}(_[a-z0-9]{2,4})?" },
			    { key: "guiScale", type: "int", min: 0, max: 6 },
			    { key: "renderDistance", type: "int", min: 2, max: 32, device: true },
			    { key: "fov", type: "float", min: -1, max: 1, scale: 40, offset: 70 },
			  ] }
			""";

	@TempDir Path root;
	List<MapSettings.Spec> specs;

	@BeforeEach
	void maps() {
		var loaded = ConfigMaps.load(List.of(new ConfigMaps.Source("minecraft-shared", "minecraft-shared.json5", MAP)));
		assertEquals(List.of(), loaded.problems());
		specs = MapSettings.specs(loaded.maps(), id -> true, id -> "1.20.4", new ArrayList<>());
	}

	private Path game(String name, String options) throws IOException {
		Path game = Files.createDirectories(root.resolve(name + "/.minecraft"));
		Files.writeString(game.resolve("options.txt"), options);
		return game;
	}

	private static Map<String, LocalSettings.Local> byId(OfflineSettings.Read read) {
		return read.settings().stream().collect(Collectors.toMap(LocalSettings.Local::id, l -> l));
	}

	@Test void rules() {
		assertEquals(Value.text("en_us"), CrossVersion.normalize("minecraft:lang", Value.text("en_US")));
		assertEquals(Value.text("zh_cn"), CrossVersion.normalize("minecraft:lang", Value.text("zh_CN")));
		Value modern = Value.text("en_us");
		assertSame(modern, CrossVersion.normalize("minecraft:lang", modern), "already lower case: unchanged");
		Value odd = Value.text("EN US!");
		assertSame(odd, CrossVersion.normalize("minecraft:lang", odd), "not a language code: left as it is (a misfit then)");
		assertEquals(Value.text("\"\""), CrossVersion.normalize("minecraft:soundDevice", Value.text("")));
		Value device = Value.text("\"OpenAL Soft on Speakers\"");
		assertSame(device, CrossVersion.normalize("minecraft:soundDevice", device));
		Value other = Value.text("en_US");
		assertSame(other, CrossVersion.normalize("somemod:lang", other), "only Minecraft's own options");
		assertNull(CrossVersion.normalize("minecraft:lang", null));
	}

	@Test void a1_12FolderComesInThisVersionsForm() throws IOException {
		var read = OfflineSettings.read(game("Old Pack", "lang:en_US\nfov:0.0\nguiScale:2\nrenderDistance:8\n"), specs, Map.of());
		var s = byId(read);
		assertEquals(Value.text("en_us"), s.get("minecraft:lang").value());
		assertEquals(Map.of(), read.misfits(), "everything fits once converted");
	}

	@Test void a1_19FolderSoundDeviceDefault() throws IOException {
		var read = OfflineSettings.read(game("1.19 Pack", "version:3120\nsoundDevice:\n"), specs, Map.of());
		assertEquals(Value.text("\"\""), byId(read).get("minecraft:soundDevice").value(), "the system default, as this version writes it");
		assertFalse(read.misfits().containsKey("minecraft:soundDevice"));
	}

	@Test void valuesThisVersionCantTakeAreMisfitsWithTheReason() throws IOException {
		// a newer Minecraft on a big screen (GUI scale 8) and an OptiFine pack (render distance 40)
		var read = OfflineSettings.read(game("New Pack", "version:4790\nguiScale:8\nrenderDistance:40\nlang:en_us\n"), specs, Map.of());
		assertEquals(Set.of("minecraft:guiScale", "minecraft:renderDistance"), read.misfits().keySet());
		assertTrue(read.misfits().get("minecraft:guiScale").contains("8"), read.misfits().get("minecraft:guiScale"));
		assertEquals(Value.number(8), byId(read).get("minecraft:guiScale").value(), "the value itself is kept as read");
		var preview = FirstImport.preview(read, "New Pack", Set.of("minecraft:guiScale", "minecraft:lang"), x -> null);
		var items = preview.byId();
		assertNotNull(items.get("minecraft:guiScale").misfit());
		assertNull(items.get("minecraft:lang").misfit());
	}

	@Test void aTickedMisfitStillGoesIntoTheProfileForInstancesThatCanTakeIt() throws Exception {
		var read = OfflineSettings.read(game("New Pack", "guiScale:8\nlang:en_us\n"), specs, Map.of());
		var preview = FirstImport.preview(read, "New Pack", Set.of(), x -> null);
		FolderStorage storage = new FolderStorage(root.resolve("cake"));
		FirstImport.create(storage, preview, Set.of("minecraft:guiScale", "minecraft:lang"), "New Pack", Instant.now());
		Profile p = storage.read("New Pack");
		assertEquals(Value.number(8), p.settings.get("minecraft:guiScale").value());
		assertEquals(Value.text("en_us"), p.settings.get("minecraft:lang").value());
	}
}
