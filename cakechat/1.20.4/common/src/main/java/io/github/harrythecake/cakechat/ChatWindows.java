package io.github.harrythecake.cakechat;

import io.github.harrythecake.cakechat.mixin.PlayerListHudAccessor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * All chat windows: one {@link ChatView} per configured window, the tab rules, unread counts per tab, and the mouse
 * (which window a hover, click or scroll is for; moving, resizing and tab clicks while the chat is open), the find bar,
 * the copy menu (right-click a message), the previous/next tab keys, and the peek and hide keys.
 *
 * <p>Unread: a message is read once any window's selected tab shows it (on arrival, or when a tab that has it is
 * selected). Until then it counts once in every tab that has it; reading it in one tab takes it off all the others.
 */
public final class ChatWindows {
	private enum Drag { NONE, TAB, MOVE, RESIZE }

	/** A press on a tab turns into a move once the mouse travels this far. */
	private static final int DRAG_THRESHOLD = 3;
	/** A tab picked with the previous/next keys joins its channel once it stays selected this long (a held key repeats). */
	private static final long KEY_JOIN_DELAY_MILLIS = 400;

	private final Minecraft client;
	private final List<ChatView> views = new ArrayList<>();
	private final Channels channels = new Channels();
	private final FindBar findBar;
	private final CopyMenu copyMenu;
	/** The peek key is held (set every frame by CakeChat). */
	private boolean peeking;
	/** The hide key turned the chat off (memory only: a restart shows it again). */
	private boolean hidden;
	/** Address of the server we're on ("" in singleplayer), for the tabs' {@code server} patterns. */
	private String server = "";
	private final Map<String, Pattern> serverPatterns = new HashMap<>();
	private TabRules rules;
	private int[] unread;
	/** Messages no selected tab has shown yet; each one is counted in {@link #unread} for every tab that has it. */
	private final Set<ChatEntry> unseen = Collections.newSetFromMap(new IdentityHashMap<>());
	/** A tab picked by key whose channel is joined at {@link #pendingJoinAt} (see {@link #tick}); -1 = none. */
	private int pendingJoinWindow = -1;
	private long pendingJoinAt;
	/** The window last clicked; its selected tab's prefix goes in front of what you send. */
	private int active;

	private Drag drag = Drag.NONE;
	private ChatView dragView;
	private int dragTab;
	private double pressX;
	private double pressY;
	private int startX;
	private int startBottom;
	private int startWidth;
	private int startHeight;

	ChatWindows(Minecraft client) {
		this.client = client;
		this.findBar = new FindBar(client, this);
		this.copyMenu = new CopyMenu(client);
	}

	/** The windows' views, main window first (for the self-test). */
	List<ChatView> views() {
		rules();
		return views;
	}

	public FindBar findBar() {
		return findBar;
	}

	public CopyMenu copyMenu() {
		return copyMenu;
	}

	boolean peeking() {
		return peeking;
	}

	void setPeeking(boolean peeking) {
		this.peeking = peeking;
	}

	boolean hidden() {
		return hidden;
	}

	/** The hide key: chat off or on again; says so in the action bar. */
	void toggleHidden(Component key) {
		hidden = !hidden;
		client.gui.setOverlayMessage(hidden ? Component.translatable("cakechat.hide.on", key) : Component.translatable("cakechat.hide.off"), false);
	}

	/** The chat screen closed: the search and the copy menu end. */
	public void chatClosed() {
		findBar.chatClosed();
		copyMenu.close();
	}

	/** The windows or tabs in the config changed: new views and rules, every message sorted into tabs again. */
	public void rebuild() {
		List<ChatConfig.Window> config = CakeChat.config().windows;
		views.clear();
		for (ChatConfig.Window w : config) {
			w.selectedTab = Math.max(0, Math.min(w.selectedTab, w.tabs.size() - 1));
		}
		for (int i = 0; i < config.size(); i++) {
			views.add(new ChatView(client, this, i));
		}
		rules = TabRules.of(config);
		serverPatterns.clear();
		unread = new int[rules.size()];
		unseen.clear();
		pendingJoinWindow = -1;
		active = Math.min(active, views.size() - 1);
		drag = Drag.NONE;
		CakeChat.store().reroute();
	}

	TabRules rules() {
		if (rules == null) {
			rebuild();
		}
		return rules;
	}

	int unread(int window, int tab) {
		return unread[rules().index(window, tab)];
	}

	/** Re-wrap every window (timestamps, counters or Chat Settings changed). */
	public void invalidate() {
		views.forEach(ChatView::invalidate);
	}

	// ---- store events ----

	void added(ChatEntry entry) {
		findBar.added(entry);
		boolean seen = false;
		for (ChatView view : views) {
			view.added(entry);
			seen |= entry.tabs.get(rules.index(view.index, view.selected()));
		}
		if (!seen) {
			unseen.add(entry);
			countUnread(entry, 1);
		}
	}

	void removed(ChatEntry entry) {
		findBar.removed(entry);
		copyMenu.removed(entry);
		views.forEach(v -> v.removed(entry));
		if (unseen.remove(entry)) {
			countUnread(entry, -1);
		}
	}

	/** Adds {@code delta} to the unread count of every tab that has the message. */
	private void countUnread(ChatEntry entry, int delta) {
		for (int i = entry.tabs.nextSetBit(0); i >= 0 && i < unread.length; i = entry.tabs.nextSetBit(i + 1)) {
			unread[i] += delta;
		}
	}

	/** A tab got selected: its messages are read, in every tab that has them. */
	private void markRead(int tabIndex) {
		unseen.removeIf(entry -> {
			if (!entry.tabs.get(tabIndex)) {
				return false;
			}
			countUnread(entry, -1);
			return true;
		});
		unread[tabIndex] = 0;
	}

	void changed(ChatEntry entry) {
		views.forEach(v -> v.changed(entry));
	}

	void cleared() {
		copyMenu.close();
		views.forEach(ChatView::cleared);
		unseen.clear();
		Arrays.fill(unread, 0);
	}

	// ---- drawing ----

	public void render(GuiGraphics context, int currentTick, int mouseX, int mouseY) {
		rules();
		for (ChatView view : views) {
			view.render(context, currentTick, mouseX, mouseY, drag != Drag.NONE && drag != Drag.TAB && view == dragView);
		}
	}

	// ---- vanilla ChatHud calls, sent to the right window ----

	/** Mouse wheel and Page Up/Down: the window under the mouse, else the one last clicked. */
	public void scroll(int amount) {
		target().scroll(amount);
	}

	public void resetScroll() {
		views.forEach(ChatView::resetScroll);
	}

	/** Page Up/Down scroll by the visible lines of the window they go to. */
	public int visibleLineCount() {
		return target().visibleLineCount();
	}

	@Nullable
	public Style styleAt(double x, double y) {
		ChatView view = viewAt(x, y);
		return view == null ? null : view.styleAt(x, y);
	}

	@Nullable
	public GuiMessageTag indicatorAt(double x, double y) {
		ChatView view = viewAt(x, y);
		return view == null ? null : view.indicatorAt(x, y);
	}

	// ---- mouse in the open chat (ChatScreen) ----

	/**
	 * True when CakeChat used the click (copy menu, tab, tab bar, grip, delayed-message bar, right-click on a message).
	 * With {@link ChatConfig#windowEditing} off there is no grip and the tab bar doesn't move the window: a tab press
	 * still selects the tab on release, and a press on the bar's empty part isn't claimed.
	 */
	public boolean mouseClicked(double x, double y, int button) {
		rules();
		if (copyMenu.isOpen()) {
			// any click closes the menu; one on an item copies first
			boolean used = copyMenu.click(x, y);
			copyMenu.close();
			if (used) {
				return true;
			}
		}
		if (button == 1) {
			ChatView view = viewAt(x, y);
			ChatEntry entry = view == null ? null : view.entryAt(x, y);
			if (entry != null) {
				copyMenu.open(entry, x, y);
				return true;
			}
			return false;
		}
		if (button != 0) {
			return false;
		}
		if (!views.isEmpty() && views.get(0).inEditHudButton(x, y)) {
			client.setScreen(null);
			CakeUIBridge.openEditor(null);
			return true;
		}
		for (int i = views.size() - 1; i >= 0; i--) {
			ChatView view = views.get(i);
			if (view.inQueueBar(x, y)) {
				client.getChatListener().acceptNextDelayedMessage();
				return true;
			}
			if (view.inGrip(x, y)) {
				startDrag(Drag.RESIZE, view, x, y);
				return true;
			}
			int tab = view.tabAt(x, y);
			if (tab >= 0) {
				startDrag(Drag.TAB, view, x, y);
				dragTab = tab;
				return true;
			}
			if (view.inTabBar(x, y)) {
				if (!CakeChat.config().windowEditing) {
					// locked: nothing to do on the bar itself; not claimed, so other mods' drags still get it
					return false;
				}
				startDrag(Drag.MOVE, view, x, y);
				return true;
			}
			if (view.inBox(x, y)) {
				active = i;
				return false;
			}
		}
		return false;
	}

	public boolean mouseDragged(double x, double y, int button) {
		if (drag == Drag.NONE || button != 0) {
			return false;
		}
		int dx = (int) Math.round(x - pressX);
		int dy = (int) Math.round(y - pressY);
		// locked windows: a tab press stays a tab click however far the mouse goes
		if (drag == Drag.TAB && CakeChat.config().windowEditing
				&& (Math.abs(dx) >= DRAG_THRESHOLD || Math.abs(dy) >= DRAG_THRESHOLD)) {
			drag = Drag.MOVE;
		}
		if (drag == Drag.MOVE) {
			dragView.move(startX + dx, startBottom - dy);
		} else if (drag == Drag.RESIZE) {
			dragView.resize(startWidth + dx, startHeight - dy);
		}
		return true;
	}

	public boolean mouseReleased(double x, double y, int button) {
		if (drag == Drag.NONE || button != 0) {
			return false;
		}
		if (drag == Drag.TAB) {
			select(dragView, dragTab);
		}
		drag = Drag.NONE;
		CakeChat.saveConfigFile();
		return true;
	}

	/** {@code /cakechat edit}: window moving and resizing on or off (saved); returns the new state. */
	boolean toggleWindowEditing() {
		ChatConfig config = CakeChat.config();
		config.windowEditing = !config.windowEditing;
		// switched off in the middle of a move or resize: that drag ends here (a tab click stays a click)
		if (!config.windowEditing && (drag == Drag.MOVE || drag == Drag.RESIZE)) {
			drag = Drag.NONE;
		}
		CakeChat.saveConfigFile();
		return config.windowEditing;
	}

	private void startDrag(Drag kind, ChatView view, double x, double y) {
		drag = kind;
		dragView = view;
		active = view.index;
		pressX = x;
		pressY = y;
		startX = view.boxX();
		startBottom = view.window().bottom;
		startWidth = view.boxWidth();
		startHeight = view.boxHeight(true);
	}

	private void select(ChatView view, int tab) {
		selectTab(view, tab);
		joinChannel(view.window().tabs.get(tab));
	}

	/** Shows the tab in its window and marks its messages read; doesn't touch the server's channel. */
	private void selectTab(ChatView view, int tab) {
		view.window().selectedTab = tab;
		markRead(rules.index(view.index, tab));
		view.resetScroll();
		view.invalidate();
	}

	/** Joins the tab's server channel (or the player's own one back), as a tab click does. */
	private void joinChannel(ChatConfig.Tab tab) {
		pendingJoinWindow = -1;
		if (client.player == null) {
			return;
		}
		String channel = tab.channel;
		if (GuildTag.isPlaceholder(channel)) {
			channel = guildChannel();
			if (channel == null) {
				client.gui.setOverlayMessage(Component.translatable("cakechat.guild.unknown"), false);
				return;
			}
		}
		for (String command : channels.select(channel, System.currentTimeMillis())) {
			client.player.connection.sendCommand(command);
		}
	}

	/**
	 * The previous/next tab key in the open chat ({@code step} -1 or 1): the window under the mouse, else the one last
	 * clicked, moves to the neighbouring tab shown on this server, wrapping round at the ends. Its channel is joined
	 * once the key rests ({@link #KEY_JOIN_DELAY_MILLIS}), so running through the tabs sends one {@code /join}, not one
	 * per tab.
	 */
	public void cycleTab(int step) {
		ChatView view = target();
		int count = view.window().tabs.size();
		int tab = view.selected();
		for (int i = 1; i < count; i++) {
			int next = Math.floorMod(tab + step * i, count);
			if (view.tabShown(next)) {
				active = view.index;
				selectTab(view, next);
				pendingJoinWindow = view.index;
				pendingJoinAt = System.currentTimeMillis() + KEY_JOIN_DELAY_MILLIS;
				CakeChat.saveConfigFile();
				return;
			}
		}
	}

	/** Every client tick: a tab picked by key joins its channel once it has stayed selected long enough. */
	void tick() {
		if (pendingJoinWindow < 0 || System.currentTimeMillis() < pendingJoinAt) {
			return;
		}
		int w = pendingJoinWindow;
		pendingJoinWindow = -1;
		if (w < views.size()) {
			ChatView view = views.get(w);
			joinChannel(view.window().tabs.get(view.selected()));
		}
	}

	/** The player's guild channel from the tab list (read now), or null. */
	@Nullable
	private String guildChannel() {
		return GuildTag.find(tabListLines(), client.getUser().getName());
	}

	/** The tab list's lines as text, in the order the game shows them; empty when not in a world. */
	public List<String> tabListLines() {
		List<String> lines = new ArrayList<>();
		if (client.player == null) {
			return lines;
		}
		PlayerTabOverlay hud = client.gui.getTabList();
		for (PlayerInfo entry : ((PlayerListHudAccessor) hud).cakechat$collectPlayerEntries()) {
			lines.add(hud.getNameForDisplay(entry).getString());
		}
		return lines;
	}

	/** A command the player typed (without the slash): their own {@code /join} becomes their channel. */
	public void typedCommand(String command) {
		channels.typed(command);
		rememberChannel();
	}

	/** A line from the server, before anything shows it: true = the reply to CakeChat's own /join, hide it. */
	public boolean hideServerLine(String text) {
		boolean hide = channels.serverLine(text, System.currentTimeMillis());
		rememberChannel();
		return hide;
	}

	/** Joined a world or server. Another server than before: start from that server's remembered channel. */
	public void joined(String address) {
		if (!address.equalsIgnoreCase(server)) {
			channels.reset(CakeChat.config().channelMemory.get(address.toLowerCase(Locale.ROOT)));
		}
		server = address;
		invalidate();
	}

	/** Keeps the player's own channel for this server in the config (a few bytes), so it survives a restart. */
	private void rememberChannel() {
		if (server.isEmpty()) {
			return;
		}
		Map<String, String> memory = CakeChat.config().channelMemory;
		String key = server.toLowerCase(Locale.ROOT);
		String own = channels.own();
		if (!Objects.equals(memory.get(key), own)) {
			if (own == null) {
				memory.remove(key);
			} else {
				memory.put(key, own);
			}
			CakeChat.saveConfigFile();
		}
	}

	/** Whether a tab's {@code server} pattern allows the current server (empty = every server, invalid = none). */
	boolean onServer(String pattern) {
		if (pattern.isEmpty()) {
			return true;
		}
		Pattern p = serverPatterns.computeIfAbsent(pattern, regex -> {
			try {
				return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
			} catch (PatternSyntaxException e) {
				return null;
			}
		});
		return p != null && p.matcher(server).find();
	}

	/** What goes in front of a chat message sent now: the prefix of the active window's selected tab. */
	public String prefix() {
		if (views.isEmpty()) {
			return "";
		}
		ChatView view = views.get(Math.min(active, views.size() - 1));
		return view.window().tabs.get(view.selected()).prefix;
	}

	// ---- which window ----

	@Nullable
	private ChatView viewAt(double x, double y) {
		rules();
		for (int i = views.size() - 1; i >= 0; i--) {
			if (views.get(i).inBox(x, y)) {
				return views.get(i);
			}
		}
		return null;
	}

	private ChatView target() {
		rules();
		double x = client.mouseHandler.xpos() * client.getWindow().getGuiScaledWidth() / client.getWindow().getScreenWidth();
		double y = client.mouseHandler.ypos() * client.getWindow().getGuiScaledHeight() / client.getWindow().getScreenHeight();
		ChatView view = viewAt(x, y);
		return view != null ? view : views.get(Math.min(active, views.size() - 1));
	}
}
