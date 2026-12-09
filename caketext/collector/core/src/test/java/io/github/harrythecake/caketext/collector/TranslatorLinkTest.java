package io.github.harrythecake.caketext.collector;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** The Collector's link to the Translator's {@code TranslatorApi.isTranslation}, with stand-in API classes. */
public class TranslatorLinkTest {
	private static final Object MARKED = new Object();

	/** Like the Translator's API 1 (0.3.x): no isTranslation. */
	public static final class ApiV1 {
		public static int version() {
			return 1;
		}
	}

	/** Like the Translator's API 2 (0.4.0): knows its own output by identity. */
	public static final class ApiV2 {
		public static int version() {
			return 2;
		}

		public static boolean isTranslation(Object text) {
			return text == MARKED;
		}
	}

	/** An API 2 whose check breaks. */
	public static final class ApiBroken {
		public static int version() {
			return 2;
		}

		public static boolean isTranslation(Object text) {
			throw new IllegalStateException("made-up failure");
		}
	}

	private static Predicate<Object> link(Class<?> api) {
		return TranslatorLink.find(api.getName(), TranslatorLinkTest.class.getClassLoader());
	}

	@Test
	void version2AsksTheTranslator() {
		Predicate<Object> p = link(ApiV2.class);
		assertTrue(p.test(MARKED));
		assertFalse(p.test(new Object()));
		assertFalse(p.test("[Quest] Talk to 3 guards"));
	}

	@Test
	void version1NeverMatches() {
		assertFalse(link(ApiV1.class).test(MARKED));
	}

	@Test
	void noTranslatorNeverMatches() {
		assertFalse(TranslatorLink.find("io.github.harrythecake.caketext.translator.api.NoSuchApi",
				TranslatorLinkTest.class.getClassLoader()).test(MARKED));
	}

	@Test
	void aFailingCheckIsFalse() {
		assertFalse(link(ApiBroken.class).test(MARKED));
	}

	@Test
	void nullIsNeverATranslation() {
		assertFalse(TranslatorLink.isTranslation(null));
	}
}
