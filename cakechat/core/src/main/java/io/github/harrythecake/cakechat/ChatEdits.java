package io.github.harrythecake.cakechat;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * What the {@code /cakechat} edit commands do to the config (0.5.0): find a window or tab by number or name, add,
 * remove and move them, and the {@link ConfigPaths.Spec}s for {@code get|set} on the whole config, one window and one
 * tab. The same rules as the settings screen: the main window (number 1) and a window's last tab can't be removed, a
 * tab or server pattern must be a valid regex, a timestamp pattern a valid date pattern. Plain Java, so tests can run it;
 * the caller saves the config and rebuilds the windows afterwards.
 */
public final class ChatEdits {
	private ChatEdits() {
	}

	/** {@code /cakechat get|set}: every plain setting except the file version; windows and tabs have their own commands. */
	public static final ConfigPaths.Spec CONFIG = ConfigPaths.Spec.of()
			.hide("configVersion")
			.range("history.maxMessages", 0, Integer.MAX_VALUE)
			.range("compact.searchLines", 1, 100)
			.range("compact.seconds", 1, 3600)
			.range("scroll.linesPerNotch", 1, 50)
			.range("backgroundOpacity", 0, 100)
			.range("backgroundDim", 0, 100)
			.check("timestamps.pattern", v -> ChatConfig.Timestamps.validPattern(v) ? null : "invalid date pattern");

	/** {@code /cakechat window <w> get|set}: position and size in GUI pixels (-1 = Minecraft's Chat Settings). */
	public static final ConfigPaths.Spec WINDOW = ConfigPaths.Spec.of()
			.hide("selectedTab")
			.range("x", 0, 10000)
			.range("bottom", 0, 10000)
			.range("width", -1, 10000)
			.range("height", -1, 10000)
			.range("unfocusedHeight", -1, 10000)
			.check("backgroundFile", ChatConfig::backgroundFileError);

	/** {@code /cakechat tab <w> <t> get|set}: patterns must compile, a name can't be blank. */
	public static final ConfigPaths.Spec TAB = ConfigPaths.Spec.of()
			.check("name", v -> v.isBlank() ? "empty name" : null)
			.check("pattern", TabRules::patternError)
			.check("server", TabRules::patternError);

	/** Number of the main window in commands; "main" names it too. */
	public static final String MAIN = "main";

	/**
	 * A window by number (1 = main) or the word "main"; -1 when there's no such window.
	 */
	public static int window(ChatConfig c, String ref) {
		if (ref == null) {
			return -1;
		}
		String r = ref.strip();
		if (r.equalsIgnoreCase(MAIN)) {
			return 0;
		}
		int n = number(r);
		return n >= 1 && n <= c.windows.size() ? n - 1 : -1;
	}

	/**
	 * A tab by number (1 = first) or name, -1 when there's none. A name matches the shown name ({@code shown}, e.g. the
	 * game's language for the default tabs), the saved name, or a default tab's key word ("trade" for
	 * {@code cakechat.tab.trade}), ignoring case; the first match wins. A number always means the position.
	 */
	public static int tab(ChatConfig.Window w, String ref, Function<ChatConfig.Tab, String> shown) {
		if (ref == null) {
			return -1;
		}
		String r = ConfigPaths.unquote(ref.strip());
		int n = number(r);
		if (n != Integer.MIN_VALUE) {
			return n >= 1 && n <= w.tabs.size() ? n - 1 : -1;
		}
		for (int i = 0; i < w.tabs.size(); i++) {
			ChatConfig.Tab t = w.tabs.get(i);
			String key = t.name.startsWith(ChatConfig.Tab.KEY_PREFIX) ? t.name.substring(ChatConfig.Tab.KEY_PREFIX.length()) : null;
			if (r.equalsIgnoreCase(shown.apply(t)) || r.equalsIgnoreCase(t.name) || r.equalsIgnoreCase(key)) {
				return i;
			}
		}
		return -1;
	}

	/** A new window to the right of the main one (as the settings screen's "Add window"); returns its index. */
	public static int addWindow(ChatConfig c) {
		c.windows.add(ChatConfig.Window.extra(c.windows.size()));
		return c.windows.size() - 1;
	}

	/** Removes a window; never the main one (index 0). False when nothing was removed. */
	public static boolean removeWindow(ChatConfig c, ChatConfig.Window w) {
		int i = indexOf(c.windows, w);
		if (i <= 0) {
			return false;
		}
		c.windows.remove(i);
		return true;
	}

	/** A new tab at the end of the window, showing every message until it gets a pattern; returns its index. */
	public static int addTab(ChatConfig.Window w, String name) {
		w.tabs.add(ChatConfig.Tab.named(name.strip(), ""));
		return w.tabs.size() - 1;
	}

	/** Removes a tab, never a window's last one; the selected tab stays the same tab where it can. */
	public static boolean removeTab(ChatConfig.Window w, ChatConfig.Tab t) {
		int i = indexOf(w.tabs, t);
		if (i < 0 || w.tabs.size() <= 1) {
			return false;
		}
		w.tabs.remove(i);
		if (w.selectedTab > i) {
			w.selectedTab--;
		}
		w.selectedTab = Math.max(0, Math.min(w.selectedTab, w.tabs.size() - 1));
		return true;
	}

	/**
	 * Moves a tab one place left ({@code by} = -1) or right (+1); the selected tab stays selected. Returns its new
	 * index, or -1 when it can't move that way.
	 */
	public static int moveTab(ChatConfig.Window w, int index, int by) {
		int to = index + by;
		if (index < 0 || index >= w.tabs.size() || to < 0 || to >= w.tabs.size()) {
			return -1;
		}
		Collections.swap(w.tabs, index, to);
		if (w.selectedTab == index) {
			w.selectedTab = to;
		} else if (w.selectedTab == to) {
			w.selectedTab = index;
		}
		return to;
	}

	/**
	 * Moves a tab to a slot (dragging it in the tab bar): {@code slot} = the position it goes in front of, 0..size
	 * (size = the end). The selected tab stays the same tab. Returns its new index, or -1 when it doesn't move.
	 */
	public static int moveTabTo(ChatConfig.Window w, int from, int slot) {
		if (from < 0 || from >= w.tabs.size() || slot < 0 || slot > w.tabs.size()) {
			return -1;
		}
		int to = slot > from ? slot - 1 : slot;
		if (to == from) {
			return -1;
		}
		ChatConfig.Tab selected = w.tabs.get(Math.max(0, Math.min(w.selectedTab, w.tabs.size() - 1)));
		w.tabs.add(to, w.tabs.remove(from));
		w.selectedTab = indexOf(w.tabs, selected);
		return to;
	}

	/** Longest channel name the "+" tab takes. */
	public static final int MAX_CHANNEL = 32;

	/** Whether a channel name can be used: one word (it goes into "/join name" and matches "&lt;name&gt; "), no angle brackets. */
	public static boolean validChannel(String name) {
		String n = name.strip();
		return !n.isEmpty() && n.length() <= MAX_CHANNEL && n.chars().noneMatch(c -> Character.isWhitespace(c) || c == '<' || c == '>');
	}

	/**
	 * A tab for one server channel (the "+" tab): named after it, shows lines starting with "&lt;channel&gt; " (how
	 * Monumenta marks a channel's lines), and joins the channel when selected if {@code join}. {@code server} is its
	 * server pattern ("" = every server).
	 */
	public static ChatConfig.Tab channelTab(String channel, boolean join, String server) {
		String c = channel.strip();
		ChatConfig.Tab t = ChatConfig.Tab.named(c, "^<" + regexLiteral(c) + "> ");
		t.channel = join ? c : "";
		t.server = server;
		return t;
	}

	/** Whether a window already has a tab for this channel (by its /join channel or the pattern channelTab makes). */
	public static boolean hasChannelTab(ChatConfig.Window w, String channel) {
		String c = channel.strip();
		String pattern = "^<" + regexLiteral(c) + "> ";
		return w.tabs.stream().anyMatch(t -> t.channel.equalsIgnoreCase(c) || t.pattern.equals(pattern));
	}

	/** The text as a regex that matches it literally; plain names stay readable in the settings (no \\Q…\\E). */
	static String regexLiteral(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if ("\\.[]{}()*+?^$|".indexOf(c) >= 0) {
				out.append('\\');
			}
			out.append(c);
		}
		return out.toString();
	}

	/** Position by identity (the config's classes have no equals), so a confirm after other edits finds the same thing. */
	public static <T> int indexOf(List<T> list, T item) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i) == item) {
				return i;
			}
		}
		return -1;
	}

	/** A tab name as a command argument: in quotes when it is empty or has a space (quotes inside are dropped). */
	public static String argument(String name) {
		boolean plain = !name.isEmpty() && name.chars().noneMatch(ch -> ch == ' ' || ch == '"');
		return plain ? name : "\"" + name.replace("\"", "") + "\"";
	}

	private static int number(String s) {
		if (s.isEmpty() || s.length() > 9) {
			return Integer.MIN_VALUE;
		}
		for (int i = 0; i < s.length(); i++) {
			if (s.charAt(i) < '0' || s.charAt(i) > '9') {
				return Integer.MIN_VALUE;
			}
		}
		return Integer.parseInt(s);
	}
}
