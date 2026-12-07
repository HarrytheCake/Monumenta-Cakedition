package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.HudElement;
import io.github.harrythecake.cakelua.game.PackClient;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws every running pack's HUD elements (M2 question 2: retained, no Lua per frame), lowest {@code z} first, after
 * the vanilla HUD. Nothing while the HUD is hidden (F1) or the debug screen is open.
 */
public final class HudRenderer {
	private HudRenderer() {
	}

	public static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		PackManager m = CakeLuaClient.manager();
		if (m == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;
		List<PackClient> clients = m.runningClients();
		if (clients.isEmpty()) return;
		record Item(PackClient pc, HudElement el) {
		}
		List<Item> items = new ArrayList<>();
		for (PackClient pc : clients) for (HudElement el : pc.hud()) if (el.visible) items.add(new Item(pc, el));
		items.sort(Comparator.comparingInt(i -> i.el().z));
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		Font font = mc.font;
		for (Item it : items) {
			HudElement el = it.el();
			int w = width(font, el);
			int h = height(font, el);
			int[] at = el.place(sw, sh, Math.round(w * el.scale), Math.round(h * el.scale));
			g.pose().pushPose();
			g.pose().translate(at[0], at[1], 0);
			if (el.scale != 1) g.pose().scale(el.scale, el.scale, 1);
			draw(g, font, it.pc(), el, w, h);
			g.pose().popPose();
		}
	}

	private static int width(Font font, HudElement el) {
		return switch (el.kind) {
			case TEXT -> el.text == null ? 0 : font.width(Texts.component(el.text));
			case ITEM -> 16;
			default -> el.width;
		};
	}

	private static int height(Font font, HudElement el) {
		return switch (el.kind) {
			case TEXT -> font.lineHeight;
			case ITEM -> 16;
			default -> el.height;
		};
	}

	private static void draw(GuiGraphics g, Font font, PackClient pc, HudElement el, int w, int h) {
		switch (el.kind) {
			case TEXT -> {
				if (el.text != null) {
					Component c = Texts.component(el.text);
					g.drawString(font, c, 0, 0, el.color, el.shadow);
				}
			}
			case RECT -> g.fill(0, 0, w, h, el.color);
			case BAR -> {
				g.fill(0, 0, w, h, el.background);
				int filled = (int) Math.round(w * Math.max(0, Math.min(1, el.value)));
				if (filled > 0) g.fill(0, 0, filled, h, el.color);
			}
			case IMAGE -> {
				PackImages.Image img = el.image == null ? null : PackImages.get(pc.pack, el.image);
				if (img != null) g.blit(img.id(), 0, 0, w, h, 0, 0, img.width(), img.height(), img.width(), img.height());
			}
			case ITEM -> {
				ItemStack stack = LuaScreen.stack(el.item);
				if (stack != null) g.renderItem(stack, 0, 0);
			}
		}
	}
}
