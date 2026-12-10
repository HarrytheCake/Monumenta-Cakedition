package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.model.Layout;
import io.github.harrythecake.cakeui.model.LayoutInfo;
import io.github.harrythecake.cakeui.model.Loader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The settings screen's layout list: what it reads from each folder, and its order. */
class LayoutInfoTest {
	@TempDir
	Path game;

	private Path layout(String folder, String window) throws IOException {
		Path dir = game.resolve("cakeui/layouts").resolve(folder);
		Files.createDirectories(dir);
		if (window != null) {
			Files.writeString(dir.resolve("window.json5"), window);
		}
		return dir;
	}

	@Test
	void readsNameDescriptionAuthorAndPreview() throws IOException {
		Path dir = layout("window_dark", """
				{ format: 1, design: [1920, 1080],
				  name: "Cake Dark", description: "Dark panels, yellow accents.", author: "Someone" }
				""");
		Files.write(dir.resolve("preview.png"), new byte[] {1});
		LayoutInfo i = LayoutInfo.read(dir, "cakeui/layouts/window_dark", "en_us");
		assertEquals("Cake Dark", i.name());
		assertEquals("Dark panels, yellow accents.", i.description());
		assertEquals("Someone", i.author());
		assertEquals(dir.resolve("preview.png"), i.preview());
		assertNull(i.problem());
	}

	@Test
	void oldLayoutsListByFolderName() throws IOException {
		Path dir = layout("window_example", "{ format: 1 }");
		LayoutInfo i = LayoutInfo.read(dir, "cakeui/layouts/window_example", "en_us");
		assertEquals("window_example", i.name());
		assertEquals("", i.description());
		assertEquals("", i.author());
		assertNull(i.preview());
		assertNull(i.problem());
	}

	@Test
	void textPerLanguage() throws IOException {
		Path dir = layout("window_lang", """
				{ format: 1,
				  name: { en_us: "Clean", zh_cn: "简洁", zh_tw: "簡潔" },
				  description: { zh_cn: "只有中文" } }
				""");
		assertEquals("简洁", LayoutInfo.read(dir, "x", "zh_cn").name());
		assertEquals("簡潔", LayoutInfo.read(dir, "x", "ZH_TW").name());
		assertEquals("Clean", LayoutInfo.read(dir, "x", "de_de").name()); // en_us when the language has none
		assertEquals("只有中文", LayoutInfo.read(dir, "x", "en_us").description()); // else the first
	}

	@Test
	void problemsAreShownNotThrown() throws IOException {
		assertEquals(LayoutInfo.NO_WINDOW, LayoutInfo.read(layout("window_empty", null), "x", "en_us").problem());
		LayoutInfo broken = LayoutInfo.read(layout("window_broken", "{ format: 1, name: "), "x", "en_us");
		assertEquals(LayoutInfo.UNREADABLE, broken.problem());
		assertTrue(broken.detail().startsWith("line 1"), broken.detail());
		assertEquals("window_broken", broken.name());
		LayoutInfo future = LayoutInfo.read(layout("window_future", "{ format: 99, name: \"Future\" }"), "x", "en_us");
		assertEquals("Future", future.name());
		assertEquals(LayoutInfo.NEWER, future.problem());
		assertEquals("99", future.detail());
		assertEquals(LayoutInfo.NOT_FOUND, LayoutInfo.read(game.resolve("nowhere"), "nowhere", "en_us").problem());
	}

	@Test
	void listIsSortedByNameAndSkipsDotFolders() throws IOException {
		layout("window_b", "{ format: 1, name: \"beta\" }");
		layout("window_a", "{ format: 1, name: \"Zeta\" }");
		layout("window_c", "{ format: 1, name: \"Alpha\" }");
		layout(".generator", "{ format: 1 }");
		Files.writeString(game.resolve("cakeui/layouts/readme.txt"), "not a folder");
		List<LayoutInfo> list = LayoutInfo.list(game, "", "en_us");
		assertEquals(List.of("Alpha", "beta", "Zeta"), list.stream().map(LayoutInfo::name).toList());
		assertEquals("cakeseries/cakeui/layouts/window_c", list.get(0).path());
		assertTrue(Files.isDirectory(game.resolve("cakeseries/cakeui/layouts/window_c")), "the old folder moved in (ADR 0026)");
		assertFalse(Files.exists(game.resolve("cakeui")));
	}

	@Test
	void anOldConfigPathFindsTheMovedLayout() throws IOException {
		layout("window_mine", "{ format: 1, name: \"Mine\" }"); // in the old cakeui/layouts/
		Path moved = game.resolve("cakeseries/cakeui/layouts/window_mine").normalize();
		assertEquals(moved, LayoutInfo.resolve(game, "cakeui/layouts/window_mine"));
		assertEquals(moved, LayoutInfo.resolve(game, "cakeseries/cakeui/layouts/window_mine"));
		assertEquals(game.resolve("elsewhere/x").normalize(), LayoutInfo.resolve(game, "elsewhere/x"));
		assertTrue(Files.isRegularFile(moved.resolve("window.json5")));
	}

	@Test
	void listAddsTheConfiguredLayoutWhenItLivesElsewhere() throws IOException {
		layout("window_a", "{ format: 1 }");
		Path other = game.resolve("elsewhere/window_mine");
		Files.createDirectories(other);
		Files.writeString(other.resolve("window.json5"), "{ format: 1, name: \"Mine\" }");
		List<LayoutInfo> list = LayoutInfo.list(game, "elsewhere/window_mine", "en_us");
		assertEquals(2, list.size());
		assertEquals("elsewhere/window_mine", list.get(0).path());
		// the configured one is not added twice when it is in cakeui/layouts/ (whatever slashes it was written with)
		assertEquals(1, LayoutInfo.list(game, "cakeui\\layouts\\window_a\\", "en_us").size());
		assertTrue(LayoutInfo.isCurrent(list.get(1), game, "./cakeui/layouts/window_a"));
		assertFalse(LayoutInfo.isCurrent(list.get(1), game, ""));
	}

	@Test
	void noLayoutsFolderListsNothing() {
		assertTrue(LayoutInfo.list(game, "", "en_us").isEmpty());
	}

	@Test
	void loaderAcceptsTheInfoKeysAndThePreview() throws IOException {
		Path dir = layout("window_ok", """
				{ format: 1, name: { en_us: "OK", zh_cn: "好" }, description: "Fine.", author: "Someone" }
				""");
		Files.write(dir.resolve("preview.png"), new byte[] {1});
		Layout ok = Loader.load(dir).layout();
		assertTrue(ok.problems.isEmpty(), ok.problems.list().toString());
		Path bad = layout("window_bad", "{ format: 1, name: 3, author: { en_us: 4 } }");
		Layout l = Loader.load(bad).layout();
		assertEquals(2, l.problems.size(), l.problems.list().toString());
		assertTrue(l.problems.list().stream().anyMatch(p -> p.message().contains("'name' must be text")), l.problems.list().toString());
	}
}
