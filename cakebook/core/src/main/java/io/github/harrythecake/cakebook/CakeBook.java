package io.github.harrythecake.cakebook;

import io.github.harrythecake.cakebook.platform.Services;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's id, log and loaded state (config, books, notes), without Minecraft classes. The game side
 * ({@code CakeBookClient} in each version's common part) fills it in.
 */
public final class CakeBook {
	public static final String MOD_ID = "cakebook";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static Config config = new Config();
	/** Books from resource packs and the books folder (the last reload). */
	private static Library loaded = Library.EMPTY;
	/** {@link #loaded} plus the books mods provide ({@link CakeBookApi}); null = make it again when next needed. */
	private static Library library;
	private static int version;
	private static Notes notes;

	private CakeBook() {}

	/** Reads config/cakebook/config.json5 and opens config/cakebook/notes/. Once, at client start. */
	public static void init() {
		config = Config.load();
		notes = new Notes(Services.PLATFORM.configDir().resolve(MOD_ID).resolve("notes"));
	}

	/** Reads config/cakebook/config.json5 again (/cakebook reload, CakeConfighub). */
	public static void reloadConfig() {
		config = Config.load();
	}

	static Config config() {
		return config;
	}

	/** Every book: the loaded ones plus the provided ones (their suppliers run here, on first use after a change). */
	static synchronized Library library() {
		if (library == null) {
			Library.Builder provided = new Library.Builder();
			for (Map.Entry<String, Supplier<Map<String, String>>> book : CakeBookApi.books().entrySet()) {
				try {
					Map<String, String> files = book.getValue().get();
					for (Map.Entry<String, String> file : files.entrySet()) {
						String text = file.getValue();
						provided.add(book.getKey(), file.getKey(), () -> text, "api:" + book.getKey() + "/" + file.getKey());
					}
				} catch (RuntimeException | LinkageError e) {
					LOGGER.warn("CakeBook: the provided book \"{}\" couldn't be made: {}", book.getKey(), e.toString());
				}
			}
			Library made = provided.build();
			for (String problem : provided.problems()) {
				LOGGER.warn(problem);
			}
			library = Library.merge(loaded, made);
		}
		return library;
	}

	/** After a reload: the books from resource packs and the folder. */
	static synchronized void library(Library loaded) {
		CakeBook.loaded = loaded;
		invalidate();
	}

	/** The provided books are made again when next needed; an open book screen re-shows its page. */
	static synchronized void invalidate() {
		library = null;
		version++;
	}

	/** Counts up whenever the books may have changed (reload, provided book refreshed). */
	static synchronized int version() {
		return version;
	}

	static Notes notes() {
		return notes;
	}
}
