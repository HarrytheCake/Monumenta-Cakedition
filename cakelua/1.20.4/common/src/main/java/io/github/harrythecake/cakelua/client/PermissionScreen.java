package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.Permission;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Shown once when the player turns on a script pack that asks for permissions (Q15): what it asks for (⚠ on
 * {@code send}) and what the sandbox promises. "Allow and turn on" saves the allowed permissions with the choice; an
 * update asking for more brings this screen back.
 */
public final class PermissionScreen extends Screen {
	private static final int WIDTH = 340;
	private final PackListScreen parent;
	private final String id;
	private final List<FormattedCharSequence> lines = new ArrayList<>();

	PermissionScreen(PackListScreen parent, PackManager.Entry entry) {
		super(Component.translatable("cakelua.permissions.title", entry.name(CakeLuaClient.language())));
		this.parent = parent;
		this.id = entry.id();
		List<Component> text = new ArrayList<>();
		text.add(Component.translatable("cakelua.permissions.intro"));
		for (Permission p : Permission.values()) {
			if (!entry.manifest().has(p)) continue;
			text.add(Component.literal(p.warn ? "⚠ " : "• ").withStyle(p.warn ? ChatFormatting.GOLD : ChatFormatting.GRAY)
					.append(Component.translatable(p.langKey()).withStyle(p.warn ? ChatFormatting.GOLD : ChatFormatting.WHITE)));
		}
		text.add(Component.empty());
		text.add(Component.translatable("cakelua.permissions.sandbox").withStyle(ChatFormatting.GRAY));
		this.text = text;
	}

	private final List<Component> text;

	@Override
	protected void init() {
		lines.clear();
		for (Component c : text) {
			List<FormattedCharSequence> split = font.split(c, WIDTH);
			if (split.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
			else lines.addAll(split);
		}
		int y = Math.min(height - 30, 60 + lines.size() * 11 + 12);
		addRenderableWidget(Button.builder(Component.translatable("cakelua.permissions.allow").withStyle(ChatFormatting.GREEN), b -> allow())
				.bounds(width / 2 - 154, y, 150, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(width / 2 + 4, y, 150, 20).build());
	}

	/** Allow every permission shown and turn the pack on (also used by the self-test). */
	public void allow() {
		PackManager m = CakeLuaClient.manager();
		if (m != null) m.setOn(id, true);
		minecraft.setScreen(parent);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		g.drawCenteredString(font, title, width / 2, 30, 0xFFFFFF);
		int y = 56;
		for (FormattedCharSequence line : lines) {
			g.drawString(font, line, width / 2 - WIDTH / 2, y, 0xFFFFFF);
			y += 11;
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
