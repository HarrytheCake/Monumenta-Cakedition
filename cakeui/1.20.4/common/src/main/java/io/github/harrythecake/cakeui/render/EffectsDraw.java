package io.github.harrythecake.cakeui.render;

import io.github.harrythecake.cakeui.EffectSources;
import io.github.harrythecake.cakeui.HudBounds;
import io.github.harrythecake.cakeui.effects.CustomEffects;
import io.github.harrythecake.cakeui.effects.EffectEntry;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;

/**
 * Draws status effects ({@link EffectSources}) in a box: "icons" = vanilla's 24 px tiles (good ones on the
 * first row, bad ones from a new row, wrapping at the box's width), "names" = one line each (power, name,
 * time), "both" = the lines with a small icon in front. Monumenta's custom effects borrow a vanilla icon or
 * show a letter badge, with a green (good) or red (bad) frame. Icons fade in and out in their last 10 s, like
 * vanilla's.
 */
public final class EffectsDraw {
	private static final ResourceLocation BACKGROUND = new ResourceLocation("hud/effect_background");
	private static final ResourceLocation BACKGROUND_AMBIENT = new ResourceLocation("hud/effect_background_ambient");
	private static final int TILE = 24;
	private static final int GOOD = 0x55FF55;
	private static final int BAD = 0xFF5555;
	private static final int BAD_NAME = 0xFF9A9A;
	private static final int TIME = 0xAAAAAA;
	private static final int BADGE_GOOD = 0x2E6B35;
	private static final int BADGE_BAD = 0x7A2A2A;

	/**
	 * How to draw. {@code color} 0 = white for good effects and light red for bad ones; {@code background} 0 =
	 * none (else ARGB behind each line); {@code alpha} = the element's opacity.
	 */
	public record Look(String mode, String source, boolean right, int color, boolean shadow, double gap, int background, float alpha) {
	}

	private EffectsDraw() {
	}

	/** The effects in the box (0, 0, w, h) of the current pose; the whole box counts as the piece for the HUD editor. */
	public static void draw(GuiGraphics g, Look look, double w, double h) {
		if (HudBounds.recording()) {
			HudBounds.add(g.pose().last().pose(), 0, 0, (float) w, (float) h);
		}
		content(g, look, w);
	}

	private static void content(GuiGraphics g, Look look, double w) {
		List<EffectEntry> list = new ArrayList<>();
		for (EffectEntry e : EffectSources.current()) {
			if (CustomEffects.shows(look.source(), e)) {
				list.add(e);
			}
		}
		if (!look.source().equals("vanilla")) {
			EffectSources.customShown();
		}
		if (list.isEmpty() || look.alpha() <= 0) {
			return;
		}
		if (look.mode().equals("icons")) {
			icons(g, list, look, w);
		} else {
			lines(g, list, look, w, look.mode().equals("both"));
		}
		g.setColor(1, 1, 1, 1);
	}

	/**
	 * The statusEffects port drawn in a style instead of vanilla's icons, where vanilla draws them: icons from
	 * the top-right corner leftwards (vanilla's exact places), lines right-aligned under it.
	 */
	public static void drawPort(GuiGraphics g, String style, int screenWidth) {
		Look look = new Look(style, "all", true, 0, true, 1, 0, 1);
		g.pose().pushPose();
		if (style.equals("icons")) {
			g.pose().translate(screenWidth / 2.0 - 1, 1, 0);
		} else {
			g.pose().translate(screenWidth / 2.0 - 2, 2, 0);
		}
		content(g, look, screenWidth / 2.0); // the HUD editor measures what is drawn, like vanilla's piece
		g.pose().popPose();
	}

	private static void icons(GuiGraphics g, List<EffectEntry> list, Look look, double w) {
		Minecraft mc = Minecraft.getInstance();
		double gap = look.gap();
		int perRow = Math.max(1, (int) ((w + gap) / (TILE + gap)));
		int col = 0;
		int row = 0;
		boolean wasGood = true;
		for (EffectEntry e : list) {
			if (!e.good() && wasGood && col > 0) {
				row++;
				col = 0;
			}
			wasGood = e.good();
			if (col == perRow) {
				row++;
				col = 0;
			}
			int x = (int) Math.round(look.right() ? w - TILE - col * (TILE + gap) : col * (TILE + gap));
			int y = (int) Math.round(row * (TILE + gap));
			float a = look.alpha() * fade(e);
			g.setColor(1, 1, 1, look.alpha());
			g.blitSprite(e.ambient() ? BACKGROUND_AMBIENT : BACKGROUND, x, y, TILE, TILE);
			if (e.custom()) {
				frame(g, x + 1, y + 1, TILE - 2, (e.good() ? GOOD : BAD), look.alpha() * 0.8f);
			}
			icon(g, mc.font, e, x + 3, y + 3, 18, a);
			col++;
		}
	}

	private static void lines(GuiGraphics g, List<EffectEntry> list, Look look, double w, boolean withIcon) {
		Font font = Minecraft.getInstance().font;
		int lineH = 9 + (int) Math.round(Math.max(0, look.gap()));
		int y = 0;
		for (EffectEntry e : list) {
			String time = e.time();
			int wPow = e.power().isEmpty() ? 0 : font.width(e.power()) + 4;
			int wName = font.width(e.name());
			int wTime = font.width(time);
			int iconW = withIcon ? 11 : 0;
			int total = iconW + wPow + wName + 4 + wTime;
			int x = (int) Math.round(look.right() ? w - total : 0);
			if ((look.background() >>> 24) != 0) {
				g.fill(x - 1, y - 1, x + total + 1, y + 9, Paint.withAlpha(look.background(), look.alpha()));
			}
			if (withIcon) {
				icon(g, font, e, x, y, 9, look.alpha() * fade(e));
			}
			int tx = x + iconW;
			if (wPow > 0) {
				g.drawString(font, e.power(), tx, y, argb(e.good() ? GOOD : BAD, look.alpha()), look.shadow());
				tx += wPow;
			}
			int nameColor = look.color() != 0 ? look.color() & 0xFFFFFF : e.good() ? 0xFFFFFF : BAD_NAME;
			g.drawString(font, e.name(), tx, y, argb(nameColor, look.alpha()), look.shadow());
			g.drawString(font, time, tx + wName + 4, y, argb(TIME, look.alpha()), look.shadow());
			y += lineH;
		}
	}

	/** An effect's icon (vanilla's, or a letter badge) in a size x size square. */
	private static void icon(GuiGraphics g, Font font, EffectEntry e, int x, int y, int size, float alpha) {
		MobEffect effect = EffectSources.effect(e.icon());
		if (effect != null) {
			TextureAtlasSprite sprite = Minecraft.getInstance().getMobEffectTextures().get(effect);
			g.setColor(1, 1, 1, alpha);
			g.blit(x, y, 0, size, size, sprite);
			g.setColor(1, 1, 1, 1);
			return;
		}
		g.fill(x, y, x + size, y + size, argb(e.good() ? BADGE_GOOD : BADGE_BAD, alpha));
		String text = size >= 18 ? e.badge() : e.badge().substring(0, 1);
		int tw = font.width(text);
		g.drawString(font, text, x + (size - tw + 1) / 2, y + (size - 7) / 2, argb(0xFFFFFF, alpha), size >= 18);
	}

	/** A 1 px square ring. */
	private static void frame(GuiGraphics g, int x, int y, int size, int rgb, float alpha) {
		int c = argb(rgb, alpha);
		g.fill(x, y, x + size, y + 1, c);
		g.fill(x, y + size - 1, x + size, y + size, c);
		g.fill(x, y + 1, x + 1, y + size - 1, c);
		g.fill(x + size - 1, y + 1, x + size, y + size - 1, c);
	}

	/** 1, or fading in and out (once a second) in an effect's last 10 seconds. */
	private static float fade(EffectEntry e) {
		if (e.infinite() || e.millis() > 10_000) {
			return 1;
		}
		return 0.35f + 0.65f * (float) Math.abs(Math.cos(e.millis() / 1000.0 * Math.PI));
	}

	private static int argb(int rgb, float alpha) {
		int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
		return (Math.max(a, 4) << 24) | (rgb & 0xFFFFFF); // drawString treats alpha < 4 as opaque
	}
}
