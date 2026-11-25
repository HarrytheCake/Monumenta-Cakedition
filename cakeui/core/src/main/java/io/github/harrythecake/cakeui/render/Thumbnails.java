package io.github.harrythecake.cakeui.render;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;

/**
 * Small pictures of big PNGs (a layout's preview.png in the settings screen's list): decoded with Java's
 * reader (big files read with subsampling, so a huge PNG never fills the memory), then area-averaged down
 * to fit a box. Plain Java: safe on a background thread.
 */
public final class Thumbnails {
	/** Files larger than this (bytes) aren't read at all. */
	public static final long MAX_FILE = 32L * 1024 * 1024;

	/** ARGB pixels, row by row. */
	public record Thumb(int width, int height, int[] argb) {
	}

	private Thumbnails() {
	}

	/** The size of a {@code w}×{@code h} picture fitted inside {@code boxW}×{@code boxH} (aspect kept, never larger than the source, at least 1). */
	public static int[] fit(int w, int h, int boxW, int boxH) {
		double s = Math.min(1.0, Math.min(boxW / (double) w, boxH / (double) h));
		return new int[] {Math.max(1, (int) Math.round(w * s)), Math.max(1, (int) Math.round(h * s))};
	}

	/** Reads a PNG and fits it inside the box; throws IOException when the file is missing, too big or not a readable image. */
	public static Thumb read(Path png, int boxW, int boxH) throws IOException {
		if (Files.size(png) > MAX_FILE) {
			throw new IOException("bigger than " + MAX_FILE / (1024 * 1024) + " MB");
		}
		try (ImageInputStream in = ImageIO.createImageInputStream(png.toFile())) {
			if (in == null) {
				throw new IOException("can't open");
			}
			Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
			if (!readers.hasNext()) {
				throw new IOException("not an image");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(in, true, true);
				int w = reader.getWidth(0);
				int h = reader.getHeight(0);
				if (w <= 0 || h <= 0) {
					throw new IOException("empty image");
				}
				int[] size = fit(w, h, boxW, boxH);
				// skip pixels while reading when the source is far bigger than the box (keeps 2+ source pixels per box pixel)
				int step = Math.max(1, Math.min(w / Math.max(1, size[0] * 2), h / Math.max(1, size[1] * 2)));
				ImageReadParam param = reader.getDefaultReadParam();
				if (step > 1) {
					param.setSourceSubsampling(step, step, 0, 0);
				}
				BufferedImage img = reader.read(0, param);
				int sw = img.getWidth();
				int sh = img.getHeight();
				int[] src = img.getRGB(0, 0, sw, sh, null, 0, sw);
				int[] out = sw == size[0] && sh == size[1] ? src : AnimatedImages.scale(src, sw, sh, size[0], size[1]);
				return new Thumb(size[0], size[1], out);
			} finally {
				reader.dispose();
			}
		} catch (IOException e) {
			throw e;
		} catch (RuntimeException e) {
			throw new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
		}
	}
}
