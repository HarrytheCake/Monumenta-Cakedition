package io.github.harrythecake.cakecloud.mc;

import io.github.harrythecake.cakecloud.CommandHelp;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** {@code /cakecloud help} as chat lines: the title, then each {@link CommandHelp#LINES} entry (usage, then what it does). */
public final class HelpLines {
	private HelpLines() {
	}

	public static List<Component> get() {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(CommandHelp.TITLE).withStyle(ChatFormatting.GOLD));
		for (CommandHelp.Line l : CommandHelp.LINES) {
			lines.add(Component.literal(l.usage()).withStyle(ChatFormatting.YELLOW)
					.append(Component.literal(" – ").withStyle(ChatFormatting.GRAY))
					.append(Component.translatable(l.key())));
		}
		return lines;
	}
}
