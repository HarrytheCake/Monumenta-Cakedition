package io.github.harrythecake.cakeui.render;

import io.github.harrythecake.cakeui.HudBounds;
import io.github.harrythecake.cakeui.TabList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;

/**
 * The {@code tablist} element: the tab list's header and/or footer lines as the server sends them (colours kept),
 * in GUI pixels like vanilla's text, lined up left, centre or right in the element's box. {@code color} is the colour
 * for text the server left unstyled; {@code background} (0 = none) goes behind each line.
 */
public final class TabListDraw {
	public record Look(String show, String align, int color, boolean shadow, double gap, int background, float alpha) {
	}

	private TabListDraw() {
	}

	public static List<FormattedCharSequence> lines(String show) {
		List<FormattedCharSequence> out = new ArrayList<>();
		if (!show.equals("footer")) {
			out.addAll(TabList.header());
		}
		if (!show.equals("header")) {
			out.addAll(TabList.footer());
		}
		return out;
	}

	/** The width (GUI px) of the widest line, for the element's default size. */
	public static double width(String show) {
		Font font = Minecraft.getInstance().font;
		int w = 0;
		for (FormattedCharSequence l : lines(show)) {
			w = Math.max(w, font.width(l));
		}
		return w + 2;
	}

	public static double height(String show, double gap) {
		int n = lines(show).size();
		return n == 0 ? 0 : n * (Minecraft.getInstance().font.lineHeight + gap) - gap + 1;
	}

	public static void draw(GuiGraphics g, Look look, double w, double h) {
		if (HudBounds.recording()) {
			HudBounds.add(g.pose().last().pose(), 0, 0, (float) w, (float) h);
		}
		if (look.alpha() <= 0) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int a = Math.round(Math.max(0, Math.min(1, look.alpha())) * 255);
		int text = (a << 24) | (look.color() == 0 ? 0xFFFFFF : look.color() & 0xFFFFFF);
		double y = 0;
		for (FormattedCharSequence line : lines(look.show())) {
			int lw = font.width(line);
			double x = switch (look.align()) {
				case "center" -> (w - lw) / 2;
				case "right" -> w - lw - 1;
				default -> 1;
			};
			if (look.background() != 0 && lw > 0) {
				int bga = Math.round((look.background() >>> 24) * look.alpha());
				int bg = (bga << 24) | (look.background() & 0xFFFFFF);
				g.fill((int) Math.floor(x - 1), (int) Math.floor(y - 1), (int) Math.ceil(x + lw + 1), (int) Math.ceil(y + font.lineHeight), bg);
			}
			g.pose().pushPose();
			g.pose().translate(x, y, 0);
			g.drawString(font, line, 0, 0, text, look.shadow());
			g.pose().popPose();
			y += font.lineHeight + look.gap();
		}
	}
}
