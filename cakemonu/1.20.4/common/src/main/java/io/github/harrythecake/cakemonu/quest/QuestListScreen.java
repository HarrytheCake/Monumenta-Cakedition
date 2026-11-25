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
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * {@code /cakemonu quests} without CakeBook (or {@code /cakemonu quests list}): every quest in a scrolling list (search,
 * status filter) and the chosen quest's details beside it, with the same one-press actions as the book: Track (CakeMap,
 * or coordinates in chat), Track in HUD (CakeUI), Wiki page (CakeWiki, else the browser after vanilla's confirm). A click
 * on a step with coordinates makes it what Track follows; a click on a prerequisite opens that quest.
 */
public final class QuestListScreen extends Screen {
	private static final int ROW = 11;
	private static final int TOP = 44;
	private static final int LINE = 10;

	/** The list's filter. */
	enum Filter {
		ALL, MAIN, AVAILABLE, DONE, LOCKED, UNKNOWN;

		Component label() {
			return Component.translatable("cakemonu.quests.filter." + name().toLowerCase(Locale.ROOT));
		}
	}

	/** One detail line; a click selects {@code quest} or makes {@code step} (-1 = giver) the place to track. */
	private record Detail(FormattedCharSequence text, @Nullable String quest, int step, @Nullable String url) {
		static final int NONE = Integer.MIN_VALUE;
	}

	private final @Nullable Screen parent;
	private static String query = "";
	private static Filter filter = Filter.ALL;
	private @Nullable Quest selected;
	private int selectedStep = -1;
	private final List<Quest> rows = new ArrayList<>();
	private final List<Detail> details = new ArrayList<>();
	private int listScroll;
	private int detailScroll;
	private int listX;
	private int listW;
	private int detailX;
	private int detailW;
	private int bottom;
	private EditBox search;
	private Button track;
	private Button hud;
	private Button wiki;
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
		detailX = listX + listW + 12;
		detailW = Math.max(80, width - detailX - 10);
		bottom = height - 42; // a line for the "1-14 / 180" count above the buttons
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
		int y = height - 26;
		int bw = Math.min(110, (width - 20 - 3 * 4) / 4);
		int x = width / 2 - (4 * bw + 3 * 4) / 2;
		track = addRenderableWidget(Button.builder(Component.empty(), b -> {
			if (selected != null) {
				QuestActions.track(selected, selectedStep);
			}
		}).bounds(x, y, bw, 20).build());
		hud = addRenderableWidget(Button.builder(Component.empty(), b -> {
			if (selected == null) {
				return;
			}
			if (isTracked()) {
				QuestActions.untrack();
			} else {
				QuestActions.trackHud(selected, selectedStep);
			}
		}).bounds(x + bw + 4, y, bw, 20).build());
		wiki = addRenderableWidget(Button.builder(Component.translatable("cakemonu.quests.action.wiki"), b -> openWiki())
				.bounds(x + 2 * (bw + 4), y, bw, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x + 3 * (bw + 4), y, bw, 20).build());
		refreshRows();
		select(selected, selectedStep);
	}

	private boolean isTracked() {
		QuestTracker t = QuestActions.tracker();
		return selected != null && selected.id().equals(t.quest()) && t.step() == selectedStep;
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
			if (keep && (q.isEmpty() || (quest.name() + " " + quest.giver() + " " + quest.town() + " " + quest.region()).toLowerCase(Locale.ROOT).contains(q))) {
				rows.add(quest);
			}
		}
		listScroll = Math.max(0, Math.min(listScroll, rows.size() - visibleRows()));
	}

	private int visibleRows() {
		return Math.max(1, (bottom - TOP) / ROW);
	}

	private void select(@Nullable Quest q, int step) {
		if (q != selected) {
			detailScroll = 0;
		}
		selected = q;
		selectedStep = q != null && q.place(step) != null ? step : -1;
		shownChange = changeCount();
		buildDetails();
		boolean place = selected != null && selected.place(selectedStep) != null;
		track.setMessage(Component.translatable(Bridges.mapAvailable() ? "cakemonu.quests.action.track" : "cakemonu.quests.action.coords"));
		track.active = place;
		track.setTooltip(Tooltip.create(Component.translatable(Bridges.mapAvailable() ? "cakemonu.quests.tip.track" : "cakemonu.quests.tip.coords")));
		hud.visible = Bridges.hudAvailable();
		hud.active = place;
		hud.setMessage(Component.translatable(isTracked() ? "cakemonu.quests.action.untrack" : "cakemonu.quests.action.hud"));
		wiki.active = selected != null;
		wiki.setTooltip(Tooltip.create(Component.translatable(Bridges.wikiAvailable() ? "cakemonu.quests.tip.wiki" : "cakemonu.quests.tip.browser")));
	}

	/** Changes when the statuses or the tracker change, so the screen shows them without reopening. */
	private static int changeCount() {
		QuestTracker t = QuestActions.tracker();
		return Quests.statuses().hashCode() * 31 + (t.quest() == null ? 0 : t.quest().hashCode()) * 7 + t.step();
	}

	private void openWiki() {
		if (selected == null) {
			return;
		}
		if (!QuestActions.openWiki(selected)) {
			ConfirmLinkScreen.confirmLinkNow(this, Quests.data().pageUrl(selected));
		}
	}

	// ---------------------------------------------------------------- details

	private void buildDetails() {
		details.clear();
		Quest q = selected;
		if (q == null) {
			add(Component.translatable("cakemonu.quests.pick").withStyle(ChatFormatting.GRAY), null, Detail.NONE, null);
			return;
		}
		QuestData data = Quests.data();
		QuestStatus st = Quests.status(q.id());
		add(Component.literal(q.name()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), null, Detail.NONE, null);
		MutableComponent status = Component.literal(st.mark + " ").append(Component.translatable(st.key())).withStyle(Style.EMPTY.withColor(st.color));
		if (q.main()) {
			status.append(Component.literal(" · ").withStyle(ChatFormatting.GRAY))
					.append(Component.translatable(q.mainOrder() >= 0 ? "cakemonu.quests.mainQuest" : "cakemonu.quests.specTrial").withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		add(status, null, Detail.NONE, null);
		if (!q.description().isEmpty()) {
			add(Component.literal(q.description()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), null, Detail.NONE, null);
		}
		if (!q.length().isEmpty() || !q.difficulty().isEmpty()) {
			add(label("cakemonu.quests.length").append(q.length().isEmpty() ? "?" : q.length()).append("  ")
					.append(label("cakemonu.quests.difficulty")).append(q.difficulty().isEmpty() ? "?" : q.difficulty()), null, Detail.NONE, null);
		}
		gap();
		String where = String.join(", ", java.util.stream.Stream.of(q.town(), q.region()).filter(s -> !s.isEmpty()).toList());
		MutableComponent giver = marker(-1).append(label("cakemonu.quests.giver"))
				.append(q.giver().isEmpty() ? Component.translatable("cakemonu.quests.giverUnknown") : Component.literal(q.giver()))
				.append(where.isEmpty() ? "" : " · " + where);
		if (q.giverPlace() != null) {
			giver.append(Component.literal("  " + q.giverPlace().coords()).withStyle(ChatFormatting.AQUA));
		}
		add(giver, null, q.giverPlace() != null ? -1 : Detail.NONE, null);
		if (!q.relatedPoi().isEmpty()) {
			add(label("cakemonu.quests.poi").append(q.relatedPoi()), null, Detail.NONE, null);
		}
		gap();
		add(heading("cakemonu.quests.prerequisites"), null, Detail.NONE, null);
		if (q.prerequisites().isEmpty() && q.requirements().isEmpty()) {
			add(Component.literal("  ").append(Component.translatable("cakemonu.quests.none")).withStyle(ChatFormatting.GRAY), null, Detail.NONE, null);
		}
		for (String id : q.prerequisites()) {
			Quest p = data.get(id);
			if (p != null) {
				add(questLine(p), p.id(), Detail.NONE, null);
			}
		}
		if (!q.requirements().isEmpty()) {
			add(Component.literal("  ").append(Component.translatable("cakemonu.quests.wikiSays")).append(" " + q.requirements())
					.withStyle(ChatFormatting.GRAY), null, Detail.NONE, null);
		}
		List<Quest> unlocks = data.unlockedBy(q.id());
		if (!unlocks.isEmpty()) {
			gap();
			add(heading("cakemonu.quests.unlocks"), null, Detail.NONE, null);
			for (Quest u : unlocks) {
				add(questLine(u), u.id(), Detail.NONE, null);
			}
		}
		gap();
		add(heading("cakemonu.quests.steps"), null, Detail.NONE, null);
		if (q.steps().isEmpty()) {
			add(Component.literal("  ").append(Component.translatable("cakemonu.quests.noSteps")).withStyle(ChatFormatting.GRAY), null, Detail.NONE, null);
		}
		for (int i = 0; i < q.steps().size(); i++) {
			Quest.Step s = q.steps().get(i);
			MutableComponent line = marker(i).append((i + 1) + ". " + s.text());
			if (s.place() != null) {
				line.append(Component.literal("  " + s.place().coords()).withStyle(ChatFormatting.AQUA));
			}
			add(line, null, s.place() != null ? i : Detail.NONE, null);
			for (String alt : s.alternatives()) {
				add(Component.literal("     ").append(Component.translatable("cakemonu.quests.or")).append(" " + alt).withStyle(ChatFormatting.GRAY),
						null, Detail.NONE, null);
			}
		}
		gap();
		add(heading("cakemonu.quests.rewards"), null, Detail.NONE, null);
		if (q.rewards().isEmpty()) {
			add(Component.literal("  ").append(Component.translatable("cakemonu.quests.none")).withStyle(ChatFormatting.GRAY), null, Detail.NONE, null);
		}
		for (String r : q.rewards()) {
			add(Component.literal("  - " + r), null, Detail.NONE, null);
		}
		gap();
		add(Component.translatable("cakemonu.quests.credit").append(" ")
				.append(Component.literal(q.page().isEmpty() ? q.name() : q.page()).withStyle(ChatFormatting.BLUE, ChatFormatting.UNDERLINE))
				.append(Component.literal(" (").append(Component.translatable("cakemonu.quests.revision", q.revid(), data.read()))
						.append(") · CC BY-SA 4.0")).withStyle(ChatFormatting.DARK_GRAY), null, Detail.NONE, data.pageUrl(q));
	}

	/** "▶ " before the place Track follows; an unstyled root, so what is appended keeps its own colour. */
	private MutableComponent marker(int step) {
		boolean on = selected != null && selected.place(step) != null && selectedStep == step;
		return Component.empty().append(Component.literal(on ? "▶ " : "  ").withStyle(ChatFormatting.YELLOW));
	}

	/** "Label " in grey on an unstyled root (values appended after it stay white). */
	private static MutableComponent label(String key) {
		return Component.empty().append(Component.translatable(key).withStyle(ChatFormatting.GRAY)).append(" ");
	}

	private static MutableComponent heading(String key) {
		return Component.translatable(key).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
	}

	private static MutableComponent questLine(Quest p) {
		QuestStatus s = Quests.status(p.id());
		return Component.literal("  " + s.mark + " ").withStyle(Style.EMPTY.withColor(s.color))
				.append(Component.literal(p.name()).withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE));
	}

	private void gap() {
		details.add(new Detail(FormattedCharSequence.EMPTY, null, Detail.NONE, null));
	}

	private void add(Component text, @Nullable String quest, int step, @Nullable String url) {
		for (FormattedCharSequence line : font.split(text, detailW)) {
			details.add(new Detail(line, quest, step, url));
		}
	}

	private int visibleDetailLines() {
		return Math.max(1, (bottom - TOP) / LINE);
	}

	// ---------------------------------------------------------------- input and drawing

	@Override
	public void tick() {
		super.tick();
		if (shownChange != changeCount()) {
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
		} else if (mouseX >= detailX && mouseX < detailX + detailW) {
			int i = detailScroll + (int) ((mouseY - TOP) / LINE);
			if (i >= 0 && i < details.size()) {
				Detail d = details.get(i);
				if (d.quest() != null) {
					Quest q = Quests.data().get(d.quest());
					if (q != null) {
						select(q, -1);
						scrollTo(q);
					}
					return true;
				}
				if (d.step() != Detail.NONE) {
					select(selected, d.step());
					return true;
				}
				if (d.url() != null) {
					ConfirmLinkScreen.confirmLinkNow(this, d.url());
					return true;
				}
			}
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
		if (mouseX < detailX) {
			listScroll = Math.max(0, Math.min(listScroll + d, rows.size() - visibleRows()));
		} else {
			detailScroll = Math.max(0, Math.min(detailScroll + d, details.size() - visibleDetailLines()));
		}
		return true;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		Map<QuestStatus, Integer> counts = Quests.statuses().counts();
		MutableComponent head = title.copy().withStyle(ChatFormatting.BOLD).append(Component.literal("   ").withStyle(ChatFormatting.RESET));
		for (QuestStatus s : QuestStatus.values()) {
			head.append(Component.literal(s.mark + " " + counts.getOrDefault(s, 0) + "  ").withStyle(Style.EMPTY.withColor(s.color).withBold(false)));
		}
		g.drawCenteredString(font, head, width / 2, 8, 0xFFFFFF);

		g.fill(listX - 2, TOP - 2, listX + listW + 2, bottom + 1, 0x80000000);
		g.fill(detailX - 4, TOP - 2, detailX + detailW + 2, bottom + 1, 0x60000000);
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
		int lines = visibleDetailLines();
		for (int i = 0; i < lines && detailScroll + i < details.size(); i++) {
			Detail d = details.get(detailScroll + i);
			int y = TOP + i * LINE;
			boolean clickable = d.quest() != null || d.step() != Detail.NONE || d.url() != null;
			if (clickable && mouseX >= detailX && mouseX < detailX + detailW && mouseY >= y && mouseY < y + LINE) {
				g.fill(detailX - 2, y - 1, detailX + detailW, y + LINE - 1, 0x30FFFFFF);
			}
			g.drawString(font, d.text(), detailX, y, 0xFFFFFF, true);
		}
		if (details.size() > lines) {
			g.drawString(font, "↕", detailX + detailW - 6, bottom + 3, 0x808080, false);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().setScreen(parent);
	}
}
