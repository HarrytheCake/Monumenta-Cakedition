package io.github.harrythecake.cakebook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** CakeBookApi: books made in code, refreshing them, action links. */
class ApiTest {
	@AfterEach
	void cleanUp() {
		CakeBookApi.unregisterBook("made");
		CakeBookApi.unregisterBook("broken");
		CakeBook.library(Library.EMPTY);
	}

	@Test
	void providedBookIsMadeWhenNeededAndAgainAfterRefresh() {
		AtomicInteger calls = new AtomicInteger();
		CakeBookApi.registerBook("made", () -> {
			int n = calls.incrementAndGet();
			return Map.of("book.json", "{\"title\": \"Made in code\", \"order\": 5}",
					"en_us/index.md", "# Home " + n,
					"en_us/things/one.md", "---\ntitle: First thing\n---\nBody [act](testapi:do/one)");
		});
		assertEquals(0, calls.get(), "nothing made until the books are needed");
		int version = CakeBook.version();
		Book book = CakeBook.library().book("made");
		assertNotNull(book);
		assertEquals(1, calls.get());
		assertEquals("Made in code", book.title("en_us"));
		assertEquals("Home 1", book.page("index", "zh_cn").title());
		assertEquals("First thing", book.page("things/one", "en_us").title());
		CakeBook.library();
		assertEquals(1, calls.get(), "kept until something changes");

		CakeBookApi.refresh("made");
		assertTrue(CakeBook.version() > version, "an open book screen sees the change");
		assertEquals("Home 2", CakeBook.library().book("made").page("index", "en_us").title());
		assertTrue(Search.find(CakeBook.library(), new java.util.ArrayList<>(), "en_us", "first thing", 10).size() >= 1, "searchable");
	}

	@Test
	void providedBookWinsOverLoadedOneAndBrokenOnesAreLeftOut() {
		CakeBook.library(new Library.Builder().page("made", "en_us/index.md", "# From a pack").page("pack", "en_us/index.md", "# Pack").build());
		CakeBookApi.registerBook("made", () -> Map.of("en_us/index.md", "# From the mod"));
		CakeBookApi.registerBook("broken", () -> {
			throw new IllegalStateException("made-up failure");
		});
		Library lib = CakeBook.library();
		assertEquals("From the mod", lib.book("made").page("index", "en_us").title());
		assertNotNull(lib.book("pack"));
		assertNull(lib.book("broken"));
		assertThrows(IllegalArgumentException.class, () -> CakeBookApi.registerBook("Bad Id", Map::of));
	}

	@Test
	void actionLinksRunTheModsAction() {
		assertNull(Links.resolve("made", "index", "testapi2:x"), "unregistered scheme: dead link as before");
		List<String> ran = new ArrayList<>();
		CakeBookApi.registerAction("testapi2", ran::add);
		Links.Target t = Links.resolve("made", "things/one", "testapi2:track/one/2");
		assertNotNull(t);
		assertEquals(Links.Kind.ACTION, t.kind());
		assertEquals("testapi2:track/one/2", t.toLink());
		CakeBookApi.run(t);
		assertEquals(List.of("track/one/2"), ran);
		assertThrows(IllegalArgumentException.class, () -> CakeBookApi.registerAction("https", s -> {}));
		assertThrows(IllegalArgumentException.class, () -> CakeBookApi.registerAction("book", s -> {}));
		CakeBookApi.registerAction("testapi3", s -> {
			throw new IllegalStateException("made-up failure");
		});
		CakeBookApi.run(Links.resolve(null, "", "testapi3:x")); // logged, not thrown
	}
}
