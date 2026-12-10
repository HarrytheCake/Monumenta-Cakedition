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
		/**
		 * One binding: its name ("key.jump"), Minecraft's key name, its modifiers and its category
		 * ("key.categories.movement"; null = not known, for the settings tree only).
		 */
		record Binding(String name, String key, List<String> modifiers, String category) {
			public Binding(String name, String key, List<String> modifiers) {
				this(name, key, modifiers, null);
			}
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
	/** id → the binding's category (for the settings tree). */
	private final Map<String, String> categories = new LinkedHashMap<>();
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
		categories.clear();
		for (KeyAccess.Binding b : access.bindings()) {
			String id = idOf(b.name());
			if (names.containsKey(id)) {
				continue;  // two bindings on one id (an alias onto a name that exists too): the first is used
			}
			names.put(id, b.name());
			if (b.category() != null) {
				categories.put(id, b.category());
			}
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

	/** Minecraft → Key bindings → the binding's category (when the loader part gave one). */
	@Override
	public List<String> folders(String id) {
		if (names.isEmpty()) {
			list();
		}
		return SettingTree.keyFolders(categories.get(id));
	}

	@Override
	public String apply(String id, Value value) {
		if (names.isEmpty()) {
			list();
		}
		String name = names.get(id);
		if (name == null) {
			return SharedText.tr("cakeconfighub.log.fit.noBinding");
		}
		if (value.type() == Value.Type.KEYS) {
			// several keys held together (a mod's own hotkey): a key binding holds one key + modifiers
			return SharedText.tr("cakeconfighub.log.fit.keyList", value.display());
		}
		if (value.type() != Value.Type.KEY) {
			return SharedText.tr("cakeconfighub.log.fit.key", value.type().id());
		}
		Value.Key k = value.asKey();
		if (k.modifiers().size() > access.maxModifiers()) {
			return access.maxModifiers() == 0 ? SharedText.tr("cakeconfighub.log.fit.noModifiers", value.display())
					: SharedText.tr("cakeconfighub.log.fit.tooManyModifiers", value.display(), access.maxModifiers());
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
