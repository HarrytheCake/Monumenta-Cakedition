package io.github.harrythecake.cakechat;

import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.ChatVisiblity;

/**
 * One chat window: the messages of its selected tab, drawn like vanilla's chat box (layout, fade, indicator bar),
 * at the window's own position and size, with a tab bar under it while the chat is open.
 * Scale, opacity, background and line spacing come from Minecraft's Chat Settings for every window.
 */
public final class ChatView {
	/** Height of the tab bar under the box, in GUI pixels. */
	static final int TAB_BAR_HEIGHT = 12;
	/** Size of the unread dot (a 4x4 disc), see {@link ChatConfig.UnreadMark#DOT}. */
	private static final int UNREAD_DOT = 4;
	/** Size of the resize grip at the box's top-right corner (drawn only while window editing is on). */
	static final int GRIP = 6;
	private static final int MIN_WIDTH = 60;
	private static final int MIN_HEIGHT = 20;
	private static final int MIN_BOTTOM = 14 + TAB_BAR_HEIGHT + 2;

	private record Line(ChatEntry entry, FormattedCharSequence text, boolean endOfEntry) {
	}

	private final Minecraft client;
	private final ChatWindows windows;
	final int index;
	/** Wrapped lines of the selected tab, oldest first; {@link #newest} indexes from the bottom like vanilla's visibleMessages. */
	private final List<Line> lines = new ArrayList<>();
	private int scrolledLines;
	private boolean hasUnreadNewMessages;
	/** Width the lines were wrapped for; -1 = wrap everything again before the next draw. */
	private int wrapWidth = -1;
	private String timePattern;
	private DateTimeFormatter timeFormat;

	ChatView(Minecraft client, ChatWindows windows, int index) {
		this.client = client;
		this.windows = windows;
		this.index = index;
	}

	ChatConfig.Window window() {
		return CakeChat.config().windows.get(index);
	}

	/** Settings or the selected tab changed: wrap everything again before the next draw. */
	public void invalidate() {
		wrapWidth = -1;
	}

	/** In the selected tab, and found by the find bar while it searches. */
	private boolean shows(ChatEntry entry) {
		if (!entry.tabs.get(windows.rules().index(index, selected()))) {
			return false;
		}
		FindBar findBar = windows.findBar();
		return !findBar.searching() || findBar.find().matches(entry.content.getString());
	}

	/** Whether the tab shows: not hidden, and on this server (its {@code server} pattern). */
	boolean tabShown(int tab) {
		ChatConfig.Tab t = window().tabs.get(tab);
		return !t.hidden && windows.onServer(t.server);
	}

	/** The selected tab, or the first shown one when it's hidden on this server. */
	int selected() {
		ChatConfig.Window w = window();
		if (tabShown(w.selectedTab)) {
			return w.selectedTab;
		}
		for (int t = 0; t < w.tabs.size(); t++) {
			if (tabShown(t)) {
				return t;
			}
		}
		return w.selectedTab;
	}

	// ---- geometry (GUI pixels) ----

	int boxX() {
		return window().x;
	}

	/** GUI y of the box's bottom edge. */
	int boxBottom() {
		return client.getWindow().getGuiScaledHeight() - window().bottom;
	}

	int boxWidth() {
		int w = window().width;
		return w >= 0 ? w : hud().getWidth();
	}

	int boxHeight(boolean focused) {
		int h = focused ? window().height : window().unfocusedHeight;
		if (h >= 0) {
			return h;
		}
		double option = focused ? client.options.chatHeightFocused().get() : client.options.chatHeightUnfocused().get();
		return (int) (ChatComponent.getHeight(option) * scale());
	}

	/** The width the line strips cover (box + vanilla's 4 px either side, in GUI pixels): the picture covers the same. */
	int pictureWidth() {
		double scale = scale();
		return Mth.ceil((Mth.ceil(boxWidth() / scale) + 8) * scale);
	}

	int boxTop() {
		return boxBottom() - boxHeight(true);
	}

	private int visibleLineCount(boolean focused) {
		return Math.max(1, (int) (boxHeight(focused) / (lineHeight() * scale())));
	}

	int visibleLineCount() {
		return visibleLineCount(isChatFocused() || windows.peeking());
	}

	boolean inBox(double x, double y) {
		return x >= boxX() && x < boxX() + boxWidth() && y >= boxTop() && y < boxBottom();
	}

	/** Only while window editing is on (the grip is drawn only then). */
	boolean inGrip(double x, double y) {
		if (!CakeChat.config().windowEditing) {
			return false;
		}
		int right = boxX() + boxWidth();
		return x >= right - GRIP && x < right + 2 && y >= boxTop() - 2 && y < boxTop() + GRIP;
	}

	boolean inTabBar(double x, double y) {
		int top = boxBottom() + 1;
		return y >= top && y < top + TAB_BAR_HEIGHT && x >= boxX() && x < boxX() + Math.max(boxWidth(), barContentWidth());
	}

	/** The "+" tab (add a channel tab): {x, width} right after the last shown tab, or null when it's turned off. */
	@Nullable
	int[] addTabButton() {
		if (!CakeChat.config().addTabButton) {
			return null;
		}
		return new int[] {boxX() + tabsWidth(), client.font.width("+") + 8};
	}

	boolean inAddTabButton(double x, double y) {
		int[] b = addTabButton();
		int top = boxBottom() + 1;
		return b != null && x >= b[0] && x < b[0] + b[1] && y >= top && y < top + TAB_BAR_HEIGHT;
	}

	/** Tabs and the "+" tab, in GUI pixels from the box's left edge. */
	private int barContentWidth() {
		int[] b = addTabButton();
		return tabsWidth() + (b == null ? 0 : b[1] + 1);
	}

	/**
	 * Where a dragged tab would go for a mouse at x: the position (in the window's tab list) of the shown tab it goes
	 * in front of, or one past the last shown tab. Hidden and other-server tabs keep their places around it.
	 */
	int dropSlot(double x) {
		int left = boxX();
		int last = -1;
		List<ChatConfig.Tab> tabs = window().tabs;
		for (int t = 0; t < tabs.size(); t++) {
			if (!tabShown(t)) {
				continue;
			}
			int w = tabWidth(t);
			if (x < left + w / 2.0) {
				return t;
			}
			left += w + 1;
			last = t;
		}
		return last + 1;
	}

	/** The x of the gap in front of a slot (see {@link #dropSlot}). */
	private int slotX(int slot) {
		int left = boxX();
		for (int t = 0; t < window().tabs.size(); t++) {
			if (!tabShown(t)) {
				continue;
			}
			if (t >= slot) {
				return left - 1;
			}
			left += tabWidth(t) + 1;
		}
		return left - 1;
	}

	/** The tab under the point, or -1. */
	int tabAt(double x, double y) {
		if (!inTabBar(x, y)) {
			return -1;
		}
		int left = boxX();
		List<ChatConfig.Tab> tabs = window().tabs;
		for (int t = 0; t < tabs.size(); t++) {
			if (!tabShown(t)) {
				continue;
			}
			int w = tabWidth(t);
			if (x >= left && x < left + w) {
				return t;
			}
			left += w + 1;
		}
		return -1;
	}

	/** Rectangle of the delayed-message bar ("N chat messages waiting"), main window only: below the tab bar. */
	/** Only while the bar is drawn: processing an empty queue throws (vanilla checks the count too). */
	boolean inQueueBar(double x, double y) {
		if (client.getChatListener().queueSize() <= 0L) {
			return false;
		}
		int top = boxBottom() + 1 + TAB_BAR_HEIGHT + 1;
		return index == 0 && x >= boxX() && x < boxX() + boxWidth() && y >= top && y < top + 9;
	}

	void move(int x, int bottom) {
		int screenW = client.getWindow().getGuiScaledWidth();
		int screenH = client.getWindow().getGuiScaledHeight();
		ChatConfig.Window w = window();
		w.x = Mth.clamp(x, 0, Math.max(0, screenW - boxWidth()));
		// keep the box on screen and its tab bar above the input line (14 px high at the bottom)
		w.bottom = Mth.clamp(bottom, MIN_BOTTOM, Math.max(MIN_BOTTOM, screenH - boxHeight(true)));
	}

	void resize(int width, int height) {
		ChatConfig.Window w = window();
		int screenW = client.getWindow().getGuiScaledWidth();
		// a window that followed Chat Settings keeps its closed height
		int unfocused = boxHeight(false);
		w.width = Mth.clamp(width, MIN_WIDTH, Math.max(MIN_WIDTH, screenW - w.x));
		w.height = Mth.clamp(height, MIN_HEIGHT, Math.max(MIN_HEIGHT, boxBottom()));
		w.unfocusedHeight = Math.min(unfocused, w.height);
		invalidate();
	}

	// ---- store events ----

	void added(ChatEntry entry) {
		if (wrapWidth < 0 || !shows(entry)) {
			return;
		}
		List<Line> wrapped = wrap(entry);
		if (isChatFocused() && scrolledLines > 0) {
			// keep the lines being read in place, like vanilla
			hasUnreadNewMessages = true;
			scrolledLines += wrapped.size();
		}
		lines.addAll(wrapped);
	}

	void removed(ChatEntry entry) {
		replace(entry, List.of());
	}

	void changed(ChatEntry entry) {
		if (wrapWidth >= 0) {
			replace(entry, shows(entry) ? wrap(entry) : List.of());
		}
	}

	void cleared() {
		lines.clear();
		resetScroll();
	}

	/** Swaps an entry's lines (they're contiguous), keeping the scroll position on the same text. */
	private void replace(ChatEntry entry, List<Line> with) {
		int to = -1;
		if (!lines.isEmpty() && lines.get(0).entry == entry) {
			// history limit: the oldest entry goes
			to = 0;
			while (to < lines.size() && lines.get(to).entry == entry) {
				to++;
			}
		} else {
			for (int i = lines.size() - 1; i >= 0; i--) {
				if (lines.get(i).entry == entry) {
					to = i + 1;
					break;
				}
			}
		}
		if (to < 0) {
			return;
		}
		int from = to - 1;
		while (from > 0 && lines.get(from - 1).entry == entry) {
			from--;
		}
		int belowFromBottom = lines.size() - to;
		lines.subList(from, to).clear();
		lines.addAll(from, with);
		if (belowFromBottom < scrolledLines) {
			scrolledLines = Math.max(0, scrolledLines + with.size() - (to - from));
		}
	}

	private void ensureWrapped() {
		int width = Mth.floor(boxWidth() / scale());
		if (width == wrapWidth) {
			return;
		}
		wrapWidth = width;
		lines.clear();
		for (ChatEntry entry : CakeChat.store().entries()) {
			if (shows(entry)) {
				lines.addAll(wrap(entry));
			}
		}
		scroll(0);
	}

	private List<Line> wrap(ChatEntry entry) {
		int width = wrapWidth;
		if (entry.indicator != null && entry.indicator.icon() != null) {
			width -= entry.indicator.icon().width + 4 + 2;
		}
		List<FormattedCharSequence> wrapped = ComponentRenderUtils.wrapComponents(display(entry), width, client.font);
		List<Line> out = new ArrayList<>(wrapped.size());
		for (int j = 0; j < wrapped.size(); j++) {
			out.add(new Line(entry, wrapped.get(j), j == wrapped.size() - 1));
		}
		return out;
	}

	/** The entry as shown: find matches highlighted, compact counter and timestamp added. */
	private Component display(ChatEntry entry) {
		ChatConfig config = CakeChat.config();
		Component text = entry.content;
		if (windows.findBar().searching()) {
			text = highlight(text, windows.findBar().find().ranges(text.getString()));
		}
		if (entry.count > 1) {
			text = Component.empty().append(text)
					.append(Component.literal(Compactor.counter(config.compact.format, entry.count)).withStyle(ChatFormatting.GRAY));
		}
		if (config.timestamps.enabled) {
			String time = time(entry.millis, config.timestamps.pattern);
			text = switch (config.timestamps.placement) {
				case BEFORE -> Component.empty().append(Component.literal(time + " ").withStyle(ChatFormatting.GRAY)).append(text);
				case AFTER -> Component.empty().append(text).append(Component.literal(" " + time).withStyle(ChatFormatting.GRAY));
				case HOVER -> withHoverWhereMissing(text, new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(time)));
			};
		}
		return text;
	}

	private String time(long millis, String pattern) {
		if (!pattern.equals(timePattern)) {
			timePattern = pattern;
			timeFormat = ChatConfig.Timestamps.validPattern(pattern) ? DateTimeFormatter.ofPattern(pattern) : DateTimeFormatter.ofPattern("HH:mm");
		}
		try {
			return timeFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
		} catch (RuntimeException e) {
			// a field the pattern can't take from a time (hand-edited config)
			return "";
		}
	}

	/** Yellow and underlined where the find bar found something; clicks and hovers stay. */
	private static Component highlight(Component text, List<Find.Range> ranges) {
		if (ranges.isEmpty()) {
			return text;
		}
		MutableComponent out = Component.empty();
		int[] at = {0};
		text.visit((style, string) -> {
			int start = at[0];
			int end = start + string.length();
			int pos = start;
			for (Find.Range range : ranges) {
				int from = Math.max(range.start(), start);
				int to = Math.min(range.end(), end);
				if (from >= to) {
					continue;
				}
				if (from > pos) {
					out.append(Component.literal(string.substring(pos - start, from - start)).setStyle(style));
				}
				out.append(Component.literal(string.substring(from - start, to - start))
						.setStyle(style.withColor(ChatFormatting.YELLOW).withUnderlined(true)));
				pos = to;
			}
			if (pos < end) {
				out.append(Component.literal(string.substring(pos - start)).setStyle(style));
			}
			at[0] = end;
			return Optional.empty();
		}, Style.EMPTY);
		return out;
	}

	/** Puts {@code hover} on every run that has no hover of its own (item links, CakeText translations keep theirs). */
	private static Component withHoverWhereMissing(Component text, HoverEvent hover) {
		MutableComponent out = Component.empty();
		text.visit((style, string) -> {
			out.append(Component.literal(string).setStyle(style.getHoverEvent() == null ? style.withHoverEvent(hover) : style));
			return Optional.empty();
		}, Style.EMPTY);
		return out;
	}

	// ---- drawing (vanilla's ChatHud.render, on this window's lines and box) ----

	public void render(GuiGraphics context, int currentTick, int mouseX, int mouseY, boolean highlighted) {
		if (isChatHidden()) {
			return;
		}
		boolean open = isChatFocused();
		// peeking draws the chat as if it were open (no fade, full height), without the tab bar
		boolean focused = open || windows.peeking();
		if (!focused && windows.hidden()) {
			return;
		}
		ensureWrapped();
		if (open) {
			renderTabBar(context, mouseX, mouseY);
			if (CakeChat.config().windowEditing) {
				renderGrip(context, mouseX, mouseY, highlighted);
			}
		}
		if (index == 0) {
			renderQueueBar(context);
		}
		// a background picture (0.5.0) only while the chat is open (or peeked); it replaces the per-line strips
		boolean picture = focused && ChatBackgrounds.draw(context, index, window(), boxX(), boxTop(), pictureWidth(), boxHeight(true));
		int visibleLineCount = visibleLineCount(focused);
		int lineCount = lines.size();
		if (lineCount <= 0) {
			return;
		}
		float scale = (float) scale();
		int width = Mth.ceil(boxWidth() / scale);
		context.pose().pushPose();
		context.pose().translate((float) boxX(), 0.0F, 0.0F);
		context.pose().scale(scale, scale, 1.0F);
		context.pose().translate(4.0F, 0.0F, 0.0F);
		int bottom = Mth.floor(boxBottom() / scale);
		int hoveredEntry = messageIndex(toChatLineX(mouseX), toChatLineY(mouseY));
		double textOpacity = textOpacity();
		double backgroundOpacity = picture ? 0.0 : client.options.textBackgroundOpacity().get();
		double spacing = client.options.chatLineSpacing().get();
		int lineHeight = lineHeight();
		int textOffset = (int) Math.round(-8.0 * (spacing + 1.0) + 4.0 * spacing);
		int drawn = 0;

		for (int r = 0; r + scrolledLines < lineCount && r < visibleLineCount; r++) {
			int s = r + scrolledLines;
			Line line = newest(s);
			int age = currentTick - line.entry.tick;
			if (age < 200 || focused) {
				double fade = focused ? 1.0 : opacityMultiplier(age);
				int textAlpha = (int) (255.0 * fade * textOpacity);
				int backgroundAlpha = (int) (255.0 * fade * backgroundOpacity);
				drawn++;
				if (textAlpha > 3) {
					// (backgroundAlpha is 0 under a picture: fill() with alpha 0 draws nothing)
					int y = bottom - r * lineHeight;
					int textY = y + textOffset;
					context.pose().pushPose();
					context.pose().translate(0.0F, 0.0F, 50.0F);
					context.fill(-4, y - lineHeight, width + 4 + 4, y, backgroundAlpha << 24);
					GuiMessageTag indicator = line.entry.indicator;
					if (indicator != null) {
						context.fill(-4, y - lineHeight, -2, y, indicator.indicatorColor() | textAlpha << 24);
						if (s == hoveredEntry && indicator.icon() != null) {
							GuiMessageTag.Icon icon = indicator.icon();
							icon.draw(context, indicatorX(line), textY + 9 - icon.height - 1);
						}
					}
					context.pose().translate(0.0F, 0.0F, 50.0F);
					context.drawString(client.font, line.text, 0, textY, 0xFFFFFF + (textAlpha << 24));
					context.pose().popPose();
				}
			}
		}

		if (focused && CakeChat.config().scroll.scrollbar) {
			int total = lineCount * lineHeight;
			int shown = drawn * lineHeight;
			int top = scrolledLines * shown / lineCount - bottom;
			int barHeight = shown * shown / total;
			if (total != shown) {
				int alpha = top > 0 ? 170 : 96;
				int color = hasUnreadNewMessages ? 0xCC3333 : 0x3333AA;
				int x = width + 4;
				context.fill(x, -top, x + 2, -top - barHeight, 100, color + (alpha << 24));
				context.fill(x + 2, -top, x + 1, -top - barHeight, 100, 0xCCCCCC + (alpha << 24));
			}
		}
		context.pose().popPose();
	}

	private void renderTabBar(GuiGraphics context, int mouseX, int mouseY) {
		int top = boxBottom() + 1;
		int left = boxX();
		int background = (int) (255.0 * client.options.textBackgroundOpacity().get());
		List<ChatConfig.Tab> tabs = window().tabs;
		int hovered = tabAt(mouseX, mouseY);
		context.pose().pushPose();
		context.pose().translate(0.0F, 0.0F, 100.0F);
		int selectedTab = selected();
		int dragged = windows.reorderTab(this);
		for (int t = 0; t < tabs.size(); t++) {
			if (!tabShown(t)) {
				continue;
			}
			int w = tabWidth(t);
			boolean selected = t == selectedTab;
			int alpha = Math.min(255, background + (selected ? 96 : t == hovered || t == dragged ? 48 : 0));
			context.fill(left, top, left + w, top + TAB_BAR_HEIGHT, alpha << 24);
			if (selected) {
				context.fill(left, top + TAB_BAR_HEIGHT - 1, left + w, top + TAB_BAR_HEIGHT, 0xFFFFFFFF);
			}
			int textX = left + 4;
			String name = CakeChat.tabName(tabs.get(t));
			// muted: greyed out (its unread mark is off too, see ChatConfig.unreadMark)
			int color = tabs.get(t).muted ? (selected ? 0x9A9A9A : 0x5E5E5E) : (selected ? 0xFFFFFF : 0xAAAAAA);
			context.drawString(client.font, name, textX, top + 2, color);
			drawUnread(context, t, textX + client.font.width(name) + 3, top);
			left += w + 1;
		}
		int[] plus = addTabButton();
		if (plus != null) {
			boolean hot = inAddTabButton(mouseX, mouseY);
			context.fill(plus[0], top, plus[0] + plus[1], top + TAB_BAR_HEIGHT, Math.min(255, background + (hot ? 48 : 0)) << 24);
			context.drawString(client.font, "+", plus[0] + 4, top + 2, hot ? 0xFFFFFF : 0xAAAAAA);
		}
		if (dragged >= 0) {
			// where the dragged tab lands: a white bar in the gap
			int x = slotX(windows.reorderSlot(this));
			context.fill(x, top - 1, x + 1, top + TAB_BAR_HEIGHT + 1, 0xFFFFFFFF);
		}
		int[] b = editHudButton();
		if (b != null) {
			int bx = b[0];
			boolean hot = mouseX >= bx && mouseX < bx + b[2] && mouseY >= top && mouseY < top + TAB_BAR_HEIGHT;
			String label = Component.translatable("cakechat.editHud").getString();
			context.fill(bx, top, bx + b[2], top + TAB_BAR_HEIGHT, Math.min(255, background + (hot ? 48 : 0)) << 24);
			context.drawString(client.font, label, bx + 3, top + 2, hot ? 0xFFD000 : 0xAAAAAA);
		}
		context.pose().popPose();
	}

	/** The "Edit HUD" button (CakeUI's HUD editor): {x, y, width} at the right end of the main window's tab row, or null. */
	@Nullable
	int[] editHudButton() {
		if (index != 0 || !CakeChat.config().editHudButton || !CakeUIBridge.available()) {
			return null;
		}
		int w = client.font.width(Component.translatable("cakechat.editHud").getString()) + 6;
		int x = Math.max(boxX() + barContentWidth() + 2, boxX() + boxWidth() - w);
		return new int[] {x, boxBottom() + 1, w};
	}

	boolean inEditHudButton(double x, double y) {
		int[] b = editHudButton();
		return b != null && x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + TAB_BAR_HEIGHT;
	}

	private void renderGrip(GuiGraphics context, int mouseX, int mouseY, boolean highlighted) {
		int right = boxX() + boxWidth();
		int top = boxTop();
		boolean hot = highlighted || inGrip(mouseX, mouseY);
		int color = hot ? 0xFFFFFFFF : 0x80FFFFFF;
		context.pose().pushPose();
		context.pose().translate(0.0F, 0.0F, 100.0F);
		context.fill(right - GRIP, top, right, top + 1, color);
		context.fill(right - 1, top, right, top + GRIP, color);
		if (highlighted) {
			// the whole box while it's being moved or resized
			int left = boxX();
			int bottom = boxBottom();
			context.fill(left, top, right, top + 1, 0x60FFFFFF);
			context.fill(left, bottom - 1, right, bottom, 0x60FFFFFF);
			context.fill(left, top, left + 1, bottom, 0x60FFFFFF);
			context.fill(right - 1, top, right, bottom, 0x60FFFFFF);
		}
		context.pose().popPose();
	}

	private void renderQueueBar(GuiGraphics context) {
		long queued = client.getChatListener().queueSize();
		if (queued <= 0L) {
			return;
		}
		int top = boxBottom() + 1 + TAB_BAR_HEIGHT + 1;
		int alpha = (int) (128.0 * textOpacity());
		int background = (int) (255.0 * client.options.textBackgroundOpacity().get());
		context.pose().pushPose();
		context.pose().translate(0.0F, 0.0F, 100.0F);
		context.fill(boxX(), top, boxX() + boxWidth(), top + 9, background << 24);
		context.drawString(client.font, Component.translatable("chat.queue", queued), boxX() + 2, top + 1, 0xFFFFFF + (alpha << 24));
		context.pose().popPose();
	}

	private int tabWidth(int tab) {
		ChatConfig.Tab t = window().tabs.get(tab);
		int w = client.font.width(CakeChat.tabName(t)) + 8;
		int mark = unreadWidth(tab);
		return mark > 0 ? w + mark + 3 : w;
	}

	private int tabsWidth() {
		int w = 0;
		for (int t = 0; t < window().tabs.size(); t++) {
			if (tabShown(t)) {
				w += tabWidth(t) + 1;
			}
		}
		return w;
	}

	private static String unreadLabel(int unread) {
		return unread > 99 ? "99+" : Integer.toString(unread);
	}

	/** Width of the unread mark after a tab's name (0 = none): the tab's own choice or the general one. */
	private int unreadWidth(int tab) {
		int unread = windows.unread(index, tab);
		if (unread <= 0) {
			return 0;
		}
		return switch (CakeChat.config().unreadMark(window().tabs.get(tab))) {
			case NUMBER -> client.font.width(unreadLabel(unread));
			case DOT -> UNREAD_DOT;
			case OFF -> 0;
		};
	}

	/** The unread mark at x: the count, or a small round dot centred on the text's middle. */
	private void drawUnread(GuiGraphics context, int tab, int x, int top) {
		int unread = windows.unread(index, tab);
		if (unread <= 0) {
			return;
		}
		switch (CakeChat.config().unreadMark(window().tabs.get(tab))) {
			case NUMBER -> context.drawString(client.font, unreadLabel(unread), x, top + 2, 0xFFFF55);
			case DOT -> {
				int y = top + 3;
				context.fill(x + 1, y, x + UNREAD_DOT - 1, y + UNREAD_DOT, 0xFFFFFF55);
				context.fill(x, y + 1, x + UNREAD_DOT, y + UNREAD_DOT - 1, 0xFFFFFF55);
			}
			case OFF -> {
			}
		}
	}

	private double textOpacity() {
		return client.options.chatOpacity().get() * 0.9F + 0.1F;
	}

	private static double opacityMultiplier(int age) {
		double d = Mth.clamp((1.0 - age / 200.0) * 10.0, 0.0, 1.0);
		return d * d;
	}

	// ---- input (vanilla's ChatHud methods, on this window) ----

	public void scroll(int amount) {
		scrolledLines += amount;
		int max = lines.size() - visibleLineCount();
		if (scrolledLines > max) {
			scrolledLines = max;
		}
		if (scrolledLines <= 0) {
			scrolledLines = 0;
			hasUnreadNewMessages = false;
		}
	}

	public void resetScroll() {
		scrolledLines = 0;
		hasUnreadNewMessages = false;
	}

	@Nullable
	public Style styleAt(double x, double y) {
		double lineX = toChatLineX(x);
		int i = lineIndex(lineX, toChatLineY(y));
		return i >= 0 ? client.font.getSplitter().componentStyleAtWidth(newest(i).text, Mth.floor(lineX)) : null;
	}

	/** The message under the point in the open chat (for the copy menu), or null. */
	@Nullable
	ChatEntry entryAt(double x, double y) {
		int i = lineIndex(toChatLineX(x), toChatLineY(y));
		return i >= 0 ? newest(i).entry : null;
	}

	@Nullable
	public GuiMessageTag indicatorAt(double x, double y) {
		double lineX = toChatLineX(x);
		int i = messageIndex(lineX, toChatLineY(y));
		if (i < 0) {
			return null;
		}
		Line line = newest(i);
		GuiMessageTag indicator = line.entry.indicator;
		if (indicator == null) {
			return null;
		}
		if (lineX < 0.0) {
			return indicator;
		}
		GuiMessageTag.Icon icon = indicator.icon();
		int iconX = indicatorX(line);
		return icon != null && lineX >= iconX && lineX <= iconX + icon.width ? indicator : null;
	}

	private int indicatorX(Line line) {
		return client.font.width(line.text) + 4;
	}

	private Line newest(int i) {
		return lines.get(lines.size() - 1 - i);
	}

	private double toChatLineX(double x) {
		return (x - boxX()) / scale() - 4.0;
	}

	private double toChatLineY(double y) {
		return (boxBottom() - y) / (scale() * lineHeight());
	}

	/** The bottom line of the entry under the point (where vanilla draws the indicator icon), or -1. */
	private int messageIndex(double lineX, double lineY) {
		int i = lineIndex(lineX, lineY);
		if (i < 0) {
			return -1;
		}
		while (i >= 0 && !newest(i).endOfEntry) {
			i--;
		}
		return i;
	}

	private int lineIndex(double lineX, double lineY) {
		if (!isChatFocused() || client.options.hideGui || isChatHidden()) {
			return -1;
		}
		if (lineX < -4.0 || lineX > Mth.floor(boxWidth() / scale())) {
			return -1;
		}
		int shown = Math.min(visibleLineCount(true), lines.size());
		if (lineY >= 0.0 && lineY < shown) {
			int j = Mth.floor(lineY + scrolledLines);
			if (j >= 0 && j < lines.size()) {
				return j;
			}
		}
		return -1;
	}

	private double scale() {
		return hud().getScale();
	}

	private int lineHeight() {
		return (int) (9.0 * (client.options.chatLineSpacing().get() + 1.0));
	}

	private boolean isChatHidden() {
		return client.options.chatVisibility().get() == ChatVisiblity.HIDDEN;
	}

	private boolean isChatFocused() {
		return client.screen instanceof ChatScreen;
	}

	private ChatComponent hud() {
		return client.gui.getChat();
	}
}
