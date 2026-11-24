package io.github.harrythecake.cakedisplay.design;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** PNG images of designs, from the design's folder, as textures (once per file and modification time). */
final class DesignImages {
	private static final Map<String, ResourceLocation> LOADED = new HashMap<>();
	private static int next;

	private DesignImages() {
	}

	/** The texture for {@code src} (a PNG relative to {@code folder}), or null with a problem. Render thread. */
	static ResourceLocation load(Path folder, String src, Map<String, String> problems, String key) {
		if (folder == null) {
			problems.put(key, "no folder for images");
			return null;
		}
		Path file = folder.resolve(src).normalize();
		if (!file.startsWith(folder.normalize())) {
			problems.put(key, "images must be inside the design's folder");
			return null;
		}
		if (!src.toLowerCase(Locale.ROOT).endsWith(".png") || !Files.isRegularFile(file)) {
			problems.put(key, "no PNG file " + src);
			return null;
		}
		try {
			String id = file.toAbsolutePath() + "@" + Files.getLastModifiedTime(file).toMillis();
			ResourceLocation loc = LOADED.get(id);
			if (loc == null) {
				try (InputStream in = Files.newInputStream(file)) {
					NativeImage image = NativeImage.read(in);
					loc = new ResourceLocation("cakedisplay", "design/image_" + (next++));
					Minecraft.getInstance().getTextureManager().register(loc, new DynamicTexture(image));
					LOADED.put(id, loc);
				}
			}
			return loc;
		} catch (Exception e) {
			problems.put(key, "could not read " + src + ": " + e.getMessage());
			return null;
		}
	}
}
