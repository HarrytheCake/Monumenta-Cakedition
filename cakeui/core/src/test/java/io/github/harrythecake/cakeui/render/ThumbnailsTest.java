package io.github.harrythecake.cakeui.render;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Previews in the layout list: fitted into a box, big ones subsampled, broken ones an IOException (never a crash). */
class ThumbnailsTest {
	@TempDir
	Path dir;

	/** Left half red, right half blue. */
	private Path png(String name, int w, int h) throws IOException {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				img.setRGB(x, y, x < w / 2 ? 0xFFFF0000 : 0xFF0000FF);
			}
		}
		Path p = dir.resolve(name);
		ImageIO.write(img, "png", p.toFile());
		return p;
	}

	@Test
	void fitKeepsTheAspectAndNeverGrows() {
		assertArrayEquals(new int[] {64, 36}, Thumbnails.fit(1280, 720, 64, 40));
		assertArrayEquals(new int[] {32, 32}, Thumbnails.fit(512, 512, 56, 32));
		assertArrayEquals(new int[] {10, 5}, Thumbnails.fit(10, 5, 56, 32));
		assertArrayEquals(new int[] {56, 1}, Thumbnails.fit(5000, 20, 56, 32));
	}

	@Test
	void readsAndScales() throws IOException {
		Thumbnails.Thumb t = Thumbnails.read(png("a.png", 400, 200), 40, 40);
		assertEquals(40, t.width());
		assertEquals(20, t.height());
		assertEquals(0xFFFF0000, t.argb()[0]);
		assertEquals(0xFF0000FF, t.argb()[39]);
	}

	@Test
	void bigOnesAreSubsampled() throws IOException {
		Thumbnails.Thumb t = Thumbnails.read(png("big.png", 4000, 1000), 112, 64);
		assertEquals(112, t.width());
		assertEquals(28, t.height());
		assertEquals(0xFFFF0000, t.argb()[5]);
		assertEquals(0xFF0000FF, t.argb()[110]);
	}

	@Test
	void brokenFilesThrow() throws IOException {
		Path bad = dir.resolve("bad.png");
		Files.write(bad, new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3});
		assertThrows(IOException.class, () -> Thumbnails.read(bad, 56, 32));
		assertThrows(IOException.class, () -> Thumbnails.read(dir.resolve("missing.png"), 56, 32));
	}
}
