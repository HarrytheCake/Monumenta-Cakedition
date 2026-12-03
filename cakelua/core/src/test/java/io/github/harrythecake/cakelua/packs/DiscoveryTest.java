package io.github.harrythecake.cakelua.packs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Finding script packs: folders, zips, mod jars; only those sources; safe paths and size caps; load order; config. */
class DiscoveryTest {
	static final int MAX = 1024 * 1024;

	static String manifest(String id, String extra) {
		return "{ id: '" + id + "', version: '1.0.0', api: 1" + (extra.isEmpty() ? "" : ", " + extra) + " }";
	}

	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

	static void zip(Path file, Map<String, byte[]> entries) throws IOException {
		Files.createDirectories(file.getParent());
		try (OutputStream out = Files.newOutputStream(file); ZipOutputStream z = new ZipOutputStream(out)) {
			for (Map.Entry<String, byte[]> e : entries.entrySet()) {
				z.putNextEntry(new ZipEntry(e.getKey()));
				z.write(e.getValue());
				z.closeEntry();
			}
		}
	}

	static byte[] b(String s) {
		return s.getBytes(StandardCharsets.UTF_8);
	}

	static PackDiscovery.Candidate find(List<PackDiscovery.Candidate> list, String location) {
		return list.stream().filter(c -> c.location().equals(location)).findFirst().orElseThrow();
	}

	@Test
	void foldersZipsAndModJars(@TempDir Path tmp) throws Exception {
		Path packs = tmp.resolve("cakelua/packs");
		write(packs.resolve("hello/cakelua.json5"), manifest("hello", ""));
		write(packs.resolve("hello/scripts/main.lua"), "print('hi')");
		Map<String, byte[]> z = new HashMap<>();
		z.put("zipped/cakelua.json5", b(manifest("zipped", "")));
		z.put("zipped/scripts/main.lua", b("x = 1"));
		zip(packs.resolve("zipped.zip"), z);
		Map<String, byte[]> flat = new HashMap<>();
		flat.put("cakelua.json5", b(manifest("flat", "")));
		flat.put("scripts/main.lua", b("x = 2"));
		zip(packs.resolve("flat.zip"), flat);
		write(packs.resolve("nomanifest/scripts/main.lua"), "");
		write(packs.resolve("broken/cakelua.json5"), "{ id: 'broken' ");
		write(packs.resolve("notes.txt"), "not a pack");
		write(packs.resolve(".hidden/cakelua.json5"), manifest("hidden", ""));
		Path mod = tmp.resolve("modjar/cakelua/packs");
		write(mod.resolve("modpack/cakelua.json5"), manifest("modpack", ""));
		write(mod.resolve("modpack/scripts/main.lua"), "");

		List<PackDiscovery.Candidate> found = PackDiscovery.discover(packs, List.of(new PackDiscovery.ModPacks("somemod", mod)), MAX);
		assertEquals(6, found.size(), found.toString());
		assertEquals(PackDiscovery.Source.MOD, found.get(0).source(), "mod jars first");
		assertEquals("somemod", found.get(0).modId());
		assertTrue(find(found, "hello").usable());
		assertArrayEquals(b("print('hi')"), find(found, "hello").files().read("scripts/main.lua"));
		assertTrue(find(found, "zipped.zip").usable());
		assertArrayEquals(b("x = 1"), find(found, "zipped.zip").files().read("scripts/main.lua"), "one top folder = the root");
		assertArrayEquals(b("x = 2"), find(found, "flat.zip").files().read("scripts/main.lua"));
		assertEquals("manifest_missing", find(found, "nomanifest").problem().key());
		assertEquals("manifest_bad", find(found, "broken").problem().key());
		assertTrue(find(found, "broken").problem().english().contains("cakelua.json5:1"), find(found, "broken").problem().english());
	}

	@Test
	void onlyThePacksFolderAndModJars(@TempDir Path tmp) throws Exception {
		// A resource pack (or anything else in the game folder) with script-pack files is never read.
		write(tmp.resolve("resourcepacks/server/assets/x/cakelua/packs/evil/cakelua.json5"), manifest("evil", ""));
		write(tmp.resolve("server-resource-packs/cakelua/packs/evil2/cakelua.json5"), manifest("evil2", ""));
		write(tmp.resolve("cakelua/packs/good/cakelua.json5"), manifest("good", ""));
		List<PackDiscovery.Candidate> found = PackDiscovery.discover(tmp.resolve("cakelua/packs"), List.of(), MAX);
		assertEquals(List.of("good"), found.stream().map(PackDiscovery.Candidate::id).toList());
		assertTrue(PackDiscovery.discover(tmp.resolve("missing"), List.of(), MAX).isEmpty());
	}

	@Test
	void duplicateIdsFirstWins(@TempDir Path tmp) throws Exception {
		Path packs = tmp.resolve("packs");
		write(packs.resolve("a/cakelua.json5"), manifest("same", ""));
		write(packs.resolve("b/cakelua.json5"), manifest("same", ""));
		Path mod = tmp.resolve("mod");
		write(mod.resolve("x/cakelua.json5"), manifest("same", ""));
		List<PackDiscovery.Candidate> found = PackDiscovery.discover(packs, List.of(new PackDiscovery.ModPacks("m", mod)), MAX);
		assertNull(found.get(0).problem(), "the mod jar's comes first");
		assertEquals("duplicate", found.get(1).problem().key());
		assertEquals("duplicate", found.get(2).problem().key());
	}

	@Test
	void unsafePathsAndSizeCaps(@TempDir Path tmp) throws Exception {
		Path packs = tmp.resolve("packs");
		write(packs.resolve("p/cakelua.json5"), manifest("p", ""));
		write(packs.resolve("p/scripts/big.lua"), "x".repeat(2000));
		write(tmp.resolve("secret.txt"), "secret");
		PathPackFiles files = new PathPackFiles(packs.resolve("p"), 1000);
		for (String bad : new String[]{"../secret.txt", "../../secret.txt", "/secret.txt", "C:/x", "scripts/../../secret.txt",
				"scripts\\main.lua", "./cakelua.json5", "scripts//main.lua", "", "a b"}) {
			assertNull(files.read(bad), bad);
		}
		assertThrows(IOException.class, () -> files.read("scripts/big.lua"));
		assertNotNull(files.read("cakelua.json5"));
		assertNull(files.read("scripts"), "a folder isn't a file");
	}

	@Test
	void zipBombsAndEvilNames(@TempDir Path tmp) throws Exception {
		Map<String, byte[]> evil = new HashMap<>();
		evil.put("cakelua.json5", b(manifest("evil", "")));
		evil.put("../outside.lua", b("x"));
		evil.put("C:/abs.lua", b("x"));
		evil.put("scripts\\win.lua", b("y"));
		zip(tmp.resolve("evil.zip"), evil);
		ZipPackFiles files = ZipPackFiles.read(tmp.resolve("evil.zip"), MAX);
		assertNull(files.read("../outside.lua"));
		assertNull(files.read("outside.lua"));
		assertArrayEquals(b("y"), files.read("scripts/win.lua"), "backslashes become /");

		Map<String, byte[]> bomb = new HashMap<>();
		bomb.put("cakelua.json5", b(manifest("bomb", "")));
		bomb.put("scripts/zeros.lua", new byte[MAX + 10]);
		zip(tmp.resolve("packs/bomb.zip"), bomb);
		List<PackDiscovery.Candidate> found = PackDiscovery.discover(tmp.resolve("packs"), List.of(), MAX);
		assertEquals("unreadable", found.get(0).problem().key());

		Map<String, byte[]> many = new HashMap<>();
		for (int i = 0; i <= ZipPackFiles.MAX_ENTRIES; i++) many.put("f" + i, new byte[0]);
		zip(tmp.resolve("many.zip"), many);
		assertThrows(IOException.class, () -> ZipPackFiles.read(tmp.resolve("many.zip"), MAX));
	}

	static Map<String, Manifest> manifests(String... texts) throws ManifestException {
		Map<String, Manifest> m = new HashMap<>();
		for (String t : texts) {
			Manifest x = ManifestTest.parse(t);
			m.put(x.id(), x);
		}
		return m;
	}

	@Test
	void loadOrderFollowsRequirements() throws Exception {
		Map<String, Manifest> present = manifests(
				manifest("app", "requires: { packs: { lib: '>=1.0', util: '*' } }"),
				manifest("lib", "requires: { packs: { util: '*' } }"),
				manifest("util", ""),
				manifest("alone", ""));
		LoadOrder.Result r = LoadOrder.resolve(present, present.keySet(), id -> null, 1);
		assertEquals(List.of("alone", "util", "lib", "app"), r.order());
		assertTrue(r.blocked().isEmpty());
	}

	@Test
	void loadOrderBlocksWithReasons() throws Exception {
		Map<String, Manifest> present = manifests(
				"{ id: 'newer', version: '1.0.0', api: 2 }",
				manifest("needsmod", "requires: { mods: { cakemap: '>=0.2.0' } }"),
				manifest("oldmod", "requires: { mods: { cakeui: '>=0.5' } }"),
				manifest("needsoff", "requires: { packs: { offpack: '*' } }"),
				manifest("offpack", ""),
				manifest("needsmissing", "requires: { packs: { ghost: '*' } }"),
				manifest("needsold", "requires: { packs: { offpack: '>=2' } }"),
				manifest("chain", "requires: { packs: { needsmod: '*' } }"),
				manifest("loopa", "requires: { packs: { loopb: '*' } }"),
				manifest("loopb", "requires: { packs: { loopa: '*' } }"),
				manifest("intoloop", "requires: { packs: { loopa: '*' } }"),
				manifest("fine", "requires: { mods: { minecraft: '1.20.4' } }"));
		Set<String> on = new java.util.HashSet<>(present.keySet());
		on.remove("offpack");
		Map<String, String> mods = Map.of("cakeui", "0.4.0", "minecraft", "1.20.4");
		LoadOrder.Result r = LoadOrder.resolve(present, on, mods::get, 1);
		assertEquals(List.of("fine"), r.order());
		assertEquals("api_newer", r.blocked().get("newer").key());
		assertEquals("mod_missing", r.blocked().get("needsmod").key());
		assertEquals("mod_version", r.blocked().get("oldmod").key());
		assertEquals("pack_off", r.blocked().get("needsoff").key());
		assertEquals("pack_missing", r.blocked().get("needsmissing").key());
		assertEquals("pack_version", r.blocked().get("needsold").key());
		assertEquals("pack_blocked", r.blocked().get("chain").key());
		assertEquals("cycle", r.blocked().get("loopa").key());
		assertTrue(r.blocked().get("loopa").english().contains("loopa → loopb → loopa"), r.blocked().get("loopa").english());
		assertEquals("cycle", r.blocked().get("intoloop").key());
		assertFalse(r.blocked().containsKey("offpack"), "off packs aren't blocked, just off");
	}

	@Test
	void configDefaultsAndPermissions(@TempDir Path tmp) throws Exception {
		Path cfg = tmp.resolve("config/cakelua");
		write(cfg.resolve(PackConfig.DEFAULTS), "{ startOn: ['shipped'] }");
		PackConfig c = PackConfig.load(cfg, p -> {
			throw new AssertionError(p);
		});
		Manifest perms = ManifestTest.parse(manifest("folderpack", "permissions: ['storage', 'send']"));
		PackDiscovery.Candidate folder = new PackDiscovery.Candidate(PackDiscovery.Source.FOLDER, "folderpack", null, null, perms, null);
		PackDiscovery.Candidate shipped = new PackDiscovery.Candidate(PackDiscovery.Source.FOLDER, "shipped", null, null,
				ManifestTest.parse(manifest("shipped", "")), null);
		PackDiscovery.Candidate fromMod = new PackDiscovery.Candidate(PackDiscovery.Source.MOD, "m/x", "m", null,
				ManifestTest.parse(manifest("frommod", "")), null);
		assertFalse(c.isOn(folder), "a dropped-in pack starts off");
		assertTrue(c.isOn(shipped), "the modpack's defaults turn it on");
		assertTrue(c.isOn(fromMod), "a mod's pack starts on");

		c.turnOn("folderpack", List.of(Permission.STORAGE));
		assertTrue(c.isOn(folder));
		assertEquals(Set.of("send"), c.notAllowed(perms), "send wasn't allowed");
		c.turnOn("folderpack", perms.permissions());
		assertTrue(c.notAllowed(perms).isEmpty());
		c.turnOff("frommod");
		c.save(cfg);

		PackConfig again = PackConfig.load(cfg, p -> {
			throw new AssertionError(p);
		});
		assertTrue(again.isOn(folder));
		assertFalse(again.isOn(fromMod));
		assertTrue(again.notAllowed(perms).isEmpty());

		write(cfg.resolve(PackConfig.FILE), "{ broken");
		List<String> problems = new java.util.ArrayList<>();
		PackConfig broken = PackConfig.load(cfg, problems::add);
		assertEquals(1, problems.size());
		assertFalse(broken.isOn(folder));
	}
}
