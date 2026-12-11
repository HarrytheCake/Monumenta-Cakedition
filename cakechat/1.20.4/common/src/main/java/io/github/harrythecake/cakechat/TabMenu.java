package io.github.harrythecake.cakechat;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Right-click a tab in the open chat: Mute/Unmute, Hide, Edit (the settings at this tab). {@link ChatWindows} does
 * what an item says. The menu holds the tab itself, not its position, so a settings reload while it's open can't hit
 * another tab.
 */
public final class TabMenu {
	enum Item { MUTE, HIDE, EDIT }

	private static final int ITEM_HEIGHT = 12;
	private static final Item[] ITEMS = Item.values();

	private final Minecraft client;
	@Nullable
	private ChatConfig.Tab tab;
	private int window;
	/** False for the window's last tab shown: Hide is greyed out (a window always keeps one tab). */
	private boolean canHide;
	private int x;
	private int y;

	TabMenu(Minecraft client) {
		this.client = client;
	}

	public boolean isOpen() {
		return tab != null;
	}

	void open(int window, ChatConfig.Tab tab, boolean canHide, double x, double y) {
		this.window = window;
		this.tab = tab;
		this.canHide = canHide;
		int width = width();
		int height = ITEMS.length * ITEM_HEIGHT;
		// on screen, and above the input line
		this.x = (int) Math.min(x, client.getWindow().getGuiScaledWidth() - width - 2);
		this.y = (int) Math.min(y, client.getWindow().getGuiScaledHeight() - 14 - height - 2);
	}

	public void close() {
		tab = null;
	}

	int window() {
		return window;
	}

	@Nullable
	ChatConfig.Tab tab() {
		return tab;
	}

	/** Self-test: a point on the item. */
	double[] itemPoint(Item item) {
		return new double[] {x + 4, y + item.ordinal() * ITEM_HEIGHT + ITEM_HEIGHT / 2.0};
	}

	/** The item under the point, or null (outside, or the greyed-out Hide). */
	@Nullable
	Item itemAt(double mouseX, double mouseY) {
		if (tab == null || mouseX < x || mouseX >= x + width() || mouseY < y) {
			return null;
		}
		int i = (int) ((mouseY - y) / ITEM_HEIGHT);
		if (i >= ITEMS.length || !enabled(ITEMS[i])) {
			return null;
		}
		return ITEMS[i];
	}

	private boolean enabled(Item item) {
		return item != Item.HIDE || canHide;
	}

	private Component label(Item item) {
		return switch (item) {
			case MUTE -> Component.translatable(tab != null && tab.muted ? "cakechat.tabMenu.unmute" : "cakechat.tabMenu.mute");
			case HIDE -> Component.translatable("cakechat.tabMenu.hide");
			case EDIT -> Component.translatable("cakechat.tabMenu.edit");
		};
	}

	private int width() {
		int w = 0;
		for (Item item : ITEMS) {
			w = Math.max(w, client.font.width(label(item)));
		}
		return w + 8;
	}

	public void render(GuiGraphics context, int mouseX, int mouseY) {
		if (tab == null) {
			return;
		}
		context.pose().pushPose();
		context.pose().translate(0.0F, 0.0F, 400.0F);
		int width = width();
		Item hovered = itemAt(mouseX, mouseY);
		context.fill(x - 1, y - 1, x + width + 1, y + ITEMS.length * ITEM_HEIGHT + 1, 0xFFAAAAAA);
		for (int i = 0; i < ITEMS.length; i++) {
			int top = y + i * ITEM_HEIGHT;
			context.fill(x, top, x + width, top + ITEM_HEIGHT, ITEMS[i] == hovered ? 0xFF505050 : 0xFF202020);
			context.drawString(client.font, label(ITEMS[i]), x + 4, top + 2, enabled(ITEMS[i]) ? 0xFFFFFF : 0x707070);
		}
		context.pose().popPose();
	}
}
