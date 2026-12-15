package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deeply nested text is a normal parse error, never a StackOverflowError (answers and requests are untrusted). */
class CloudJsonDepthTest {
	static String lists(int depth) {
		return "[".repeat(depth) + "]".repeat(depth);
	}

	static String objects(int depth) {
		return "{a:".repeat(depth) + "1" + "}".repeat(depth);
	}

	@Test
	void sixtyFourLevelsAreFine() {
		assertTrue(Json.parse(lists(Json5.MAX_DEPTH), "t") instanceof List);
		assertTrue(Json.parse(objects(Json5.MAX_DEPTH), "t") instanceof Map);
		// levels closed again don't count: many siblings at depth 64
		String wide = "[" + (lists(Json5.MAX_DEPTH - 1) + ",").repeat(50) + "1]";
		assertEquals(51, ((List<?>) Json.parse(wide, "t")).size());
	}

	@Test
	void sixtyFiveLevelsAreAnError() {
		Json5Exception e = assertThrows(Json5Exception.class, () -> Json5.parse(lists(Json5.MAX_DEPTH + 1), "t"));
		assertTrue(e.problem.contains("nested deeper"), e.problem);
		assertThrows(Json5Exception.class, () -> Json.parse(objects(Json5.MAX_DEPTH + 1), "t"));
		assertThrows(Json5Exception.class, () -> Json.parse("{a:[{b:" + lists(Json5.MAX_DEPTH) + "}]}", "t"), "mixed objects and lists");
	}

	@Test
	void hugeNestingIsAnErrorNotAStackOverflow() {
		// ~200 KB of '[' used to throw StackOverflowError, which the callers' catch (IOException | RuntimeException) misses
		String deep = "[".repeat(200_000);
		assertThrows(Json5Exception.class, () -> Json5.parse(deep, "answer"));
		assertThrows(Json5Exception.class, () -> Json.parseObject("{x:" + "{y:".repeat(100_000), "answer"));
	}
}
