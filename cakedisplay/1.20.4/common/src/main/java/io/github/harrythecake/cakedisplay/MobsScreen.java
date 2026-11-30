package io.github.harrythecake.cakedisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * "Which mobs…": who gets a bar. Mob kinds, players/bosses/armor stands, invisible mobs (with armor or a held item, or
 * glowing), the mark colour switch, players' and bosses' own distances, and the hide list. Edits the settings screen's
 * copy; that screen saves on Done.
 */
public final class MobsScreen extends Screen {
	private static final int WIDTH = 150;
	private static final int GAP = 10;
	private static final int TOP = 28;

	private record Switch(String name, Predicate<Config> get, BiConsumer<Config, Boolean> set) {}

	private static final List<Switch> SWITCHES = List.of(
			new Switch("showOnHostile", c -> c.showOnHostile, (c, on) -> c.showOnHostile = on),
			new Switch("showOnNeutral", c -> c.showOnNeutral, (c, on) -> c.showOnNeutral = on),
			new Switch("showOnPassive", c -> c.showOnPassive, (c, on) -> c.showOnPassive = on),
			new Switch("showOnPlayers", c -> c.showOnPlayers, (c, on) -> c.showOnPlayers = on),
			new Switch("showOnBosses", c -> c.showOnBosses, (c, on) -> c.showOnBosses = on),
			new Switch("showOnArmorStands", c -> c.showOnArmorStands, (c, on) -> c.showOnArmorStands = on),
			new Switch("showInvisibleWithGear", c -> c.showInvisibleWithGear, (c, on) -> c.showInvisibleWithGear = on),
			new Switch("showInvisibleGlowing", c -> c.showInvisibleGlowing, (c, on) -> c.showInvisibleGlowing = on),
			new Switch("markSpecial", c -> c.markSpecial, (c, on) -> c.markSpecial = on));

	/** Own distance choices for players and bosses; 0 = the same as every mob. */
	static final List<Integer> OWN_DISTANCES = List.of(0, 8, 16, 24, 32, 48, 64, 96, 128);

	private final Screen parent;
	private final Config config;
	private EditBox hideList;

	public MobsScreen(Screen parent, Config config) {
		super(Component.translatable("cakedisplay.config.mobs.title"));
		this.parent = parent;
		this.config = config;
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
		int y = TOP + (SWITCHES.size() + 1) / 2 * 24;
		addRenderableWidget(distance(left, y, "maxDistancePlayers", c -> c.maxDistancePlayers, (c, d) -> c.maxDistancePlayers = d));
		addRenderableWidget(distance(left + WIDTH + GAP, y, "maxDistanceBosses", c -> c.maxDistanceBosses, (c, d) -> c.maxDistanceBosses = d));
		y += 24 + font.lineHeight + 2;
		hideList = new EditBox(font, left, y, 2 * WIDTH + GAP, 20, Component.translatable("cakedisplay.config.hideList"));
		hideList.setMaxLength(2000);
		hideList.setValue(HideList.join(config.hideList));
		hideList.setHint(Component.translatable("cakedisplay.config.hideList.hint"));
		hideList.setTooltip(Tooltip.create(Component.translatable("cakedisplay.config.hideList.tooltip")));
		hideList.setResponder(text -> config.hideList = new ArrayList<>(HideList.split(text)));
		addRenderableWidget(hideList);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds((width - 200) / 2, height - 28, 200, 20).build());
	}

	/** "Same as all" or a number of blocks; a hand-edited value outside the list is kept as an extra choice. */
	private CycleButton<Integer> distance(int x, int y, String key, ToDoubleFunction<Config> get, BiConsumer<Config, Integer> set) {
		List<Integer> choices = new ArrayList<>(OWN_DISTANCES);
		int current = (int) Math.round(Math.max(0, get.applyAsDouble(config)));
		if (!choices.contains(current)) {
			choices.add(current);
			choices.sort(null);
		}
		return CycleButton.<Integer>builder(d -> d == 0
						? Component.translatable("cakedisplay.config.distanceSame")
						: Component.translatable("cakedisplay.config.maxDistance.value", d))
				.withValues(choices)
				.withInitialValue(current)
				.withTooltip(d -> Tooltip.create(Component.translatable("cakedisplay.config." + key + ".tooltip")))
				.create(x, y, WIDTH, 20, Component.translatable("cakedisplay.config." + key), (button, d) -> set.accept(config, d));
	}

	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
		context.drawString(font, Component.translatable("cakedisplay.config.hideList"), hideList.getX(),
				hideList.getY() - font.lineHeight - 2, 0xA0A0A0);
	}

	@Override
	public void onClose() {
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}
}
