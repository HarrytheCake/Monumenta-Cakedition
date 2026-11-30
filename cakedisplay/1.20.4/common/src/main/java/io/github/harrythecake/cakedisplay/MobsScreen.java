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
	private EditBox hideTypes;
	private EditBox hideNames;
	private Button addType;
	private Button addName;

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
		// two lists (author, 2026-12-01): entity types on the left, mob names on the right; "+" adds the mob in the crosshair
		hideTypes = new EditBox(font, left, y, WIDTH - 22, 20, Component.translatable("cakedisplay.config.hideTypes"));
		hideTypes.setMaxLength(2000);
		hideTypes.setValue(HideList.join(config.hideTypes));
		hideTypes.setHint(Component.translatable("cakedisplay.config.hideTypes.hint"));
		hideTypes.setTooltip(Tooltip.create(Component.translatable("cakedisplay.config.hideTypes.tooltip")));
		hideTypes.setResponder(text -> {
			config.hideTypes = new ArrayList<>(HideList.split(text));
			hideTypes.setTextColor(unknownTypes().isEmpty() ? 0xE0E0E0 : 0xFF7070);
		});
		addRenderableWidget(hideTypes);
		addType = addRenderableWidget(Button.builder(Component.literal("+"), b -> addLookedAt(true)).bounds(left + WIDTH - 20, y, 20, 20).build());
		hideNames = new EditBox(font, left + WIDTH + GAP, y, WIDTH - 22, 20, Component.translatable("cakedisplay.config.hideNames"));
		hideNames.setMaxLength(2000);
		hideNames.setValue(HideList.join(config.hideNames));
		hideNames.setHint(Component.translatable("cakedisplay.config.hideNames.hint"));
		hideNames.setTooltip(Tooltip.create(Component.translatable("cakedisplay.config.hideNames.tooltip")));
		hideNames.setResponder(text -> config.hideNames = new ArrayList<>(HideList.split(text)));
		addRenderableWidget(hideNames);
		addName = addRenderableWidget(Button.builder(Component.literal("+"), b -> addLookedAt(false))
				.bounds(left + 2 * WIDTH + GAP - 20, y, 20, 20).build());
		hideTypes.setTextColor(unknownTypes().isEmpty() ? 0xE0E0E0 : 0xFF7070);
		tick();
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds((width - 200) / 2, height - 28, 200, 20).build());
	}

	/** Entries of the type list that aren't an entity type this game knows (shown red, listed in the hint line). */
	private List<String> unknownTypes() {
		List<String> bad = new ArrayList<>();
		for (String t : config.hideTypes) {
			String id = HideList.typeId(t);
			net.minecraft.resources.ResourceLocation rl = id == null ? null : net.minecraft.resources.ResourceLocation.tryParse(id);
			if (rl == null || !net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
				bad.add(t);
			}
		}
		return bad;
	}

	/** The mob in the crosshair (the world keeps picking while this screen is open), or null. */
	private static net.minecraft.world.entity.LivingEntity lookedAt() {
		net.minecraft.world.entity.Entity e = net.minecraft.client.Minecraft.getInstance().crosshairPickEntity;
		return e instanceof net.minecraft.world.entity.LivingEntity l && !(e instanceof net.minecraft.world.entity.player.Player) ? l : null;
	}

	@Override
	public void tick() {
		super.tick();
		var mob = lookedAt();
		String type = mob == null ? "" : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
		addType.active = mob != null;
		addName.active = mob != null && mob.getCustomName() != null;
		addType.setTooltip(Tooltip.create(mob == null ? Component.translatable("cakedisplay.config.addLooked.none")
				: Component.translatable("cakedisplay.config.addLooked.type", type.replace("minecraft:", ""))));
		addName.setTooltip(Tooltip.create(mob == null || mob.getCustomName() == null ? Component.translatable("cakedisplay.config.addLooked.noName")
				: Component.translatable("cakedisplay.config.addLooked.name", mob.getCustomName().getString())));
	}

	private void addLookedAt(boolean type) {
		var mob = lookedAt();
		if (mob == null) {
			return;
		}
		EditBox box = type ? hideTypes : hideNames;
		String entry = type ? net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString().replace("minecraft:", "")
				: mob.getCustomName() == null ? "" : mob.getCustomName().getString().strip();
		List<String> now = HideList.split(box.getValue());
		if (!entry.isEmpty() && now.stream().noneMatch(entry::equalsIgnoreCase)) {
			now.add(entry);
			box.setValue(HideList.join(now));  // the responder stores it
		}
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
		context.drawString(font, Component.translatable("cakedisplay.config.hideTypes"), hideTypes.getX(),
				hideTypes.getY() - font.lineHeight - 2, 0xA0A0A0);
		context.drawString(font, Component.translatable("cakedisplay.config.hideNames"), hideNames.getX(),
				hideNames.getY() - font.lineHeight - 2, 0xA0A0A0);
		List<String> bad = unknownTypes();
		if (!bad.isEmpty()) {
			context.drawString(font, Component.translatable("cakedisplay.config.hideTypes.unknown", String.join(", ", bad)), hideTypes.getX(),
					hideTypes.getY() + 22, 0xFF7070);
		}
	}

	@Override
	public void onClose() {
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}
}
