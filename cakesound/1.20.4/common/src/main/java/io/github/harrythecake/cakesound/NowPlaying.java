package io.github.harrythecake.cakesound;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * Who and what plays (design Q13/Q14): a toast when a new track starts, and the **panel**: a small scoreboard-like box
 * on the HUD (off by default) with the title, a time bar with current/total time, and the next track. Its place and
 * size are settings ({@code panelX/panelY} as a share of the free space, {@code panelScale}); with CakeUI the HUD editor
 * moves and resizes it ({@link CakeSoundPlugin}). Titles are composer – title from the music pack (its CC BY-SA credit).
 */
public final class NowPlaying {
	private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(4000L);
	/** The panel's size at scale 1, GUI pixels. */
	static final int PANEL_WIDTH = 150;
	static final int PANEL_HEIGHT = 61;
	private static final int BAR_BACK = 0xFF3A3A3A;
	private static final int BAR_FILL = 0xFFFFAA00;
	private static String lastToast;

	private NowPlaying() {
	}

	/** Where the current track is: ms, total ms (-1 = not known yet). Null when nothing plays. */
	record Progress(long position, long length) {
		float share() {
			return length > 0 ? Math.min(1f, (float) position / length) : 0f;
		}

		/** "1:23 / 3:45", or "1:23" while the length isn't known. */
		String text() {
			return length > 0 ? OggLength.format(position) + " / " + OggLength.format(length) : OggLength.format(position);
		}
	}

	static void started(Minecraft mc, Director.Playing playing) {
		if (!CakeSound.settings().nowPlayingToast || playing.track().equals(lastToast)) {
			return;
		}
		lastToast = playing.track();
		SystemToast.addOrUpdate(mc.getToasts(), TOAST, Component.translatable("cakesound.nowplaying"),
				Component.literal(CakeSound.title(playing.track())));
	}

	static Progress progress() {
		if (CakeSound.DIRECTOR.current() == null) {
			return null;
		}
		long position = CakeSound.PLAYER.positionMs();
		return position < 0 ? null : new Progress(position, CakeSound.PLAYER.lengthMs());
	}

	/** The "Next:" text, or null (nothing known). */
	static Component nextText() {
		Director.Next next = CakeSound.DIRECTOR.upNext();
		if (next == null) {
			return null;
		}
		return switch (next.kind()) {
			case TRACK -> Component.translatable("cakesound.panel.next", shortTitle(next.track()));
			case RESUME -> Component.translatable("cakesound.panel.resume", shortTitle(next.track()));
			case REPEAT -> next.gapSeconds() > 0 ? Component.translatable("cakesound.panel.repeat.after", OggLength.format(next.gapSeconds() * 1000L))
					: Component.translatable("cakesound.panel.repeat");
			case SERVER -> Component.translatable("cakesound.panel.server");
		};
	}

	/** The title without "Composer - " in front. */
	static String shortTitle(String track) {
		String full = CakeSound.title(track);
		int dash = full.indexOf(" - ");
		return dash > 0 ? full.substring(dash + 3).trim() : full;
	}

	/** A time bar with its text on the right: the screen's now-playing line. */
	static void drawBar(GuiGraphics g, Font font, int x, int y, int width, int height, Progress p) {
		g.fill(x, y, x + width, y + height, BAR_BACK);
		if (p != null && p.length() > 0) {
			g.fill(x, y, x + Math.round(width * p.share()), y + height, BAR_FILL);
		}
	}

	// --- the panel ---

	static float scale() {
		return (float) CakeSound.settings().panelScale;
	}

	/** The panel's box now: x, y, width, height in GUI pixels. */
	static int[] panelBox(int screenWidth, int screenHeight) {
		Settings s = CakeSound.settings();
		int w = Math.round(PANEL_WIDTH * scale());
		int h = Math.round(PANEL_HEIGHT * scale());
		int x = (int) Math.round(s.panelX * Math.max(0, screenWidth - w));
		int y = (int) Math.round(s.panelY * Math.max(0, screenHeight - h));
		return new int[] {x, y, w, h};
	}

	/** Every frame, after the HUD (Fabric: HudRenderCallback). Shown while something plays (or as a sample while being placed). */
	public static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		Settings s = CakeSound.settings();
		if (!s.enabled || !s.nowPlayingHud || mc.options.hideGui) {
			return;
		}
		boolean placing = mc.screen != null && mc.screen.getClass().getName().startsWith("io.github.harrythecake.cakeui.");
		if (CakeSound.DIRECTOR.current() == null && !placing || mc.screen instanceof CakeSoundScreen) {
			return;
		}
		renderPanel(g, mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), placing);
	}

	/** Draws the panel at its place; {@code sample} = made-up content when nothing plays (placing it). */
	static void renderPanel(GuiGraphics g, Minecraft mc, int screenWidth, int screenHeight, boolean sample) {
		Font font = mc.font;
		Director.Playing now = CakeSound.DIRECTOR.current();
		String full;
		Progress progress;
		Component next;
		if (now != null) {
			full = CakeSound.title(now.track());
			progress = progress();
			next = nextText();
		} else if (sample) {
			full = Component.translatable("cakesound.nowplaying.sample").getString();
			progress = new Progress(83_000, 225_000);
			next = Component.translatable("cakesound.panel.next", full);
		} else {
			return;
		}
		// "Composer - Title (Place)": the title on its own line, the composer under it
		int dash = full.indexOf(" - ");
		String title = dash > 0 ? full.substring(dash + 3).trim() : full;
		String composer = dash > 0 ? full.substring(0, dash).trim() : "";
		int[] box = panelBox(screenWidth, screenHeight);
		float scale = scale();
		g.pose().pushPose();
		g.pose().translate(box[0], box[1], 0);
		g.pose().scale(scale, scale, 1);
		int w = PANEL_WIDTH;
		// like the scoreboard sidebar: a darker title band over a lighter body
		g.fill(0, 0, w, 11, mc.options.getBackgroundColor(0.4f));
		g.fill(0, 11, w, PANEL_HEIGHT, mc.options.getBackgroundColor(0.3f));
		Component head = Component.translatable(CakeSound.DIRECTOR.paused() ? "cakesound.panel.paused" : "cakesound.panel.title");
		g.drawString(font, head, (w - font.width(head)) / 2, 2, 0xFFFFFF, false);
		Clip clip = new Clip(box[0], box[1], scale);
		drawScrolling(g, font, Component.literal(title), 3, 14, w - 6, 0xFFFFFF, clip);
		drawScrolling(g, font, Component.literal(composer), 3, 24, w - 6, 0xFFAAAAAA, clip);
		drawBar(g, font, 3, 35, w - 6, 3, progress);
		if (progress != null) {
			g.drawString(font, OggLength.format(progress.position()), 3, 41, 0xFFFFFF, false);
			if (progress.length() > 0) {
				String total = OggLength.format(progress.length());
				g.drawString(font, total, w - 3 - font.width(total), 41, 0xFFAAAAAA, false);
			}
		}
		if (next != null) {
			drawScrolling(g, font, next, 3, 51, w - 6, 0xFFAAAAAA, clip);
		}
		g.pose().popPose();
	}

	/** Where drawing happens in screen GUI pixels: the origin and scale of the pose (for the scissor). */
	record Clip(float x, float y, float scale) {
		static final Clip NONE = new Clip(0, 0, 1);
	}

	/**
	 * A line that fits is drawn as it is; a longer one scrolls slowly to its end and back (pausing at each end), cut to
	 * {@code maxWidth}. Coordinates are in the pose's space; {@code clip} turns them into the screen's for the scissor.
	 */
	static void drawScrolling(GuiGraphics g, Font font, Component text, int x, int y, int maxWidth, int color, Clip clip) {
		int width = font.width(text);
		if (width <= maxWidth) {
			g.drawString(font, text, x, y, color, false);
			return;
		}
		int overflow = width - maxWidth;
		long pause = 1500;
		long travel = overflow * 1000L / 25; // 25 px a second
		long cycle = 2 * (pause + travel);
		long t = Util.getMillis() % cycle;
		double offset;
		if (t < pause) {
			offset = 0;
		} else if (t < pause + travel) {
			offset = overflow * (double) (t - pause) / travel;
		} else if (t < 2 * pause + travel) {
			offset = overflow;
		} else {
			offset = overflow * (1 - (double) (t - 2 * pause - travel) / travel);
		}
		int x0 = (int) Math.floor(clip.x() + x * clip.scale());
		int y0 = (int) Math.floor(clip.y() + (y - 1) * clip.scale());
		int x1 = (int) Math.ceil(clip.x() + (x + maxWidth) * clip.scale());
		int y1 = (int) Math.ceil(clip.y() + (y + font.lineHeight) * clip.scale());
		g.enableScissor(x0, y0, x1, y1);
		g.pose().pushPose();
		g.pose().translate(-offset, 0, 0);
		g.drawString(font, text, x, y, color, false);
		g.pose().popPose();
		g.disableScissor();
	}

	static void drawClipped(GuiGraphics g, Font font, Component text, int x, int y, int maxWidth, int color) {
		if (font.width(text) <= maxWidth) {
			g.drawString(font, text, x, y, color, false);
		} else {
			String cut = font.plainSubstrByWidth(text.getString(), Math.max(0, maxWidth - font.width("…"))) + "…";
			g.drawString(font, cut, x, y, color, false);
		}
	}
}
