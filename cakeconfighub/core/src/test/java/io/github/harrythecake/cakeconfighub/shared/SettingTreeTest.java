package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.platform.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The settings tree of the redesigned pages (author 2026-12-09): folder boxes (all / dash / none), folder clicks, new
 * settings following their folder, and when the This PC column shows.
 */
class SettingTreeTest {
	@TempDir
	Path dir;

	private static final List<String> MOVE = List.of("minecraft", "keys", "key.categories.movement");
	private static final List<String> VIDEO = List.of("minecraft", "video");
	private static final List<String> ZOOM = List.of("mods", "zoomify", "Behaviour");

	private static List<SettingTree.Item> items() {
		return List.of(
				new SettingTree.Item("minecraft:key.jump", MOVE),
				new SettingTree.Item("minecraft:key.sneak", MOVE),
				new SettingTree.Item("minecraft:key.forward", MOVE),
				new SettingTree.Item("minecraft:fov", VIDEO),
				new SettingTree.Item("minecraft:renderDistance", VIDEO),
				new SettingTree.Item("zoomify:initialZoom", ZOOM),
				new SettingTree.Item("zoomify:zoomInTime", ZOOM));
	}

	@Test
	void buildKeepsTheOrderAndNestsFolders() {
		SettingTree.Node root = SettingTree.build(items());
		assertEquals(List.of("minecraft", "mods"), root.children.stream().map(n -> n.name).toList());
		SettingTree.Node keys = SettingTree.find(root, List.of("minecraft", "keys"));
		assertEquals(List.of("minecraft", "keys"), keys.path());
		assertEquals(1, keys.depth);
		assertEquals(List.of("minecraft:key.jump", "minecraft:key.sneak", "minecraft:key.forward"), keys.leaves());
		assertEquals(7, root.leaves().size());
		assertEquals("minecraft" + SettingTree.SEP + "keys", keys.id);
		assertEquals(List.of("minecraft", "minecraft" + SettingTree.SEP + "keys", MOVE.stream().reduce((a, b) -> a + SettingTree.SEP + b).get(),
				"minecraft" + SettingTree.SEP + "video", "mods", "mods" + SettingTree.SEP + "zoomify", ZOOM.stream().reduce((a, b) -> a + SettingTree.SEP + b).get()),
				SettingTree.folders(root).stream().map(n -> n.id).toList());
	}

	@Test
	void folderBoxIsTickedEmptyOrADashNeverTickedWhenSomeAreNot() {
		SettingTree.Node root = SettingTree.build(items());
		SettingTree.Node move = SettingTree.find(root, MOVE);
		SettingTree.Node keys = SettingTree.find(root, List.of("minecraft", "keys"));
		Set<String> pins = new HashSet<>();
		assertEquals(SettingTree.Check.ALL, SettingTree.check(move, id -> !pins.contains(id)));
		pins.add("minecraft:key.sneak");
		assertEquals(SettingTree.Check.SOME, SettingTree.check(move, id -> !pins.contains(id)));
		assertEquals(SettingTree.Check.SOME, SettingTree.check(keys, id -> !pins.contains(id)), "a dash goes up to every folder above");
		assertEquals(SettingTree.Check.SOME, SettingTree.check(root, id -> !pins.contains(id)));
		assertEquals(SettingTree.Check.ALL, SettingTree.check(SettingTree.find(root, VIDEO), id -> !pins.contains(id)));
		pins.addAll(move.leaves());
		assertEquals(SettingTree.Check.NONE, SettingTree.check(move, id -> !pins.contains(id)));
		assertEquals(SettingTree.Check.NONE, SettingTree.checkOf(List.of(), id -> true), "an empty folder counts as none");
	}

	@Test
	void clickingAnEmptyOrDashedFolderTicksAllAndATickedOneUnticksAll() {
		assertTrue(SettingTree.clickTicks(SettingTree.Check.NONE));
		assertTrue(SettingTree.clickTicks(SettingTree.Check.SOME));
		assertFalse(SettingTree.clickTicks(SettingTree.Check.ALL));
		// the page's two clicks on a dashed folder: all ticked, then all unticked
		SettingTree.Node move = SettingTree.find(SettingTree.build(items()), MOVE);
		Set<String> pins = new HashSet<>(Set.of("minecraft:key.sneak"));
		boolean tick = SettingTree.clickTicks(SettingTree.check(move, id -> !pins.contains(id)));
		move.leaves().forEach(id -> {
			if (tick) {
				pins.remove(id);
			} else {
				pins.add(id);
			}
		});
		assertTrue(pins.isEmpty());
		boolean second = SettingTree.clickTicks(SettingTree.check(move, id -> !pins.contains(id)));
		assertFalse(second);
	}

	@Test
	void thisPcFolderButtonLooksOnlyAtTickedSettings() {
		SettingTree.Node video = SettingTree.find(SettingTree.build(items()), VIDEO);
		Set<String> pins = new HashSet<>();
		Set<String> device = new HashSet<>(Set.of("minecraft:renderDistance"));
		assertEquals(SettingTree.Check.SOME, SettingTree.deviceCheck(video, id -> !pins.contains(id), device::contains));
		pins.add("minecraft:fov");
		assertEquals(SettingTree.Check.ALL, SettingTree.deviceCheck(video, id -> !pins.contains(id), device::contains),
				"the unticked FOV has no This PC button, so it doesn't count");
		device.clear();
		assertEquals(SettingTree.Check.NONE, SettingTree.deviceCheck(video, id -> !pins.contains(id), device::contains));
		pins.add("minecraft:renderDistance");
		assertNull(SettingTree.deviceCheck(video, id -> !pins.contains(id), device::contains), "nothing ticked: no button");
	}

	@Test
	void newSettingsFollowTheirFolder() {
		List<SettingTree.Item> all = new ArrayList<>(items());
		all.add(new SettingTree.Item("minecraft:key.left", MOVE));          // new, folder all unticked
		all.add(new SettingTree.Item("minecraft:fovEffectScale", VIDEO));   // new, folder dashed
		all.add(new SettingTree.Item("zoomify:spyglass", ZOOM));            // new, folder all ticked
		Set<String> seen = new HashSet<>();
		items().forEach(i -> seen.add(i.id()));
		Set<String> pins = new HashSet<>(Set.of("minecraft:key.jump", "minecraft:key.sneak", "minecraft:key.forward", "minecraft:fov"));
		assertEquals(Set.of("minecraft:key.left"), SettingTree.follow(all, seen, pins));
		// a new mod's folder has nothing seen: it follows Mods (zoomify ticked → ticked) …
		all.add(new SettingTree.Item("appleskin:showSaturation", List.of("mods", "appleskin")));
		assertEquals(Set.of("minecraft:key.left"), SettingTree.follow(all, seen, pins));
		// … and once every mod setting is unticked, a new mod starts unticked too
		pins.add("zoomify:initialZoom");
		pins.add("zoomify:zoomInTime");
		assertEquals(Set.of("minecraft:key.left", "zoomify:spyglass", "appleskin:showSaturation"), SettingTree.follow(all, seen, pins));
		// a new key category follows Key bindings
		all.add(new SettingTree.Item("minecraft:key.zoomify.zoom", List.of("minecraft", "keys", "zoomify.key.category")));
		assertTrue(SettingTree.follow(all, seen, pins).contains("minecraft:key.zoomify.zoom"));
		// nothing seen at all: everything starts ticked
		assertTrue(SettingTree.follow(all, Set.of(), pins).isEmpty());
	}

	@Test
	void thisPcColumnShowsOnceASecondPcUsedTheProfileOrACloudIsOn() {
		assertFalse(SettingTree.showThisPc(null, "pc1", false));
		assertTrue(SettingTree.showThisPc(null, "pc1", true), "a cloud storage is on");
		Profile p = new Profile("Main");
		p.put("minecraft:renderDistance", new Profile.Entry(Value.number(12), Instant.now(), "A"), "pc1", true);
		assertFalse(SettingTree.showThisPc(p, "pc1", false), "only this PC's part");
		p.device.put("pc2", new TreeMap<>());
		assertFalse(SettingTree.showThisPc(p, "pc1", false), "an empty part is no use");
		p.put("minecraft:renderDistance", new Profile.Entry(Value.number(8), Instant.now(), "B"), "pc2", true);
		assertTrue(SettingTree.showThisPc(p, "pc1", false), "another PC wrote its part");
		Profile marked = new Profile("Marked");
		marked.deviceOnly.put("minecraft:fov", true);
		assertTrue(SettingTree.showThisPc(marked, "pc1", false), "a hand mark can be undone");
	}

	@Test
	void thisPcColumnSeesAnotherPcsPartEvenWhenThisVersionCantReadIt() throws Exception {
		Profile p = Profile.read("{ format: 1, name: \"M\", settings: {}, device: { pc2: { \"x:y\": { type: \"future\", value: 1 } } } }", "M.json5");
		assertTrue(SettingTree.showThisPc(p, "pc1", false));
		assertFalse(SettingTree.showThisPc(p, "pc2", false));
	}

	@Test
	void vanillaSectionsGoToTheirFolders() {
		assertEquals(SettingTree.VIDEO, SettingTree.vanillaFolder("Video (this device)"));
		assertEquals(SettingTree.VIDEO, SettingTree.vanillaFolder("Video"));
		assertEquals(SettingTree.CONTROLS, SettingTree.vanillaFolder("Controls"));
		assertEquals(SettingTree.CHAT, SettingTree.vanillaFolder("Chat, language and accessibility"));
		assertEquals(SettingTree.CHAT, SettingTree.vanillaFolder("options.chat.title"));
		assertEquals(SettingTree.SOUND, SettingTree.vanillaFolder("Sound"));
		assertEquals(SettingTree.SKIN, SettingTree.vanillaFolder("Skin and hand"));
		assertEquals(SettingTree.INTERFACE, SettingTree.vanillaFolder(""));
		assertEquals("Something new", SettingTree.vanillaFolder("Something new"));
		assertEquals(Group.KEYS, SettingTree.groupOf(List.of("minecraft", "keys", "x")));
		assertEquals(Group.VANILLA, SettingTree.groupOf(VIDEO));
		assertEquals(Group.MODS, SettingTree.groupOf(List.of("mods")));
		assertNull(SettingTree.groupOf(List.of("minecraft")));
	}

	// ---- through SharedSettings, with the state file ----

	@BeforeEach
	void places() throws Exception {
		Path game = dir.resolve("game");
		Files.createDirectories(game.resolve("config/cakeconfighub"));
		TestPlatform.game = game;
		System.setProperty(SharedDirs.PROPERTY, dir.resolve("cake").toString());
		SharedSettings.forget();
		Storages.reset();
	}

	@AfterEach
	void reset() {
		System.clearProperty(SharedDirs.PROPERTY);
		SharedSettings.forget();
		Storages.reset();
	}

	/** A side with fixed settings and folders. */
	private static final class Side implements LocalSettings {
		final Map<String, List<String>> settings = new LinkedHashMap<>();

		Side add(String id, List<String> folders) {
			settings.put(id, folders);
			return this;
		}

		@Override
		public List<Local> list() {
			List<Local> out = new ArrayList<>();
			settings.keySet().forEach(id -> out.add(new Local(id, Group.KEYS, Value.bool(true), null, false, id)));
			return out;
		}

		@Override
		public List<String> folders(String id) {
			return settings.get(id);
		}

		@Override
		public String apply(String id, Value value) {
			return null;
		}

		@Override
		public Finish finish() {
			return Finish.OK;
		}
	}

	@Test
	void seenSettingsAreStoredAndANewOneInAnUntickedFolderStartsUnticked() throws Exception {
		Side keys = new Side().add("minecraft:key.jump", MOVE).add("minecraft:key.sneak", MOVE);
		InstanceState s = SharedSettings.state();
		s.enabled = true;
		s.pins.add("minecraft:key.jump");
		s.pins.add("minecraft:key.sneak");
		assertTrue(SharedSettings.followFolders(List.of(keys)).isEmpty(), "a side never seen is only noted");
		assertEquals(Set.of("minecraft:key.jump", "minecraft:key.sneak"), s.seen);
		SharedSettings.saveState();
		SharedSettings.forget();
		assertEquals(Set.of("minecraft:key.jump", "minecraft:key.sneak"), SharedSettings.state().seen, "seen survives the state file");
		keys.add("minecraft:key.left", MOVE);
		keys.add("minecraft:key.zoom", List.of("minecraft", "keys", "zoomify"));
		assertEquals(List.of("minecraft:key.left", "minecraft:key.zoom"), SharedSettings.followFolders(List.of(keys)));
		assertTrue(SharedSettings.state().pins.containsAll(Set.of("minecraft:key.left", "minecraft:key.zoom")));
		assertTrue(SharedSettings.state().seen.contains("minecraft:key.zoom"));
		// the next sync doesn't pin it again, and a ticked one stays ticked
		SharedSettings.setPinned("minecraft:key.left", false);
		assertTrue(SharedSettings.followFolders(List.of(keys)).isEmpty());
		assertFalse(SharedSettings.state().pins.contains("minecraft:key.left"));
		String log = Files.readString(SharedSettings.logFile());
		assertTrue(log.contains("minecraft:key.zoom"), log);
	}

	@Test
	void stateFilesFromBeforeTheListLoadAndWriteNoSeenField() throws Exception {
		Path f = dir.resolve("shared.json5");
		Files.writeString(f, "{ format: 1, enabled: true, profile: \"Main\", pins: [\"a:b\"] }");
		InstanceState s = InstanceState.read(f, new ArrayList<>());
		assertTrue(s.seen.isEmpty());
		assertFalse(s.text().contains("seen:"));
		s.seen.add("a:b");
		s.seen.add("c:d");
		s.write(f);
		assertEquals(Set.of("a:b", "c:d"), InstanceState.read(f, new ArrayList<>()).seen);
	}
}
