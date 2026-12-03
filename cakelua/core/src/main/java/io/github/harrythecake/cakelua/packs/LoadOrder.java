package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Which of the turned-on script packs can run, and in which order (Q16, Q29): a pack runs after every pack it
 * requires. A pack stays off, with the reason, when it needs a newer CakeLua API, a mod or script pack that is
 * missing, off, the wrong version or itself unable to run, or when its requirements loop.
 */
public final class LoadOrder {
	private LoadOrder() {
	}

	/**
	 * @param order   Pack ids to start, each after its requirements (ties by id).
	 * @param blocked Turned-on packs that can't run, and why.
	 */
	public record Result(List<String> order, Map<String, Reason> blocked) {
	}

	/**
	 * @param present    Every usable script pack (on or off), by id.
	 * @param on         The ids the player (or the defaults) turned on.
	 * @param modVersion A mod's installed version text, or null when it isn't installed.
	 * @param api        This CakeLua's API version.
	 */
	public static Result resolve(Map<String, Manifest> present, Set<String> on, Function<String, @Nullable String> modVersion, int api) {
		Map<String, Reason> blocked = new LinkedHashMap<>();
		Set<String> candidates = new TreeSet<>();
		for (String id : on) {
			if (present.containsKey(id)) candidates.add(id);
		}

		// Own problems first: API version, mods, packs that are missing / off / the wrong version.
		for (String id : candidates) {
			Manifest m = present.get(id);
			Reason r = ownProblem(m, present, on, modVersion, api);
			if (r != null) blocked.put(id, r);
		}

		// Then: a pack needing a blocked pack is blocked too (repeat until nothing changes).
		boolean changed = true;
		while (changed) {
			changed = false;
			for (String id : candidates) {
				if (blocked.containsKey(id)) continue;
				for (String dep : present.get(id).requiredPacks().keySet()) {
					if (blocked.containsKey(dep)) {
						blocked.put(id, Reason.of("pack_blocked", dep));
						changed = true;
						break;
					}
				}
			}
		}

		// Order the rest; whatever can't be placed is in a loop.
		List<String> order = new ArrayList<>();
		Set<String> left = new TreeSet<>();
		for (String id : candidates) {
			if (!blocked.containsKey(id)) left.add(id);
		}
		while (!left.isEmpty()) {
			String next = null;
			for (String id : left) {
				boolean ready = true;
				for (String dep : present.get(id).requiredPacks().keySet()) {
					if (left.contains(dep)) {
						ready = false;
						break;
					}
				}
				if (ready) {
					next = id;
					break;
				}
			}
			if (next == null) break;
			left.remove(next);
			order.add(next);
		}
		if (!left.isEmpty()) {
			for (String id : left) blocked.put(id, Reason.of("cycle", loop(id, left, present)));
		}
		return new Result(List.copyOf(order), blocked);
	}

	private static @Nullable Reason ownProblem(Manifest m, Map<String, Manifest> present, Set<String> on,
	                                           Function<String, @Nullable String> modVersion, int api) {
		if (m.api() > api) return Reason.of("api_newer", m.api(), api);
		for (Map.Entry<String, VersionRange> e : m.requiredMods().entrySet()) {
			String installed = modVersion.apply(e.getKey());
			if (installed == null) return Reason.of("mod_missing", e.getKey(), e.getValue());
			if (!e.getValue().test(Version.parse(installed))) return Reason.of("mod_version", e.getKey(), e.getValue(), installed);
		}
		for (Map.Entry<String, VersionRange> e : m.requiredPacks().entrySet()) {
			Manifest dep = present.get(e.getKey());
			if (dep == null) return Reason.of("pack_missing", e.getKey(), e.getValue());
			if (!e.getValue().test(dep.version())) return Reason.of("pack_version", e.getKey(), e.getValue(), dep.version());
			if (!on.contains(e.getKey())) return Reason.of("pack_off", e.getKey());
		}
		return null;
	}

	/** One loop through {@code start}, as "a → b → a" (or the stuck packs when start only leads into a loop). */
	private static String loop(String start, Set<String> left, Map<String, Manifest> present) {
		List<String> path = new ArrayList<>();
		String at = start;
		while (!path.contains(at)) {
			path.add(at);
			String next = null;
			for (String dep : present.get(at).requiredPacks().keySet()) {
				if (left.contains(dep)) {
					next = dep;
					break;
				}
			}
			if (next == null) return String.join(", ", left);
			at = next;
		}
		List<String> cycle = new ArrayList<>(path.subList(path.indexOf(at), path.size()));
		cycle.add(at);
		return String.join(" → ", cycle);
	}
}
