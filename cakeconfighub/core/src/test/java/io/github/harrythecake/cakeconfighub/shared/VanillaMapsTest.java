package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The built-in vanilla maps of every version folder (`<mc>/common/.../configmaps/minecraft*.json5`, design Q11): they
 * parse, each version's maps match only that version, and setting ids meet across versions (a version may lack an
 * option, never rename it).
 */
class VanillaMapsTest {
	/** Options a version doesn't have (checked against each version's Options.processOptions, 2026-12-03). */
	private static final Set<String> NEW_IN_1_21_11 = Set.of("minecraft:invertXMouse", "minecraft:rotateWithMinecart", "minecraft:saveChatDrafts",
			"minecraft:vignette");
	private static final Map<String, Set<String>> MISSING = Map.of(
			"1.20.1", union(NEW_IN_1_21_11, Set.of("minecraft:hideSplashTexts", "minecraft:narratorHotkey", "minecraft:menuBackgroundBlurriness",
					"minecraft:japaneseGlyphVariants")),
			"1.20.4", union(NEW_IN_1_21_11, Set.of("minecraft:menuBackgroundBlurriness", "minecraft:japaneseGlyphVariants")),
			"1.21.1", NEW_IN_1_21_11,
			"1.21.11", Set.of("minecraft:graphicsMode"),
			"26.1.2", Set.of("minecraft:graphicsMode"));

	private static Set<String> union(Set<String> a, Set<String> b) {
		Set<String> out = new TreeSet<>(a);
		out.addAll(b);
		return out;
	}

	private static Map<String, List<MapSettings.Spec>> specsPerVersion() throws IOException {
		Path mod = Path.of("").toAbsolutePath().getParent();  // core/ → the mod folder
		Map<String, List<MapSettings.Spec>> out = new LinkedHashMap<>();
		try (Stream<Path> dirs = Files.list(mod)) {
			for (Path v : dirs.filter(d -> Files.isRegularFile(d.resolve("version.properties"))).sorted().toList()) {
				Path folder = v.resolve("common/src/main/resources/assets/cakeconfighub/configmaps");
				List<ConfigMaps.Source> sources = new ArrayList<>();
				for (String name : List.of("minecraft.json5", "minecraft-shared.json5")) {
					Path f = folder.resolve(name);
					assertTrue(Files.isRegularFile(f), v.getFileName() + " has " + name);
					sources.add(new ConfigMaps.Source(name.replace(".json5", ""), name, Files.readString(f, StandardCharsets.UTF_8)));
				}
				ConfigMaps.Loaded loaded = ConfigMaps.load(sources);
				assertEquals(List.of(), loaded.problems(), v.getFileName() + ": maps parse");
				String mc = v.getFileName().toString();
				List<String> problems = new ArrayList<>();
				List<MapSettings.Spec> specs = MapSettings.specs(loaded.maps(), id -> true, id -> mc, problems);
				assertEquals(List.of(), problems, mc);
				assertFalse(specs.isEmpty(), mc + ": its own maps match its version");
				String other = mc.equals("1.20.4") ? "1.21.1" : "1.20.4";
				assertTrue(MapSettings.specs(loaded.maps(), id -> true, id -> other, new ArrayList<>()).isEmpty(),
						mc + ": its maps don't match " + other);
				out.put(mc, specs);
			}
		}
		return out;
	}

	@Test
	void everyVersionHasVanillaMapsThatParseAndMatchOnlyItself() throws IOException {
		Map<String, List<MapSettings.Spec>> per = specsPerVersion();
		assertTrue(per.keySet().containsAll(List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11", "26.1.2")), "versions: " + per.keySet());
	}

	@Test
	void settingIdsMeetAcrossVersions() throws IOException {
		Map<String, List<MapSettings.Spec>> per = specsPerVersion();
		Set<String> all = new TreeSet<>();
		per.values().forEach(l -> l.forEach(s -> all.add(s.id())));
		for (Map.Entry<String, List<MapSettings.Spec>> e : per.entrySet()) {
			Set<String> ids = e.getValue().stream().map(MapSettings.Spec::id).collect(Collectors.toSet());
			Set<String> lacking = new TreeSet<>(all);
			lacking.removeAll(ids);
			assertEquals(new TreeSet<>(MISSING.getOrDefault(e.getKey(), Set.of())), lacking, e.getKey() + " lacks only what it doesn't have");
		}
		// the same id is the same kind of value and device rule everywhere
		Map<String, MapSettings.Spec> first = new LinkedHashMap<>();
		per.values().forEach(l -> l.forEach(s -> {
			MapSettings.Spec f = first.putIfAbsent(s.id(), s);
			if (f != null) {
				assertEquals(f.option().kind, s.option().kind, s.id() + " type");
				assertEquals(f.option().share.device(), s.option().share.device(), s.id() + " device");
			}
		}));
	}
}
