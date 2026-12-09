package io.github.harrythecake.cakeprobe;

import io.github.harrythecake.cakeprobe.platform.Services;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.jetbrains.annotations.Nullable;

/**
 * The current Monumenta shard from Unofficial Monumenta Mod ({@code Locations.getShortShard()}, UMM 1.10), by
 * reflection so UMM stays optional (as CakeText's {@code UmmModule}). If UMM is missing or changed: null, once.
 */
final class Umm {
	private static boolean tried;
	private static @Nullable MethodHandle shortShard;

	private Umm() {
	}

	static @Nullable String shard() {
		if (!tried) {
			tried = true;
			if (Services.PLATFORM.isModLoaded("unofficial-monumenta-mod")) {
				try {
					Class<?> locations = Class.forName("ch.njol.unofficialmonumentamod.features.locations.Locations");
					shortShard = MethodHandles.publicLookup().findStatic(locations, "getShortShard", MethodType.methodType(String.class));
				} catch (ReflectiveOperationException | RuntimeException e) {
					CakeProbe.LOG.warn("CakeProbe: UMM's shard isn't readable ({}); using the dimension", e.toString());
				}
			}
		}
		if (shortShard == null) {
			return null;
		}
		try {
			String s = (String) shortShard.invoke();
			return s == null || s.isEmpty() || s.equals("unknown") ? null : s;
		} catch (Throwable t) {
			shortShard = null;
			return null;
		}
	}
}
