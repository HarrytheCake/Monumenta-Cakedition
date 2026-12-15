package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigFile;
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
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The first wave of mod share maps (S4, design Q12) in every version's jar (common + one loader part, as the built jar
 * holds them): they parse, the maps of one mod never give one setting id twice for a mod version, every option reads a
 * value from a real config file of that mod version (samples in {@code test/resources/modconfigs/<case>/}, copied from
 * the author's instances with comments and per-instance values removed), and setting ids meet across versions and
 * loaders.
 */
class ModMapsTest {
	private static final Path MOD = Path.of("").toAbsolutePath().getParent();
	private static final Path SAMPLES = Path.of("src/test/resources/modconfigs").toAbsolutePath();

	/** A sample: Minecraft version, loader, mod id, mod version, from the folder name {@code <mc>-<loader>-<mod>-<version>}. */
	private record Case(String folder, String mc, String loader, String mod, String version) {
		static Case of(String folder) {
			String[] p = folder.split("-");
			String mod = String.join("-", java.util.Arrays.copyOfRange(p, 2, p.length - 1));
			return new Case(folder, p[0], p[1], mod, p[p.length - 1]);
		}
	}

	/** Options a sample doesn't have (the mod version lacks them; the map's range still covers it). */
	private static final Map<String, Set<String>> MISSING_IN_SAMPLE = Map.of(
			"1.21.1-neoforge-jei-19.27.0.340", Set.of("jei:bookmarkList.bookmarkOutputAsRecipe"),
			"1.21.1-neoforge-jei-19.25.0.322", Set.of("jei:bookmarkList.bookmarkOutputAsRecipe"));

	/** Ids each mod's maps must give on every version and loader they cover (the ones players change most). */
	private static final Map<String, Set<String>> CORE = Map.of(
			"sodium", Set.of("sodium:advanced.cpu_render_ahead_limit", "sodium:performance.chunk_builder_threads", "sodium:performance.use_entity_culling"),
			"sodium-extra", Set.of("sodium-extra:animation_settings.water", "sodium-extra:particle_settings.rain_splash",
					"sodium-extra:render_settings.player_name_tag", "sodium-extra:extra_settings.toasts"),
			"iris", Set.of("iris:maxShadowRenderDistance", "iris:disableUpdateMessage", "iris:colorSpace"),
			"mousetweaks", Set.of("mousetweaks:RMBTweak", "mousetweaks:LMBTweakWithItem", "mousetweaks:LMBTweakWithoutItem", "mousetweaks:WheelTweak",
					"mousetweaks:WheelSearchOrder", "mousetweaks:WheelScrollDirection", "mousetweaks:ScrollItemScaling"),
			"appleskin", Set.of("appleskin:showSaturationHudOverlay", "appleskin:showFoodValuesInTooltip", "appleskin:maxHudOverlayFlashAlpha"),
			"jade", Set.of("jade:general.displayMode", "jade:overlay.overlayScale", "jade:general.extendedReach", "jade:overlay.activeTheme"),
			"jei", Set.of("jei:cheating.giveMode", "recipeviewer:ingredientList.maxColumns", "jei:recipes.showTagRecipesEnabled",
					"jei:search.resourceLocationSearchMode", "jei:bookmarkList.dragToRearrangeBookmarksEnabled", "jei:tooltips.tagContentTooltipEnabled"),
			"zoomify", Set.of("zoomify:initialZoom", "zoomify:zoomKeyBehaviour", "zoomify:secondaryZoomAmount", "zoomify:relativeSensitivity"));

	/** Ids only one mod version has (checked by hand when this list changes). */
	private static final Set<String> SINGLE = Set.of(
			"sodium:quality.use_render_pass_optimization", "sodium:performance.use_render_pass_optimization",
			"jade:general.hideFromDebug", "jade:general.hideFromGUIs",
			// Sodium Extra 0.9 split sun_moon (not in the 1.21.11 file any more)
			"sodium-extra:detail_settings.sun", "sodium-extra:detail_settings.moon",
			// only the 1.20.4 map (the pack's pack default) lists it; 0.5.1 and 0.9 have no cloud_distance
			"sodium-extra:extra_settings.cloud_distance");

	private static String namespace(String mod) {
		return switch (mod) {
			case "embeddium" -> "sodium";
			case "embeddium_extra" -> "sodium-extra";
			case "oculus" -> "iris";
			default -> mod;
		};
	}

	/** Every map in the jar of a version and loader: common, then the loader part (a later one replaces an earlier id). */
	private static ConfigMaps.Loaded maps(String mc, String loader) throws IOException {
		List<ConfigMaps.Source> sources = new ArrayList<>();
		for (String part : List.of("common", loader)) {
			Path folder = MOD.resolve(mc).resolve(part).resolve("src/main/resources/assets/cakeconfighub/configmaps");
			sources.addAll(ConfigMaps.scan(folder, mc + "/" + part, new ArrayList<>()));
		}
		return ConfigMaps.load(sources);
	}

	private static List<String> loaders(String mc) {
		List<String> out = new ArrayList<>();
		for (String l : List.of("fabric", "forge", "neoforge")) {
			if (Files.isDirectory(MOD.resolve(mc).resolve(l))) {
				out.add(l);
			}
		}
		return out;
	}

	private static List<String> versions() throws IOException {
		try (Stream<Path> dirs = Files.list(MOD)) {
			return dirs.filter(d -> Files.isRegularFile(d.resolve("version.properties"))).map(d -> d.getFileName().toString()).sorted().toList();
		}
	}

	private static List<Case> cases() throws IOException {
		try (Stream<Path> dirs = Files.list(SAMPLES)) {
			return dirs.map(d -> Case.of(d.getFileName().toString())).sorted(java.util.Comparator.comparing(Case::folder)).toList();
		}
	}

	private static List<MapSettings.Spec> specs(Case c, List<String> problems) throws IOException {
		ConfigMaps.Loaded loaded = maps(c.mc, c.loader);
		return MapSettings.specs(loaded.maps(), id -> id.equals(c.mod), id -> c.version, problems);
	}

	@Test
	void everyJarsMapsParse() throws IOException {
		for (String mc : versions()) {
			for (String loader : loaders(mc)) {
				ConfigMaps.Loaded loaded = maps(mc, loader);
				assertEquals(List.of(), loaded.problems(), mc + " " + loader);
				assertFalse(loaded.maps().isEmpty(), mc + " " + loader);
			}
		}
	}

	@Test
	void everySampleIsReadByItsMapAndEveryOptionHasAValue() throws IOException {
		List<Case> cases = cases();
		assertTrue(cases.size() >= 40, "samples: " + cases.size());
		for (Case c : cases) {
			List<String> problems = new ArrayList<>();
			List<MapSettings.Spec> specs = specs(c, problems);
			assertEquals(List.of(), problems, c.folder + ": no id given twice");
			assertFalse(specs.isEmpty(), c.folder + ": a map covers " + c.mod + " " + c.version + " on " + c.mc + " " + c.loader);
			Set<String> allowed = MISSING_IN_SAMPLE.getOrDefault(c.folder, Set.of());
			Path game = SAMPLES.resolve(c.folder);
			for (MapSettings.Spec s : specs) {
				ConfigFile f = ConfigFile.open(s.map(), game);
				assertTrue(f.usable(), c.folder + ": " + s.map().file + " " + f.problem);
				Object v = f.read(s.option());
				if (allowed.contains(s.id())) {
					continue;
				}
				assertNotNull(v, c.folder + ": " + s.id() + " (" + s.mapId() + " / " + s.option().key + ") reads a value");
				Value shared = Convert.toShared(s.option(), v);
				assertNotNull(shared, c.folder + ": " + s.id() + " converts");
				// the sample's real value is taken back from a profile (enum lists, patterns and the plain-word default
				// for free text, security fixes 2026-12-08, must not lock out a value the mod really writes)
				assertEquals(null, Convert.fromShared(s.option(), shared).why(), c.folder + ": " + s.id() + " = " + shared + " is taken from a profile");
			}
		}
	}

	/** No bundled map lets a profile write free text (security fixes 2026-12-08): a string option has a pattern. */
	@Test
	void everyStringOptionInTheJarsHasAPattern() throws IOException {
		for (String mc : versions()) {
			for (String loader : loaders(mc)) {
				for (Map.Entry<String, io.github.harrythecake.cakeconfighub.configmap.ConfigMap> m : maps(mc, loader).maps().entrySet()) {
					for (io.github.harrythecake.cakeconfighub.configmap.ConfigMap.Option o : m.getValue().options()) {
						if (o.kind == io.github.harrythecake.cakeconfighub.configmap.ConfigMap.Kind.STRING) {
							assertNotNull(o.pattern, mc + " " + loader + " " + m.getKey() + ": " + o.key + " is free text without a pattern");
						}
					}
				}
			}
		}
	}

	@Test
	void settingIdsMeetAcrossVersionsAndLoaders() throws IOException {
		Map<String, Map<String, Set<String>>> idsPerMod = new TreeMap<>();  // namespace -> case -> ids
		for (Case c : cases()) {
			Set<String> ids = new TreeSet<>();
			for (MapSettings.Spec s : specs(c, new ArrayList<>())) {
				ids.add(s.id());
				// a cross-mod id (recipeviewer:*) of a member mod counts as the mod's own here
				CrossMod.Group cross = CrossMod.of(s.id());
				assertTrue(s.id().startsWith(namespace(c.mod) + ":") || (cross != null && cross.rank(c.mod) != Integer.MAX_VALUE),
						c.folder + ": " + s.id() + " is in " + namespace(c.mod));
			}
			idsPerMod.computeIfAbsent(namespace(c.mod), k -> new LinkedHashMap<>()).put(c.folder, ids);
		}
		assertEquals(CORE.keySet(), idsPerMod.keySet());
		for (Map.Entry<String, Map<String, Set<String>>> m : idsPerMod.entrySet()) {
			Set<String> mcs = new TreeSet<>();
			Map<String, Integer> seen = new TreeMap<>();
			for (Map.Entry<String, Set<String>> c : m.getValue().entrySet()) {
				mcs.add(c.getKey().substring(0, c.getKey().indexOf('-')));
				assertTrue(c.getValue().containsAll(CORE.get(m.getKey())), c.getKey() + " gives the core ids of " + m.getKey() + ": " + c.getValue());
				for (String id : c.getValue()) {
					seen.merge(id, 1, Integer::sum);
				}
			}
			assertTrue(mcs.size() >= 2, m.getKey() + " is shared on at least two Minecraft versions: " + mcs);
			for (Map.Entry<String, Integer> id : seen.entrySet()) {
				assertTrue(id.getValue() >= 2 || SINGLE.contains(id.getKey()) || m.getValue().size() == 1,
						id.getKey() + " meets no other version (a typo in a key or shareId?)");
			}
		}
	}

	@Test
	void videoSettingsAreDeviceOnlyAndInstanceStateIsNotShared() throws IOException {
		for (Case c : cases()) {
			for (MapSettings.Spec s : specs(c, new ArrayList<>())) {
				if (s.id().startsWith("sodium:")) {
					assertTrue(s.option().share.device(), c.folder + ": " + s.id() + " is device-only");
				}
				assertFalse(s.id().equals("iris:enableShaders") || s.id().equals("iris:shaderPack") || s.id().equals("mousetweaks:Debug")
						|| s.id().equals("jade:general.debug"), c.folder + ": " + s.id() + " isn't shared");
				if (s.id().equals("iris:disableUpdateMessage")) {
					assertFalse(s.option().share.device(), "the update message is a preference");
				}
				if (s.id().equals("iris:maxShadowRenderDistance") || s.id().equals("sodium-extra:extra_settings.use_adaptive_sync")) {
					assertTrue(s.option().share.device(), c.folder + ": " + s.id() + " is device-only");
				}
			}
		}
	}

	@Test
	void zoomifysOldKeyBehaviourMeetsTheNewName() throws IOException {
		Case old = Case.of("1.20.1-fabric-zoomify-2.11.2");
		Case now = Case.of("1.20.1-fabric-zoomify-2.15.1");
		Value a = null, b = null;
		for (MapSettings.Spec s : specs(old, new ArrayList<>())) {
			if (s.id().equals("zoomify:zoomKeyBehaviour")) {
				a = Convert.toShared(s.option(), ConfigFile.open(s.map(), SAMPLES.resolve(old.folder)).read(s.option()));
				assertEquals(0.0, ((Number) Convert.fromShared(s.option(), Value.text("hold")).typed()).doubleValue());
				assertEquals(1.0, ((Number) Convert.fromShared(s.option(), Value.text("toggle")).typed()).doubleValue());
			}
		}
		for (MapSettings.Spec s : specs(now, new ArrayList<>())) {
			if (s.id().equals("zoomify:zoomKeyBehaviour")) {
				b = Convert.toShared(s.option(), ConfigFile.open(s.map(), SAMPLES.resolve(now.folder)).read(s.option()));
			}
		}
		assertNotNull(a);
		assertTrue(a.same(Value.text("hold")) && a.same(b), a + " / " + b);
	}

	@Test
	void mapsHoldNoPersonalData() throws IOException {
		Pattern bad = Pattern.compile("(?i)[a-z]:[\\\\/]|users[\\\\/]|appdata|@[a-z0-9.-]+\\.[a-z]|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-");
		for (String mc : versions()) {
			for (String part : List.of("common", "fabric", "forge", "neoforge")) {
				Path folder = MOD.resolve(mc).resolve(part).resolve("src/main/resources/assets/cakeconfighub/configmaps");
				if (!Files.isDirectory(folder)) {
					continue;
				}
				try (Stream<Path> files = Files.list(folder)) {
					for (Path f : files.toList()) {
						assertFalse(bad.matcher(Files.readString(f, StandardCharsets.UTF_8)).find(), f.toString());
					}
				}
			}
		}
	}
}
