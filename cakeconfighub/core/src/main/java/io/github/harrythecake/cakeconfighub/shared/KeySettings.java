package io.github.harrythecake.cakeconfighub.shared;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Key bindings as shared settings (Q10): id {@code minecraft:<binding name>} for every binding the game has (vanilla
 * and mods'), value = key + modifiers. A binding only some instances have stays in the profile for those. An instance
 * that can't express a value's modifiers keeps its own binding (never G alone for what was Shift+G). Bindings renamed
 * between versions meet through the maps' {@code keyAliases}.
 */
public final class KeySettings implements LocalSettings {
	public static final String NAMESPACE = "minecraft";

	/** The game's key bindings, from the loader-specific part. */
	public interface KeyAccess {
		/** One binding: its name ("key.jump"), Minecraft's key name and its modifiers. */
		record Binding(String name, String key, List<String> modifiers) {
		}

		List<Binding> bindings();

		/** How many modifiers a binding can have here: 0 (Fabric without Amecs), 1 (Forge/NeoForge), 3 (Amecs). */
		int maxModifiers();

		/** Sets a binding (not saved yet); null when done, else why not (an unknown key name). */
		String set(String name, String key, List<String> modifiers);

		/** Rebuilds the key lookup and saves the bindings (options.txt and the modifiers' file). */
		void save();
	}

	private final KeyAccess access;
	/** binding name here → name in the profile. */
	private final Map<String, String> aliases;
	private final Instant changedAt;
	private final Map<String, String> names = new LinkedHashMap<>();
	private boolean dirty;

	/** {@code changedAt}: when the bindings last changed here at the latest (options.txt's time before this start). */
	public KeySettings(KeyAccess access, Map<String, String> aliases, Instant changedAt) {
		this.access = access;
		this.aliases = aliases;
		this.changedAt = changedAt;
	}

	public String idOf(String bindingName) {
		return NAMESPACE + ":" + aliases.getOrDefault(bindingName, bindingName);
	}

	@Override
	public List<Local> list() {
		List<Local> out = new ArrayList<>();
		names.clear();
		for (KeyAccess.Binding b : access.bindings()) {
			String id = idOf(b.name());
			if (names.containsKey(id)) {
				continue;  // two bindings on one id (an alias onto a name that exists too): the first is used
			}
			names.put(id, b.name());
			Value v;
			try {
				v = Value.key(b.key(), b.modifiers() == null ? List.of() : b.modifiers());
			} catch (IllegalArgumentException e) {
				v = null;
			}
			out.add(new Local(id, Group.KEYS, v, changedAt, false, b.name()));
		}
		return out;
	}

	@Override
	public String apply(String id, Value value) {
		if (names.isEmpty()) {
			list();
		}
		String name = names.get(id);
		if (name == null) {
			return "this instance has no such key binding";
		}
		if (value.type() != Value.Type.KEY) {
			return "it is " + value.type().id() + ", here it is a key";
		}
		Value.Key k = value.asKey();
		if (k.modifiers().size() > access.maxModifiers()) {
			return value.display() + " needs " + (access.maxModifiers() == 0
					? "modifier keys, which this instance can't set (no Amecs); kept its own"
					: "more modifier keys than this instance allows (" + access.maxModifiers() + "); kept its own");
		}
		String why = access.set(name, k.key(), k.modifiers());
		if (why == null) {
			dirty = true;
		}
		return why;
	}

	@Override
	public Finish finish() {
		if (dirty) {
			access.save();
			dirty = false;
		}
		return Finish.OK;
	}
}
