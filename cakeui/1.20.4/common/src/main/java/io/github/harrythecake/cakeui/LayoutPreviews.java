package io.github.harrythecake.cakeui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.harrythecake.cakeui.render.Thumbnails;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The layout list's preview pictures: each preview.png is read and shrunk on a background thread, once per
 * file, change time and size, then uploaded as a texture of exactly the size it is drawn at. The owner
 * (the settings screen) frees them all with {@link #close()}. A missing or broken file just has no picture.
 */
final class LayoutPreviews {
	/** A loaded preview: its texture and size in real pixels. */
	record Tex(ResourceLocation id, int width, int height) {
	}

	private record Key(Path file, long modified, int boxW, int boxH) {
	}

	private static final Object FAILED = new Object();
	private static ExecutorService reader;
	private static int counter;
	/** Key → a CompletableFuture while reading, then a Tex or FAILED. */
	private final Map<Key, Object> state = new HashMap<>();
	/** Each file's change time, looked up once per layout pass of the screen ({@link #forgetTimes}), not every frame. */
	private final Map<Path, Long> times = new HashMap<>();

	/** The screen was laid out again (a reload, a resize): look at the files' change times again. */
	void forgetTimes() {
		times.clear();
	}

	private static synchronized ExecutorService reader() {
		if (reader == null) {
			reader = Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "CakeUI layout previews");
				t.setDaemon(true);
				return t;
			});
		}
		return reader;
	}

	/** The preview fitted into {@code boxW}×{@code boxH} real pixels, or null while it loads or when there is none. Render thread. */
	Tex get(Path file, int boxW, int boxH) {
		if (file == null) {
			return null;
		}
		long modified = times.computeIfAbsent(file, f -> {
			try {
				return Files.getLastModifiedTime(f).toMillis();
			} catch (Exception e) {
				return -1L;
			}
		});
		if (modified < 0) {
			return null;
		}
		Key key = new Key(file, modified, boxW, boxH);
		Object s = state.get(key);
		if (s instanceof Tex t) {
			return t;
		}
		if (s == FAILED) {
			return null;
		}
		if (s == null) {
			state.put(key, CompletableFuture.supplyAsync(() -> {
				try {
					return Thumbnails.read(file, boxW, boxH);
				} catch (Exception e) {
					throw new java.util.concurrent.CompletionException(e);
				}
			}, reader()));
			return null;
		}
		@SuppressWarnings("unchecked")
		CompletableFuture<Thumbnails.Thumb> job = (CompletableFuture<Thumbnails.Thumb>) s;
		if (!job.isDone()) {
			return null;
		}
		try {
			Thumbnails.Thumb thumb = job.join();
			NativeImage image = new NativeImage(thumb.width(), thumb.height(), false);
			int[] px = thumb.argb();
			for (int y = 0; y < thumb.height(); y++) {
				for (int x = 0; x < thumb.width(); x++) {
					int c = px[y * thumb.width() + x];
					image.setPixelRGBA(x, y, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16)); // ARGB → ABGR
				}
			}
			ResourceLocation id = new ResourceLocation(CakeUI.MOD_ID, "layout_preview/" + (counter++));
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
			Tex t = new Tex(id, thumb.width(), thumb.height());
			state.put(key, t);
			return t;
		} catch (Exception e) {
			Throwable cause = e.getCause() != null ? e.getCause() : e;
			CakeUI.LOGGER.warn("CakeUI: no preview from {}: {}", file, cause.getMessage());
			state.put(key, FAILED);
			return null;
		}
	}

	/** Frees every texture (the screen closed); reads still running are dropped. */
	void close() {
		for (Object s : state.values()) {
			if (s instanceof Tex t) {
				Minecraft.getInstance().getTextureManager().release(t.id());
			} else if (s instanceof CompletableFuture<?> f) {
				f.cancel(false);
			}
		}
		state.clear();
		times.clear();
	}

	/** How many previews are on the GPU now (self-test). */
	int loadedCount() {
		return (int) state.values().stream().filter(s -> s instanceof Tex).count();
	}
}
