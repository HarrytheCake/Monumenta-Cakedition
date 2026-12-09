package io.github.harrythecake.caketext.translator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import io.github.harrythecake.caketext.core.CakeText;
import io.github.harrythecake.caketext.translator.api.TranslatorApi;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** API version 2: {@code isTranslation} tells the Collector (its own core since 0.4.0) which texts the Translator made. */
class TranslatorApiTest {
	private static final String LANG = "zz_api";
	private static TranslationService service;

	@BeforeAll
	static void setUp() throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Path dir = CakeText.translations(LANG);
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("strings.json"), """
				{ "format": "caketext/strings", "version": 1, "lang": "zh_cn", "entries": [
				  { "src": "Talk to the guard", "dst": "和守卫交谈" }
				] }
				""", StandardCharsets.UTF_8);
		TranslatorConfig config = new TranslatorConfig();
		config.language = LANG;
		config.markers = TranslatorConfig.Markers.OFF;
		config.machine = false; // nothing here may reach an engine
		service = new TranslationService(config);
		service.reload();
	}

	@AfterAll
	static void cleanUp() throws Exception {
		try (Stream<Path> walk = Files.walk(CakeText.translations(LANG))) {
			walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		}
	}

	@Test
	void versionIsTwo() {
		assertEquals(2, TranslatorApi.version());
		assertEquals(2, TranslatorApi.VERSION);
	}

	@Test
	void theTranslatorsOutputIsATranslation() {
		Component original = Component.literal("Talk to the guard");
		Component translated = service.decorated(original, "title", null);
		assertNotNull(translated);
		assertEquals("和守卫交谈", translated.getString());
		assertTrue(TranslatorApi.isTranslation(translated));
		assertFalse(TranslatorApi.isTranslation(original));
	}

	@Test
	void anythingElseIsNot() {
		assertFalse(TranslatorApi.isTranslation(Component.literal("Talk to the guard")));
		assertFalse(TranslatorApi.isTranslation("Talk to the guard"));
		assertFalse(TranslatorApi.isTranslation(null));
	}
}
