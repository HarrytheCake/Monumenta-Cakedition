package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.TabButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * The redesigned pages' widgets (author 2026-12-09): vanilla widgets, only recoloured. A {@link TintButton} is the
 * vanilla button with its face tinted (green = ticked / the one recommended action, red = Turn off sharing…, aqua =
 * This PC), drawn from the game's own button sprites (no copy of Mojang's art in the jar); hovered or focused it gets
 * the white edge of the vanilla highlighted button. An {@link IconButton} is the 20×20 sprite-icon button of 1.20.2+
 * with the mod's own small pixel icons (tick, dash, chevrons, monitor) in
 * {@code assets/cakeconfighub/textures/gui/sprites/icon/}. Narration and tooltips are the vanilla button's.
 */
final class CakeWidgets {
	private static final WidgetSprites BUTTON = new WidgetSprites(new ResourceLocation("widget/button"),
			new ResourceLocation("widget/button_disabled"), new ResourceLocation("widget/button_highlighted"));

	private CakeWidgets() {
	}

	/** A face colour: multiplies the grey vanilla face. */
	enum Tint {
		NONE(1, 1, 1),
		GREEN(0.55f, 1.0f, 0.42f),
		RED(1.0f, 0.5f, 0.46f),
		AQUA(0.4f, 0.95f, 1.0f);

		final float r;
		final float g;
		final float b;

		Tint(float r, float g, float b) {
			this.r = r;
			this.g = g;
			this.b = b;
		}
	}

	/** The mod's small icons (native size, drawn centred, never scaled). */
	enum Icon {
		TICK("tick", 11, 9),
		DASH("dash", 9, 3),
		CHEVRON_RIGHT("chevron_right", 7, 10),
		CHEVRON_DOWN("chevron_down", 10, 7),
		MONITOR("monitor", 12, 10);

		final ResourceLocation sprite;
		final int w;
		final int h;

		Icon(String name, int w, int h) {
			this.sprite = new ResourceLocation(CakeConfighub.MOD_ID, "icon/" + name);
			this.w = w;
			this.h = h;
		}

		void draw(GuiGraphics g, int x, int y, int boxW, int boxH, float alpha) {
			g.setColor(1, 1, 1, alpha);
			RenderSystem.enableBlend();
			g.blitSprite(sprite, x + (boxW - w + 1) / 2, y + (boxH - h + 1) / 2, w, h);
			g.setColor(1, 1, 1, 1);
		}
	}

	/** Draws a vanilla button face (tinted) at any size: the legend's small samples use it. */
	static void face(GuiGraphics g, int x, int y, int w, int h, Tint tint, boolean highlighted) {
		g.setColor(tint.r, tint.g, tint.b, 1);
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		g.blitSprite(tint == Tint.NONE && highlighted ? BUTTON.enabledFocused() : BUTTON.enabled(), x, y, w, h);
		g.setColor(1, 1, 1, 1);
		if (highlighted && tint != Tint.NONE) {
			g.renderOutline(x, y, w, h, 0xFFFFFFFF);
		}
	}

	/** The vanilla button with a tinted face. */
	static class TintButton extends Button {
		Tint tint;

		TintButton(int x, int y, int w, int h, Component message, OnPress onPress, Tint tint) {
			super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
			this.tint = tint;
		}

		static TintButton of(Component message, OnPress onPress, Tint tint) {
			return new TintButton(0, 0, 150, 20, message, onPress, tint);
		}

		TintButton at(int x, int y, int w, int h) {
			setRectangle(w, h, x, y);
			return this;
		}

		TintButton tip(Component tip) {
			setTooltip(tip == null ? null : Tooltip.create(tip));
			return this;
		}

		@Override
		protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
			if (tint == Tint.NONE || !active) {
				super.renderWidget(g, mouseX, mouseY, delta);
			} else {
				g.setColor(tint.r, tint.g, tint.b, alpha);
				RenderSystem.enableBlend();
				RenderSystem.enableDepthTest();
				g.blitSprite(BUTTON.enabled(), getX(), getY(), getWidth(), getHeight());
				g.setColor(1, 1, 1, 1);
				if (isHoveredOrFocused()) {
					g.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xFFFFFFFF);
				}
				renderString(g, Minecraft.getInstance().font, 0xFFFFFF | Mth.ceil(alpha * 255.0F) << 24);
			}
			renderIcon(g);
		}

		void renderIcon(GuiGraphics g) {
		}
	}

	/**
	 * A 20×20 icon button (the sprite-icon button style): the message is only for narration (and the tooltip), the icon
	 * (null = none: an empty box) is drawn in the middle.
	 */
	static class IconButton extends TintButton {
		Icon icon;
		private Object lastState;

		IconButton(Component message, OnPress onPress) {
			super(0, 0, 20, 20, message, onPress, Tint.NONE);
		}

		/** Changes look, narration and tooltip only when the state changed (cheap to call every frame). */
		void look(Object state, Icon icon, Tint tint, Component message, Component tip) {
			if (state.equals(lastState)) {
				return;
			}
			lastState = state;
			this.icon = icon;
			this.tint = tint;
			setMessage(message);
			setTooltip(tip == null ? null : Tooltip.create(tip));
		}

		@Override
		public void renderString(GuiGraphics g, Font font, int color) {
			// the message is for narration only
		}

		@Override
		void renderIcon(GuiGraphics g) {
			if (icon != null) {
				icon.draw(g, getX(), getY(), getWidth(), getHeight(), active ? alpha : alpha * 0.5f);
			}
		}
	}

	/** A page tab: the vanilla tab button, also pressed with Enter or Space when focused (the tab bar does that in vanilla). */
	static final class PageTabButton extends TabButton {
		private final TabManager manager;
		private final Tab tab;

		PageTabButton(TabManager manager, Tab tab, int w, int h) {
			super(manager, tab, w, h);
			this.manager = manager;
			this.tab = tab;
		}

		@Override
		public void onClick(double mouseX, double mouseY) {
			manager.setCurrentTab(tab, true);
		}

		@Override
		public boolean keyPressed(int key, int scan, int modifiers) {
			if (active && visible && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_KP_ENTER)) {
				manager.setCurrentTab(tab, true);
				return true;
			}
			return false;
		}
	}

	/** A tab of a page: only a title; the page builds its widgets itself when the tab changes. */
	record PageTab(Component title, Object id) implements Tab {
		@Override
		public Component getTabTitle() {
			return title;
		}

		@Override
		public void visitChildren(Consumer<net.minecraft.client.gui.components.AbstractWidget> consumer) {
		}

		@Override
		public void doLayout(ScreenRectangle rectangle) {
		}
	}

	/** A tab manager that tells the page when the player picked another tab. */
	static final class PageTabs extends TabManager {
		private final Consumer<Object> changed;
		boolean quiet;

		PageTabs(Consumer<Object> changed) {
			super(w -> {
			}, w -> {
			});
			this.changed = changed;
		}

		@Override
		public void setCurrentTab(Tab tab, boolean sound) {
			boolean other = getCurrentTab() != tab;
			super.setCurrentTab(tab, sound);
			if (other && !quiet && tab instanceof PageTab p) {
				changed.accept(p.id());
			}
		}
	}

	/** A quiet text link (the vanilla plain text button, grey until hovered or focused). */
	static final class LinkButton extends net.minecraft.client.gui.components.PlainTextButton {
		LinkButton(int x, int y, Component message, OnPress onPress, Font font) {
			super(x, y, font.width(message), 10, message, onPress, font);
		}

		@Override
		public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
			Font font = Minecraft.getInstance().font;
			boolean hot = isHoveredOrFocused();
			Component m = hot ? getMessage().copy().withStyle(net.minecraft.ChatFormatting.UNDERLINE) : getMessage();
			g.drawString(font, m, getX(), getY(), (hot ? 0xFFFFFF : 0xAAAAAA) | Mth.ceil(alpha * 255.0F) << 24, false);
		}
	}

	/** A thin scrollbar when there are more rows than fit (track and thumb). */
	static void scrollbar(GuiGraphics g, int x, int y, int h, int scroll, int visible, int total) {
		if (total <= visible) {
			return;
		}
		g.fill(x, y, x + 3, y + h, 0x60000000);
		int thumb = Math.max(8, h * visible / total);
		int top = y + (h - thumb) * scroll / Math.max(1, total - visible);
		g.fill(x, top, x + 3, top + thumb, 0xFFC0C0C0);
	}

	/** The dark panel behind a list (the mockups' list box): half-black, a black top edge and a grey bottom edge. */
	static void panel(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0x80000000);
		g.fill(x, y, x + w, y + 1, 0xFF000000);
		g.fill(x, y + h - 1, x + w, y + h, 0xFF4A4A4A);
	}

	/** Text cut to a width with "…" (whole text when it fits). */
	static String clip(Font font, String text, int width) {
		if (width <= 0) {
			return "";
		}
		if (font.width(text) <= width) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
	}

	/** A component's lines wrapped to a width. */
	static java.util.List<FormattedCharSequence> wrap(Font font, Component text, int width) {
		return font.split(text, width);
	}

	/** A vanilla-style separator line (the Create World screen's header/footer separators). */
	static void separator(GuiGraphics g, int x, int y, int w, boolean header) {
		g.blit(header ? net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.HEADER_SEPERATOR
				: net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.FOOTER_SEPERATOR, x, y, 0, 0, w, 2, 32, 2);
	}
}
