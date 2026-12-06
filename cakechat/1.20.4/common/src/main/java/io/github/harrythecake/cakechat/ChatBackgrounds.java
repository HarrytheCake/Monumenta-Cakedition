package io.github.harrythecake.cakechat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.harrythecake.cakechat.api.ChatBackgroundApi;
import io.github.harrythecake.cakechat.platform.Services;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

/**
 * The picture behind a window while the chat is open (0.5.0, {@link ChatConfig.Background}): another mod's
 * ({@link ChatBackgroundApi}, CakeCosmetic), the resource packs' nine-slice sprite {@code cakechat:background}, or a
 * PNG from {@code config/cakechat/backgrounds/}. Pictures are cropped to cover the box (the sprite is nine-sliced) and
 * drawn at {@link ChatConfig#backgroundOpacity}. Render thread only.
 */
final class ChatBackgrounds {
	/** textures/gui/sprites/background.png (+ .mcmeta) in any resource pack; CakeChat ships a plain dark one. */
	static final ResourceLocation PACK_SPRITE = new ResourceLocation(CakeChat.MOD_ID, "background");
	/** Larger files are skipped (a chat box never needs one), so a stray photo can't stall the game. */
	private static final long MAX_FILE_BYTES = 16L * 1024 * 1024;
	/** Pictures wider or taller than this are shrunk once on load. */
	private static final int MAX_SIDE = 1600;

	private record Tex(ResourceLocation id, int width, int height) {
	}

	private static final Map<String, Tex> FILES = new HashMap<>();
	/** Whether the main window drew a picture last frame (the background self-test checks it). */
	private static boolean drewMain;
	private static final Set<String> FAILED = new HashSet<>();

	private ChatBackgrounds() {
	}

	/** The folder for own pictures. */
	static Path folder() {
		return Services.PLATFORM.configDir().resolve(CakeChat.MOD_ID).resolve("backgrounds");
	}

	/** The PNG names in {@link #folder()}, sorted (for the settings' tooltip and command hints). */
	static List<String> files() {
		List<String> out = new ArrayList<>();
		Path dir = folder();
		if (Files.isDirectory(dir)) {
			try (Stream<Path> s = Files.list(dir)) {
				s.map(p -> p.getFileName().toString()).filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png")).sorted().forEach(out::add);
			} catch (IOException ignored) {
				// an unreadable folder lists nothing
			}
		}
		return out;
	}

	/** What a window's setting means now: Automatic is "from another mod" when one supplies pictures, else off. */
	static ChatConfig.Background effective(ChatConfig.Window w) {
		if (w.background == ChatConfig.Background.DEFAULT) {
			return ChatBackgroundApi.hasProvider() ? ChatConfig.Background.COSMETIC : ChatConfig.Background.OFF;
		}
		return w.background;
	}

	/**
	 * Draws window {@code index}'s picture over the box (screen coordinates); false when it has none right now, so the
	 * caller draws the usual line strips.
	 */
	static boolean draw(GuiGraphics g, int index, ChatConfig.Window w, int x, int y, int width, int height) {
		boolean drew = drawPicture(g, index, w, x, y, width, height);
		if (index == 0) {
			drewMain = drew;
		}
		return drew;
	}

	static boolean drewMain() {
		return drewMain;
	}

	private static boolean drawPicture(GuiGraphics g, int index, ChatConfig.Window w, int x, int y, int width, int height) {
		if (width <= 0 || height <= 0) {
			return false;
		}
		float alpha = Math.max(0, Math.min(100, CakeChat.config().backgroundOpacity)) / 100F;
		switch (effective(w)) {
			case COSMETIC -> {
				Object[] t = ChatBackgroundApi.get(index);
				if (t == null || t.length < 3 || !(t[0] instanceof ResourceLocation id) || !(t[1] instanceof Integer tw)
						|| !(t[2] instanceof Integer th) || tw <= 0 || th <= 0) {
					return false;
				}
				cover(g, new Tex(id, tw, th), x, y, width, height, alpha);
				return true;
			}
			case PACK -> {
				TextureAtlasSprite sprite = Minecraft.getInstance().getGuiSprites().getSprite(PACK_SPRITE);
				if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
					return false;
				}
				RenderSystem.enableBlend();
				g.setColor(1, 1, 1, alpha);
				g.blitSprite(PACK_SPRITE, x, y, width, height);
				g.setColor(1, 1, 1, 1);
				return true;
			}
			case FILE -> {
				Tex t = file(w.backgroundFile);
				if (t == null) {
					return false;
				}
				cover(g, t, x, y, width, height, alpha);
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	/** Forgets the loaded own pictures (/cakechat reload, settings saved), so changed files are read again. */
	static void clear() {
		var manager = Minecraft.getInstance().getTextureManager();
		for (Tex t : FILES.values()) {
			manager.release(t.id());
		}
		FILES.clear();
		FAILED.clear();
	}

	private static Tex file(String name) {
		if (name == null || name.isEmpty() || ChatConfig.backgroundFileError(name) != null || FAILED.contains(name)) {
			return null;
		}
		Tex t = FILES.get(name);
		if (t != null) {
			return t;
		}
		Path dir = folder();
		Path path = dir.resolve(name).normalize();
		try {
			if (!path.startsWith(dir) || !Files.isRegularFile(path) || Files.size(path) > MAX_FILE_BYTES) {
				throw new IOException("not a readable picture under " + MAX_FILE_BYTES / 1024 / 1024 + " MB");
			}
			NativeImage image;
			try (InputStream in = Files.newInputStream(path)) {
				image = NativeImage.read(NativeImage.Format.RGBA, in);
			}
			image = shrink(image);
			ResourceLocation id = new ResourceLocation(CakeChat.MOD_ID, "background_file/" + Integer.toHexString(name.toLowerCase(Locale.ROOT).hashCode()));
			DynamicTexture texture = new DynamicTexture(image);
			texture.setFilter(true, false);
			Minecraft.getInstance().getTextureManager().register(id, texture);
			t = new Tex(id, image.getWidth(), image.getHeight());
			FILES.put(name, t);
			return t;
		} catch (IOException | RuntimeException e) {
			CakeChat.LOGGER.warn("CakeChat: can't use background {}: {}", path, e.toString());
			FAILED.add(name);
			return null;
		}
	}

	private static NativeImage shrink(NativeImage src) {
		int w = src.getWidth();
		int h = src.getHeight();
		double f = Math.min(1.0, (double) MAX_SIDE / Math.max(w, h));
		if (f >= 1.0) {
			return src;
		}
		NativeImage out = new NativeImage(NativeImage.Format.RGBA, Math.max(1, (int) (w * f)), Math.max(1, (int) (h * f)), false);
		src.resizeSubRectTo(0, 0, w, h, out);
		src.close();
		return out;
	}

	/** Centred crop that covers the box, like a cover-fit wallpaper, then the dimming layer. */
	private static void cover(GuiGraphics g, Tex t, int x, int y, int w, int h, float alpha) {
		double scale = Math.max((double) w / t.width(), (double) h / t.height());
		int rw = (int) Math.min(t.width(), Math.round(w / scale));
		int rh = (int) Math.min(t.height(), Math.round(h / scale));
		int rx = (t.width() - rw) / 2;
		int ry = (t.height() - rh) / 2;
		RenderSystem.enableBlend();
		g.setColor(1, 1, 1, alpha);
		g.blit(t.id(), x, y, w, h, rx, ry, rw, rh, t.width(), t.height());
		g.setColor(1, 1, 1, 1);
		int dim = Math.round(Math.max(0, Math.min(100, CakeChat.config().backgroundDim)) * 2.55F * alpha);
		if (dim > 0) {
			g.fill(x, y, x + w, y + h, dim << 24);
		}
	}
}
