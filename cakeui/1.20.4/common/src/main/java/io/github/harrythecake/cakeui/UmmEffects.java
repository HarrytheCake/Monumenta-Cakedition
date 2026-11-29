package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.effects.CustomEffects;
import io.github.harrythecake.cakeui.effects.EffectEntry;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Monumenta's custom effects (the ones {@code /effectlist} prints) from the Unofficial Monumenta Mod, which
 * receives them from Monumenta's client channel (or reads them from the tab list) and keeps the list up to
 * date every tick, also while its own effect overlay is switched off. UMM is GPL-3.0: none of its code is
 * here; CakeUI only reads its public names by reflection (no dependency, nothing happens without UMM):
 * {@code UnofficialMonumentaModClient.effectOverlay} ({@code getCumulativeEffects()}, or its {@code effects}
 * list when UMM's "compress" option is off) and each {@code Effect}'s {@code name}, {@code effectTime} (ms),
 * {@code effectPower}, {@code isPercentage}, {@code isPositive()}, {@code isInfiniteDuration()}.
 *
 * <p>While CakeUI shows these effects itself, UMM's own effect overlay would show them a second time: for the
 * length of each HUD frame CakeUI sets UMM's {@code options.effect_enabled} to false and puts the player's
 * value back at the end of the frame (in memory only: UMM's config file is never written by this). If UMM's
 * names ever change, it logs once and shows no custom effects.
 */
final class UmmEffects {
	private static final String UMM = "ch.njol.unofficialmonumentamod.";
	@Nullable
	private static UmmEffects instance;
	private static boolean looked;

	private final Field overlayField;
	private final Field optionsField;
	private final Field enabled;
	private final Field compress;
	private final Method cumulative;
	private final Field effects;
	private final Field name;
	private final Field time;
	private final Field power;
	private final Field percent;
	private final Method positive;
	private final Method infinite;
	private boolean broken;
	/** UMM's own effect_enabled while CakeUI switched it off for this frame; null = not switched. */
	@Nullable
	private Boolean saved;
	private List<EffectEntry> last = List.of();

	private UmmEffects(ClassLoader loader) throws ReflectiveOperationException {
		Class<?> client = Class.forName(UMM + "UnofficialMonumentaModClient", false, loader);
		overlayField = client.getField("effectOverlay");
		optionsField = client.getField("options");
		Class<?> opts = Class.forName(UMM + "options.Options", false, loader);
		enabled = opts.getField("effect_enabled");
		compress = opts.getField("effect_compress");
		Class<?> overlay = Class.forName(UMM + "features.effects.EffectOverlay", false, loader);
		cumulative = overlay.getMethod("getCumulativeEffects");
		effects = overlay.getDeclaredField("effects");
		effects.setAccessible(true);
		Class<?> effect = Class.forName(UMM + "features.effects.Effect", false, loader);
		name = effect.getField("name");
		time = effect.getField("effectTime");
		power = effect.getField("effectPower");
		percent = effect.getField("isPercentage");
		positive = effect.getMethod("isPositive");
		infinite = effect.getMethod("isInfiniteDuration");
	}

	@Nullable
	static UmmEffects get() {
		if (!looked) {
			looked = true;
			ClassLoader loader = UmmEffects.class.getClassLoader();
			try {
				Class.forName(UMM + "UnofficialMonumentaModClient", false, loader);
			} catch (ClassNotFoundException | LinkageError e) {
				return null; // no UMM
			}
			try {
				instance = new UmmEffects(loader);
				CakeUI.LOGGER.info("CakeUI: Unofficial Monumenta Mod found, the effects element shows Monumenta's custom effects");
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				CakeUI.LOGGER.warn("CakeUI: this Unofficial Monumenta Mod version doesn't have the effect names CakeUI reads; no custom effects ({})", e.toString());
			}
		}
		return instance;
	}

	/** UMM's custom effects now (render thread); the last good read when UMM was changing its list just then. */
	List<EffectEntry> read() {
		if (broken) {
			return List.of();
		}
		try {
			Object overlay = overlayField.get(null);
			Object options = optionsField.get(null);
			if (overlay == null) {
				return List.of();
			}
			boolean merged = options == null || compress.getBoolean(options);
			List<?> raw = merged ? (List<?>) cumulative.invoke(overlay) : new ArrayList<>((List<?>) effects.get(overlay));
			List<EffectEntry> out = new ArrayList<>(raw.size());
			for (Object e : raw) {
				String n = (String) name.get(e);
				if (n == null || n.isBlank()) {
					continue;
				}
				double p = power.getFloat(e);
				boolean pos = (Boolean) positive.invoke(e);
				boolean good = CustomEffects.good(pos, p);
				long millis = (Boolean) infinite.invoke(e) ? -1 : Math.max(0, time.getInt(e));
				out.add(new EffectEntry(n, CustomEffects.iconFor(n, good, EffectSources::exists), CustomEffects.badge(n), good, true,
						CustomEffects.power(p, percent.getBoolean(e), pos), millis, false));
			}
			last = out;
			return out;
		} catch (java.util.ConcurrentModificationException e) {
			return last; // UMM changed its list from the network thread while we copied it: next frame
		} catch (ReflectiveOperationException | RuntimeException e) {
			Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : e;
			if (cause instanceof java.util.ConcurrentModificationException) {
				return last;
			}
			broken = true;
			CakeUI.LOGGER.warn("CakeUI: reading the Unofficial Monumenta Mod's effects failed; no custom effects from now on ({})", cause.toString());
			return List.of();
		}
	}

	/** Start of a HUD frame: UMM's effect overlay off for this frame when CakeUI shows the custom effects itself. */
	void beginFrame(boolean cakeShows) {
		if (broken || !cakeShows || saved != null) {
			return;
		}
		try {
			Object options = optionsField.get(null);
			if (options != null && enabled.getBoolean(options)) {
				saved = Boolean.TRUE;
				enabled.setBoolean(options, false);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
		}
	}

	/** End of a HUD frame: UMM's own setting back. */
	void endFrame() {
		if (saved == null) {
			return;
		}
		try {
			Object options = optionsField.get(null);
			if (options != null) {
				enabled.setBoolean(options, saved);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
		}
		saved = null;
	}
}
