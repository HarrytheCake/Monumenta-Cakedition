package io.github.harrythecake.cakechat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * config/cakechat/config.json. Plain Java (no Minecraft classes), so tests can load it.
 * Fields missing from the file keep the defaults below; unknown fields are ignored.
 */
public final class ChatConfig {
	static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Bumped when a field changes meaning, so {@link #load} can migrate old files. */
	public int configVersion = 5;
	public History history = new History();
	public Compact compact = new Compact();
	public Timestamps timestamps = new Timestamps();
	public Scroll scroll = new Scroll();
	public FindOptions find = new FindOptions();
	/**
	 * Moving windows (dragging the tab bar or a tab) and resizing them (the corner grip) in the open chat. Off by default
	 * so a stray drag can't move the chat; a missing field (files from before 0.3.1) reads as off, no migration needed.
	 */
	public boolean windowEditing = false;
	/** With CakeUI (3+) installed: an "Edit HUD" button at the right end of the main window's tab row while chat is open. */
	public boolean editHudButton = true;
	/** A "+" after the last tab in the open chat: adds a tab for a server channel (name, /join on or off). */
	public boolean addTabButton = true;
	/**
	 * How strongly a window's background picture shows (0-100 %), on top of the picture's own transparency. Only while
	 * the chat is open; see {@link Window#background}.
	 */
	public int backgroundOpacity = 85;
	/**
	 * A dark layer over a background picture (0-100 %), so white chat text stays readable on bright pictures (Paperbox's
	 * snowy ones). Not over the resource pack's panel, which is drawn as a panel already.
	 */
	public int backgroundDim = 35;
	/**
	 * What a tab with new messages shows after its name, for every tab whose own {@link Tab#unreadMark} is DEFAULT. A dot
	 * by default (author, 2026-12-06): the number was busy on Monumenta's chatty channels. Files without the field read
	 * the default, no migration.
	 */
	public UnreadMark unreadMark = UnreadMark.DOT;
	/** The first window is the main one (where the delayed-message bar shows); there is always at least one. */
	public List<Window> windows = new ArrayList<>(List.of(Window.main()));
	/** The player's own chat channel per server address (see {@link Channels}), so All can join it again after a restart. */
	public Map<String, String> channelMemory = new HashMap<>();

	public static final class History {
		/** Messages kept; 0 = no limit (what More Chat History gave the pack). */
		public int maxMessages = 0;
		/** Keep chat when leaving a world or server (what Don't Clear Chat History gave the pack). */
		public boolean keepOnDisconnect = true;
	}

	/** Repeated lines collapse into one with a counter. */
	public static final class Compact {
		public boolean enabled = true;
		/** Appended to the kept line; {count} = how many times it arrived. */
		public String format = " (x{count})";
		public Mode mode = Mode.LATEST;
		/** LATEST: how many of the newest lines are compared with a new one. */
		public int searchLines = 1;
		/** WITHIN_SECONDS: a repeat counts only if the earlier copy arrived this recently. */
		public int seconds = 60;
		/** Also compare colours and formatting, not only the words. */
		public boolean compareStyle = false;

		public enum Mode { LATEST, WITHIN_SECONDS }
	}

	public static final class Timestamps {
		public boolean enabled = false;
		/** java.time.format.DateTimeFormatter pattern. */
		public String pattern = "HH:mm";
		public Placement placement = Placement.HOVER;

		public enum Placement { HOVER, BEFORE, AFTER }

		public static boolean validPattern(String pattern) {
			try {
				DateTimeFormatter.ofPattern(pattern);
				return true;
			} catch (IllegalArgumentException e) {
				return false;
			}
		}
	}

	public static final class Scroll {
		/** Lines per mouse-wheel notch (Shift: always 1). Vanilla: 7. */
		public int linesPerNotch = 7;
		public boolean invert = false;
		public boolean scrollbar = true;
	}

	/** The find bar's toggles (Ctrl+F in the open chat), kept for next time. */
	public static final class FindOptions {
		public boolean regex = false;
		public boolean matchCase = false;
	}

	/**
	 * A chat box. Sizes and positions are GUI pixels; -1 = follow Minecraft's Chat Settings, which the first
	 * window does until it's resized.
	 */
	public static final class Window {
		/** From the screen's left edge to the box's left edge. */
		public int x = 0;
		/** From the screen's bottom edge to the box's bottom edge (vanilla: 40, above the input line). */
		public int bottom = 40;
		public int width = -1;
		/** While the chat is open. */
		public int height = -1;
		/** While it's closed. */
		public int unfocusedHeight = -1;
		public int selectedTab = 0;
		/**
		 * The picture behind this window while the chat is open (0.5.0); with a picture, the black strips behind each
		 * line are left out. Files without the field (older versions) read as {@link Background#DEFAULT}.
		 */
		public Background background = Background.DEFAULT;
		/** For {@link Background#FILE}: a PNG's name in {@code config/cakechat/backgrounds/} (just the name, no folders). */
		public String backgroundFile = "";
		public List<Tab> tabs = new ArrayList<>(List.of(new Tab()));

		/**
		 * The default main window: Monumenta's channels as tabs (shown only on Monumenta) after one for everything, then
		 * Runestone (Monumenta's card game: its messages start with "[RS]"; no channel to join).
		 */
		public static Window main() {
			Window w = new Window();
			w.tabs = new ArrayList<>(List.of(
					Tab.named(Tab.KEY_PREFIX + "all", ""),
					Tab.monumenta("global", "^<g> ", "g"),
					Tab.monumenta("lfg", "^<lfg> ", "lfg"),
					Tab.monumenta("trade", "^<tr> ", "tr"),
					Tab.monumenta("zh", "^<zh> ", "zh"),
					// a guild's channel: any <name> except the shared ones, then a [guild tag]; joins the tag from the tab list
					Tab.monumenta("guild", "^(?!<(?:lfg|tr|zh|es|mh)>)<.{2,5}.*>.*\\[.{2,5}\\]", GuildTag.PLACEHOLDER),
					Tab.monumenta("whisper", "whispers? to", ""),
					Tab.runestone()));
			return w;
		}

		/** A second (third…) window: to the right of the main one, with its own empty-pattern tab. */
		public static Window extra(int index) {
			Window w = new Window();
			w.x = 340;
			w.bottom = 40 + (index - 1) * 110;
			w.width = 240;
			w.height = 90;
			w.unfocusedHeight = 90;
			return w;
		}
	}

	/** Where a window's background picture comes from (only while the chat is open). */
	public enum Background {
		/** CakeCosmetic's chat choice when a mod supplies one (CakeCosmetic), else none. */
		DEFAULT,
		/** No picture: Minecraft's black strip behind each line, as before. */
		OFF,
		/** The picture another mod supplies (CakeCosmetic's gallery); none when no mod does. */
		COSMETIC,
		/** The resource packs' sprite {@code cakechat:background} (textures/gui/sprites/background.png, nine-slice). */
		PACK,
		/** {@link Window#backgroundFile} from {@code config/cakechat/backgrounds/}. */
		FILE
	}

	/** The mark after a tab's name while it has messages you haven't seen. */
	public enum UnreadMark {
		/** How many (99+ above 99). */
		NUMBER,
		/** A small dot: something new, not how much. */
		DOT,
		/** Nothing. */
		OFF
	}

	/** A tab's own unread mark: DEFAULT = the general {@link ChatConfig#unreadMark}. */
	public enum TabMark { DEFAULT, NUMBER, DOT, OFF }

	/** The unread mark this tab shows: none while muted, else its own choice, or the general one. */
	public UnreadMark unreadMark(Tab tab) {
		if (tab.muted) {
			return UnreadMark.OFF;
		}
		TabMark own = tab.unreadMark == null ? TabMark.DEFAULT : tab.unreadMark;
		return switch (own) {
			case DEFAULT -> unreadMark == null ? UnreadMark.DOT : unreadMark;
			case NUMBER -> UnreadMark.NUMBER;
			case DOT -> UnreadMark.DOT;
			case OFF -> UnreadMark.OFF;
		};
	}

	/** A file name for {@link Window#backgroundFile}: a plain name ending in .png, no folders; null when fine, else why not. */
	public static String backgroundFileError(String name) {
		if (name.isEmpty()) {
			return null;
		}
		if (name.contains("/") || name.contains("\\") || name.contains("..") || name.contains(":")) {
			return "just a file name, no folders";
		}
		if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".png")) {
			return "must be a .png file";
		}
		return null;
	}

	/** Which messages a tab shows; see {@link TabRules} for how tabs share them. */
	public static final class Tab {
		public String name = KEY_PREFIX + "all";
		/** Java regex, found anywhere in the message's text; empty = every message. */
		public String pattern = "";
		/** Higher first. */
		public int priority = 0;
		/** A message this tab takes isn't offered to lower-priority tabs in the same window… */
		public boolean skipOthers = false;
		/** …except to tabs with this on. */
		public boolean alwaysAdd = false;
		/** Put in front of what you send from this tab (e.g. "/g "); commands you type are sent unchanged. */
		public String prefix = "";
		/**
		 * Server chat channel this tab switches to ({@code /join <channel>}; a tab without one joins the player's own
		 * channel again). {@link GuildTag#PLACEHOLDER} = the player's guild channel from the tab list. See {@link Channels}.
		 */
		public String channel = "";
		/** Java regex found in the server's address; the tab only shows (and joins) there. Empty = every server. */
		public String server = "";
		/** The mark after this tab's name while it has new messages; DEFAULT = the general setting. */
		public TabMark unreadMark = TabMark.DEFAULT;
		/** Muted: drawn grey and never shows an unread mark; otherwise works as usual (takes messages, can be selected). */
		public boolean muted = false;
		/**
		 * Hidden: kept in the config but out of use, as if removed: not in the tab bar, can't be selected, takes no
		 * messages (so its skipOthers doesn't hold any back). Turned back on in the settings.
		 */
		public boolean hidden = false;

		/** A name starting with this is a translation key (the default tabs), shown in the game's language. */
		public static final String KEY_PREFIX = "cakechat.tab.";
		static final String MONUMENTA = "(^|\\.)playmonumenta\\.com(:\\d+)?$";

		public static Tab named(String name, String pattern) {
			Tab t = new Tab();
			t.name = name;
			t.pattern = pattern;
			return t;
		}

		static Tab monumenta(String key, String pattern, String channel) {
			Tab t = named(KEY_PREFIX + key, pattern);
			t.channel = channel;
			t.server = MONUMENTA;
			return t;
		}

		/** The Runestone tab's name: the game's own name, never translated (author, 2026-12-06), so plain text, not a key. */
		public static final String RUNESTONE = "Runestone";

		/**
		 * Runestone, Monumenta's card game: its system messages start with "[RS]" ("[RS] You are now spectating …").
		 * Brackets escaped: an unescaped {@code [RS]} would be a character class (any R or S). No channel: there is no
		 * Runestone chat channel to join, so a click joins the player's own channel back like All.
		 */
		static Tab runestone() {
			Tab t = named(RUNESTONE, "^\\[RS\\]");
			t.server = MONUMENTA;
			return t;
		}

		/** A field-by-field copy. */
		public Tab copy() {
			Tab t = new Tab();
			t.name = name;
			t.pattern = pattern;
			t.priority = priority;
			t.skipOthers = skipOthers;
			t.alwaysAdd = alwaysAdd;
			t.prefix = prefix;
			t.channel = channel;
			t.server = server;
			t.unreadMark = unreadMark;
			t.muted = muted;
			t.hidden = hidden;
			return t;
		}

		/**
		 * What the settings screen's reset brings this tab back to: the shipped default tab it came from (found by its
		 * translation-key name, or, once renamed, by its unchanged pattern), else (a tab the player added) a copy of
		 * itself as it is now, so a reset never turns it into a blank "All" tab.
		 */
		public Tab resetTarget() {
			List<Tab> shipped = Window.main().tabs;
			for (Tab d : shipped) {
				if (d.name.equals(name)) {
					return d;
				}
			}
			if (!name.startsWith(KEY_PREFIX) && !pattern.isEmpty()) {
				for (Tab d : shipped) {
					if (d.pattern.equals(pattern)) {
						return d;
					}
				}
			}
			return copy();
		}
	}

	/** Reads the file, or returns the defaults when it doesn't exist. A broken file is kept aside as {@code .broken}. */
	public static ChatConfig load(Path file) {
		if (!Files.exists(file)) {
			return new ChatConfig();
		}
		try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			ChatConfig config = GSON.fromJson(in, ChatConfig.class);
			return config == null ? new ChatConfig() : config.fillMissing().migrate();
		} catch (IOException | JsonParseException e) {
			LoggerFactory.getLogger("cakechat").warn("Unreadable {}, using defaults: {}", file, e.toString());
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) {
				// the next save overwrites it anyway
			}
			return new ChatConfig();
		}
	}

	/** Writes through a temp file, so a crash mid-write never leaves half a config. */
	public void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
			GSON.toJson(this, out);
		}
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/**
	 * Older files: 1 → 2 adds the Chinese channel tab after Trade in a main window that has the default tabs;
	 * 2 → 3 gives the default Guild tab the guild channel, unless the player set a channel on it;
	 * 3 → 4 repairs tabs the old settings reset blanked (see {@link #repairBlankedTabs});
	 * 4 → 5 adds the Runestone tab (see {@link #addRunestone}).
	 */
	private ChatConfig migrate() {
		if (configVersion < 2) {
			List<Tab> tabs = windows.get(0).tabs;
			int trade = -1;
			boolean hasZh = false;
			for (int i = 0; i < tabs.size(); i++) {
				String name = tabs.get(i).name;
				if (name.equals(Tab.KEY_PREFIX + "trade")) trade = i;
				if (name.equals(Tab.KEY_PREFIX + "zh")) hasZh = true;
			}
			if (trade >= 0 && !hasZh) {
				tabs.add(trade + 1, Tab.monumenta("zh", "^<zh> ", "zh"));
				if (windows.get(0).selectedTab > trade) windows.get(0).selectedTab++;
			}
			configVersion = 2;
		}
		if (configVersion < 3) {
			for (Tab tab : windows.get(0).tabs) {
				if (tab.name.equals(Tab.KEY_PREFIX + "guild") && tab.channel.isBlank()) {
					tab.channel = GuildTag.PLACEHOLDER;
				}
			}
			configVersion = 3;
		}
		if (configVersion < 4) {
			repairBlankedTabs(windows.get(0));
			configVersion = 4;
		}
		if (configVersion < 5) {
			addRunestone(windows.get(0));
			configVersion = 5;
		}
		return this;
	}

	/**
	 * 4 → 5 (CakeChat 0.5.0): a main window with the shipped Monumenta tabs (any {@code cakechat.tab.*} tab besides
	 * All) gets the Runestone tab after Whisper (else at the end), unless it already has one by that name or pattern.
	 * Setups without shipped tabs (a ChatPlus import, the player's own) are left alone.
	 */
	private static void addRunestone(Window main) {
		List<Tab> tabs = main.tabs;
		boolean shipped = false;
		int whisper = -1;
		Tab runestone = Tab.runestone();
		for (int i = 0; i < tabs.size(); i++) {
			Tab t = tabs.get(i);
			if (t.name.equalsIgnoreCase(Tab.RUNESTONE) || t.pattern.equals(runestone.pattern)) {
				return;
			}
			if (t.name.startsWith(Tab.KEY_PREFIX) && !t.name.equals(Tab.KEY_PREFIX + "all")) {
				shipped = true;
			}
			if (t.name.equals(Tab.KEY_PREFIX + "whisper")) {
				whisper = i;
			}
		}
		if (!shipped) {
			return;
		}
		int at = whisper >= 0 ? whisper + 1 : tabs.size();
		tabs.add(at, runestone);
		if (main.selectedTab >= at) {
			main.selectedTab++;
		}
	}

	/**
	 * What the shown name of {@code cakechat.tab.all} was in each language CakeChat 0.3.0 shipped (en_us; zh_cn and
	 * zh_tw). Other languages fall back to English.
	 */
	private static final Set<String> SHOWN_ALL_NAMES = Set.of("All", "全部");

	/**
	 * 3 → 4: before 0.4.0's reset fix, the settings screen's reset turned every default tab into a blank tab saved
	 * with the shown name "All" (or "全部") as plain text, and the fixed reset can't trace such a tab back. Put the
	 * shipped tab for that position back, when the main window still starts with the shipped "All" tab (as the old
	 * reset left it; a ChatPlus import names its own "All" tab in plain text) and that shipped tab isn't in the
	 * window already. A tab the player added is named "New tab", so it never looks like this.
	 */
	private static void repairBlankedTabs(Window main) {
		List<Tab> tabs = main.tabs;
		if (tabs.isEmpty() || !tabs.get(0).name.equals(Tab.KEY_PREFIX + "all")) {
			return;
		}
		List<Tab> shipped = Window.main().tabs;
		Set<String> present = new HashSet<>();
		for (Tab t : tabs) {
			present.add(t.name);
		}
		for (int i = 1; i < tabs.size() && i < shipped.size(); i++) {
			Tab shippedTab = shipped.get(i);
			if (isBlankedTab(tabs.get(i)) && !present.contains(shippedTab.name)) {
				tabs.set(i, shippedTab.copy());
				present.add(shippedTab.name);
			}
		}
	}

	/** Exactly what the old reset wrote: the shown "All" name and every other field at a new tab's value. */
	private static boolean isBlankedTab(Tab t) {
		Tab blank = new Tab();
		return SHOWN_ALL_NAMES.contains(t.name) && t.pattern.equals(blank.pattern) && t.priority == blank.priority
				&& t.skipOthers == blank.skipOthers && t.alwaysAdd == blank.alwaysAdd && t.prefix.equals(blank.prefix)
				&& t.channel.equals(blank.channel) && t.server.equals(blank.server);
	}

	/** A section written as {@code null} (or an unknown enum name, which Gson reads as null) falls back to its default. */
	private ChatConfig fillMissing() {
		ChatConfig defaults = new ChatConfig();
		if (history == null) history = defaults.history;
		if (compact == null) compact = defaults.compact;
		if (compact.mode == null) compact.mode = defaults.compact.mode;
		if (compact.format == null) compact.format = defaults.compact.format;
		if (timestamps == null) timestamps = defaults.timestamps;
		if (timestamps.placement == null) timestamps.placement = defaults.timestamps.placement;
		if (timestamps.pattern == null) timestamps.pattern = defaults.timestamps.pattern;
		if (scroll == null) scroll = defaults.scroll;
		if (find == null) find = defaults.find;
		if (unreadMark == null) unreadMark = defaults.unreadMark;
		if (channelMemory == null) channelMemory = new HashMap<>();
		if (windows == null) windows = new ArrayList<>();
		windows.removeIf(Objects::isNull);
		if (windows.isEmpty()) windows.add(Window.main());
		for (Window w : windows) {
			if (w.background == null) w.background = Background.DEFAULT;
			if (w.backgroundFile == null || backgroundFileError(w.backgroundFile) != null) w.backgroundFile = "";
			if (w.tabs == null) w.tabs = new ArrayList<>();
			w.tabs.removeIf(Objects::isNull);
			if (w.tabs.isEmpty()) w.tabs.add(new Tab());
			for (Tab t : w.tabs) {
				if (t.name == null) t.name = "Tab";
				if (t.pattern == null) t.pattern = "";
				if (t.prefix == null) t.prefix = "";
				if (t.channel == null) t.channel = "";
				if (t.server == null) t.server = "";
				if (t.unreadMark == null) t.unreadMark = TabMark.DEFAULT;
			}
			w.selectedTab = Math.max(0, Math.min(w.selectedTab, w.tabs.size() - 1));
		}
		return this;
	}
}
