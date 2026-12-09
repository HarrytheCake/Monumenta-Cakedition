package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CaptureStoreTest {
	@TempDir
	Path tmp;

	static Capture capture(String hash, long t) {
		JsonObject summary = new JsonObject();
		summary.addProperty("id", "minecraft:stick");
		JsonObject context = new JsonObject();
		context.addProperty("server", "sp_test");
		return new Capture(Kind.ITEM, hash, Source.HAND, t, t, 1, summary, context, "{id:\"minecraft:stick\"}");
	}

	@Test
	void dedupCountsAndFiles() throws IOException {
		CaptureStore s = new CaptureStore(tmp.resolve("sp_test"), "sp_test");
		assertTrue(s.offer(capture("aa", 1000)));
		assertTrue(s.offer(capture("bb", 1000)));
		assertFalse(s.offer(capture("aa", 2000)));
		assertTrue(s.bump(Kind.ITEM, "bb", 3000));
		assertFalse(s.bump(Kind.ITEM, "cc", 3000));
		assertEquals(2, s.count(Kind.ITEM));
		assertEquals(4, s.sightings(Kind.ITEM));
		assertEquals(2, s.pendingCount());
		s.flush(false);
		assertEquals(0, s.pendingCount());
		List<String> lines = Files.readAllLines(s.file(Kind.ITEM));
		assertEquals(2, lines.size(), "each subject is written once");
		// lines carry the first sighting's counts until compaction
		assertEquals(1, Capture.fromLine(lines.get(0)).seen());

		s.compact();
		lines = Files.readAllLines(s.file(Kind.ITEM));
		assertEquals(2, lines.size());
		Capture a = Capture.fromLine(lines.get(0));
		assertEquals("aa", a.hash());
		assertEquals(2, a.seen());
		assertEquals(2000, a.lastSeen());
		assertEquals(1000, a.firstSeen());

		JsonObject index = JsonParser.parseString(Files.readString(s.indexFile())).getAsJsonObject();
		assertEquals(2, index.getAsJsonObject("kinds").getAsJsonObject("item").get("captures").getAsInt());
		assertEquals(4, index.getAsJsonObject("kinds").getAsJsonObject("item").get("sightings").getAsInt());
		assertEquals("sp_test", index.get("server").getAsString());
	}

	@Test
	void reloadOverlaysIndex() {
		Path dir = tmp.resolve("mp_example.org");
		CaptureStore s = new CaptureStore(dir, "mp_example.org");
		s.offer(capture("aa", 1000));
		s.flush(true);
		for (int i = 0; i < 5; i++) {
			s.bump(Kind.ITEM, "aa", 5000 + i);
		}
		s.flush(true);  // index only: the line still says seen 1

		CaptureStore again = new CaptureStore(dir, "mp_example.org");
		again.load();
		assertEquals(1, again.count(Kind.ITEM));
		assertEquals(6, again.seen(Kind.ITEM, "aa"));
		assertTrue(again.known(Kind.ITEM, "aa"));
		assertFalse(again.offer(capture("aa", 9000)));
		assertEquals(7, again.seen(Kind.ITEM, "aa"));
	}

	@Test
	void indexWaitsUnlessForced() throws IOException {
		CaptureStore s = new CaptureStore(tmp.resolve("x"), "x");
		s.offer(capture("aa", 1000));
		s.flush(false);  // the first batch writes the index too
		assertTrue(Files.exists(s.indexFile()));
		String before = Files.readString(s.indexFile());
		s.bump(Kind.ITEM, "aa", 2000);
		s.flush(false);  // within 30 s: not rewritten
		assertEquals(before, Files.readString(s.indexFile()));
		s.flush(true);
		assertFalse(before.equals(Files.readString(s.indexFile())));
	}

	@Test
	void brokenLinesAreSkippedAndKept() throws IOException {
		Path dir = tmp.resolve("b");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("items.jsonl"), capture("aa", 1).toLine() + "\nnot json\n");
		CaptureStore s = new CaptureStore(dir, "b");
		s.load();
		assertEquals(1, s.count(Kind.ITEM));
		s.bump(Kind.ITEM, "aa", 5);
		s.compact();
		List<String> lines = Files.readAllLines(dir.resolve("items.jsonl"));
		assertEquals(2, lines.size());
		assertEquals("not json", lines.get(1));
		assertEquals(2, Capture.fromLine(lines.get(0)).seen());
	}

	@Test
	void writerFlushesInTheBackground() throws Exception {
		CaptureStore s = new CaptureStore(tmp.resolve("w"), "w");
		BackgroundWriter w = new BackgroundWriter(() -> s);
		s.offer(capture("aa", 1));
		w.submit(() -> s.flush(true));
		w.await(5000);
		assertEquals(1, Files.readAllLines(s.file(Kind.ITEM)).size());
	}
}
