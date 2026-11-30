package io.github.harrythecake.cakedisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Style and height with a live preview, then the switches and the distance in two columns. The custom style's size and
 * colours stay in the file (config/cakedisplay/config.json5). Done and Escape both save.
 */
public final class SettingsScreen extends Screen {
	private static final int WIDTH = 150;
	private static final int GAP = 10;
	private static final int TOP = 36;
	/** The preview strip under the style row. */
	private static final int PREVIEW_HEIGHT = 44;
	/** Height above the head, in blocks: the slider's range and step. */
	static final double OFFSET_MIN = -1;
	static final double OFFSET_MAX = 2;
	static final double OFFSET_STEP = 0.05;

	private record Switch(String name, Predicate<Config> get, BiConsumer<Config, Boolean> set) {}

	private static final List<Switch> SWITCHES = List.of(
			new Switch("enabled", c -> c.enabled, (c, on) -> c.enabled = on),
			new Switch("showText", c -> c.showText, (c, on) -> c.showText = on),
			new Switch("showOnFullHealth", c -> c.showOnFullHealth, (c, on) -> c.showOnFullHealth = on),
			new Switch("showOnFullHealthWithAbsorption", c -> c.showOnFullHealthWithAbsorption,
					(c, on) -> c.showOnFullHealthWithAbsorption = on),
			new Switch("hideBehindWalls", c -> c.hideBehindWalls, (c, on) -> c.hideBehindWalls = on));
	/** The switches plus the "Which mobs…" button take this many cells (two per row). */
	private static final int CELLS = SWITCHES.size() + 1;

	static final List<Integer> DISTANCES = List.of(8, 16, 24, 32, 48, 64);

	/** The settings being edited (the "Which mobs…" page edits the same copy). */
	Config editing() {
		return config;
	}

	private final Screen parent;
	private final Config config = CakeDisplay.config().copy();

	public SettingsScreen(Screen parent) {
		super(Component.translatable("cakedisplay.config.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int left = width / 2 - WIDTH - GAP / 2;
		addRenderableWidget(styleButton(left, TOP));
		addRenderableWidget(new OffsetSlider(left + WIDTH + GAP, TOP, WIDTH, config));
		int switchesTop = TOP + 24 + PREVIEW_HEIGHT + 4;
		for (int i = 0; i < SWITCHES.size(); i++) {
			Switch sw = SWITCHES.get(i);
			int x = i % 2 == 0 ? left : left + WIDTH + GAP;
			int y = switchesTop + i / 2 * 24;
			addRenderableWidget(CycleButton.onOffBuilder(sw.get().test(config))
					.withTooltip(on -> Tooltip.create(Component.translatable("cakedisplay.config." + sw.name() + ".tooltip")))
					.create(x, y, WIDTH, 20, Component.translatable("cakedisplay.config." + sw.name()),
							(button, on) -> sw.set().accept(config, on)));
		}
		int mobsCell = SWITCHES.size();
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.config.mobs"),
						b -> minecraft.setScreen(new MobsScreen(this, config)))
				.bounds(mobsCell % 2 == 0 ? left : left + WIDTH + GAP, switchesTop + mobsCell / 2 * 24, WIDTH, 20)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.config.mobs.tooltip"))).build());
		int distanceY = switchesTop + (CELLS + 1) / 2 * 24;
		if (io.github.harrythecake.cakedisplay.design.CakeUILink.ready()) {
			// with CakeUI 0.5+: the distance gets half the row, the design editor the other half
			CycleButton<Integer> distance = distanceButton(left, distanceY);
			distance.setWidth(WIDTH);
			addRenderableWidget(distance);
			addRenderableWidget(Button.builder(Component.translatable("cakedisplay.config.editDesign"), b -> {
						Config.saveAndApply(config);
						minecraft.setScreen(new io.github.harrythecake.cakedisplay.design.DesignEditorScreen(this));
					}).bounds(left + WIDTH + GAP, distanceY, WIDTH, 20)
					.tooltip(Tooltip.create(Component.translatable("cakedisplay.config.editDesign.tooltip"))).build());
		} else {
			addRenderableWidget(distanceButton(left, distanceY));
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds((width - 200) / 2, height - 28, 200, 20).build());
	}

	/** The templates in order, then "custom" (the file's own size and colours); an unknown hand-edited id shows as custom. */
	private CycleButton<String> styleButton(int x, int y) {
		List<String> styles = new ArrayList<>(Look.STYLES);
		if (io.github.harrythecake.cakedisplay.design.CakeUILink.ready()) {
			styles.add(Look.CAKEUI);  // the CakeUI design (the player's own, the layout's, or Classic)
		}
		String current = styles.contains(config.style) ? config.style : Look.CUSTOM;
		return CycleButton.<String>builder(id -> Component.translatable("cakedisplay.style." + id))
				.withValues(styles)
				.withInitialValue(current)
				.withTooltip(id -> Tooltip.create(Component.translatable("cakedisplay.style." + id + ".tooltip")))
				.create(x, y, WIDTH, 20, Component.translatable("cakedisplay.config.style"),
						(button, id) -> config.style = id);
	}

	/** Blocks above the head, OFFSET_MIN to OFFSET_MAX in OFFSET_STEP steps. */
	private static final class OffsetSlider extends AbstractSliderButton {
		private final Config config;

		OffsetSlider(int x, int y, int width, Config config) {
			super(x, y, width, 20, Component.empty(), toSlider(config.offsetY));
			this.config = config;
			setTooltip(Tooltip.create(Component.translatable("cakedisplay.config.offsetY.tooltip")));
			updateMessage();
		}

		static double toSlider(double offset) {
			return Math.max(0, Math.min(1, (offset - OFFSET_MIN) / (OFFSET_MAX - OFFSET_MIN)));
		}

		static double toOffset(double slider) {
			double raw = OFFSET_MIN + slider * (OFFSET_MAX - OFFSET_MIN);
			return Math.round(raw / OFFSET_STEP) * OFFSET_STEP;
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("cakedisplay.config.offsetY.value",
					String.format(java.util.Locale.ROOT, "%+.2f", config == null ? toOffset(value) : config.offsetY)));
		}

		@Override
		protected void applyValue() {
			config.offsetY = Math.round(toOffset(value) * 100) / 100.0;
		}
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
		context.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
		renderPreview(context);
		int hintY = TOP + 24 + PREVIEW_HEIGHT + 4 + ((CELLS + 1) / 2 + 1) * 24 + 6;
		if (hintY + font.lineHeight < height - 30) {
			context.drawCenteredString(font, Component.translatable(Look.CUSTOM.equals(config.style)
					? "cakedisplay.config.fileHint" : "cakedisplay.config.fileHintTemplate"), width / 2, hintY, 0xA0A0A0);
		}
	}

	/** Three sample bars as the chosen style draws them: hurt, full, and full with absorption. */
	private void renderPreview(GuiGraphics context) {
		int left = width / 2 - WIDTH - GAP / 2;
		int top = TOP + 24;
		context.fill(left, top, left + 2 * WIDTH + GAP, top + PREVIEW_HEIGHT, 0x60000000);
		float[][] samples = {{7, 20, 0}, {20, 20, 0}, {20, 20, 8}};
		float slot = (2 * WIDTH + GAP) / 3f;
		Look look = Look.of(config);
		// a slot is ~103 GUI pixels: bars shrink to leave a gap between the samples (a design: Classic's size)
		float fit = Math.min(1, (slot - 14) / Math.max(1, 2 * (look.halfWidth + look.borderWidth)));
		for (int i = 0; i < samples.length; i++) {
			context.pose().pushPose();
			context.pose().translate(left + slot * i + slot / 2, top + PREVIEW_HEIGHT / 2f + 4, 100);
			context.pose().scale(fit, fit, 1);
			HealthBars.drawPreview(context.bufferSource(), context.pose().last().pose(), config, samples[i][0],
					samples[i][1], samples[i][2]);
			context.pose().popPose();
		}
		context.flush();
	}

	@Override
	public void onClose() {
		Config.saveAndApply(config);
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}
}
