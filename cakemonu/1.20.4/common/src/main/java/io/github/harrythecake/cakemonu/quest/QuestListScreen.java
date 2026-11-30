package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/**
 * {@code /cakemonu quests list} (or "List" on the flowchart): every quest in a scrolling list (search, status filter)
 * and the chosen quest's details beside it ({@link QuestDetails}), with the flowchart's one-press actions
 * ({@link QuestButtons}). A click on a step with coordinates makes it what Track follows; a click on a prerequisite
 * opens that quest.
 */
public final class QuestListScreen extends Screen {
	private static final int ROW = 11;
	private static final int TOP = 44;

	/** The list's filter. */
	enum Filter {
		ALL, MAIN, AVAILABLE, DONE, LOCKED, UNKNOWN;

		Component label() {
			return Component.translatable("cakemonu.quests.filter." + name().toLowerCase(Locale.ROOT));
		}
	}

	private final @Nullable Screen parent;
	private static String query = "";
	private static Filter filter = Filter.ALL;
	private @Nullable Quest selected;
	private int selectedStep = -1;
	private final List<Quest> rows = new ArrayList<>();
	private QuestDetails details;
	private int listScroll;
	private int listX;
	private int listW;
	private int bottom;
	private EditBox search;
	private QuestButtons buttons;
	private int shownChange;

	public QuestListScreen(@Nullable Screen parent, @Nullable Quest select) {
		super(Component.translatable("cakemonu.quests.book.title"));
		this.parent = parent;
		this.selected = select;
	}

	@Override
	protected void init() {
		listX = 10;
		listW = Math.max(140, Math.min(220, width * 2 / 5));
		int detailX = listX + listW + 12;
		bottom = height - 42; // a line for the "1-14 / 180" count above the buttons
		details = new QuestDetails(font);
		details.place(detailX, TOP, Math.max(80, width - detailX - 10), bottom);
		search = new EditBox(font, listX, 24, listW - 104, 16, Component.translatable("cakemonu.quests.search"));
		search.setHint(Component.translatable("cakemonu.quests.search").withStyle(ChatFormatting.DARK_GRAY));
		search.setValue(query);
		search.setResponder(text -> {
			query = text;
			listScroll = 0;
			refreshRows();
		});
		addRenderableWidget(search);
		addRenderableWidget(CycleButton.<Filter>builder(Filter::label).withValues(Filter.values()).withInitialValue(filter)
				.displayOnlyValue().create(listX + listW - 100, 22, 100, 20, Component.translatable("cakemonu.quests.filter"), (b, f) -> {
					filter = f;
					listScroll = 0;
					refreshRows();
				}));
		addRenderableWidget(Button.builder(Component.translatable("cakemonu.quests.flow.open"),
						b -> Minecraft.getInstance().setScreen(new QuestFlowScreen(parent, selected)))
				.bounds(width - 10 - 90, 22, 90, 20).build());
		buttons = new QuestButtons(this, this::addRenderableWidget, () -> selected, () -> selectedStep, this::onClose);
		buttons.layout(width, height - 26);
		refreshRows();
		select(selected, selectedStep);
	}

	private void refreshRows() {
		rows.clear();
		QuestData data = Quests.data();
		String q = query.strip().toLowerCase(Locale.ROOT);
		List<Quest> source = filter == Filter.MAIN ? new ArrayList<>(data.mainChain()) : data.all();
		if (filter == Filter.MAIN) {
			source.addAll(data.specializationTrials());
		}
		for (Quest quest : source) {
			QuestStatus s = Quests.status(quest.id());
			boolean keep = switch (filter) {
				case ALL, MAIN -> true;
				case AVAILABLE -> s == QuestStatus.AVAILABLE;
				case DONE -> s == QuestStatus.DONE;
				case LOCKED -> s == QuestStatus.LOCKED;
				case UNKNOWN -> s == QuestStatus.UNKNOWN;
			};
			if (keep && QuestButtons.matches(quest, q)) {
				rows.add(quest);
			}
		}
		listScroll = Math.max(0, Math.min(listScroll, rows.size() - visibleRows()));
	}

	private int visibleRows() {
		return Math.max(1, (bottom - TOP) / ROW);
	}

	private void select(@Nullable Quest q, int step) {
		selected = q;
		selectedStep = q != null && q.place(step) != null ? step : -1;
		shownChange = QuestButtons.changeCount();
		details.build(selected, selectedStep);
		buttons.refresh();
	}

	// ---------------------------------------------------------------- input and drawing

	@Override
	public void tick() {
		super.tick();
		if (shownChange != QuestButtons.changeCount()) {
			refreshRows();
			select(selected, selectedStep);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (button != 0 || mouseY < TOP || mouseY >= bottom) {
			return false;
		}
		if (mouseX >= listX && mouseX < listX + listW) {
			int i = listScroll + (int) ((mouseY - TOP) / ROW);
			if (i >= 0 && i < rows.size()) {
				select(rows.get(i), -1);
				return true;
			}
			return false;
		}
		QuestDetails.Detail d = details.at(mouseX, mouseY);
		if (d == null) {
			return false;
		}
		if (d.quest() != null) {
			Quest q = Quests.data().get(d.quest());
			if (q != null) {
				select(q, -1);
				scrollTo(q);
			}
			return true;
		}
		if (d.step() != QuestDetails.Detail.NONE) {
			select(selected, d.step());
			return true;
		}
		if (d.url() != null) {
			ConfirmLinkScreen.confirmLinkNow(this, d.url());
			return true;
		}
		return false;
	}

	private void scrollTo(Quest q) {
		int i = rows.indexOf(q);
		if (i >= 0 && (i < listScroll || i >= listScroll + visibleRows())) {
			listScroll = Math.max(0, Math.min(i - visibleRows() / 2, rows.size() - visibleRows()));
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int d = (int) -Math.signum(scrollY) * 3;
		if (mouseX < details.x) {
			listScroll = Math.max(0, Math.min(listScroll + d, rows.size() - visibleRows()));
		} else {
			details.scroll(d);
		}
		return true;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, header(title), width / 2, 8, 0xFFFFFF);

		g.fill(listX - 2, TOP - 2, listX + listW + 2, bottom + 1, 0x80000000);
		int visible = visibleRows();
		for (int i = 0; i < visible && listScroll + i < rows.size(); i++) {
			Quest q = rows.get(listScroll + i);
			int y = TOP + i * ROW;
			boolean hover = mouseX >= listX && mouseX < listX + listW && mouseY >= y && mouseY < y + ROW;
			if (q == selected) {
				g.fill(listX - 1, y - 1, listX + listW + 1, y + ROW - 1, 0x60FFFFFF);
			} else if (hover) {
				g.fill(listX - 1, y - 1, listX + listW + 1, y + ROW - 1, 0x30FFFFFF);
			}
			QuestStatus s = Quests.status(q.id());
			g.drawString(font, s.mark, listX + 1, y + 1, s.color, true);
			String name = q.name();
			int max = listW - 14;
			if (font.width(name) > max) {
				name = font.plainSubstrByWidth(name, max - font.width("…")) + "…";
			}
			g.drawString(font, name, listX + 12, y + 1, q.main() ? 0xFFE080 : 0xFFFFFF, true);
		}
		if (rows.isEmpty()) {
			g.drawString(font, Component.translatable("cakemonu.quests.empty"), listX + 2, TOP + 2, 0xA0A0A0, true);
		}
		if (rows.size() > visible) {
			g.drawString(font, (listScroll + 1) + "-" + Math.min(rows.size(), listScroll + visible) + " / " + rows.size(), listX, bottom + 3,
					0x808080, false);
		}
		details.render(g, mouseX, mouseY, 0xC0101014);
	}

	/** The title with the count of each status after it. */
	static Component header(Component title) {
		Map<QuestStatus, Integer> counts = Quests.statuses().counts();
		MutableComponent head = title.copy().withStyle(ChatFormatting.BOLD).append(Component.literal("   ").withStyle(ChatFormatting.RESET));
		for (QuestStatus s : QuestStatus.values()) {
			head.append(Component.literal(s.mark + " " + counts.getOrDefault(s, 0) + "  ").withStyle(Style.EMPTY.withColor(s.color).withBold(false)));
		}
		return head;
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().setScreen(parent);
	}
}
