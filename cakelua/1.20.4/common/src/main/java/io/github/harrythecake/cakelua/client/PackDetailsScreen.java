package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.packs.Manifest;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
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
 * A script pack's errors and log behind ☰ (Q33): why it stopped or can't run, its last failures (newest first, with
 * the Lua stack), notes for its author from the manifest, and its last printed lines. Everything is in
 * {@code logs/cakelua.log} too.
 */
public final class PackDetailsScreen extends Screen {
	private static final int TOP = 32;
	private static final int LINE = 10;

	private final Screen parent;
	private final String id;
	private final List<FormattedCharSequence> lines = new ArrayList<>();
	private int scroll;

	PackDetailsScreen(Screen parent, PackManager.Entry entry) {
		super(Component.translatable("cakelua.details.title", entry.name(CakeLuaClient.language())));
		this.parent = parent;
		this.id = entry.id();
	}

	private int textWidth() {
		return Math.min(460, width - 40);
	}

	private int visibleLines() {
		return Math.max(1, (height - TOP - 36) / LINE);
	}

	@Override
	protected void init() {
		lines.clear();
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(id);
		List<Component> text = new ArrayList<>();
		if (e == null) {
			text.add(Component.translatable("cakelua.details.none"));
		} else {
			text.add(CakeLuaClient.state(e.state()));
			if (e.reason() != null) text.add(CakeLuaClient.reason(e.reason()).copy().withStyle(ChatFormatting.YELLOW));
			ScriptPack p = e.pack();
			if (p != null && p.stopReason() != null) {
				Failure f = p.stopReason();
				text.add(Component.translatable("cakelua.details.stopped", CakeLuaClient.kind(f.kind())).withStyle(ChatFormatting.RED)
						.append(Component.literal(" " + f.where() + ": " + f.message()).withStyle(ChatFormatting.RED)));
			}
			text.add(Component.empty());
			List<Failure> failures = p == null ? List.of() : new ArrayList<>(p.failures());
			if (failures.isEmpty()) {
				text.add(Component.translatable("cakelua.details.none").withStyle(ChatFormatting.GRAY));
			}
			for (int i = failures.size() - 1; i >= 0; i--) {
				Failure f = failures.get(i);
				text.add(Component.literal("• ").withStyle(ChatFormatting.GRAY).append(CakeLuaClient.kind(f.kind()).copy().withStyle(ChatFormatting.GOLD))
						.append(Component.literal(" " + f.where() + ": ").withStyle(ChatFormatting.GRAY))
						.append(Component.literal(f.message()).withStyle(ChatFormatting.WHITE)));
				for (String s : f.stack().split("\n")) {
					if (!s.isBlank()) text.add(Component.literal("    " + s.strip()).withStyle(ChatFormatting.DARK_GRAY));
				}
			}
			Manifest man = e.manifest();
			if (man != null && !man.warnings().isEmpty()) {
				text.add(Component.empty());
				text.add(Component.translatable("cakelua.details.warnings").withStyle(ChatFormatting.GRAY));
				for (String w : man.warnings()) text.add(Component.literal("  " + w).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (p != null && !p.log().isEmpty()) {
				text.add(Component.empty());
				text.add(Component.translatable("cakelua.details.log").withStyle(ChatFormatting.GRAY));
				for (String s : p.log()) text.add(Component.literal("  " + s));
			}
		}
		for (Component c : text) {
			List<FormattedCharSequence> split = font.split(c, textWidth());
			if (split.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
			else lines.addAll(split);
		}
		scroll = Math.max(0, Math.min(scroll, lines.size() - visibleLines()));
		Button again = addRenderableWidget(Button.builder(Component.translatable("cakelua.list.restart"), b -> {
			if (CakeLuaClient.manager() != null) CakeLuaClient.manager().restart(id);
			rebuildWidgets();
		}).bounds(width / 2 - 154, height - 27, 150, 20).build());
		again.active = e != null && e.pack() != null;
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 4, height - 27, 150, 20).build());
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
		int x = width / 2 - textWidth() / 2;
		int y = TOP;
		for (int i = scroll; i < Math.min(lines.size(), scroll + visibleLines()); i++) {
			g.drawString(font, lines.get(i), x, y, 0xFFFFFF);
			y += LINE;
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, lines.size() - visibleLines());
		scroll = Math.max(0, Math.min(max, scroll - 3 * (int) Math.signum(scrollY)));
		return true;
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
