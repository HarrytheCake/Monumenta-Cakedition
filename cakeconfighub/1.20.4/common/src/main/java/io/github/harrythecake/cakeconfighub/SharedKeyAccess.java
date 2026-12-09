package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.KeySettings;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedText;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's key bindings for shared settings (ADR 0018, Q10): every {@link KeyMapping} in {@code options.keyMappings}
 * (vanilla and mods'), key = Minecraft's key name, modifiers through Amecs when it is installed (read and set by
 * reflection, so CakeConfighub doesn't depend on it), or the loader's own on Forge/NeoForge ({@link NativeModifiers}, one
 * per binding). Without either a binding has no modifiers here, so a profile value
 * with modifiers doesn't fit (the instance keeps its own). With Amecs installed but its API not found, no key binding
 * is shared at all (reading them without their modifiers would put G into the profile for what is Shift+G).
 */
public final class SharedKeyAccess implements KeySettings.KeyAccess {
	private static final String[] AMECS_IDS = {"amecs_key_modifiers", "amecsapi", "amecs"};
	private static final String[][] AMECS_APIS = {
			{"de.siphalor.amecs.key_modifiers.api.AmecsKeyModifiersApi", "getBoundModifiers"},
			{"de.siphalor.amecs.api.KeyBindingUtils", "getBoundModifiers"}};
	private static final String[] MODIFIERS = {"alt", "control", "shift"};
	private static boolean amecsLooked;
	private static Method amecsBound;
	private static boolean amecsBroken;
	private static NativeModifiers nativeModifiers;
	private final Minecraft mc;

	/**
	 * The loader's own modifier keys (Forge and NeoForge: one per binding, saved in options.txt as
	 * {@code key_x:key.keyboard.g:SHIFT}). Fabric has none (Amecs is read by reflection instead).
	 */
	public interface NativeModifiers {
		/** The binding's modifier ("alt", "control", "shift"), or an empty list. */
		List<String> get(KeyMapping k);

		/** Sets key and modifier together ({@code modifiers} has at most {@link #max()} entries). */
		void set(KeyMapping k, InputConstants.Key key, List<String> modifiers);

		int max();
	}

	/** Called by the Forge/NeoForge part at construction, before any sync reads key bindings. */
	public static void useNativeModifiers(NativeModifiers n) {
		nativeModifiers = n;
	}

	SharedKeyAccess(Minecraft mc) {
		this.mc = mc;
		lookForAmecs();
	}

	private static synchronized void lookForAmecs() {
		if (amecsLooked || nativeModifiers != null) {
			return;
		}
		amecsLooked = true;
		boolean installed = false;
		for (String id : AMECS_IDS) {
			installed |= Services.PLATFORM.isModLoaded(id);
		}
		if (!installed) {
			return;
		}
		for (String[] api : AMECS_APIS) {
			try {
				Method m = Class.forName(api[0]).getMethod(api[1], KeyMapping.class);
				for (String mod : MODIFIERS) {
					String cap = Character.toUpperCase(mod.charAt(0)) + mod.substring(1);
					m.getReturnType().getMethod("get" + cap);
					m.getReturnType().getMethod("set" + cap, boolean.class);
				}
				amecsBound = m;
				SharedSettings.log(SharedText.tr("cakeconfighub.log.amecs", api[0]));
				return;
			} catch (ReflectiveOperationException | LinkageError e) {
				// try the next API
			}
		}
		amecsBroken = true;
		SharedSettings.log(SharedText.tr("cakeconfighub.log.amecsMissing"));
	}

	@Override
	public List<Binding> bindings() {
		List<Binding> out = new ArrayList<>();
		if (amecsBroken) {
			return out;
		}
		for (KeyMapping k : mc.options.keyMappings) {
			List<String> mods = modifiers(k);
			if (mods == null) {
				continue;
			}
			out.add(new Binding(k.getName(), k.saveString(), mods, k.getCategory()));
		}
		return out;
	}

	/** The binding's modifiers (alt, control, shift), empty without Amecs; null when Amecs couldn't be read. */
	private static List<String> modifiers(KeyMapping k) {
		if (nativeModifiers != null) {
			return new ArrayList<>(nativeModifiers.get(k));
		}
		List<String> out = new ArrayList<>();
		if (amecsBound == null) {
			return out;
		}
		try {
			Object combo = amecsBound.invoke(null, k);
			for (String mod : MODIFIERS) {
				String cap = Character.toUpperCase(mod.charAt(0)) + mod.substring(1);
				if (combo != null && (Boolean) amecsBound.getReturnType().getMethod("get" + cap).invoke(combo)) {
					out.add(mod);
				}
			}
			return out;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	@Override
	public int maxModifiers() {
		return nativeModifiers != null ? nativeModifiers.max() : amecsBound == null ? 0 : 3;
	}

	@Override
	public String set(String name, String key, List<String> modifiers) {
		KeyMapping mapping = null;
		for (KeyMapping k : mc.options.keyMappings) {
			if (k.getName().equals(name)) {
				mapping = k;
				break;
			}
		}
		if (mapping == null) {
			return SharedText.tr("cakeconfighub.log.fit.noBindingNamed", name);
		}
		InputConstants.Key k;
		try {
			k = InputConstants.getKey(key);
		} catch (IllegalArgumentException e) {
			return SharedText.tr("cakeconfighub.log.fit.noKey", key);
		}
		if (nativeModifiers != null) {
			nativeModifiers.set(mapping, k, modifiers);
			return null;
		}
		if (amecsBound != null) {
			try {
				Object combo = amecsBound.invoke(null, mapping);
				for (String mod : MODIFIERS) {
					String cap = Character.toUpperCase(mod.charAt(0)) + mod.substring(1);
					amecsBound.getReturnType().getMethod("set" + cap, boolean.class).invoke(combo, modifiers.contains(mod));
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				return SharedText.tr("cakeconfighub.log.fit.amecsRefused", e);
			}
		} else if (!modifiers.isEmpty()) {
			return SharedText.tr("cakeconfighub.log.fit.cantModify");
		}
		mapping.setKey(k);
		return null;
	}

	@Override
	public void save() {
		KeyMapping.resetMapping();
		mc.options.save();  // Amecs saves its modifiers with options.txt
	}
}
