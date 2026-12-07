package io.github.harrythecake.cakesound;

import io.github.harrythecake.cakesound.mixin.WeighedSoundEventsAccessor;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * Every track CakeSound knows: the music events of the enabled resource packs (by the music list) and the player's own
 * tracks. Built when first needed after a resource reload; a few hundred small reads (placeholder check).
 */
final class Catalog {
	/** A track: its id, its name (composer – title), its kind, whether it's a silent placeholder, whether it's an own track. */
	record Entry(String id, String title, Kind kind, boolean placeholder, boolean local) {
	}

	/** A sound file this small is a placeholder (the music pack's empty slots are under 1 KB). */
	private static final int PLACEHOLDER_BYTES = 1024;

	private final Map<String, Entry> byId = new LinkedHashMap<>();

	static Catalog build(Minecraft mc, Settings settings, LocalTracks local) {
		Catalog c = new Catalog();
		MusicList music = settings.musicList();
		List<Entry> entries = new ArrayList<>();
		for (ResourceLocation id : mc.getSoundManager().getAvailableSounds()) {
			if (!music.matches(id.toString())) {
				continue;
			}
			WeighedSoundEvents events = mc.getSoundManager().getSoundEvent(id);
			if (events == null) {
				continue;
			}
			List<Sound> sounds = new ArrayList<>();
			for (Weighted<Sound> w : ((WeighedSoundEventsAccessor) events).cakesound$list()) {
				if (w instanceof Sound s) {
					sounds.add(s);
				}
			}
			Kind kind = sounds.isEmpty() ? Kind.PLACE : settings.kindOf(sounds.get(0).getLocation().toString());
			boolean placeholder = !sounds.isEmpty() && sounds.stream().allMatch(s -> small(mc, s));
			Component subtitle = events.getSubtitle();
			String title = subtitle != null ? subtitle.getString().trim() : "";
			entries.add(new Entry(id.toString(), title.isEmpty() ? id.toString() : title, kind, placeholder, false));
		}
		for (String id : local.all().keySet()) {
			entries.add(new Entry(id, local.title(id), Kind.PLACE, false, true));
		}
		entries.sort(Comparator.comparing((Entry e) -> e.local()).thenComparing(e -> e.title().toLowerCase(java.util.Locale.ROOT)));
		for (Entry e : entries) {
			c.byId.put(e.id(), e);
		}
		CakeSoundMod.LOG.info("CakeSound: {} tracks ({} own)", c.byId.size(), local.all().size());
		return c;
	}

	private static boolean small(Minecraft mc, Sound s) {
		Optional<Resource> r = mc.getResourceManager().getResource(s.getPath());
		if (r.isEmpty()) {
			return true;
		}
		try (InputStream in = r.get().open()) {
			return in.readNBytes(PLACEHOLDER_BYTES).length < PLACEHOLDER_BYTES;
		} catch (Exception e) {
			return false;
		}
	}

	Entry get(String id) {
		return byId.get(id);
	}

	/** Every track, own tracks last; placeholders only when asked. */
	List<Entry> tracks(boolean withPlaceholders) {
		return byId.values().stream().filter(e -> withPlaceholders || !e.placeholder()).toList();
	}

	/** The music events (for replacements), placeholders included. */
	List<Entry> events() {
		return byId.values().stream().filter(e -> !e.local()).toList();
	}

	int size() {
		return byId.size();
	}
}
