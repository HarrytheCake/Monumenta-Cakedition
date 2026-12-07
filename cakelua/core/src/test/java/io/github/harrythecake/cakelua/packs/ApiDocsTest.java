package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.api.ApiDocs;
import io.github.harrythecake.cakelua.sandbox.Limits;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.ScriptEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The API reference and annotations describe exactly what a running script pack has, and the files are current. */
class ApiDocsTest {
	@Test
	void everyGlobalIsDocumentedAndNothingElse() {
		Set<String> real = new TreeSet<>(ScriptEngine.baseGlobals());
		real.addAll(PackLibraries.allGlobals());
		assertEquals(real, new TreeSet<>(ApiDocs.globals()));
	}

	@Test
	void everyLibraryMemberIsDocumentedAndNothingElse(@TempDir Path game) throws Exception {
		Files.createDirectories(game.resolve("cakelua/packs/p/scripts"));
		Files.writeString(game.resolve("cakelua/packs/p/cakelua.json5"), "{ id: 'p', version: '1', api: 1, permissions: ['storage'] }");
		Files.writeString(game.resolve("cakelua/packs/p/scripts/main.lua"), "");
		PackManager.Host host = new PackManager.Host() {
			public Path gameDir() { return game; }
			public Path configDir() { return game.resolve("config/cakelua"); }
			public List<PackDiscovery.ModPacks> modPacks() { return List.of(); }
			public String modVersion(String modId) { return null; }
			public String serverKey() { return null; }
		};
		try (PackManager m = new PackManager(host, Limits.DEFAULT, new CakeLuaLog(null), b -> b.clock(() -> 0L))) {
			m.load();
			m.setOn("p", true);
			for (ApiDocs.Lib lib : ApiDocs.LIBS) {
				if (lib.global() == null && !lib.className().startsWith("cakelua.ServerStore") && !lib.className().equals("cakelua.Store")) continue;
				String path = lib.global() != null ? lib.global()
						: lib.className().startsWith("cakelua.ServerStore") ? "storage.server" : "storage.global";
				Outcome o = m.entry("p").pack().runChunk("scripts/test.lua",
						"local names = {} for k in pairs(" + path + ") do names[#names + 1] = k end table.sort(names) return table.concat(names, ',')");
				assertTrue(o.isDone(), o.toString());
				Set<String> real = new TreeSet<>(List.of(o.first().toString().split(",")));
				Set<String> documented = new TreeSet<>();
				lib.fields().forEach(f -> documented.add(f.name()));
				lib.fns().forEach(f -> documented.add(f.name()));
				if (path.equals("storage.server")) {
					ApiDocs.LIBS.stream().filter(l -> l.className().equals("cakelua.Store"))
							.forEach(l -> l.fns().forEach(f -> documented.add(f.name())));
				}
				assertEquals(documented, real, path);
			}
		}
	}

	@Test
	void generatedFilesAreCurrent() throws Exception {
		Path dir = Path.of(System.getProperty("cakelua.api", "../api"));
		List<String> stale = new ArrayList<>();
		if (!same(dir.resolve("cakelua.lua"), ApiDocs.annotations())) stale.add("cakelua.lua");
		if (!same(dir.resolve("API.md"), ApiDocs.reference())) stale.add("API.md");
		assertTrue(stale.isEmpty(), "out of date: " + stale + " (run ./gradlew :core:generateApi)");
	}

	private static boolean same(Path file, String text) throws Exception {
		return Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n").equals(text);
	}
}
