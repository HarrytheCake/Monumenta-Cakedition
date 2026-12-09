package io.github.harrythecake.caketext.core.fabric;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import io.github.harrythecake.caketext.core.CakeText;
import io.github.harrythecake.caketext.core.platform.Platform;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

public final class FabricPlatform implements Platform {
	@Override
	public String loader() {
		return "fabric";
	}

	@Override
	public Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}

	@Override
	public boolean isModLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	/**
	 * Every entry under {@code name}, but only those whose class implements {@code type}: the Collector and the
	 * Translator each have their own copy of the core (and an older jar may bring a 0.3.x one), so an entry meant
	 * for another copy is skipped here instead of failing.
	 */
	@Override
	public <T> List<Provided<T>> entrypoints(String name, Class<T> type) {
		List<Provided<T>> out = new ArrayList<>();
		for (EntrypointContainer<Object> container : FabricLoader.getInstance().getEntrypointContainers(name, Object.class)) {
			String owner = container.getProvider().getMetadata().getId();
			Object entry;
			try {
				entry = container.getEntrypoint();
			} catch (Throwable t) {
				CakeText.LOG.warn("CakeText module from {} failed to load", owner, t);
				continue;
			}
			if (type.isInstance(entry)) {
				out.add(new Provided<>(owner, () -> type.cast(entry)));
			}
		}
		return out;
	}
}
