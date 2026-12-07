package io.github.harrythecake.cakesound;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * Track lengths for the time bar: each sound file's Ogg header and page headers read once, in the background
 * ({@link OggLength}); asked again it answers from memory. Dropped on every resource reload and own-track rescan.
 */
final class TrackLengths {
	private static final long PENDING = -2;
	private static final Map<String, Long> KNOWN = new ConcurrentHashMap<>();

	private TrackLengths() {
	}

	/** Milliseconds, or -1 while unknown (being read, or unreadable). */
	static long of(TrackSound sound) {
		Sound file = sound.getSound();
		if (file == null) {
			return -1;
		}
		ResourceLocation path = file.getPath();
		Path own = CakeSound.ownTrackFile(path);
		String key = own != null ? own.toString() : path.toString();
		Long known = KNOWN.get(key);
		if (known != null) {
			return known < 0 ? -1 : known;
		}
		if (KNOWN.putIfAbsent(key, PENDING) == null) {
			Optional<Resource> resource = own == null ? Minecraft.getInstance().getResourceManager().getResource(path) : Optional.empty();
			Util.backgroundExecutor().execute(() -> KNOWN.put(key, read(own, resource)));
		}
		return -1;
	}

	private static long read(Path own, Optional<Resource> resource) {
		try (InputStream in = new BufferedInputStream(own != null ? Files.newInputStream(own) : resource.orElseThrow().open(), 65536)) {
			return OggLength.millis(in);
		} catch (Exception e) {
			CakeSoundMod.LOG.debug("CakeSound: no length for {}: {}", own != null ? own : resource, e.toString());
			return -1;
		}
	}

	static void clear() {
		KNOWN.clear();
	}
}
