package io.github.harrythecake.cakeconfighub.shared.discovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OfflineModsTest {
	@TempDir Path game;

	private Path mods(String name) {
		return game.resolve("mods").resolve(name);
	}

	@Test void fabricIdsVersionsProvidesAndJarsInJars() throws IOException {
		Jars.of().text("fabric.mod.json", """
						{ "schemaVersion": 1, "id": "bundle", "version": "1.6.3+mc1.20.4", "provides": ["bundle_old"],
						  "jars": [ { "file": "META-INF/jars/api.jar" } ] }""")
				.jar("META-INF/jars/api.jar", Jars.fabric("bundleapi", "1.8.2", "META-INF/jars/mods.jar")
						.jar("META-INF/jars/mods.jar", Jars.fabric("bundle_mods", "1.0.2")))
				.jar("META-INF/jars/forge-copy.jar", Jars.of().text("META-INF/mods.toml", "[[mods]]\nmodId=\"forgeonly\"\nversion=\"1\"\n"))
				.write(mods("bundle.jar"));
		Jars.fabric("sodium", "0.5.8+mc1.20.4").write(mods("sodium.jar"));
		Jars.fabric("disabled", "1.0").write(mods("disabled.jar.disabled"));
		Files.writeString(mods("readme.txt"), "not a mod");
		var scan = OfflineMods.scan(game);
		assertTrue(scan.found());
		assertEquals("1.6.3+mc1.20.4", scan.mods().get("bundle"));
		assertEquals("1.6.3+mc1.20.4", scan.mods().get("bundle_old"), "provides counts as loaded, as on Fabric");
		assertEquals("1.8.2", scan.mods().get("bundleapi"));
		assertEquals("1.0.2", scan.mods().get("bundle_mods"), "two jars deep");
		assertEquals("0.5.8+mc1.20.4", scan.mods().get("sodium"));
		assertFalse(scan.has("disabled"), "Prism's disabled jars aren't loaded");
		assertFalse(scan.has("forgeonly"), "a jar inside that fabric.mod.json doesn't declare isn't loaded");
		assertEquals(2, scan.jars());
		assertEquals(OfflineMods.Loader.FABRIC, scan.loader());
		assertFalse(scan.incomplete());
	}

	@Test void forgeAndNeoForgeModsTomlWithJarVersionFromTheManifest() throws IOException {
		Jars.of().text("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nImplementation-Version: 15.3.0.4\r\n\r\n")
				.text("META-INF/mods.toml", """
						modLoader="javafml"
						[[mods]]
						modId="jei" # the main one
						version="${file.jarVersion}"
						[[dependencies.jei]]
						modId="forge"
						version="[47,)"
						[[mods]]
						modId='jei_extra'
						version='2.0'
						""")
				.text("META-INF/jarjar/metadata.json", "{ \"jars\": [ { \"identifier\": { \"group\": \"x\", \"artifact\": \"lib\" }, \"path\": \"META-INF/jarjar/lib.jar\" } ] }")
				.jar("META-INF/jarjar/lib.jar", Jars.of().text("META-INF/mods.toml", "[[mods]]\nmodId=\"libmod\"\nversion=\"3.1\"\n"))
				.jar("META-INF/jarjar/stray.jar", Jars.of().text("META-INF/mods.toml", "[[mods]]\nmodId=\"stray\"\nversion=\"1\"\n"))
				.write(mods("jei.jar"));
		Jars.of().text("META-INF/neoforge.mods.toml", "[[mods]] #mandatory\nmodId=\"emi\" #mandatory\nversion=\"1.1.24\" #mandatory\n")
				.write(mods("emi.jar"));  // the MDK template's comments
		Jars.of().text("META-INF/neoforge.mods.toml", "[[mods]]\nmodId=\"ae2\"\nversion=\"19.0\"\n").write(mods("ae2.jar"));
		Jars.of().text("META-INF/neoforge.mods.toml", "[[mods]]\nmodId=\"noversion\"\n").write(mods("noversion.jar"));
		var scan = OfflineMods.scan(game);
		assertEquals("15.3.0.4", scan.mods().get("jei"));
		assertEquals("2.0", scan.mods().get("jei_extra"));
		assertFalse(scan.mods().containsKey("forge"), "a dependency, not a mod in the jar");
		assertEquals("3.1", scan.mods().get("libmod"));
		assertFalse(scan.has("stray"), "not in metadata.json");
		assertEquals("1.1.24", scan.mods().get("emi"));
		assertTrue(scan.mods().containsKey("noversion"), "a mod without a version is still there");
		assertNull(scan.mods().get("noversion"));
		assertEquals(OfflineMods.Loader.NEOFORGE, scan.loader(), "three of four jars");
	}

	@Test void aJarInTheModsFolderWinsThenTheNewestBundledCopy() throws IOException {
		// as in a real 1.19.4 pack: the loader used the mods folder's cloth-config, not a newer one bundled for 1.20
		Jars.fabric("host", "1.0", "META-INF/jars/c.jar").jar("META-INF/jars/c.jar", Jars.fabric("cloth-config", "12.0.109"))
				.write(mods("a-host.jar"));
		Jars.fabric("cloth-config", "10.1.105").write(mods("b-cloth.jar"));
		Jars.fabric("one", "1.0", "META-INF/jars/l.jar").jar("META-INF/jars/l.jar", Jars.fabric("lib", "2.9.1")).write(mods("c-one.jar"));
		Jars.fabric("two", "1.0", "META-INF/jars/l.jar").jar("META-INF/jars/l.jar", Jars.fabric("lib", "2.10.0")).write(mods("d-two.jar"));
		var scan = OfflineMods.scan(game);
		assertEquals("10.1.105", scan.mods().get("cloth-config"));
		assertEquals("2.10.0", scan.mods().get("lib"), "bundled copies only: the newest, compared as versions");
	}

	@Test void fabricsLenientMetadataAndTheLoaderByMajority() throws IOException {
		Jars.of().text("fabric.mod.json", "{\n \"id\": \"tilt\",\n \"version\": \"1.1\",\n \"description\": \"Removes the tilt.\nTwo lines\tand a tab.\"\n}")
				.write(mods("tilt.jar"));
		for (int i = 0; i < 3; i++) {
			Jars.of().text("mcmod.info", "[]").write(mods("old" + i + ".jar"));
		}
		var scan = OfflineMods.scan(game);
		assertEquals("1.1", scan.mods().get("tilt"), "a line break inside a string, as Fabric's reader accepts");
		assertEquals(OfflineMods.Loader.UNKNOWN, scan.loader(), "one Fabric jar among older mods doesn't make a Fabric pack");
		assertEquals("{\"a\": \"x\\u000ay\", \"b\": \"q\\\"\\n\"}", OfflineMods.lenient("{\"a\": \"x\ny\", \"b\": \"q\\\"\\n\"}"));
	}

	@Test void mapsTheFolderCarriesButNotCakeConfighubsOwn() throws IOException {
		Jars.fabric("somemod", "2.0").text("assets/somemod/configmaps/somemod.json5", "{ mod: \"somemod\" }")
				.text("assets/somemod/configmaps/deeper/no.json5", "{}").write(mods("somemod.jar"));
		Jars.fabric("cakeconfighub", "0.1.1").text("assets/cakeconfighub/configmaps/sodium.json5", "{ mod: \"sodium\" }")
				.write(mods("cakeconfighub.jar"));
		Path pack = Files.createDirectories(game.resolve("config/cakeconfighub/configmaps"));
		Files.writeString(pack.resolve("pack.json5"), "{ mod: \"pack\" }");
		Files.writeString(pack.resolve("notes.txt"), "not a map");
		var scan = OfflineMods.scan(game);
		assertEquals(List.of("somemod", "pack"), scan.maps().stream().map(s -> s.id()).toList(), "mods' maps, then the pack's");
		assertEquals("somemod.jar!assets/somemod/configmaps/somemod.json5", scan.maps().get(0).name());
	}

	@Test void noModsFolderBrokenJarsAndCaps() throws IOException {
		var none = OfflineMods.scan(game);
		assertFalse(none.found());
		assertTrue(none.mods().isEmpty());

		Files.createDirectories(game.resolve("mods"));
		Files.writeString(mods("broken.jar"), "not a zip");
		Jars.of().text("fabric.mod.json", "{ \"id\": \"big\", \"pad\": \"" + "x".repeat(OfflineMods.MAX_METADATA) + "\" }").write(mods("big.jar"));
		Jars.of().text("fabric.mod.json", "{ \"id\": \"Not Valid\" }").write(mods("badid.jar"));
		Jars.of().text("fabric.mod.json", "{ id: oops").write(mods("badjson.jar"));
		Jars.fabric("fine", "1.0").write(mods("fine.jar"));
		var scan = OfflineMods.scan(game);
		assertEquals(List.of("fine"), List.copyOf(scan.mods().keySet()));
		assertTrue(scan.incomplete(), "metadata over the cap");
		assertTrue(scan.problems().contains("fabric.mod.json: over 256 KiB"), "and why");
		assertTrue(scan.problems().stream().anyMatch(p -> p.startsWith("broken.jar")));
		assertTrue(scan.problems().stream().anyMatch(p -> p.contains("not readable")));
	}

	@Test void aBigBundledModIsReadFromTheFileDeeperOnesAreCut() throws IOException {
		byte[] pad = new byte[(int) OfflineMods.MAX_NESTED + 1024];  // compresses to almost nothing
		Jars big = Jars.fabric("bigmod", "1.0").data("assets/bigmod/blob.bin", pad);
		Jars.fabric("host", "1.0", "META-INF/jars/big.jar").jar("META-INF/jars/big.jar", big).write(mods("a.jar"));
		var scan = OfflineMods.scan(game);
		assertTrue(scan.has("bigmod"), "one level down: streamed, no size cap");
		assertFalse(scan.incomplete());

		byte[] noise = new byte[pad.length];  // doesn't compress: the jar stays over the cap
		new java.util.Random(1).nextBytes(noise);
		Jars.fabric("outer", "1.0", "META-INF/jars/mid.jar")
				.jar("META-INF/jars/mid.jar", Jars.fabric("mid", "1.0", "META-INF/jars/deep.jar").jar("META-INF/jars/deep.jar",
						Jars.fabric("deepbig", "1.0").data("assets/deepbig/blob.bin", noise)))
				.write(mods("b.jar"));
		var deeper = OfflineMods.scan(game);
		assertTrue(deeper.has("mid"));
		assertFalse(deeper.has("deepbig"), "two levels down it would be copied into memory");
		assertTrue(deeper.incomplete());
		assertTrue(deeper.problems().stream().anyMatch(p -> p.contains("over 32 MiB")));
	}

	@Test void nestingDeeperThanTheLoadersGoIsCut() throws IOException {
		Jars inner = Jars.fabric("level" + (OfflineMods.MAX_DEPTH + 1), "1");
		for (int i = OfflineMods.MAX_DEPTH; i >= 1; i--) {
			inner = Jars.fabric("level" + i, "1", "META-INF/jars/n.jar").jar("META-INF/jars/n.jar", inner);
		}
		Jars.fabric("level0", "1", "META-INF/jars/n.jar").jar("META-INF/jars/n.jar", inner).write(mods("deep.jar"));
		var scan = OfflineMods.scan(game);
		assertTrue(scan.has("level" + OfflineMods.MAX_DEPTH));
		assertFalse(scan.has("level" + (OfflineMods.MAX_DEPTH + 1)));
		assertTrue(scan.incomplete());
	}
}
