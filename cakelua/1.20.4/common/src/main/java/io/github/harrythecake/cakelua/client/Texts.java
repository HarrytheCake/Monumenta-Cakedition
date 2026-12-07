package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.TextData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Script text ({@link TextData}) ↔ Minecraft components. Scripts' text never gets click events (M2 question 8). */
public final class Texts {
	private Texts() {
	}

	public static MutableComponent component(TextData t) {
		MutableComponent c = Component.literal(t.text());
		Style s = Style.EMPTY;
		if (t.color() != null) s = s.withColor(TextColor.fromRgb(t.color()));
		if (t.bold()) s = s.withBold(true);
		if (t.italic()) s = s.withItalic(true);
		if (t.underline()) s = s.withUnderlined(true);
		if (t.strike()) s = s.withStrikethrough(true);
		if (t.obfuscated()) s = s.withObfuscated(true);
		if (t.hover() != null) s = s.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, component(t.hover())));
		c.setStyle(s);
		for (TextData e : t.extra()) c.append(component(e));
		return c;
	}

	public static @Nullable MutableComponent component(@Nullable TextData t, @Nullable MutableComponent fallback) {
		return t == null ? fallback : component(t);
	}

	/** A component from the game (chat, titles) as script text: its styled pieces in order, capped. */
	public static TextData data(Component c) {
		List<TextData> parts = new ArrayList<>();
		int[] chars = {0};
		c.visit((style, text) -> {
			if (parts.size() >= TextData.MAX_NODES - 1 || chars[0] >= TextData.MAX_CHARS) return Optional.of(Boolean.TRUE);
			String piece = text.length() + chars[0] > TextData.MAX_CHARS ? text.substring(0, TextData.MAX_CHARS - chars[0]) : text;
			chars[0] += piece.length();
			if (!piece.isEmpty()) {
				TextColor col = style.getColor();
				parts.add(new TextData(piece, col == null ? null : col.getValue(), style.isBold(), style.isItalic(),
						style.isUnderlined(), style.isStrikethrough(), style.isObfuscated(), null, List.of()));
			}
			return Optional.empty();
		}, Style.EMPTY);
		if (parts.size() == 1) return parts.get(0);
		return new TextData("", null, false, false, false, false, false, null, List.copyOf(parts));
	}
}
