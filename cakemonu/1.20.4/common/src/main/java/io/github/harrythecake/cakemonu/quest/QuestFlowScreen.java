package io.github.harrythecake.cakemonu.quest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * {@code /cakemonu quests}: the quests as a flowchart ({@link QuestFlow}). Tabs: Main story, then each region. Boxes
 * are coloured by status (done green, available yellow, locked red, unknown grey; main quests have a gold edge); lines
 * run from each prerequisite to the quest that needs it. Click a box: its details on the right and every quest before
 * it lit up in gold (what it unlocks in aqua). Small boxes on the left are prerequisites from another tab (a click opens
 * them there). Drag to move, scroll to zoom, search with Enter to jump. Buttons: Track, Track in HUD, Wiki, Stop all
 * tracking, Done.
 */
public final class QuestFlowScreen extends Screen {
	private static final int PAD = 8;
	private static final double MIN_ZOOM = 0.35;
	private static final double MAX_ZOOM = 2;
	private static final Map<String, QuestFlow.Graph> GRAPHS = new HashMap<>();
	/** Per view: x offset, y offset, zoom (kept while the game runs). */
	private static final Map<String, double[]> VIEW_STATE = new HashMap<>();
	private static String view = QuestFlow.MAIN;
	private static String query = "";

	private final @Nullable Screen parent;
	private @Nullable Quest selected;
	private int selectedStep = -1;
	private Set<String> before = Set.of();
	private QuestFlow.Graph graph;
	private QuestDetails details;
	private QuestButtons buttons;
	private EditBox search;
	private final List<Button> tabs = new ArrayList<>();
	private int cx0;
	private int cy0;
	private int cx1;
	private int cy1;
	private boolean pressed;
	private boolean dragging;
	private double pressX;
	private double pressY;
	private int shownChange;
	private @Nullable Quest centerOn;
	/** Where the "drag to move" hint goes: left of the search box (narrow windows) or under the canvas. */
	private int hintX;
	private int hintY;
	private int hintRoom;

	public QuestFlowScreen(@Nullable Screen parent, @Nullable Quest select) {
		super(Component.translatable("cakemonu.quests.flow.title"));
		this.parent = parent;
		this.selected = select;
		if (select != null) {
			view = QuestFlow.inView(select, view) ? view : QuestFlow.home(select);
			centerOn = select;
		}
	}

	@Override
	protected void init() {
		tabs.clear();
		int panelW = Math.max(140, Math.min(230, width * 32 / 100));
		boolean wide = width >= 600;
		int tabsY = 18;
		int x = PAD;
		for (String v : QuestFlow.views(Quests.data())) {
			Component label = viewLabel(v);
			int w = font.width(label) + 12;
			Button b = Button.builder(label, btn -> show(v, null)).bounds(x, tabsY, w, 18).build();
			b.active = !v.equals(view);
			tabs.add(addRenderableWidget(b));
			x += w + 2;
		}
		int searchW = 100;
		int listW = Math.max(40, font.width(Component.translatable("cakemonu.quests.flow.list")) + 12);
		int sy = wide ? tabsY : tabsY + 21;
		int sx = width - PAD - listW - 4 - searchW;
		search = new EditBox(font, sx, sy + 1, searchW, 16, Component.translatable("cakemonu.quests.search"));
		search.setHint(Component.translatable("cakemonu.quests.search").withStyle(ChatFormatting.DARK_GRAY));
		search.setValue(query);
		search.setResponder(t -> query = t);
		search.setTooltip(Tooltip.create(Component.translatable("cakemonu.quests.flow.searchTip")));
		addRenderableWidget(search);
		addRenderableWidget(Button.builder(Component.translatable("cakemonu.quests.flow.list"),
						b -> Minecraft.getInstance().setScreen(new QuestListScreen(parent, selected)))
				.bounds(width - PAD - listW, sy, listW, 18)
				.tooltip(Tooltip.create(Component.translatable("cakemonu.quests.flow.listTip"))).build());
		cx0 = PAD;
		cy0 = sy + 22;
		cx1 = width - PAD - panelW - 10;
		Component hint = Component.translatable("cakemonu.quests.flow.hint");
		if (!wide && sx - PAD - 6 >= font.width(hint)) {
			hintX = PAD;
			hintY = sy + 5;
			hintRoom = sx - PAD - 6;
			cy1 = height - 32;
		} else {
			hintX = cx0 + 2;
			cy1 = height - 42;
			hintY = cy1 + 3;
			hintRoom = cx1 - cx0;
		}
		details = new QuestDetails(font);
		details.place(cx1 + 10, cy0, panelW, cy1);
		buttons = new QuestButtons(this, this::addRenderableWidget, () -> selected, () -> selectedStep, this::onClose);
		buttons.layout(width, height - 26);
		graph = graph(view);
		if (centerOn != null) {
			center(centerOn);
			centerOn = null;
		}
		select(selected, selectedStep);
	}

	private static QuestFlow.Graph graph(String v) {
		return GRAPHS.computeIfAbsent(v, k -> QuestFlow.layout(Quests.data(), k));
	}

	private static Component viewLabel(String v) {
		return QuestFlow.MAIN.equals(v) ? Component.translatable("cakemonu.quests.flow.main") : Component.literal(v);
	}

	/** Switches the tab (and selects/centres {@code q} when given). */
	private void show(String v, @Nullable Quest q) {
		view = v;
		if (q != null) {
			selected = q;
			selectedStep = -1;
			centerOn = q;
		}
		rebuildWidgets();
	}

	private double[] state() {
		return VIEW_STATE.computeIfAbsent(view, k -> new double[] {10, 10, 1});
	}

	private void center(Quest q) {
		int i = graph.indexOf(q.id());
		if (i < 0) {
			return;
		}
		QuestFlow.Node n = graph.nodes().get(i);
		double[] s = state();
		s[0] = (cx1 - cx0) / 2.0 - (n.x() + n.w() / 2.0) * s[2];
		s[1] = (cy1 - cy0) / 2.0 - (n.y() + n.h() / 2.0) * s[2];
	}

	private void select(@Nullable Quest q, int step) {
		selected = q;
		selectedStep = q != null && q.place(step) != null ? step : -1;
		before = q == null ? Set.of() : QuestFlow.ancestors(Quests.data(), q.id());
		shownChange = QuestButtons.changeCount();
		details.build(selected, selectedStep);
		buttons.refresh();
	}

	/** Opens a quest picked somewhere else (details link, search): in this tab when it is here, else in its home tab. */
	private void open(Quest q) {
		if (QuestFlow.inView(q, view)) {
			select(q, -1);
			center(q);
		} else {
			show(QuestFlow.home(q), q);
		}
	}

	/** Enter in the search box: the next quest whose name, giver, town or region contains the text (this tab first). */
	private void jumpToMatch() {
		String q = query.strip().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) {
			return;
		}
		List<Quest> order = new ArrayList<>();
		for (QuestFlow.Node n : graph.nodes()) {
			Quest quest = Quests.data().get(n.quest());
			if (!n.stub() && quest != null) {
				order.add(quest);
			}
		}
		order.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
		List<Quest> rest = new ArrayList<>(Quests.data().all());
		rest.removeAll(order);
		order.addAll(rest);
		int start = selected == null ? 0 : order.indexOf(selected) + 1;
		for (int k = 0; k < order.size(); k++) {
			Quest cand = order.get((start + k) % order.size());
			if (QuestButtons.matches(cand, q)) {
				open(cand);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- input

	@Override
	public void tick() {
		super.tick();
		if (shownChange != QuestButtons.changeCount()) {
			select(selected, selectedStep);
		}
	}

	private boolean inCanvas(double mx, double my) {
		return mx >= cx0 && mx < cx1 && my >= cy0 && my < cy1;
	}

	private double gx(double mx) {
		double[] s = state();
		return (mx - cx0 - s[0]) / s[2];
	}

	private double gy(double my) {
		double[] s = state();
		return (my - cy0 - s[1]) / s[2];
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (inCanvas(mouseX, mouseY) && (button == 0 || button == 1)) {
			pressed = true;
			dragging = false;
			pressX = mouseX;
			pressY = mouseY;
			setFocused(null);
			return true;
		}
		QuestDetails.Detail d = details.at(mouseX, mouseY);
		if (button != 0 || d == null) {
			return false;
		}
		if (d.quest() != null) {
			Quest q = Quests.data().get(d.quest());
			if (q != null) {
				open(q);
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

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
		if (pressed) {
			if (Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 3) {
				dragging = true;
			}
			if (dragging) {
				double[] s = state();
				s[0] += dx;
				s[1] += dy;
			}
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (pressed) {
			pressed = false;
			if (!dragging && inCanvas(mouseX, mouseY)) {
				QuestFlow.Node n = graph.at(gx(mouseX), gy(mouseY));
				Quest q = n == null ? null : Quests.data().get(n.quest());
				if (q != null && n.stub()) {
					show(QuestFlow.home(q), q);
				} else {
					select(q, -1);
				}
			}
			dragging = false;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (inCanvas(mouseX, mouseY)) {
			double[] s = state();
			double zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, s[2] * (scrollY > 0 ? 1.15 : 1 / 1.15)));
			double gxm = gx(mouseX);
			double gym = gy(mouseY);
			s[2] = zoom;
			s[0] = mouseX - cx0 - gxm * zoom;
			s[1] = mouseY - cy0 - gym * zoom;
			return true;
		}
		if (details.contains(mouseX, mouseY)) {
			details.scroll((int) -Math.signum(scrollY) * 3);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (search.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
			jumpToMatch();
			return true;
		}
		if (!search.isFocused()) {
			double[] s = state();
			int step = (mods & GLFW.GLFW_MOD_SHIFT) != 0 ? 120 : 40;
			switch (key) {
				case GLFW.GLFW_KEY_LEFT -> s[0] += step;
				case GLFW.GLFW_KEY_RIGHT -> s[0] -= step;
				case GLFW.GLFW_KEY_UP -> s[1] += step;
				case GLFW.GLFW_KEY_DOWN -> s[1] -= step;
				default -> {
					return super.keyPressed(key, scan, mods);
				}
			}
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, QuestListScreen.header(title), width / 2, 5, 0xFFFFFF);
		g.fill(cx0 - 1, cy0 - 1, cx1 + 1, cy1 + 1, 0xFF505050);
		g.fill(cx0, cy0, cx1, cy1, 0xC0101014);
		g.enableScissor(cx0, cy0, cx1, cy1);
		drawGraph(g);
		g.disableScissor();
		details.render(g, mouseX, mouseY, 0xC0101014);
		if (inCanvas(mouseX, mouseY) && !dragging) {
			QuestFlow.Node n = graph.at(gx(mouseX), gy(mouseY));
			Quest q = n == null ? null : Quests.data().get(n.quest());
			if (q != null) {
				g.renderComponentTooltip(font, tooltip(q, n.stub()), mouseX, mouseY);
			}
		}
		if (graph.nodes().isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakemonu.quests.empty"), (cx0 + cx1) / 2, (cy0 + cy1) / 2, 0xA0A0A0);
		} else {
			Component hint = Component.translatable("cakemonu.quests.flow.hint");
			if (font.width(hint) <= hintRoom) {
				g.drawString(font, hint, hintX, hintY, 0x909090, false);
			}
		}
	}

	private List<Component> tooltip(Quest q, boolean stub) {
		List<Component> lines = new ArrayList<>();
		QuestStatus s = Quests.status(q.id());
		lines.add(Component.literal(q.name()).withStyle(ChatFormatting.GOLD));
		lines.add(Component.literal(s.mark + " ").append(Component.translatable(s.key())).withStyle(Style.EMPTY.withColor(s.color)));
		String where = String.join(", ", java.util.stream.Stream.of(q.giver(), q.town(), q.region()).filter(t -> !t.isEmpty()).toList());
		if (!where.isEmpty()) {
			lines.add(Component.literal(where).withStyle(ChatFormatting.GRAY));
		}
		lines.add(Component.translatable(stub ? "cakemonu.quests.flow.stubTip" : "cakemonu.quests.flow.nodeTip", viewLabel(QuestFlow.home(q)))
				.withStyle(ChatFormatting.DARK_GRAY));
		return lines;
	}

	private void drawGraph(GuiGraphics g) {
		double[] st = state();
		double ox = cx0 + st[0];
		double oy = cy0 + st[1];
		double z = st[2];
		List<QuestFlow.Node> nodes = graph.nodes();
		String q = query.strip().toLowerCase(Locale.ROOT);
		String sel = selected == null ? null : selected.id();
		// lines first (boxes cover them), plain ones before lit ones
		for (int pass = 0; pass < 2; pass++) {
			for (QuestFlow.Edge e : graph.edges()) {
				QuestFlow.Node a = nodes.get(e.from());
				QuestFlow.Node b = nodes.get(e.to());
				int color = edgeColor(a, b, sel);
				boolean lit = color == LIT_BEFORE || color == LIT_AFTER;
				if (lit != (pass == 1)) {
					continue;
				}
				int x0 = (int) Math.round(ox + (a.x() + a.w()) * z);
				int y0 = (int) Math.round(oy + (a.y() + a.h() / 2.0) * z);
				int x1 = (int) Math.round(ox + b.x() * z);
				int y1 = (int) Math.round(oy + (b.y() + b.h() / 2.0) * z);
				int mid = (int) Math.round(ox + (b.x() - QuestFlow.GAP_X / 2.0) * z);
				if (mid < x0) {
					mid = x0 + 2;
				}
				int t = lit ? 2 : 1;
				hLine(g, x0, mid, y0, t, color);
				vLine(g, mid, y0, y1, t, color);
				hLine(g, mid, x1 - 1, y1, t, color);
				// arrow head
				g.fill(x1 - 4, y1 - 2, x1 - 2, y1 + 2 + (t - 1), color);
				g.fill(x1 - 2, y1 - 1, x1, y1 + 1 + (t - 1), color);
			}
		}
		if (graph.gridTop() >= 0) {
			g.pose().pushPose();
			g.pose().translate(ox, oy + graph.gridTop() * z, 0);
			g.pose().scale((float) z, (float) z, 1);
			g.drawString(font, Component.translatable("cakemonu.quests.flow.unlinked"), 0, 2, 0x909090, false);
			g.pose().popPose();
		}
		for (QuestFlow.Node n : nodes) {
			int x0 = (int) Math.round(ox + n.x() * z);
			int y0 = (int) Math.round(oy + n.y() * z);
			int x1 = (int) Math.round(ox + (n.x() + n.w()) * z);
			int y1 = (int) Math.round(oy + (n.y() + n.h()) * z);
			if (x1 < cx0 || x0 > cx1 || y1 < cy0 || y0 > cy1) {
				continue;
			}
			Quest quest = Quests.data().get(n.quest());
			if (quest == null) {
				continue;
			}
			QuestStatus s = Quests.status(quest.id());
			boolean match = !q.isEmpty() && QuestButtons.matches(quest, q);
			boolean dim = !q.isEmpty() && !match;
			int bg = n.stub() ? 0xD0202024 : switch (s) {
				case DONE -> 0xE0183418;
				case AVAILABLE -> 0xE0383210;
				case LOCKED -> 0xE0381414;
				case UNKNOWN -> 0xE0282830;
			};
			int edge;
			int w = 1;
			if (quest.id().equals(sel) && !n.stub()) {
				edge = 0xFFFFFFFF;
				w = 2;
			} else if (before.contains(quest.id())) {
				edge = LIT_BEFORE;
				w = 2;
			} else if (sel != null && quest.prerequisites().contains(sel)) {
				edge = LIT_AFTER;
				w = 2;
			} else if (match) {
				edge = 0xFFFF55FF;
				w = 2;
			} else if (quest.main() && !n.stub()) {
				edge = 0xFFC8A040;
			} else {
				edge = 0xFF000000 | dimmed(s.color);
			}
			if (dim) {
				bg = (bg & 0x00FFFFFF) | 0x70000000;
				edge = (edge & 0x00FFFFFF) | 0x60000000;
			}
			g.fill(x0, y0, x1, y1, edge);
			g.fill(x0 + w, y0 + w, x1 - w, y1 - w, bg);
			if (z < 0.45) {
				continue;  // too small to read: boxes and lines only
			}
			float ts = n.stub() ? 0.75f : 1f;
			g.pose().pushPose();
			g.pose().translate(ox + (n.x() + 3) * z, oy + (n.y() + (n.h() - 8 * ts) / 2.0) * z, 0);
			g.pose().scale((float) (z * ts), (float) (z * ts), 1);
			int room = (int) ((n.w() - 6) / ts);
			String mark = n.stub() ? "↳ " : s.mark + " ";
			int markColor = n.stub() ? 0x909090 : s.color;
			g.drawString(font, mark, 0, 0, dim ? 0x606060 : markColor, false);
			int mw = font.width(mark);
			String name = n.stub() ? quest.name() + " · " + QuestFlow.home(quest) : quest.name();
			FormattedCharSequence text = FormattedCharSequence.forward(fit(name, room - mw), Style.EMPTY);
			int color = dim ? 0x707070 : n.stub() ? 0xB0B0B0 : quest.main() ? 0xFFE080 : 0xFFFFFF;
			g.drawString(font, text, mw, 0, color, false);
			g.pose().popPose();
		}
	}

	private static final int LIT_BEFORE = 0xFFFFC828;
	private static final int LIT_AFTER = 0xFF55FFFF;

	private int edgeColor(QuestFlow.Node a, QuestFlow.Node b, @Nullable String sel) {
		if (sel != null) {
			boolean target = b.quest().equals(sel) || before.contains(b.quest());
			if (target && (a.quest().equals(sel) || before.contains(a.quest()))) {
				return LIT_BEFORE;
			}
			if (a.quest().equals(sel) && !a.stub()) {
				return LIT_AFTER;
			}
		}
		return Quests.status(a.quest()) == QuestStatus.DONE ? 0xFF3C8C3C : 0xFF707070;
	}

	private String fit(String s, int room) {
		if (font.width(s) <= room) {
			return s;
		}
		return font.plainSubstrByWidth(s, Math.max(0, room - font.width("…"))) + "…";
	}

	private static int dimmed(int rgb) {
		int r = (rgb >> 16 & 0xFF) * 3 / 4;
		int gr = (rgb >> 8 & 0xFF) * 3 / 4;
		int b = (rgb & 0xFF) * 3 / 4;
		return r << 16 | gr << 8 | b;
	}

	private static void hLine(GuiGraphics g, int x0, int x1, int y, int t, int color) {
		g.fill(Math.min(x0, x1), y, Math.max(x0, x1) + 1, y + t, color);
	}

	private static void vLine(GuiGraphics g, int x, int y0, int y1, int t, int color) {
		g.fill(x, Math.min(y0, y1), x + t, Math.max(y0, y1) + 1, color);
	}

	/** Vanilla's background, a little darker (the world behind the panel made the text hard to read). */
	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.renderBackground(g, mouseX, mouseY, delta);
		g.fill(0, 0, width, height, 0x50000000);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().setScreen(parent);
	}

	/** For the self-test: the tab shown, the graph, the chosen quest. */
	public String view() {
		return view;
	}

	public QuestFlow.Graph shownGraph() {
		return graph;
	}

	public @Nullable Quest chosen() {
		return selected;
	}

	/** For the self-test: switch tabs as a tab button does. */
	public void showView(String v) {
		show(v, null);
	}

	/** For the self-test: a click on the canvas at a node's centre, as a player would (press + release). */
	public boolean clickNode(String questId) {
		int i = graph.indexOf(questId);
		if (i < 0) {
			return false;
		}
		QuestFlow.Node n = graph.nodes().get(i);
		center(Quests.data().get(questId));
		double[] s = state();
		double mx = cx0 + s[0] + (n.x() + n.w() / 2.0) * s[2];
		double my = cy0 + s[1] + (n.y() + n.h() / 2.0) * s[2];
		mouseClicked(mx, my, 0);
		mouseReleased(mx, my, 0);
		return selected != null && selected.id().equals(questId);
	}
}
