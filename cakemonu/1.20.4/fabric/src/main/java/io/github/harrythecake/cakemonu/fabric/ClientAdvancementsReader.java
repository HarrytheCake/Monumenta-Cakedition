package io.github.harrythecake.cakemonu.fabric;

import io.github.harrythecake.cakemonu.fabric.mixin.ClientAdvancementsAccessor;
import io.github.harrythecake.cakemonu.quest.AdvancementInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientAdvancements;

/**
 * Reads what the client knows about advancements: the tree the server sent plus the player's progress. Read only;
 * nothing is sent. {@link #changed} is set by the mixin on {@code ClientAdvancements.update}.
 */
public final class ClientAdvancementsReader {
	private static volatile int revision;

	private ClientAdvancementsReader() {
	}

	/** Counts up on every advancement packet (the quest statuses compare it). */
	public static int revision() {
		return revision;
	}

	public static void changed() {
		revision++;
	}

	/** Every advancement the client knows, or an empty list outside a world. */
	public static List<AdvancementInfo> read(Minecraft mc) {
		List<AdvancementInfo> out = new ArrayList<>();
		if (mc.getConnection() == null) {
			return out;
		}
		ClientAdvancements adv = mc.getConnection().getAdvancements();
		Map<AdvancementHolder, AdvancementProgress> progress = ((ClientAdvancementsAccessor) adv).cakemonu$getProgress();
		Map<String, AdvancementHolder> all = new HashMap<>();
		for (AdvancementNode node : adv.getTree().nodes()) {
			all.put(node.holder().id().toString(), node.holder());
		}
		for (AdvancementHolder h : progress.keySet()) {
			all.putIfAbsent(h.id().toString(), h);
		}
		for (AdvancementHolder h : all.values()) {
			Advancement a = h.value();
			DisplayInfo d = a.display().orElse(null);
			AdvancementProgress p = progress.get(h);
			int doneCount = 0;
			int remaining = 0;
			if (p != null) {
				for (String ignored : p.getCompletedCriteria()) {
					doneCount++;
				}
				for (String ignored : p.getRemainingCriteria()) {
					remaining++;
				}
			}
			out.add(new AdvancementInfo(h.id().toString(), d == null ? "" : d.getTitle().getString(), d == null ? "" : d.getDescription().getString(),
					a.parent().map(Object::toString).orElse(null), p != null && p.isDone(), doneCount, doneCount + remaining,
					d != null && d.isHidden(), d == null ? "" : d.getType().getSerializedName()));
		}
		return out;
	}
}
