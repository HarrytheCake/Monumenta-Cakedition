package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.model.LayoutInfo;
import io.github.harrythecake.cakeui.platform.Services;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * CakeUI's settings (Mod Menu): the layout list (every folder in cakeseries/cakeui/layouts/ with its preview, name and
 * description, plus "Vanilla (no layout)"; a click makes one the active layout), dev mode, button ids,
 * reload, the layouts folder and the editors. Every change is saved and applied at once, so the result shows
 * straight away.
 */
public final class ConfigScreen extends Screen {
	/** A row: preview box (GUI px) and row height. */
	static final int THUMB_W = 56;
	static final int THUMB_H = 32;
	static final int ROW_H = 36;

	private final Screen parent;
	private final LayoutPreviews previews = new LayoutPreviews();
	private LayoutList list;
	private double listScroll;
	/** A row clicked this frame: applied on the next tick (a reload lays this screen out again). */
	private String pending;
	private int statusY;

	public ConfigScreen(Screen parent) {
		super(Component.translatable("cakeui.config.title"));
		this.parent = parent;
	}

	private static Path gameDir() {
		return Services.PLATFORM.gameDir();
	}

	private static Path layoutsFolder() {
		return LayoutInfo.layoutsFolder(gameDir());
	}

	private static Component layoutName(String path) {
		int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
		return Component.literal(path.substring(slash + 1));
	}

	@Override
	protected void init() {
		Config config = Ui.config();
		boolean first = list == null;
		if (!first) {
			listScroll = list.getScrollAmount();
		}
		previews.forgetTimes();
		int w = Math.min(width - 16, 420);
		int x = (width - w) / 2;
		boolean hint = !Ui.problems().isEmpty();
		int doneY = height - 24;
		statusY = doneY - 13 - (hint ? 10 : 0);
		int row2 = statusY - 24;
		int row1 = row2 - 22;
		int listTop = 20;
		int listBottom = row1 - 4;

		list = new LayoutList(minecraft, w, Math.max(ROW_H, listBottom - listTop), listTop);
		list.setX(x);
		String lang = minecraft.getLanguageManager().getSelected();
		LayoutEntry active = null;
		LayoutEntry vanilla = new LayoutEntry(null);
		list.add(vanilla);
		if (config.layoutPath.isEmpty()) {
			active = vanilla;
		}
		List<LayoutInfo> infos = LayoutInfo.list(gameDir(), config.layoutPath, lang);
		for (LayoutInfo info : infos) {
			LayoutEntry e = new LayoutEntry(info);
			list.add(e);
			if (LayoutInfo.isCurrent(info, gameDir(), config.layoutPath)) {
				active = e;
			}
		}
		if (infos.isEmpty()) {
			list.add(new HintEntry());
		}
		list.setSelected(active);
		list.setScrollAmount(listScroll);
		if (first && active != null) {
			list.ensureVisibleForTest(active); // the layout in use is on screen when the settings open
		}
		addRenderableWidget(list);

		CycleButton<Boolean> dev = CycleButton.onOffBuilder(config.devMode)
				.withTooltip(v -> Tooltip.create(Component.translatable("cakeui.config.devMode.tooltip")))
				.create(0, 0, 100, 20, Component.translatable("cakeui.config.devMode"), (b, value) -> apply(c -> c.devMode = value));
		CycleButton<Boolean> ids = CycleButton.onOffBuilder(config.showButtonIds)
				.withTooltip(v -> Tooltip.create(Component.translatable("cakeui.config.buttonIds.tooltip")))
				.create(0, 0, 100, 20, Component.translatable("cakeui.config.buttonIds"), (b, value) -> apply(c -> c.showButtonIds = value));
		ids.active = config.devMode;
		Button reload = Button.builder(Component.translatable("cakeui.config.reload"), b -> Ui.reload())
				.tooltip(Tooltip.create(Component.translatable("cakeui.config.reload.tooltip"))).build();
		Button folder = Button.builder(Component.translatable("cakeui.config.openFolder"), b -> openFolder()).build();
		row(x, row1, w, dev, ids, reload, folder);

		boolean world = minecraft.level != null;
		boolean inWorld = world && minecraft.player != null;
		Button editHud = Button.builder(Component.translatable("cakeui.config.editHud"), b -> minecraft.setScreen(new HudEditorScreen(this))).build();
		editHud.active = world;
		// E6: the same editor on the other screens CakeUI redraws (pause menu and inventory need a world)
		Button main = Button.builder(Component.translatable("cakeui.config.editMainMenu"),
				b -> HudEditorScreen.openFor(new net.minecraft.client.gui.screens.TitleScreen())).build();
		Button pause = Button.builder(Component.translatable("cakeui.config.editPause"),
				b -> HudEditorScreen.openFor(new net.minecraft.client.gui.screens.PauseScreen(true))).build();
		Button inv = Button.builder(Component.translatable("cakeui.config.editInventory"),
				b -> HudEditorScreen.openFor(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player))).build();
		Button loading = Button.builder(Component.translatable("cakeui.config.editLoading"), b -> HudEditorScreen.openFor(ScreenEditTargets.loadingPreview())).build();
		pause.active = inWorld;
		inv.active = inWorld;
		for (Button b : List.of(editHud, pause, inv)) {
			if (!b.active) {
				b.setTooltip(Tooltip.create(Component.translatable("cakeui.config.editHud.noWorld")));
			}
		}
		row(x, row2, w, editHud, main, pause, inv, loading);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 100, doneY, 200, 20).build());
	}

	/** Puts widgets side by side in one row {@code w} wide, each as wide as its label needs (shared out to fill the row). */
	private void row(int x, int y, int w, AbstractWidget... widgets) {
		int gap = 3;
		int[] natural = new int[widgets.length];
		int sum = 0;
		for (int i = 0; i < widgets.length; i++) {
			natural[i] = font.width(widgets[i].getMessage()) + (widgets[i] instanceof CycleButton<?> ? 22 : 12);
			sum += natural[i];
		}
		double scale = (w - gap * (widgets.length - 1)) / (double) Math.max(1, sum);
		int at = x;
		for (int i = 0; i < widgets.length; i++) {
			int bw = i == widgets.length - 1 ? x + w - at : (int) Math.floor(natural[i] * scale);
			widgets[i].setX(at);
			widgets[i].setY(y);
			widgets[i].setWidth(bw);
			at += bw + gap;
			addRenderableWidget(widgets[i]);
		}
	}

	/** Changes a setting, saves the file and loads the layout again (which also lays this screen out again). */
	private void apply(java.util.function.Consumer<Config> change) {
		Config config = Ui.config();
		change.accept(config);
		config.save();
		Ui.reload();
	}

	/** A row was clicked or Enter pressed: that layout becomes the active one (on the next tick). */
	void choose(String layoutPath) {
		if (!layoutPath.equals(Ui.config().layoutPath)) {
			pending = layoutPath;
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (pending != null) {
			String path = pending;
			pending = null;
			listScroll = list.getScrollAmount();
			apply(c -> c.layoutPath = path);
		}
	}

	private static void openFolder() {
		Path folder = layoutsFolder();
		try {
			Files.createDirectories(folder);
		} catch (IOException e) {
			CakeUI.LOGGER.warn("CakeUI: could not create {}", folder, e);
		}
		Util.getPlatform().openFile(folder.toFile());
	}

	/** What the active layout is doing, under the buttons. */
	private Component status() {
		String path = Ui.config().layoutPath;
		if (path.isEmpty()) {
			return Component.translatable("cakeui.config.status.none");
		}
		int problems = Ui.problems().size();
		if (Ui.keptPrevious()) {
			return Component.translatable("cakeui.config.status.kept", Ui.problemsLayoutName(), problems);
		}
		if (Ui.renderer() == null) {
			return Component.translatable("cakeui.config.status.failed", layoutName(path), problems);
		}
		return Component.translatable("cakeui.config.status.loaded", Ui.renderer().layout.name, problems);
	}

	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredString(font, title, width / 2, 6, 0xFFFFFF);
		Component status = status();
		int sw = font.width(status);
		int max = width - 16;
		if (sw > max) {
			context.drawCenteredString(font, Component.literal(font.plainSubstrByWidth(status.getString(), max - font.width("…")) + "…"), width / 2, statusY, 0xFFFFFF);
		} else {
			context.drawCenteredString(font, status, width / 2, statusY, 0xFFFFFF);
		}
		if (!Ui.problems().isEmpty()) {
			context.drawCenteredString(font, Component.translatable("cakeui.config.status.hint"), width / 2, statusY + 10, 0xA0A0A0);
		}
	}

	@Override
	public void removed() {
		previews.close();
		super.removed();
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	// ---- self-test ----

	/** The list's layout paths in order ("" = vanilla), for the self-test. */
	List<String> rowsForTest() {
		List<String> out = new ArrayList<>();
		for (Row r : list.children()) {
			if (r instanceof LayoutEntry e) {
				out.add(e.path());
			}
		}
		return out;
	}

	/** Clicks the row of a layout path as a player would (its centre), for the self-test; false if it isn't on screen. */
	boolean clickRowForTest(String path) {
		for (int i = 0; i < list.children().size(); i++) {
			if (list.children().get(i) instanceof LayoutEntry e && e.path().equals(path)) {
				list.ensureVisibleForTest(e);
				int top = list.rowTop(i);
				double mx = list.getRowLeft() + 80;
				double my = top + ROW_H / 2.0 - 2;
				if (my < list.getY() || my > list.getBottom()) {
					return false;
				}
				boolean taken = mouseClicked(mx, my, 0);
				mouseReleased(mx, my, 0);
				return taken;
			}
		}
		return false;
	}

	/** Previews on the GPU now (self-test). */
	int previewsLoadedForTest() {
		return previews.loadedCount();
	}

	// ---- the list ----

	abstract static class Row extends ObjectSelectionList.Entry<Row> {
	}

	final class LayoutList extends ObjectSelectionList<Row> {
		LayoutList(Minecraft mc, int w, int h, int top) {
			super(mc, w, h, top, ROW_H);
			setRenderBackground(false);
		}

		void add(Row row) {
			addEntry(row);
		}

		int rowTop(int index) {
			return getRowTop(index);
		}

		/** Scrolls so the row is on screen (first opening; the self-test's clicks). */
		void ensureVisibleForTest(Row row) {
			ensureVisible(row);
		}

		@Override
		public int getRowWidth() {
			return width - 14;
		}

		@Override
		protected int getScrollbarPosition() {
			return getX() + width - 7;
		}

		@Override
		public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
			g.fill(getX(), getY(), getRight(), getBottom(), 0x90000000);
			g.fill(getX(), getY(), getRight(), getY() + 1, 0x40FFFFFF);
			g.fill(getX(), getBottom() - 1, getRight(), getBottom(), 0x40FFFFFF);
			super.renderWidget(g, mouseX, mouseY, delta);
		}
	}

	/** One layout, or (info null) "Vanilla (no layout)". */
	final class LayoutEntry extends Row {
		private final LayoutInfo info;

		LayoutEntry(LayoutInfo info) {
			this.info = info;
		}

		String path() {
			return info == null ? "" : info.path();
		}

		private boolean isActive() {
			Config c = Ui.config();
			return info == null ? c.layoutPath.isEmpty() : LayoutInfo.isCurrent(info, gameDir(), c.layoutPath);
		}

		private Component name() {
			return info == null ? Component.translatable("cakeui.config.layouts.vanilla") : Component.literal(info.name());
		}

		@Override
		public Component getNarration() {
			return Component.translatable("narrator.select", name());
		}

		@Override
		public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float delta) {
			Font font = ConfigScreen.this.font;
			if (hovered) {
				g.fill(left - 2, top - 2, left + width - 2, top + height + 2, 0x18FFFFFF);
			}
			boolean active = isActive();
			// preview box
			int bx = left;
			int by = top;
			g.fill(bx, by, bx + THUMB_W, by + THUMB_H, 0xFF101114);
			drawPreview(g, bx, by);
			int border = active ? 0xFFFFB000 : 0x50FFFFFF;
			g.renderOutline(bx - 1, by - 1, THUMB_W + 2, THUMB_H + 2, border);

			int tx = left + THUMB_W + 6;
			int tw = width - THUMB_W - 10;
			// line 1: name, author, "In use"
			int right = tx + tw;
			if (active) {
				Component use = Component.translatable("cakeui.config.layouts.active");
				int uw = font.width(use);
				g.fill(right - uw - 6, top, right, top + 11, 0xFFFFB000);
				g.drawString(font, use, right - uw - 3, top + 2, 0xFF1B1F2A, false);
				right -= uw + 10;
			}
			Component name = name();
			int nameW = Math.min(font.width(name), right - tx);
			g.drawString(font, clip(font, name.getString(), right - tx), tx, top + 2, 0xFFFFFF);
			if (info != null && !info.author().isEmpty() && nameW + 8 < right - tx) {
				String byAuthor = Component.translatable("cakeui.config.layouts.by", info.author()).getString();
				g.drawString(font, clip(font, byAuthor, right - tx - nameW - 6), tx + nameW + 6, top + 2, 0x909090);
			}
			// lines 2 and 3: problem, description, or where the folder is
			List<FormattedCharSequence> lines = new ArrayList<>();
			if (info != null && info.problem() != null) {
				lines.add(Component.translatable("cakeui.config.layouts.problem." + info.problem(), info.detail())
						.withStyle(ChatFormatting.RED).getVisualOrderText());
			}
			String desc = info == null ? Component.translatable("cakeui.config.layouts.vanilla.description").getString() : info.description();
			if (!desc.isEmpty()) {
				List<FormattedCharSequence> wrapped = font.split(FormattedText.of(desc), tw);
				int room = 2 - lines.size();
				for (int i = 0; i < Math.min(room, wrapped.size()); i++) {
					if (i == room - 1 && wrapped.size() > room) {
						// the last line that fits: cut and mark that there is more
						lines.add(FormattedCharSequence.forward(clip(font, plain(wrapped.get(i)) + "…", tw), net.minecraft.network.chat.Style.EMPTY));
					} else {
						lines.add(wrapped.get(i));
					}
				}
			} else if (info != null && lines.isEmpty()) {
				lines.add(FormattedCharSequence.forward(clip(font, info.path(), tw), net.minecraft.network.chat.Style.EMPTY));
			}
			for (int i = 0; i < lines.size(); i++) {
				g.drawString(font, lines.get(i), tx, top + 13 + i * 10, info == null || !info.description().isEmpty() ? 0xA8A8A8 : 0x707070, false);
			}
		}

		private void drawPreview(GuiGraphics g, int bx, int by) {
			double scale = minecraft.getWindow().getGuiScale();
			int boxW = (int) Math.round(THUMB_W * scale);
			int boxH = (int) Math.round(THUMB_H * scale);
			LayoutPreviews.Tex tex = info == null ? null : previews.get(info.preview(), boxW, boxH);
			if (tex == null) {
				// no preview (yet): an icon
				ItemStack icon = new ItemStack(info == null ? Items.GRASS_BLOCK : Items.CAKE);
				g.renderItem(icon, bx + THUMB_W / 2 - 8, by + THUMB_H / 2 - 8);
				return;
			}
			g.pose().pushPose();
			// centred in the box, drawn 1:1 in real pixels
			g.pose().translate(bx + (THUMB_W - tex.width() / scale) / 2.0, by + (THUMB_H - tex.height() / scale) / 2.0, 0);
			g.pose().scale((float) (1 / scale), (float) (1 / scale), 1);
			g.blit(tex.id(), 0, 0, tex.width(), tex.height(), 0, 0, tex.width(), tex.height(), tex.width(), tex.height());
			g.pose().popPose();
		}

		@Override
		public boolean mouseClicked(double mouseX, double mouseY, int button) {
			if (button != 0) {
				return false;
			}
			list.setSelected(this);
			choose(path());
			return true;
		}

		@Override
		public boolean keyPressed(int key, int scan, int mods) {
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
				choose(path());
				return true;
			}
			return false;
		}
	}

	/** Shown when cakeseries/cakeui/layouts/ holds no layout yet. */
	final class HintEntry extends Row {
		@Override
		public Component getNarration() {
			return Component.translatable("cakeui.config.layouts.empty");
		}

		@Override
		public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float delta) {
			List<FormattedCharSequence> lines = font.split(Component.translatable("cakeui.config.layouts.empty"), width - 8);
			for (int i = 0; i < Math.min(3, lines.size()); i++) {
				g.drawString(font, lines.get(i), left + 4, top + 4 + i * 10, 0x909090, false);
			}
		}

		@Override
		public boolean mouseClicked(double mouseX, double mouseY, int button) {
			return false;
		}
	}

	private static String clip(Font font, String s, int w) {
		if (w <= 0) {
			return "";
		}
		if (font.width(s) <= w) {
			return s;
		}
		return font.plainSubstrByWidth(s, Math.max(0, w - font.width("…"))) + "…";
	}

	private static String plain(FormattedCharSequence seq) {
		StringBuilder sb = new StringBuilder();
		seq.accept((i, style, cp) -> {
			sb.appendCodePoint(cp);
			return true;
		});
		return sb.toString();
	}
}
