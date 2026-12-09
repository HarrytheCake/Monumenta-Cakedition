package io.github.harrythecake.caketext.core.module;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import io.github.harrythecake.caketext.core.CakeText;
import io.github.harrythecake.caketext.core.platform.Platform;
import io.github.harrythecake.caketext.core.platform.Services;

/**
 * Finds {@link CakeTextModule}s once: the built-in {@link UmmModule}, then other mods' modules (Fabric entrypoint
 * {@code caketext}, NeoForge {@code META-INF/services/<this copy's CakeTextModule>}).
 *
 * <p>Since 0.4.0 the Collector and the Translator each carry their own relocated copy of the core
 * ({@code io.github.harrythecake.caketext.collector.core…} / {@code …translator.core…}), so each mod finds its modules
 * itself, and a module counts only for the copy whose {@link CakeTextModule} it implements.
 */
public final class Modules {
	private static List<CakeTextModule> active;

	private Modules() {
	}

	/** Loads the available modules and registers their context. Safe to call from both mods. */
	public static synchronized List<CakeTextModule> active() {
		if (active == null) {
			List<CakeTextModule> found = new ArrayList<>();
			// built in: each copy of the core has its own (no entrypoint, so another copy never picks it up)
			add(found, "caketext", UmmModule::new);
			for (Platform.Provided<CakeTextModule> container : Services.PLATFORM.entrypoints("caketext", CakeTextModule.class)) {
				add(found, container.owner(), container.instance());
			}
			active = List.copyOf(found);
		}
		return active;
	}

	private static void add(List<CakeTextModule> found, String owner, Supplier<CakeTextModule> make) {
		try {
			CakeTextModule module = make.get();
			if (module.isAvailable()) {
				module.registerContext();
				found.add(module);
				CakeText.LOG.info("CakeText module '{}' (from {}) active", module.id(), owner);
			}
		} catch (Throwable t) {
			CakeText.LOG.warn("CakeText module from {} failed to load", owner, t);
		}
	}
}
