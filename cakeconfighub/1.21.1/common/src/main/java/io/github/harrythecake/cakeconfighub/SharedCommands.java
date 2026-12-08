package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/** {@code /cakeconfighub sync} (Pull now) and {@code /cakeconfighub status} (ADR 0018, Q14); client-side only. */
final class SharedCommands {
	private SharedCommands() {
	}

	static Component sync() {
		if (!SharedSettings.enabled()) {
			return Component.translatable("cakeconfighub.shared.off").withStyle(ChatFormatting.GRAY);
		}
		SyncEngine.Result r = SharedSettingsClient.pullNow(Minecraft.getInstance());
		MutableComponent c = Component.translatable("cakeconfighub.shared.pulled", io.github.harrythecake.cakeconfighub.shared.SafeText.display(r.profile), io.github.harrythecake.cakeconfighub.shared.SafeText.display(r.summary()));
		if (r.restartNeeded) {
			c.append(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"));
		}
		return c.withStyle(r.problems.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	/** The title, then the status lines (the sync log's words, English like the log). */
	static List<Component> status() {
		List<Component> out = new ArrayList<>();
		out.add(Component.translatable("cakeconfighub.shared.status.title").withStyle(ChatFormatting.GOLD));
		for (String l : SharedSettings.status()) {
			out.add(Component.literal(io.github.harrythecake.cakeconfighub.shared.SafeText.display(l)).withStyle(ChatFormatting.GRAY));
		}
		return out;
	}
}
