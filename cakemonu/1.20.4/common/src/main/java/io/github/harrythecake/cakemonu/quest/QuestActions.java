package io.github.harrythecake.cakemonu.quest;

import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.platform.Services;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * What a press on a quest does (book link, list-screen button): track it on CakeMap (or show its coordinates in chat),
 * follow it with the HUD tracker (CakeUI), open its wiki page in CakeWiki. One press, one action; messages go to the
 * player's own chat window only; nothing is ever sent to the server. Render thread.
 */
public final class QuestActions {
	private static QuestTracker tracker = new QuestTracker();
	private static boolean book;

	private QuestActions() {
	}

	public static Path trackerFile() {
		return Services.PLATFORM.configDir().resolve(CakeMonu.MOD_ID).resolve("quest-tracker.json");
	}

	/** Reads the tracker and offers the quest book to CakeBook (when it has the API). Once, at client start. */
	public static void init() {
		loadTracker();
		book = Bridges.registerBook(QuestBookPages.BOOK, QuestActions::bookFiles, QuestBookPages.SCHEME, QuestActions::handle);
		Quests.onChange(() -> Bridges.refreshBook(QuestBookPages.BOOK));
	}

	public static QuestTracker tracker() {
		return tracker;
	}

	public static void loadTracker() {
		try {
			tracker = QuestTracker.read(trackerFile());
		} catch (IOException | RuntimeException e) {
			CakeMonu.LOG.warn("CakeMonu: can't read {} ({}); nothing tracked", trackerFile(), e.toString());
			tracker = new QuestTracker();
		}
	}

	public static void saveTracker() {
		try {
			tracker.write(trackerFile());
		} catch (IOException e) {
			CakeMonu.LOG.warn("CakeMonu: can't save {}: {}", trackerFile(), e.toString());
		}
	}

	/** The quest book's files for CakeBook, in the game's language. */
	public static Map<String, String> bookFiles() {
		Minecraft mc = Minecraft.getInstance();
		String lang = mc.getLanguageManager().getSelected();
		boolean server = Quests.knowsAdvancements();
		QuestBookPages.Options o = new QuestBookPages.Options(Bridges.mapAvailable(), Bridges.wikiAvailable(), Bridges.hudAvailable(),
				tracker.quest(), tracker.step(), server, Quests.matched());
		return QuestBookPages.files(Quests.data(), Quests.statuses(), I18n::get, lang, o);
	}

	/** Opens the quest book (CakeBook) at a page, else CakeMonu's own list. */
	public static void openBook(@Nullable Quest q) {
		if (book && Bridges.openBook("book:" + QuestBookPages.BOOK + (q == null ? "" : "/" + QuestBookPages.path(q)))) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.tell(() -> mc.setScreen(new QuestListScreen(null, q)));
	}

	/** A {@code cakemonu:} link from the book: {@code track/<id>[/<step>]}, {@code hud/<id>[/<step>]}, {@code wiki/<id>}, {@code untrack}. */
	public static void handle(String rest) {
		String[] parts = rest.split("/");
		if (parts[0].equals("untrack")) {
			untrack();
			return;
		}
		Quest q = parts.length > 1 ? Quests.data().get(parts[1]) : null;
		if (q == null) {
			return;
		}
		int step = -1;
		if (parts.length > 2) {
			try {
				step = Integer.parseInt(parts[2]);
			} catch (NumberFormatException ignored) {
				return;
			}
		}
		switch (parts[0]) {
			case "track" -> track(q, step);
			case "hud" -> trackHud(q, step);
			case "wiki" -> openWiki(q);
			default -> {
			}
		}
	}

	/** Track: CakeMap's tracked waypoint (its own built-in giver waypoint when it has one), else the coordinates in chat. */
	public static void track(Quest q, int step) {
		Quest.Place p = q.place(step);
		if (p == null) {
			return;
		}
		String name = placeName(q, step, p);
		String dim = q.dimension() != null ? q.dimension() : currentDimension();
		String result = Bridges.mapTrack(dim, p.x(), p.y(), p.z(), name, step < 0 ? q.cakemapId() : "");
		if (!result.isEmpty()) {
			say(Component.translatable("cakemonu.quests.msg.map", name));
			return;
		}
		say(Component.translatable("cakemonu.quests.msg.coords", name, q.region().isEmpty() ? "?" : q.region(),
				Component.literal(p.coords()).withStyle(ChatFormatting.AQUA)));
	}

	/** Track in HUD (CakeUI): the tracker panel follows this quest's place; pressing again on the same place stops it. */
	public static void trackHud(Quest q, int step) {
		if (q.place(step) == null) {
			return;
		}
		tracker.track(q.id(), step);
		saveTracker();
		Quests.changed();
		say(Component.translatable("cakemonu.quests.msg.hud", q.name()));
	}

	public static void untrack() {
		if (tracker.quest() == null) {
			return;
		}
		tracker.track(null, -1);
		saveTracker();
		Quests.changed();
		say(Component.translatable("cakemonu.quests.msg.untracked"));
	}

	/** The quest's page in CakeWiki (CakeWiki's own client command); without CakeWiki nothing happens. */
	public static boolean openWiki(Quest q) {
		return Bridges.openWiki(q.page().isEmpty() ? q.name() : q.page());
	}

	static String placeName(Quest q, int step, Quest.Place p) {
		if (!p.name().isEmpty()) {
			return p.name() + " (" + q.name() + ")";
		}
		if (step < 0) {
			return q.giver().isEmpty() ? q.name() : q.giver() + " (" + q.name() + ")";
		}
		return q.name() + ": " + I18n.get("cakemonu.quests.stepN", step + 1);
	}

	static String currentDimension() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? "" : mc.level.dimension().location().toString();
	}

	/** A line in the player's own chat window (local only, never sent). */
	static void say(Component text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui != null) {
			mc.gui.getChat().addMessage(Component.literal("CakeMonu: ").withStyle(ChatFormatting.GOLD).append(text.copy().withStyle(ChatFormatting.WHITE)));
		}
	}
}
