package io.github.harrythecake.cakechat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** {@code /cakechat help} as chat lines: the title, then each {@link CommandHelp#LINES} and {@link CommandHelp#EDIT_LINES} entry (usage, then what it does). */
public final class HelpLines {
	private HelpLines() {
	}

	public static List<Component> get() {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(CommandHelp.TITLE).withStyle(ChatFormatting.GOLD));
		List<CommandHelp.Line> all = new ArrayList<>(CommandHelp.LINES);
		all.addAll(CommandHelp.EDIT_LINES);
		for (CommandHelp.Line l : all) {
			lines.add(Component.literal(l.usage()).withStyle(ChatFormatting.YELLOW)
					.append(Component.literal(" – ").withStyle(ChatFormatting.GRAY))
					.append(Component.translatable(l.key())));
		}
		return lines;
	}
}
