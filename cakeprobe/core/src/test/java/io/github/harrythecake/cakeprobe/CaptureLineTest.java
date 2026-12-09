package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaptureLineTest {
	@Test
	void fieldOrderAndNoHtmlEscaping() {
		JsonObject summary = new JsonObject();
		summary.addProperty("lore", "Forged for <player>");
		JsonObject context = new JsonObject();
		context.addProperty("container", "Chest of <player>");
		Capture c = new Capture(Kind.ITEM, "0123456789abcdef0123456789abcdef", Source.CONTAINER, 1_700_000_000_000L,
				1_700_000_100_000L, 3, summary, context, "{a:\"<uuid>\"}");
		String line = c.toLine();
		assertFalse(line.contains("\\u003c"), line);
		assertTrue(line.contains("<player>"));
		assertFalse(line.contains("\n"));
		List<String> keys = new ArrayList<>(JsonParser.parseString(line).getAsJsonObject().keySet());
		assertEquals(List.of("format", "kind", "hash", "source", "firstSeen", "lastSeen", "seen", "summary", "context", "raw"), keys);
		Capture back = Capture.fromLine(line);
		assertEquals(c.hash(), back.hash());
		assertEquals(Source.CONTAINER, back.source());
		assertEquals(c.firstSeen(), back.firstSeen());
		assertEquals(c.lastSeen(), back.lastSeen());
		assertEquals(3, back.seen());
		assertEquals(c.raw(), back.raw());
		assertEquals("item", JsonParser.parseString(line).getAsJsonObject().get("kind").getAsString());
		assertEquals("2023-11-14T22:13:20Z", JsonParser.parseString(line).getAsJsonObject().get("firstSeen").getAsString());
	}

	@Test
	void kindsAndFiles() {
		assertEquals("items.jsonl", Kind.ITEM.fileName());
		assertEquals("particles.jsonl", Kind.PARTICLE.fileName());
		assertEquals(Kind.MOB, Kind.byId("mob"));
	}

	@Test
	void serverKeys() {
		assertEquals("monumenta", ServerKeys.server("server.playmonumenta.com:25565"));
		assertEquals("mp_example.org", ServerKeys.server("Example.org"));
		assertEquals("sp_new_world", ServerKeys.singleplayer("New World"));
	}

	@Test
	void config(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
		java.nio.file.Path f = tmp.resolve("config.json");
		ProbeConfig c = ProbeConfig.load(f);
		assertTrue(java.nio.file.Files.exists(f));
		assertEquals(2000, c.rateLimitPerMinute);
		assertTrue(c.records(Source.GROUND));
		assertFalse(c.records(Source.HAND), "presses aren't recording sources");
		java.nio.file.Files.writeString(f, "{\"flushSeconds\":0,\"record\":{\"ground\":false,\"bogus\":true}}");
		c = ProbeConfig.load(f);
		assertEquals(3, c.flushSeconds);
		assertFalse(c.records(Source.GROUND));
		assertTrue(c.records(Source.CHAT));
		assertFalse(c.record.containsKey("bogus"));
		java.nio.file.Files.writeString(f, "{broken");
		assertEquals(2000, ProbeConfig.load(f).rateLimitPerMinute);
	}
}
