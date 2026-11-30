package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.effects.CustomEffects;
import io.github.harrythecake.cakeui.effects.EffectEntry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

/**
 * The status effects the {@code effects} element shows: all the player's vanilla effects (as the inventory
 * lists them, also those the server hid from vanilla's HUD) and Monumenta's custom effects from the Unofficial Monumenta Mod ({@link UmmEffects}). Built at
 * most once per game tick (render thread). While the HUD editor is open and nothing is active, a few made-up
 * effects stand in so the element can be seen and placed.
 */
public final class EffectSources {
	/** How long after an effects element showed custom effects UMM's own overlay stays off. */
	private static final long CUSTOM_SHOWN_NS = 250_000_000L;
	private static final Map<String, MobEffect> BY_ID = new HashMap<>();

	private static List<EffectEntry> cached = List.of();
	/** This tick's effects before the player's hide list (for {@code /cakeui effects}). */
	private static List<EffectEntry> unfiltered = List.of();
	private static long cachedTick = Long.MIN_VALUE;
	@Nullable
	private static Object cachedLevel;
	private static long customShownAt = Long.MIN_VALUE;
	@Nullable
	private static List<EffectEntry> sample;

	private EffectSources() {
	}

	/** Vanilla's effect by id ("minecraft:speed"), for icons; null when there is none. */
	@Nullable
	public static MobEffect effect(@Nullable String id) {
		if (id == null) {
			return null;
		}
		return BY_ID.computeIfAbsent(id, k -> {
			ResourceLocation rl = ResourceLocation.tryParse(k);
			return rl == null ? null : BuiltInRegistries.MOB_EFFECT.get(rl);
		});
	}

	static boolean exists(String id) {
		return effect(id) != null;
	}

	/** Every effect to show now, in list order ({@link CustomEffects#order}). */
	public static List<EffectEntry> current() {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		List<EffectEntry> now;
		if (player == null || mc.level == null) {
			now = List.of();
			unfiltered = List.of();
			EffectSettings.clearFakes(); // made-up effects end with the world
		} else {
			long tick = mc.level.getGameTime();
			if (tick != cachedTick || mc.level != cachedLevel) {
				cachedTick = tick;
				cachedLevel = mc.level;
				cached = build(player);
			}
			now = cached;
		}
		return now.isEmpty() && HudEditor.editing() ? sample() : now;
	}

	private static List<EffectEntry> build(Player player) {
		List<EffectEntry> all = new ArrayList<>();
		// vanilla's own order (its HUD draws them in this order, from the right)
		for (MobEffectInstance i : player.getActiveEffects().stream().sorted(java.util.Comparator.reverseOrder()).toList()) {
			// every effect, like the inventory lists them: vanilla's HUD leaves out the ones a server sends with the
			// icon hidden, and Monumenta sends its vanilla effects that way, so that rule would show none of them
			all.add(vanilla(i));
		}
		UmmEffects umm = UmmEffects.get();
		if (umm != null) {
			all.addAll(umm.read());
		}
		all.addAll(EffectSettings.fakes()); // /cakeui effects fake …
		unfiltered = CustomEffects.order(all);
		return io.github.harrythecake.cakeui.effects.EffectFilter.without(unfiltered, EffectSettings.hidden());
	}

	/** The hide list or the made-up effects changed: build the list again on the next call. */
	static void invalidate() {
		cachedTick = Long.MIN_VALUE;
	}

	/** Every effect this tick, the hidden ones too (refreshes the list first). */
	public static List<EffectEntry> unfiltered() {
		current();
		return unfiltered;
	}

	/** A vanilla effect as an entry (for made-up ones): its translated name with the level, its icon. */
	@Nullable
	static EffectEntry vanillaEntry(String id, int amplifier, long millis) {
		MobEffect e = effect(id);
		if (e == null) {
			return null;
		}
		String name = name(e, amplifier);
		return new EffectEntry(name, id, CustomEffects.badge(name), e.isBeneficial(), false, "", millis, false);
	}

	private static EffectEntry vanilla(MobEffectInstance i) {
		MobEffect e = i.getEffect();
		ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(e);
		String name = name(e, i.getAmplifier());
		return new EffectEntry(name, id == null ? null : id.toString(), CustomEffects.badge(name), e.isBeneficial(), false, "",
				i.isInfiniteDuration() ? -1 : i.getDuration() * 50L, i.isAmbient());
	}

	/** Vanilla's way of naming an effect: "Speed II" (levels 2 to 10 as Roman numerals). */
	private static String name(MobEffect e, int amplifier) {
		Component n = e.getDisplayName();
		if (amplifier >= 1 && amplifier <= 9) {
			return n.getString() + " " + Component.translatable("enchantment.level." + (amplifier + 1)).getString();
		}
		return amplifier > 9 ? n.getString() + " " + (amplifier + 1) : n.getString();
	}

	/** An effects element showing custom effects was drawn (UMM's own overlay stays off meanwhile). */
	public static void customShown() {
		customShownAt = System.nanoTime();
	}

	private static boolean customShownRecently() {
		return customShownAt != Long.MIN_VALUE && System.nanoTime() - customShownAt < CUSTOM_SHOWN_NS;
	}

	/** Start of the HUD frame (from HudPart). */
	static void beginHud() {
		if (customShownRecently()) {
			UmmEffects umm = UmmEffects.get();
			if (umm != null) {
				umm.beginFrame(true);
			}
		}
	}

	/** End of the HUD frame (from HudPart). */
	static void endHud() {
		UmmEffects umm = UmmEffects.get();
		if (umm != null) {
			umm.endFrame();
		}
	}

	/** Stand-ins for the HUD editor (made-up values; names from vanilla's language files and plain words). */
	private static List<EffectEntry> sample() {
		if (sample == null) {
			MobEffect speed = effect("minecraft:speed");
			MobEffect weakness = effect("minecraft:weakness");
			List<EffectEntry> s = new ArrayList<>();
			if (speed != null) {
				s.add(new EffectEntry(name(speed, 1), "minecraft:speed", "Sp", true, false, "", 90_000, false));
			}
			s.add(new EffectEntry("Damage Dealt", "minecraft:strength", "DD", true, true, "+10%", 120_000, false));
			s.add(new EffectEntry("Stasis", null, "St", true, true, "", -1, false));
			if (weakness != null) {
				s.add(new EffectEntry(name(weakness, 0), "minecraft:weakness", "We", false, false, "", 45_000, false));
			}
			s.add(new EffectEntry("Vulnerability", null, "Vu", false, true, "-5%", 8_000, false));
			sample = CustomEffects.order(s);
		}
		return sample;
	}
}
