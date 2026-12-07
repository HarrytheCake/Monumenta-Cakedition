package io.github.harrythecake.cakelua.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.packs.KeyDef;
import io.github.harrythecake.cakelua.packs.Manifest;
import io.github.harrythecake.cakelua.packs.PackDiscovery;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.KeyMapping;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Script packs' keys (M2 question 3): read from the manifests of the packs found when the game starts, registered in
 * vanilla's Controls screen (category = the pack's name, names from the pack's lang {@code key.<id>} or the manifest)
 * and polled every tick: each click becomes a {@code key} press for its pack. A pack added later gets its keys after a
 * restart.
 * <p>
 * Names: a key mapping is called {@code cakelua.key.<pack>.<id>} and its category {@code cakelua.category.<pack>}, so
 * options.txt stays stable; {@link #translate} gives the Controls screen readable names for those keys.
 */
public final class PackKeys {
	private record PackKey(String pack, String id, KeyMapping mapping) {
	}

	private static final List<PackKey> KEYS = new ArrayList<>();
	private static final Map<String, Manifest> MANIFESTS = new LinkedHashMap<>();
	private static final Map<String, String> PACK_NAMES = new HashMap<>();

	private PackKeys() {
	}

	/**
	 * At client init, before options load: register a key mapping for every key every pack found declares.
	 *
	 * @param register The loader's key registration (Fabric's KeyBindingHelper).
	 */
	public static void registerAll(List<PackDiscovery.Candidate> found, Consumer<KeyMapping> register) {
		for (PackDiscovery.Candidate c : found) {
			if (!c.usable()) continue;
			Manifest m = c.manifest();
			if (m.keys().isEmpty() || MANIFESTS.containsKey(m.id())) continue;
			MANIFESTS.put(m.id(), m);
			PACK_NAMES.put(m.id(), m.name());
			for (KeyDef k : m.keys()) {
				int code = InputConstants.UNKNOWN.getValue();
				if (k.defaultKey() != null) {
					try {
						code = InputConstants.getKey("key.keyboard." + k.defaultKey()).getValue();
					} catch (IllegalArgumentException e) {
						// unknown key name: unbound
					}
				}
				KeyMapping mapping = new KeyMapping("cakelua.key." + m.id() + "." + k.id(), InputConstants.Type.KEYSYM, code, "cakelua.category." + m.id());
				register.accept(mapping);
				KEYS.add(new PackKey(m.id(), k.id(), mapping));
			}
		}
	}

	/** Every tick: clicks become presses (the pack's key handlers run at once and may send once per click). */
	public static void tick(@Nullable PackManager manager) {
		for (PackKey k : KEYS) {
			while (k.mapping().consumeClick()) {
				if (manager != null) manager.press(k.pack(), GameEvent.KEY, k.id());
			}
		}
	}

	public static boolean isDown(String pack, String key) {
		for (PackKey k : KEYS) {
			if (k.pack().equals(pack) && k.id().equals(key)) return k.mapping().isDown();
		}
		return false;
	}

	/**
	 * A readable name for our key and category translation keys (the language mixin asks), or null for any other key.
	 */
	public static @Nullable String translate(String key, String language) {
		if (key.startsWith("cakelua.category.")) {
			String pack = key.substring("cakelua.category.".length());
			String name = PACK_NAMES.get(pack);
			if (name == null) return null;
			PackManager m = CakeLuaClient.manager();
			PackManager.Entry e = m == null ? null : m.entry(pack);
			return "CakeLua: " + (e != null ? e.name(language) : name);
		}
		if (key.startsWith("cakelua.key.")) {
			for (PackKey k : KEYS) {
				if (!key.equals(k.mapping().getName())) continue;
				Manifest m = MANIFESTS.get(k.pack());
				PackManager man = CakeLuaClient.manager();
				PackManager.Entry e = man == null ? null : man.entry(k.pack());
				String own = e != null && e.lang() != null ? e.lang().get(language, "key." + k.id()) : null;
				if (own != null) return own;
				KeyDef def = m == null ? null : m.key(k.id());
				return def == null ? k.id() : def.name();
			}
		}
		return null;
	}
}
