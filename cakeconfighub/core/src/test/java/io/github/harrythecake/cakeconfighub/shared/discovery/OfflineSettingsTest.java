package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMaps;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Modifiers;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Problem;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Skipped;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings.Why;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class OfflineSettingsTest {
	private static final String MAP = """
			{ mod: "minecraft", versions: ">=1.20.4 <1.20.5", file: "options.txt", type: "options", hub: false, shareAs: "minecraft",
			  options: [
			    { key: "fov", type: "float", min: -1, max: 1, scale: 40, offset: 70 },
			    { key: "renderDistance", type: "int", min: 2, max: 32, device: true },
			    { key: "autoJump", type: "bool" },
			    { key: "lastServer", type: "string", share: false },
			  ] }
			""";
	private static final String MOD_MAP = """
			{ mod: "somemod", file: "config/somemod.json", type: "json", options: [ { key: "zoom", type: "int" } ] }
			""";
	private static final Instant WRITTEN = Instant.parse("2025-03-09T23:30:00Z");

	@TempDir Path root;
	List<MapSettings.Spec> specs;

	@BeforeEach
	void maps() throws Exception {
		var loaded = ConfigMaps.load(List.of(new ConfigMaps.Source("minecraft-shared", "minecraft-shared.json5", MAP),
				new ConfigMaps.Source("somemod", "somemod.json5", MOD_MAP)));
		assertEquals(List.of(), loaded.problems());
		specs = MapSettings.specs(loaded.maps(), id -> true, id -> id.equals("minecraft") ? "1.20.4" : "1.0.0", new ArrayList<>());
	}

	private Path game(String options) throws IOException {
		Path game = Files.createDirectories(root.resolve("Pack/.minecraft"));
		Files.writeString(game.resolve("options.txt"), options);
		Files.setLastModifiedTime(game.resolve("options.txt"), FileTime.from(WRITTEN));
		return game;
	}

	private static Map<String, LocalSettings.Local> byId(OfflineSettings.Read read) {
		return read.settings().stream().collect(Collectors.toMap(LocalSettings.Local::id, l -> l));
	}

	private static Value key(String key, String... mods) {
		return Value.key(key, List.of(mods));
	}

	@Test void vanillaOptionsAndKeysGetTheIdsALiveSyncGivesAndNothingIsWritten() throws IOException {
		String text = "version:3700\nfov:0.25\nrenderDistance:12\nautoJump:false\nlastServer:play.example.net\n"
				+ "key_key.jump:key.keyboard.space\nkey_key.jei.showRecipe:key.keyboard.r\n";
		Path game = game(text);
		Files.createDirectories(game.resolve("config"));
		Files.writeString(game.resolve("config/somemod.json"), "{ \"zoom\": 4 }");
		var read = OfflineSettings.read(game, specs, Map.of());
		var ids = byId(read);
		assertEquals(Problem.NONE, read.problem());
		assertEquals(80.0, ids.get("minecraft:fov").value().asNumber(), 1e-9);
		assertTrue(ids.get("minecraft:renderDistance").device(), "the map's device-only mark comes along");
		assertEquals(Group.VANILLA, ids.get("minecraft:autoJump").group());
		assertFalse(ids.containsKey("minecraft:lastServer"), "never shared, so never imported");
		assertEquals(4.0, ids.get("somemod:zoom").value().asNumber(), 1e-9, "a mod's file through its map");
		assertEquals(key("key.keyboard.space"), ids.get("minecraft:key.jump").value());
		assertEquals(Group.KEYS, ids.get("minecraft:key.jump").group());
		assertEquals(Group.MODS, ids.get("recipeviewer:key.showRecipe").group(), "JEI's binding under its cross-mod id");
		assertEquals(3, read.count(Group.VANILLA));
		assertEquals(3700, read.dataVersion());
		assertEquals(WRITTEN, read.optionsTime());
		assertEquals(WRITTEN, ids.get("minecraft:key.jump").changedAt());
		assertEquals(text, Files.readString(game.resolve("options.txt")));
		assertEquals(WRITTEN, Files.getLastModifiedTime(game.resolve("options.txt")).toInstant());
		assertEquals(List.of("options.txt"), Files.list(game).filter(Files::isRegularFile).map(p -> p.getFileName().toString()).toList());
		assertEquals("{ \"zoom\": 4 }", Files.readString(game.resolve("config/somemod.json")));
	}

	@Test void forgeAndNeoForgeModifierSuffix() throws IOException {
		var read = OfflineSettings.read(game("key_key.drop:key.keyboard.q:CONTROL\nkey_key.chat:key.keyboard.t:NONE\n"
				+ "key_key.jei.focusSearch:key.keyboard.f:CONTROL_OR_COMMAND\n"
				+ "key_key.sneak:key.keyboard.left.shift:SUPER\nkey_key.sprint:key.keyboard.unknown:ALT\n"), specs, Map.of());
		var ids = byId(read);
		assertEquals(key("key.keyboard.q", "control"), ids.get("minecraft:key.drop").value());
		assertEquals(key("key.keyboard.t"), ids.get("minecraft:key.chat").value());
		assertEquals(key("key.keyboard.f", "control"), ids.get("recipeviewer:key.focusSearch").value(), "NeoForge 26.1's name");
		assertEquals(key("key.keyboard.unknown"), ids.get("minecraft:key.sprint").value(), "unbound keeps no modifier");
		assertFalse(ids.containsKey("minecraft:key.sneak"), "never imported without its modifier");
		assertEquals(List.of(new Skipped("key.sneak", Why.MODIFIER)), read.skippedKeys());
		assertEquals(Modifiers.LOADER, read.modifiers());
	}

	@Test void amecsNamesLegacyFlagsAndHexMask() throws IOException {
		Path game = game("key_key.drop:key.keyboard.q\nkey_key.chat:key.keyboard.t\nkey_key.inventory:key.keyboard.e\n"
				+ "key_key.jump:key.keyboard.space\nkey_key.sneak:key.keyboard.unknown\nkey_key.use:key.mouse.right\n");
		Files.writeString(game.resolve(OfflineKeys.AMECS), "key_modifiers_key.drop: control,alt\nkey_modifiers_key.chat: 0,1,1\n"
				+ "key_modifiers_key.inventory: 4\nkey_modifiers_key.jump: super\nkey_modifiers_key.sneak: shift\nnot a line\n");
		var read = OfflineSettings.read(game, specs, Map.of());
		var ids = byId(read);
		assertEquals(key("key.keyboard.q", "alt", "control"), ids.get("minecraft:key.drop").value());
		assertEquals(key("key.keyboard.t", "control", "shift"), ids.get("minecraft:key.chat").value());
		assertEquals(key("key.keyboard.e", "shift"), ids.get("minecraft:key.inventory").value());
		assertEquals(key("key.keyboard.unknown"), ids.get("minecraft:key.sneak").value());
		assertEquals(key("key.mouse.right"), ids.get("minecraft:key.use").value(), "no line = no modifiers");
		assertFalse(ids.containsKey("minecraft:key.jump"), "another mod's modifier: left out");
		assertEquals(List.of(new Skipped("key.jump", Why.MODIFIER)), read.skippedKeys());
		assertEquals(Modifiers.AMECS, read.modifiers());
	}

	@Test void amecsReadsItsOldFileFirst() throws IOException {
		Path game = game("key_key.drop:key.keyboard.q\n");
		Files.writeString(game.resolve(OfflineKeys.AMECS), "key_modifiers_key.drop: control\n");
		Files.writeString(game.resolve(OfflineKeys.AMECS_OLD), "key_modifiers_key.drop: 1,0,0\n");
		assertEquals(key("key.keyboard.q", "alt"), byId(OfflineSettings.read(game, specs, Map.of())).get("minecraft:key.drop").value());
	}

	@Test void keyCodesFromBefore113AreLeftOutButOptionsStillCome() throws IOException {
		var read = OfflineSettings.read(game("version:1343\nfov:0.0\nkey_key.attack:-100\nkey_key.jump:57\n"), specs, Map.of());
		assertEquals(70.0, byId(read).get("minecraft:fov").value().asNumber(), 1e-9);
		assertEquals(0, read.count(Group.KEYS));
		assertEquals(List.of(new Skipped("key.attack", Why.KEY), new Skipped("key.jump", Why.KEY)), read.skippedKeys());
		assertTrue(read.otherVersion(3700));
		assertFalse(read.otherVersion(1343));
		assertFalse(read.otherVersion(-1));
	}

	@Test void keyShapesSeenInRealInstances() throws IOException {
		var read = OfflineSettings.read(game("key_key.attack:-100:NONE:\nkey_key.use:-99:SHIFT\n"
				+ "key_key.hotbar.1:scancode.82\nkey_key.hotbar.2:key.mouse.100:SHIFT\nkey_key.hotbar.3:key.mouse.10\n"
				+ "key_key.hotbar.4:key.amecsapi.mouse.scroll.up\nkey_key.hotbar.5:key.mouse.0\n"), specs, Map.of());
		var ids = byId(read);
		assertEquals(key("scancode.82"), ids.get("minecraft:key.hotbar.1").value(), "live sharing passes scancodes on too");
		assertEquals(key("key.mouse.100", "shift"), ids.get("minecraft:key.hotbar.2").value());
		assertEquals(key("key.mouse.10"), ids.get("minecraft:key.hotbar.3").value());
		assertEquals(List.of(new Skipped("key.attack", Why.KEY), new Skipped("key.use", Why.KEY),
				new Skipped("key.hotbar.4", Why.KEY), new Skipped("key.hotbar.5", Why.KEY)), read.skippedKeys(),
				"an old key code is a key problem whatever follows it");
		assertEquals(Modifiers.LOADER, read.modifiers());
		var old = OfflineSettings.read(game("key_key.attack:-100:SHIFT\n"), specs, Map.of());
		assertEquals(Modifiers.NONE, old.modifiers(), "no binding read, so no modifier source");
	}

	@Test void keyAliasesOfThisVersionApply() throws IOException {
		var read = OfflineSettings.read(game("key_key.oldName:key.keyboard.g\n"), specs, Map.of("key.oldName", "key.newName"));
		assertTrue(byId(read).containsKey("minecraft:key.newName"));
	}

	@Test void missingFolderNeverStartedOrOversizedFiles() throws IOException {
		assertEquals(Problem.NO_FOLDER, OfflineSettings.read(root.resolve("nowhere"), specs, Map.of()).problem());
		Path empty = Files.createDirectories(root.resolve("Empty"));
		assertEquals(Problem.NO_OPTIONS, OfflineSettings.read(empty, specs, Map.of()).problem());
		Files.createDirectory(empty.resolve("options.txt"));
		assertEquals(Problem.NO_OPTIONS, OfflineSettings.read(empty, specs, Map.of()).problem());

		Path game = game("fov:0.25\n" + "x".repeat((int) OfflineSettings.CAP));
		var big = OfflineSettings.read(game, specs, Map.of());
		assertEquals(Problem.TOO_BIG, big.problem());
		assertTrue(big.settings().isEmpty());
	}

	@Test void unreadableModifierFileKeepsOptionsButNoBinding() throws IOException {
		Path game = game("fov:0.25\nkey_key.drop:key.keyboard.q\n");
		Files.writeString(game.resolve(OfflineKeys.AMECS), "x".repeat((int) OfflineSettings.CAP + 1));
		var read = OfflineSettings.read(game, specs, Map.of());
		assertEquals(Problem.TOO_BIG, read.problem());
		assertEquals(1, read.count(Group.VANILLA));
		assertEquals(0, read.count(Group.KEYS), "Shift+Q must never come in as Q");
	}

	@Test void byteOrderMarkAndWindowsLineEnds() throws IOException {
		var read = OfflineSettings.read(game("﻿version:3700\r\nautoJump:true\r\nkey_key.drop:key.keyboard.q:SHIFT\r\n"), specs, Map.of());
		assertEquals(3700, read.dataVersion());
		assertEquals(key("key.keyboard.q", "shift"), byId(read).get("minecraft:key.drop").value());
	}
}
