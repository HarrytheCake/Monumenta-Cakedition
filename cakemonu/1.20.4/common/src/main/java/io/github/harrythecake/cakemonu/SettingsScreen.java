package io.github.harrythecake.cakemonu;

import io.github.harrythecake.cakemonu.quest.QuestActions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * CakeMonu's settings (Mod Menu, {@code /cakemonu}): one row per ability with an "Own place" switch. A switched-on
 * icon leaves UMM's bar and sits next to it; "Edit HUD…" opens CakeUI's HUD editor to move and resize it.
 * Abilities of another class that still have a place are listed too, so they can go back into the bar.
 * Opened from CakeUI's HUD editor (right-click a placed icon, {@link #fromEditor}): scrolled to that ability, its row
 * highlighted, and without "Edit HUD…" (the editor is still open behind it; Done goes back there).
 */
public final class SettingsScreen extends Screen {
	private static final int ROW = 24;
	private static final int TOP = 64;

	@Nullable
	private final Screen parent;
	private final List<Row> rows = new ArrayList<>();
	private int scroll;
	private List<FormattedCharSequence> help = List.of();

	private record Row(String id, Component label, boolean current) {
	}

	/** The ability whose row is highlighted (and scrolled to on the first layout), or null. */
	@Nullable
	private final String focus;
	/** Opened over CakeUI's HUD editor: no "Edit HUD…" (it would open a second editor). */
	private final boolean overEditor;
	private boolean focusScrolled;

	public SettingsScreen(@Nullable Screen parent) {
		this(parent, null, false);
	}

	private SettingsScreen(@Nullable Screen parent, @Nullable String focus, boolean overEditor) {
		super(Component.translatable("cakemonu.settings.title"));
		this.parent = parent;
		this.focus = focus;
		this.overEditor = overEditor;
	}

	/** From CakeUI's HUD editor: a right-click on a placed ability icon (the editor is {@code editor}, underneath). */
	static SettingsScreen fromEditor(Screen editor, @Nullable String abilityId) {
		return new SettingsScreen(editor, abilityId, true);
	}

	/** The ability this screen was opened at (a right-click in the HUD editor), or null. */
	public @Nullable String focus() {
		return focus;
	}

	@Override
	protected void init() {
		clearWidgets();
		collectRows();
		help = font.split(message(), Math.min(width - 40, 360));
		int visible = visibleRows();
		if (focus != null && !focusScrolled) {
			focusScrolled = true;
			for (int i = 0; i < rows.size(); i++) {
				if (rows.get(i).id.equals(focus) && (i < scroll || i >= scroll + visible)) {
					scroll = i;
				}
			}
		}
		scroll = Math.max(0, Math.min(scroll, rows.size() - visible));
		boolean ready = CakeMonu.source().state() == AbilitySource.State.READY;
		int buttonX = width / 2 + 40;
		for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
			Row row = rows.get(scroll + i);
			CycleButton<Boolean> b = CycleButton.onOffBuilder(CakeMonu.layout().has(row.id))
					.create(buttonX, TOP + i * ROW, 110, 20, Component.translatable("cakemonu.settings.ownPlace"),
							(button, on) -> CakeMonu.setPlaced(row.id, on, width, height));
			b.active = ready;
			addRenderableWidget(b);
		}

		int bw = 120;
		int y = height - 28;
		Button edit = Button.builder(Component.translatable("cakemonu.settings.editHud"), btn -> CakeUIBridge.openEditor(this))
				.bounds(width / 2 - bw - bw / 2 - 6, y, bw, 20).build();
		edit.active = ready && CakeUIBridge.editor && !CakeMonu.layout().isEmpty() && Minecraft.getInstance().level != null;
		edit.setTooltip(Tooltip.create(Component.translatable(!CakeUIBridge.editor ? "cakemonu.settings.editHud.noCakeUI"
				: Minecraft.getInstance().level == null ? "cakemonu.settings.editHud.noWorld" : "cakemonu.settings.editHud.tip")));
		if (!overEditor) {
			addRenderableWidget(edit);
		}
		Button back = Button.builder(Component.translatable("cakemonu.settings.allBack"), btn -> {
			CakeMonu.clearAll();
			init();
		}).bounds(width / 2 - bw / 2, y, bw, 20).build();
		back.active = !CakeMonu.layout().isEmpty();
		addRenderableWidget(back);
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), btn -> onClose())
				.bounds(width / 2 + bw / 2 + 6, y, bw, 20).build());
		// the quest helper: the flowchart, and Stop all tracking (HUD tracker + what a quest put on CakeMap)
		addRenderableWidget(Button.builder(Component.translatable("cakemonu.settings.quests"), btn -> QuestActions.openQuests(null))
				.bounds(width - 86, 6, 80, 20).build());
		Button stopAll = Button.builder(Component.translatable("cakemonu.quests.action.stopAll"), btn -> {
					QuestActions.stopAll();
					init();
				}).bounds(width - 86 - 4 - 110, 6, 110, 20)
				.tooltip(Tooltip.create(Component.translatable("cakemonu.quests.tip.stopAll"))).build();
		stopAll.active = QuestActions.anythingTracked();
		addRenderableWidget(stopAll);
	}

	private Component message() {
		AbilitySource s = CakeMonu.source();
		return switch (s.state()) {
			case NO_UMM -> Component.translatable("cakemonu.settings.noUmm").withStyle(ChatFormatting.GOLD);
			case UNSUPPORTED -> Component.translatable("cakemonu.settings.unsupported", s.version()).withStyle(ChatFormatting.GOLD);
			case READY -> s.current().isEmpty() ? Component.translatable("cakemonu.settings.none").withStyle(ChatFormatting.GRAY)
					: !s.barEnabled() ? Component.translatable("cakemonu.settings.barOff").withStyle(ChatFormatting.GOLD)
					: Component.translatable("cakemonu.settings.help");
		};
	}

	private void collectRows() {
		rows.clear();
		Map<String, Row> byId = new LinkedHashMap<>();
		for (AbilitySource.Ability a : CakeMonu.source().current()) {
			byId.put(a.id(), new Row(a.id(), Component.literal(a.name()).append(Component.literal("  " + a.className()).withStyle(ChatFormatting.DARK_GRAY)), true));
		}
		for (String id : CakeMonu.layout().all().keySet()) {
			byId.putIfAbsent(id, new Row(id, Component.literal(id).append(Component.literal("  ")).append(
					Component.translatable("cakemonu.settings.otherClass").withStyle(ChatFormatting.DARK_GRAY)), false));
		}
		rows.addAll(byId.values());
	}

	private int visibleRows() {
		return Math.max(1, (height - 40 - TOP) / ROW);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, rows.size() - visibleRows());
		int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
		if (next != scroll) {
			scroll = next;
			init();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		// centred, unless that runs into the Stop all tracking + Quests buttons top right (small windows): then on the left
		int titleWidth = font.width(title);
		int buttonsLeft = width - 86 - 4 - 110;
		if (width / 2 + titleWidth / 2 + 4 > buttonsLeft) {
			g.drawString(font, title, 8, 12, 0xFFFFFF);
		} else {
			g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
		}
		int y = 28;
		for (FormattedCharSequence line : help) {
			g.drawCenteredString(font, line, width / 2, y, 0xFFFFFF);
			y += 10;
		}
		int visible = visibleRows();
		for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
			Row row = rows.get(scroll + i);
			int ry = TOP + i * ROW + 6;
			int x = Math.max(10, width / 2 - 170);
			int maxW = width / 2 + 40 - 8 - x; // up to the switch
			FormattedCharSequence label = font.width(row.label) <= maxW ? row.label.getVisualOrderText()
					: Language.getInstance().getVisualOrder(font.substrByWidth(row.label, maxW - font.width("…")));
			if (row.id.equals(focus)) {
				// the icon right-clicked in the HUD editor
				g.fill(x - 4, ry - 6, width / 2 + 40 + 114, ry - 6 + ROW - 2, 0x40FFFFFF);
			}
			g.drawString(font, label, x, ry, row.current ? 0xFFFFFF : 0xA0A0A0);
		}
		if (rows.size() > visible) {
			g.drawCenteredString(font, Component.literal((scroll + 1) + "-" + Math.min(rows.size(), scroll + visible) + " / " + rows.size())
					.withStyle(ChatFormatting.DARK_GRAY), width / 2, height - 40, 0xFFFFFF);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().setScreen(parent);
	}
}
