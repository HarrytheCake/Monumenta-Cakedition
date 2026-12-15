package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.SharedChat;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** {@code /cakeconfighub sync} (Pull now) and {@code /cakeconfighub status} (ADR 0018, Q14); client-side only. */
final class SharedCommands {
	private SharedCommands() {
	}

	/** Pull now, or "off in this instance"; the answer has [Open page] and [Status] (core {@link SharedChat}). */
	static ChatReply.Line sync() {
		if (!SharedSettings.enabled()) {
			return SharedChat.syncOff();
		}
		return SharedChat.pulled(SharedSettingsClient.pullNow(Minecraft.getInstance()));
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
