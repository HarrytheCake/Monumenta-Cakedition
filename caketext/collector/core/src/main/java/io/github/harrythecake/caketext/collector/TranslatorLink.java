package io.github.harrythecake.caketext.collector;

import java.lang.reflect.Method;
import java.util.function.Predicate;

import io.github.harrythecake.caketext.core.CakeText;

/**
 * Asks CakeText Translator whether a text object is one of its translations, so the Collector never records a
 * translation as game text. Since 0.4.0 each mod carries its own copy of the core, so the Collector can't look at
 * the Translator's marks itself: it calls {@code TranslatorApi.isTranslation(Object)} (API version 2) by reflection.
 * No Translator, or one older than 0.4.0 (API 1): every answer is false (a 0.3.x Translator marks its output in its
 * own core, which this jar can't see).
 */
public final class TranslatorLink {
	static final String API = "io.github.harrythecake.caketext.translator.api.TranslatorApi";

	private static volatile Predicate<Object> check;

	private TranslatorLink() {
	}

	/** True when the installed Translator made {@code text}. Never throws. */
	public static boolean isTranslation(Object text) {
		if (text == null) {
			return false;
		}
		Predicate<Object> c = check;
		if (c == null) {
			c = find(API, TranslatorLink.class.getClassLoader());
			check = c;
		}
		return c.test(text);
	}

	/** The check offered by class {@code className}, or "never" when it's missing, older than version 2 or broken. */
	static Predicate<Object> find(String className, ClassLoader loader) {
		Class<?> api;
		try {
			api = Class.forName(className, true, loader);
		} catch (ClassNotFoundException | LinkageError e) {
			return text -> false;
		}
		try {
			int version = (int) api.getMethod("version").invoke(null);
			if (version < 2) {
				CakeText.LOG.info("CakeText Translator API {} has no isTranslation (needs 2, Translator 0.4.0+): "
						+ "the Collector can't tell its translations apart", version);
				return text -> false;
			}
			Method is = api.getMethod("isTranslation", Object.class);
			return text -> {
				try {
					return (boolean) is.invoke(null, text);
				} catch (ReflectiveOperationException | RuntimeException e) {
					return false;
				}
			};
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			CakeText.LOG.warn("CakeText Translator API not usable from the Collector", e);
			return text -> false;
		}
	}
}
