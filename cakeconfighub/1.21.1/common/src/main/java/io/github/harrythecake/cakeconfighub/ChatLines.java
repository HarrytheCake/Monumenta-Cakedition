package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * Core {@link ChatReply} lines as chat components (this version's click/hover API): translated text, untrusted names
 * as literals (already stripped of formatting codes by {@link ChatReply.Name}), underlined buttons with hover text.
 */
public final class ChatLines {
	private ChatLines() {
	}

	public static MutableComponent render(ChatReply.Line line) {
		MutableComponent c = Component.empty();
		boolean first = true;
		for (ChatReply.Part p : line.parts()) {
			if (!first) {
				c.append(" ");
			}
			c.append(part(p));
			first = false;
		}
		return c;
	}

	static MutableComponent part(ChatReply.Part p) {
		if (p instanceof ChatReply.Text t) {
			Object[] args = t.args().stream().map(ChatLines::part).toArray();
			return color(Component.translatable(t.key(), args), t.color());
		}
		if (p instanceof ChatReply.Name n) {
			return color(Component.literal(n.text()), n.color());
		}
		ChatReply.Button b = (ChatReply.Button) p;
		ClickEvent click = new ClickEvent(switch (b.click()) {
			case RUN -> ClickEvent.Action.RUN_COMMAND;
			case SUGGEST -> ClickEvent.Action.SUGGEST_COMMAND;
			case COPY -> ClickEvent.Action.COPY_TO_CLIPBOARD;
		}, b.command());
		HoverEvent hover = b.hover() == null ? null : new HoverEvent(HoverEvent.Action.SHOW_TEXT, part(b.hover()));
		return part(b.label()).withStyle(style -> style.withUnderlined(true).withClickEvent(click).withHoverEvent(hover));
	}

	private static MutableComponent color(MutableComponent c, ChatReply.Color color) {
		return color == null ? c : c.withStyle(ChatFormatting.valueOf(color.name()));
	}
}
