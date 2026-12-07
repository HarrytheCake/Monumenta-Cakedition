package io.github.harrythecake.cakelua.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.harrythecake.cakelua.game.ImagePath;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * PNGs from a script pack's own {@code assets/} (M2 question 5), loaded on first use into the game's texture manager
 * as {@code cakelua:pack/<pack>/<n>} (at most {@link ImagePath#MAX_SIDE} pixels a side, {@link ImagePath#MAX_BYTES}
 * bytes). A broken or missing image draws nothing and isn't tried again until the packs reload.
 */
public final class PackImages {
	public record Image(ResourceLocation id, int width, int height) {
	}

	private static final Map<String, @Nullable Image> CACHE = new HashMap<>();
	private static int next;

	private PackImages() {
	}

	/** @param path {@code assets/...png}, as the client API stores it. */
	public static @Nullable Image get(String pack, String path) {
		String key = pack + "\u0000" + path;
		if (CACHE.containsKey(key)) return CACHE.get(key);
		Image img = load(pack, path);
		CACHE.put(key, img);
		return img;
	}

	private static @Nullable Image load(String pack, String path) {
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(pack);
		if (e == null || e.candidate().files() == null) return null;
		try {
			byte[] bytes = e.candidate().files().read(path);
			if (bytes == null || bytes.length > ImagePath.MAX_BYTES) return null;
			NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
			if (image.getWidth() > ImagePath.MAX_SIDE || image.getHeight() > ImagePath.MAX_SIDE) {
				image.close();
				return null;
			}
			ResourceLocation id = new ResourceLocation("cakelua", "pack/" + pack.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_") + "/" + (next++));
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
			return new Image(id, image.getWidth(), image.getHeight());
		} catch (Exception ex) {
			return null;
		}
	}

	/** The packs reloaded: forget (and free) every loaded image. */
	public static void clear() {
		for (Image img : CACHE.values()) {
			if (img != null) Minecraft.getInstance().getTextureManager().release(img.id());
		}
		CACHE.clear();
	}
}
