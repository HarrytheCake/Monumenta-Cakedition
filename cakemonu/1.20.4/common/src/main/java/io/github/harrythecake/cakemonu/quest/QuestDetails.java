package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * The chosen quest's details as a scrolling panel (shared by the flowchart and the list screen): status, giver, the
 * prerequisites and what it unlocks (each a click to that quest), steps (a click makes that step the place Track
 * follows), rewards and the wiki credit line (a click opens the page after vanilla's confirm).
 */
final class QuestDetails {
	static final int LINE = 10;

	/** One line; a click selects {@code quest}, makes {@code step} (-1 = giver) the place to track, or opens {@code url}. */
	record Detail(FormattedCharSequence text, @Nullable String quest, int step, @Nullable String url) {
		static final int NONE = Integer.MIN_VALUE;

		boolean clickable() {
			return quest != null || step != NONE || url != null;
		}
	}

	private final Font font;
	private final List<Detail> lines = new ArrayList<>();
	int x;
	int y;
	int w;
	int bottom;
	int scroll;
	private @Nullable Quest quest;
	private int step = -1;

	QuestDetails(Font font) {
		this.font = font;
	}

	void place(int x, int y, int w, int bottom) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.bottom = bottom;
	}

	boolean contains(double mx, double my) {
		return mx >= x - 4 && mx < x + w + 2 && my >= y - 2 && my < bottom + 1;
	}

	int visible() {
		return Math.max(1, (bottom - y) / LINE);
	}

	void scroll(int d) {
		scroll = Math.max(0, Math.min(scroll + d, lines.size() - visible()));
	}

	/** The detail line under the mouse, or null. */
	@Nullable Detail at(double mx, double my) {
		if (mx < x || mx >= x + w || my < y || my >= bottom) {
			return null;
		}
		int i = scroll + (int) ((my - y) / LINE);
		return i >= 0 && i < lines.size() ? lines.get(i) : null;
	}

	void render(GuiGraphics g, int mouseX, int mouseY, int background) {
		g.fill(x - 4, y - 2, x + w + 2, bottom + 1, background);
		int n = visible();
		for (int i = 0; i < n && scroll + i < lines.size(); i++) {
			Detail d = lines.get(scroll + i);
			int ly = y + i * LINE;
			if (d.clickable() && mouseX >= x && mouseX < x + w && mouseY >= ly && mouseY < ly + LINE) {
				g.fill(x - 2, ly - 1, x + w, ly + LINE - 1, 0x30FFFFFF);
			}
			g.drawString(font, d.text(), x, ly, 0xFFFFFF, true);
		}
		if (lines.size() > n) {
			g.drawString(font, "↕", x + w - 6, bottom + 3, 0x808080, false);
		}
	}

	/** Builds the lines for {@code q} (null = the "pick a quest" hint), {@code step} marked with ▶. */
	void build(@Nullable Quest q, int step) {
		if (q != quest) {
			scroll = 0;
		}
		quest = q;
		this.step = step;
		lines.clear();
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
		scroll = Math.max(0, Math.min(scroll, lines.size() - visible()));
	}

	/** "▶ " before the place Track follows; an unstyled root, so what is appended keeps its own colour. */
	private MutableComponent marker(int s) {
		boolean on = quest != null && quest.place(s) != null && step == s;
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
		lines.add(new Detail(FormattedCharSequence.EMPTY, null, Detail.NONE, null));
	}

	private void add(Component text, @Nullable String q, int s, @Nullable String url) {
		for (FormattedCharSequence line : font.split(text, Math.max(40, w))) {
			lines.add(new Detail(line, q, s, url));
		}
	}
}
