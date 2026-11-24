package io.github.harrythecake.cakedisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * The switches and the distance, two columns. Size and colours stay in the file (config/cakedisplay/config.json5).
 * Done and Escape both save.
 */
public final class SettingsScreen extends Screen {
	private static final int WIDTH = 150;
	private static final int GAP = 10;
	private static final int TOP = 40;

	private record Switch(String name, Predicate<Config> get, BiConsumer<Config, Boolean> set) {}

	private static final List<Switch> SWITCHES = List.of(
			new Switch("enabled", c -> c.enabled, (c, on) -> c.enabled = on),
			new Switch("showText", c -> c.showText, (c, on) -> c.showText = on),
			new Switch("showOnPlayers", c -> c.showOnPlayers, (c, on) -> c.showOnPlayers = on),
			new Switch("showOnBosses", c -> c.showOnBosses, (c, on) -> c.showOnBosses = on),
			new Switch("showOnFullHealth", c -> c.showOnFullHealth, (c, on) -> c.showOnFullHealth = on),
			new Switch("showOnFullHealthWithAbsorption", c -> c.showOnFullHealthWithAbsorption,
					(c, on) -> c.showOnFullHealthWithAbsorption = on),
			new Switch("hideBehindWalls", c -> c.hideBehindWalls, (c, on) -> c.hideBehindWalls = on),
			new Switch("showOnArmorStands", c -> c.showOnArmorStands, (c, on) -> c.showOnArmorStands = on));

	static final List<Integer> DISTANCES = List.of(8, 16, 24, 32, 48, 64);

	private final Screen parent;
	private final Config config = CakeDisplay.config().copy();

	public SettingsScreen(Screen parent) {
		super(Component.translatable("cakedisplay.config.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int left = width / 2 - WIDTH - GAP / 2;
		for (int i = 0; i < SWITCHES.size(); i++) {
			Switch sw = SWITCHES.get(i);
			int x = i % 2 == 0 ? left : left + WIDTH + GAP;
			int y = TOP + i / 2 * 24;
			addRenderableWidget(CycleButton.onOffBuilder(sw.get().test(config))
					.withTooltip(on -> Tooltip.create(Component.translatable("cakedisplay.config." + sw.name() + ".tooltip")))
					.create(x, y, WIDTH, 20, Component.translatable("cakedisplay.config." + sw.name()),
							(button, on) -> sw.set().accept(config, on)));
		}
		addRenderableWidget(distanceButton(left, TOP + (SWITCHES.size() + 1) / 2 * 24));
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds((width - 200) / 2, height - 28, 200, 20).build());
	}

	/** 8 / 16 / 24 / 32 / 48 / 64 blocks; a hand-edited value outside the list is kept as an extra choice. */
	private CycleButton<Integer> distanceButton(int x, int y) {
		List<Integer> choices = new ArrayList<>(DISTANCES);
		int current = (int) Math.round(config.maxDistance);
		if (!choices.contains(current)) {
			choices.add(current);
			choices.sort(null);
		}
		return CycleButton.<Integer>builder(d -> Component.translatable("cakedisplay.config.maxDistance.value", d))
				.withValues(choices)
				.withInitialValue(current)
				.withTooltip(d -> Tooltip.create(Component.translatable("cakedisplay.config.maxDistance.tooltip")))
				.create(x, y, 2 * WIDTH + GAP, 20, Component.translatable("cakedisplay.config.maxDistance"),
						(button, d) -> config.maxDistance = d);
	}

	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredString(font, title, width / 2, 16, 0xFFFFFF);
		context.drawCenteredString(font, Component.translatable("cakedisplay.config.fileHint"), width / 2,
				TOP + ((SWITCHES.size() + 1) / 2 + 1) * 24 + 6, 0xA0A0A0);
	}

	@Override
	public void onClose() {
		Config.saveAndApply(config);
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}
}
