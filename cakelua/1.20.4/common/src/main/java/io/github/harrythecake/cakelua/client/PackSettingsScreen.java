package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.lib.PackSettings;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.SettingDef;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * A script pack's settings behind ⚙ (Q28): switch, slider, choice and text, named from the pack's lang file
 * ({@code setting.<id>}, {@code setting.<id>.tooltip}, {@code setting.<id>.<option>}). Each change is saved to
 * {@code config/cakelua/settings/<pack>.json} at once; scripts read it with {@code settings.get}.
 */
public final class PackSettingsScreen extends Screen {
	private static final int ROW = 24;
	private static final int TOP = 36;
	private static final int LABEL_W = 180;
	private static final int CONTROL_W = 150;

	private final Screen parent;
	private final PackManager.Entry entry;
	private final PackSettings settings;
	private int scroll;
	private @Nullable String problem;

	PackSettingsScreen(Screen parent, PackManager.Entry entry) {
		super(Component.translatable("cakelua.settings.title", entry.name(CakeLuaClient.language())));
		this.parent = parent;
		this.entry = entry;
		this.settings = entry.settings();
	}

	private List<SettingDef> defs() {
		return settings.manifest().settings();
	}

	private int visibleRows() {
		return Math.max(1, (height - TOP - 60) / ROW);
	}

	private int left() {
		return width / 2 - (LABEL_W + CONTROL_W + 8) / 2;
	}

	/** The pack's text for a key, else the fallback. */
	private String text(String key, String fallback) {
		String s = entry.lang() == null ? null : entry.lang().get(CakeLuaClient.language(), key);
		return s != null ? s : fallback;
	}

	private String label(SettingDef d) {
		return text("setting." + d.id(), d.name() != null ? d.name() : d.id());
	}

	@Override
	protected void init() {
		List<SettingDef> defs = defs();
		scroll = Math.max(0, Math.min(scroll, defs.size() - visibleRows()));
		int x = left() + LABEL_W + 8;
		for (int i = scroll; i < Math.min(defs.size(), scroll + visibleRows()); i++) {
			SettingDef d = defs.get(i);
			int y = TOP + (i - scroll) * ROW;
			String tip = entry.lang() == null ? null : entry.lang().get(CakeLuaClient.language(), "setting." + d.id() + ".tooltip");
			Tooltip tooltip = tip == null ? null : Tooltip.create(Component.literal(tip));
			Object value = settings.get(d.id());
			switch (d.type()) {
				case SWITCH -> {
					CycleButton<Boolean> b = addRenderableWidget(CycleButton.onOffBuilder(Boolean.TRUE.equals(value)).displayOnlyValue()
							.create(x, y, CONTROL_W, 20, Component.literal(label(d)), (btn, v) -> set(d, v)));
					b.setTooltip(tooltip);
				}
				case CHOICE -> {
					String current = value instanceof String s ? s : String.valueOf(d.defaultValue());
					CycleButton<String> b = addRenderableWidget(CycleButton.<String>builder(o -> Component.literal(text("setting." + d.id() + "." + o, o)))
							.withValues(d.options()).withInitialValue(current).displayOnlyValue()
							.create(x, y, CONTROL_W, 20, Component.literal(label(d)), (btn, v) -> set(d, v)));
					b.setTooltip(tooltip);
				}
				case SLIDER -> {
					double v = value instanceof Number n ? n.doubleValue() : ((Number) d.defaultValue()).doubleValue();
					Slider s = addRenderableWidget(new Slider(x, y, d, v));
					s.setTooltip(tooltip);
				}
				case TEXT -> {
					EditBox box = new EditBox(font, x + 1, y + 1, CONTROL_W - 2, 18, Component.literal(label(d)));
					box.setMaxLength(d.maxLength());
					box.setValue(value instanceof String s ? s : "");
					box.setResponder(s -> set(d, s));
					box.setTooltip(tooltip);
					addRenderableWidget(box);
				}
			}
		}
		addRenderableWidget(Button.builder(Component.translatable("cakelua.settings.reset"), b -> resetAll())
				.bounds(width / 2 - 154, height - 27, 150, 20).build()).active = !defs.isEmpty();
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 4, height - 27, 150, 20).build());
	}

	/** Saves one value (also used by the self-test). */
	public void set(SettingDef d, Object value) {
		try {
			settings.set(d.id(), value);
			problem = null;
		} catch (IOException e) {
			problem = e.getMessage();
		}
	}

	public void resetAll() {
		try {
			settings.reset();
			problem = null;
		} catch (IOException e) {
			problem = e.getMessage();
		}
		rebuildWidgets();
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		g.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
		List<SettingDef> defs = defs();
		if (defs.isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakelua.settings.none"), width / 2, TOP + 10, 0xA0A0A0);
		}
		for (int i = scroll; i < Math.min(defs.size(), scroll + visibleRows()); i++) {
			SettingDef d = defs.get(i);
			int y = TOP + (i - scroll) * ROW;
			List<FormattedCharSequence> lines = font.split(Component.literal(label(d)), LABEL_W);
			if (!lines.isEmpty()) g.drawString(font, lines.get(0), left(), y + 6, 0xFFFFFF);
		}
		int y = height - 52;
		for (FormattedCharSequence line : font.split(Component.translatable("cakelua.settings.hint").withStyle(ChatFormatting.GRAY), 320)) {
			g.drawCenteredString(font, line, width / 2, y, 0xA0A0A0);
			y += 10;
		}
		if (problem != null) g.drawCenteredString(font, Component.literal(problem).withStyle(ChatFormatting.RED), width / 2, TOP - 12, 0xFF6060);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
		int max = Math.max(0, defs().size() - visibleRows());
		int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
		if (next != scroll) {
			scroll = next;
			rebuildWidgets();
		}
		return true;
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	private final class Slider extends AbstractSliderButton {
		private final SettingDef def;

		Slider(int x, int y, SettingDef def, double v) {
			super(x, y, CONTROL_W, 20, Component.empty(), fraction(def, v));
			this.def = def;
			updateMessage();
		}

		private static double fraction(SettingDef d, double v) {
			return d.max() > d.min() ? (d.snap(v) - d.min()) / (d.max() - d.min()) : 0;
		}

		private double current() {
			return def.snap(def.min() + value * (def.max() - def.min()));
		}

		@Override
		protected void updateMessage() {
			double v = current();
			String s = v == Math.rint(v) && Math.abs(v) < 1e15 ? Long.toString((long) v) : String.format(Locale.ROOT, "%.2f", v);
			setMessage(Component.literal(s));
		}

		@Override
		protected void applyValue() {
			set(def, current());
		}
	}
}
