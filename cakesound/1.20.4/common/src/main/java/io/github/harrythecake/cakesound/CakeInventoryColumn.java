package io.github.harrythecake.cakesound;

import java.lang.reflect.Method;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The column of Cake series buttons left of the player's inventory: CakeBook's book on top, then CakeWiki, the HUD
 * editor (CakeUI) and CakeSound. Copied unchanged but for the package line into every Cake mod that adds a button
 * there (like {@code CakeSeriesDir}): there is no shared library, so the copies find each other's buttons by a
 * public {@code int cakeColumnOrder()} method, and CakeBook's book button (which came first) by its class name.
 * Each button works out its slot from the series' buttons really in the screen (and shown), so a mod that isn't
 * installed (or turned its button off, or a button hidden in CakeUI's HUD editor) leaves no gap; with CakeBook's book
 * there, the column hangs under the book wherever it is. Fabric 1.20.4 (ADR 0009: other targets on demand).
 */
public final class CakeInventoryColumn {
	public static final int CAKEBOOK = 0;
	public static final int CAKEWIKI = 10;
	public static final int CAKEUI = 20;
	public static final int CAKESOUND = 30;

	private static final String CAKEBOOK_BUTTON = "io.github.harrythecake.cakebook.MenuButtons$BookButton";
	private static final int SIZE = 20;
	private static final int STEP = SIZE + 2;
	/** Width of the open recipe book, and how far vanilla shifts it left of the centre (as CakeBook places its button). */
	private static final int RECIPE_BOOK_WIDTH = 147;
	private static final int RECIPE_BOOK_SHIFT = 86;
	private static final ClassValue<Method> ORDER = new ClassValue<>() {
		@Override
		protected Method computeValue(Class<?> type) {
			try {
				Method m = type.getMethod("cakeColumnOrder");
				return m.getReturnType() == int.class ? m : null;
			} catch (NoSuchMethodException e) {
				return null;
			}
		}
	};

	private CakeInventoryColumn() {
	}

	/** A 20×20 button showing an item (the item is its label; the name is for narration). */
	public static class ItemButton extends Button {
		private final ItemStack icon;
		private final int order;
		private Runnable placer;

		public ItemButton(ItemStack icon, int order, Component name, Component tooltip, OnPress onPress) {
			super(0, 0, SIZE, SIZE, name, onPress, DEFAULT_NARRATION);
			this.icon = icon;
			this.order = order;
			setTooltip(Tooltip.create(tooltip));
		}

		/**
		 * Run just before the button is drawn (see {@link CakeInventoryColumn#place}): by then every mod that moves
		 * buttons (CakeBook's book following the recipe book, CakeUI's HUD-editor edits) has moved them for this
		 * frame, whatever order the mods' screen hooks run in.
		 */
		public void setPlacer(Runnable placer) {
			this.placer = placer;
		}

		/** Its place in the column; read by the other Cake mods' copies of this class (by reflection). */
		public int cakeColumnOrder() {
			return order;
		}

		@Override
		protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
			if (placer != null) {
				placer.run(); // same place as last frame unless something moved: hover and clicks stay right
			}
			super.renderWidget(context, mouseX, mouseY, delta);
			context.renderItem(icon, getX() + 2, getY() + 2);
		}

		@Override
		public void renderString(GuiGraphics context, Font font, int color) {
			// the item is the label
		}
	}

	/** A widget's place in the column, or -1 when it isn't one of the series' buttons. */
	static int orderOf(Object widget) {
		if (widget.getClass().getName().equals(CAKEBOOK_BUTTON)) {
			return CAKEBOOK;
		}
		Method m = ORDER.get(widget.getClass());
		if (m == null) {
			return -1;
		}
		try {
			return (int) m.invoke(widget);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	/**
	 * Puts a column button in its slot: under CakeBook's book when it's there, else left of the inventory (of the
	 * recipe book while it's open), below the series' buttons that come before it. Called after the screen's init and
	 * by {@link ItemButton#setPlacer} as the button is drawn (other mods add their buttons after this one, and the
	 * book moves).
	 */
	public static void place(InventoryScreen screen, int leftPos, int topPos, AbstractWidget button) {
		int order = orderOf(button);
		AbstractWidget book = null;
		int slot = 0;
		for (GuiEventListener child : screen.children()) {
			if (child == button || !(child instanceof AbstractWidget w) || !w.visible) {
				continue; // a hidden button (e.g. hidden in CakeUI's HUD editor) leaves no gap
			}
			int o = orderOf(w);
			if (o == CAKEBOOK) {
				book = w;
			}
			if (o >= 0 && o < order) {
				slot++;
			}
		}
		if (book != null) {
			// under the book wherever it is: it follows the recipe book itself, and the player may have moved it
			// (CakeUI's HUD editor)
			button.setPosition(book.getX(), book.getY() + slot * STEP);
			return;
		}
		int left = leftPos;
		if (screen.getRecipeBookComponent().isVisible()) {
			left = Math.min(left, (screen.width - RECIPE_BOOK_WIDTH) / 2 - RECIPE_BOOK_SHIFT);
		}
		button.setPosition(Math.max(2, left - STEP), topPos + slot * STEP);
	}
}
