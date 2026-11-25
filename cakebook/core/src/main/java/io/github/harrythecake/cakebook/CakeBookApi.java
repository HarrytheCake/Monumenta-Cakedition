package io.github.harrythecake.cakebook;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

/**
 * CakeBook's API for other mods (since 0.2.0, {@link #VERSION} 1): books whose pages a mod makes in code, links on
 * those pages that run the mod's own actions, and opening the book at a page. Every signature uses only JDK types, so
 * a mod can call it by reflection without depending on CakeBook ({@code Class.forName("io.github.harrythecake.cakebook.CakeBookApi")};
 * read {@code VERSION} with {@code getField}, the constant is inlined).
 *
 * <ul>
 *   <li><b>Provided books</b> ({@link #registerBook}): the supplier returns the same files a books folder holds, by
 *       book-relative name: {@code book.json}, {@code <lang>/index.md}, {@code <lang>/<folder>/<page>.md} (see the
 *       README's book format; other files are ignored, images can use {@code namespace:path} resources). CakeBook calls
 *       it on the game thread when it next needs the books after a resource reload, a language change or
 *       {@link #refresh}, so the pages can show the player's current state and language. A provided book replaces a
 *       resource-pack or folder book with the same id. A supplier that throws is logged and its book left out.</li>
 *   <li><b>Actions</b> ({@link #registerAction}): a page link {@code <scheme>:<rest>} runs the action registered for
 *       that scheme with {@code <rest>} when the player clicks it (game thread). Unregistered schemes stay dead links,
 *       as before. CakeBook never runs commands or sends anything for an action: the mod does what it does.</li>
 *   <li>{@link #open}: shows the book at a page ({@code book:<id>/<path>}, {@code note:<id>}).</li>
 * </ul>
 */
public final class CakeBookApi {
	public static final int VERSION = 1;

	private static final Set<String> RESERVED = Set.of("http", "https", "book", "note", "file", "mailto", "ftp", "data", "javascript");
	private static final Map<String, Supplier<Map<String, String>>> BOOKS = new LinkedHashMap<>();
	private static final Map<String, Consumer<String>> ACTIONS = new LinkedHashMap<>();
	/** Set by the game side: shows a link's page in the book screen. */
	static volatile @Nullable Consumer<String> opener;

	private CakeBookApi() {}

	/**
	 * Adds (or replaces) a book made in code. {@code id}: {@code [a-z0-9_.-]+}.
	 *
	 * @param files book-relative file name → text (Markdown pages, {@code book.json})
	 */
	public static void registerBook(String id, Supplier<Map<String, String>> files) {
		if (!Library.isId(id)) {
			throw new IllegalArgumentException("Book id \"" + id + "\" isn't valid (a-z 0-9 _ - .)");
		}
		synchronized (BOOKS) {
			BOOKS.put(id, files);
		}
		CakeBook.invalidate();
	}

	public static void unregisterBook(String id) {
		synchronized (BOOKS) {
			BOOKS.remove(id);
		}
		CakeBook.invalidate();
	}

	/** Asks the book's supplier again (next time the books are needed); an open book screen shows the new page. */
	public static void refresh(String id) {
		CakeBook.invalidate();
	}

	/**
	 * Links {@code <scheme>:<rest>} on any page run {@code action.accept(rest)} on a click. {@code scheme}:
	 * {@code [a-z][a-z0-9_.-]*}, not one CakeBook uses itself (http, https, book, note, …).
	 */
	public static void registerAction(String scheme, Consumer<String> action) {
		String s = scheme.toLowerCase(Locale.ROOT);
		if (!s.matches("[a-z][a-z0-9_.\\-]*") || RESERVED.contains(s)) {
			throw new IllegalArgumentException("Link scheme \"" + scheme + "\" can't be used for actions");
		}
		synchronized (ACTIONS) {
			ACTIONS.put(s, action);
		}
	}

	/** Opens the book screen at {@code link} ({@code book:<id>[/<path>]}, {@code note:<id>}); false before the game is up. */
	public static boolean open(String link) {
		Consumer<String> o = opener;
		if (o == null) {
			return false;
		}
		o.accept(link);
		return true;
	}

	static Map<String, Supplier<Map<String, String>>> books() {
		synchronized (BOOKS) {
			return new LinkedHashMap<>(BOOKS);
		}
	}

	static @Nullable Consumer<String> action(String scheme) {
		synchronized (ACTIONS) {
			return ACTIONS.get(scheme.toLowerCase(Locale.ROOT));
		}
	}

	/** Runs the action of an {@link Links.Kind#ACTION} target; problems are logged, never thrown at the screen. */
	static void run(Links.Target target) {
		Consumer<String> action = target.book() == null ? null : action(target.book());
		if (action == null) {
			return;
		}
		try {
			action.accept(target.path());
		} catch (RuntimeException | LinkageError e) {
			CakeBook.LOGGER.warn("CakeBook: the action for {} failed: {}", target.toLink(), e.toString());
		}
	}
}
