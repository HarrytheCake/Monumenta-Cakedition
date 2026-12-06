package io.github.harrythecake.cakecosmetic;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * Background textures, decoded off the render thread one at a time (so at most one big PNG is in
 * memory while decoding). Full pictures are shrunk to the window size and at most two are kept
 * (the one shown and the next for a fade); thumbnails are made once per resource reload. Chat pictures (behind
 * CakeChat's windows, 0.2.0) have their own medium size and their own two slots, so they never push out a menu picture.
 * Every method except the decoding itself runs on the render thread.
 */
final class BackgroundTextures {
	static final int MAX_FULL = 2;
	static final int THUMB_W = 256;
	static final int THUMB_H = 144;
	/** Chat pictures are shrunk to cover this (a chat box is at most about this big in real pixels). */
	static final int CHAT_W = 1024;
	static final int CHAT_H = 576;

	/** What a decoded picture is for. */
	private enum Kind {
		FULL, THUMB, CHAT
	}

	/** A texture ready to draw. */
	record Tex(ResourceLocation id, int width, int height) {
	}

	private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "CakeCosmetic image decoder");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	/** Access-ordered: the eldest is the least recently drawn. */
	private static final LinkedHashMap<String, Tex> FULL = new LinkedHashMap<>(4, 0.75F, true);
	private static final Map<String, int[]> FULL_SIZE = new HashMap<>();
	private static final Map<String, Tex> THUMBS = new HashMap<>();
	/** Access-ordered like FULL: the shown chat picture and the next one. */
	private static final LinkedHashMap<String, Tex> CHAT = new LinkedHashMap<>(4, 0.75F, true);
	private static final Set<String> PENDING = new HashSet<>();
	private static final Set<String> FAILED = new HashSet<>();
	private static int generation;

	private BackgroundTextures() {
	}

	/** The full picture, or null while it loads (the first call starts loading it). */
	@Nullable
	static Tex full(Backgrounds.Background b) {
		Tex t = FULL.get(b.id());
		var window = Minecraft.getInstance().getWindow();
		int w = window.getWidth();
		int h = window.getHeight();
		if (t != null) {
			// the window grew a lot since it was shrunk: load it again at the new size (keep drawing the old meanwhile)
			int[] size = FULL_SIZE.get(b.id());
			if (size != null && (w > size[0] * 1.25 || h > size[1] * 1.25)) {
				request("full:" + b.id(), b, Kind.FULL, w, h);
			}
			return t;
		}
		request("full:" + b.id(), b, Kind.FULL, w, h);
		return null;
	}

	/** The chat-sized picture, or null while it loads (the first call starts loading it). */
	@Nullable
	static Tex chat(Backgrounds.Background b) {
		Tex t = CHAT.get(b.id());
		if (t == null) {
			request("chat:" + b.id(), b, Kind.CHAT, CHAT_W, CHAT_H);
		}
		return t;
	}

	/** The thumbnail (16:9, cropped), or null while it loads. */
	@Nullable
	static Tex thumb(Backgrounds.Background b) {
		Tex t = THUMBS.get(b.id());
		if (t == null) {
			request("thumb:" + b.id(), b, Kind.THUMB, THUMB_W, THUMB_H);
		}
		return t;
	}

	private static void request(String key, Backgrounds.Background b, Kind kind, int w, int h) {
		if (FAILED.contains(key) || !PENDING.add(key)) {
			return;
		}
		int gen = generation;
		Minecraft client = Minecraft.getInstance();
		DECODER.execute(() -> {
			NativeImage image = null;
			try {
				image = decode(client, b.png(), kind == Kind.THUMB, w, h);
			} catch (Exception | LinkageError e) {
				CakeCosmetic.LOG.warn("CakeCosmetic: can't load {}: {}", b.png(), e.toString());
			}
			NativeImage done = image;
			client.execute(() -> finish(key, b.id(), kind, gen, done, w, h));
		});
	}

	private static NativeImage decode(Minecraft client, ResourceLocation png, boolean thumb, int w, int h) throws Exception {
		Optional<Resource> r = client.getResourceManager().getResource(png);
		if (r.isEmpty()) {
			throw new java.io.FileNotFoundException(png.toString());
		}
		NativeImage src;
		try (InputStream in = r.get().open()) {
			src = NativeImage.read(NativeImage.Format.RGBA, in);
		}
		try {
			if (thumb) {
				int[] region = Fit.coverRegion(src.getWidth(), src.getHeight(), w, h);
				NativeImage out = new NativeImage(NativeImage.Format.RGBA, w, h, false);
				src.resizeSubRectTo(region[0], region[1], region[2], region[3], out);
				return out;
			}
			int[] size = Fit.shrinkToCover(src.getWidth(), src.getHeight(), w, h);
			if (size[0] == src.getWidth() && size[1] == src.getHeight()) {
				NativeImage keep = src;
				src = null;
				return keep;
			}
			NativeImage out = new NativeImage(NativeImage.Format.RGBA, size[0], size[1], false);
			src.resizeSubRectTo(0, 0, src.getWidth(), src.getHeight(), out);
			return out;
		} finally {
			if (src != null) {
				src.close();
			}
		}
	}

	private static void finish(String key, String id, Kind kind, int gen, @Nullable NativeImage image, int w, int h) {
		PENDING.remove(key);
		if (image == null) {
			FAILED.add(key);
			return;
		}
		if (gen != generation) {
			image.close();
			return;
		}
		ResourceLocation texId = new ResourceLocation(CakeCosmetic.MOD_ID, kind.name().toLowerCase(java.util.Locale.ROOT) + "/" + id.replace(':', '/'));
		DynamicTexture texture = new DynamicTexture(image);
		texture.setFilter(true, false);
		Minecraft.getInstance().getTextureManager().register(texId, texture);
		Tex t = new Tex(texId, image.getWidth(), image.getHeight());
		if (kind == Kind.THUMB) {
			THUMBS.put(id, t);
			return;
		}
		if (kind == Kind.CHAT) {
			CHAT.put(id, t);
			Iterator<Map.Entry<String, Tex>> it = CHAT.entrySet().iterator();
			while (CHAT.size() > MAX_FULL && it.hasNext()) {
				Map.Entry<String, Tex> eldest = it.next();
				it.remove();
				Minecraft.getInstance().getTextureManager().release(eldest.getValue().id());
			}
			return;
		}
		FULL.put(id, t);
		FULL_SIZE.put(id, new int[] {w, h});
		Iterator<Map.Entry<String, Tex>> it = FULL.entrySet().iterator();
		while (FULL.size() > MAX_FULL && it.hasNext()) {
			Map.Entry<String, Tex> eldest = it.next();
			it.remove();
			FULL_SIZE.remove(eldest.getKey());
			Minecraft.getInstance().getTextureManager().release(eldest.getValue().id());
		}
	}

	/** Forgets every texture (resource reload); loads still running are thrown away when they finish. */
	static void clear() {
		generation++;
		var manager = Minecraft.getInstance().getTextureManager();
		for (Tex t : FULL.values()) {
			manager.release(t.id());
		}
		for (Tex t : THUMBS.values()) {
			manager.release(t.id());
		}
		for (Tex t : CHAT.values()) {
			manager.release(t.id());
		}
		CHAT.clear();
		FULL.clear();
		FULL_SIZE.clear();
		THUMBS.clear();
		PENDING.clear();
		FAILED.clear();
	}

	/**
	 * Draws a full-screen picture: black first, then the picture covering the screen. Pictures that aren't 16:9 come
	 * padded with transparent bars (Paperbox 1.2.0), and those bars must show black, not whatever was drawn before.
	 */
	static void drawFull(GuiGraphics ctx, Tex t, int w, int h, float alpha) {
		int a = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
		if (a > 0) {
			ctx.fill(0, 0, w, h, a << 24);
		}
		drawCover(ctx, t, 0, 0, w, h, alpha);
	}

	/** Draws a texture so it covers the box (centred crop), with an alpha. */
	static void drawCover(GuiGraphics ctx, Tex t, int x, int y, int w, int h, float alpha) {
		int[] r = Fit.coverRegion(t.width(), t.height(), w, h);
		RenderSystem.enableBlend();
		ctx.setColor(1, 1, 1, alpha);
		ctx.blit(t.id(), x, y, w, h, r[0], r[1], r[2], r[3], t.width(), t.height());
		ctx.setColor(1, 1, 1, 1);
	}
}
