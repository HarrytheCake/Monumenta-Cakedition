package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.Config;
import io.github.harrythecake.cakedisplay.Look;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * CakeDisplay's health bar editor (needs CakeUI 0.5+; opened from CakeUI's HUD editor, CakeDisplay's settings or
 * {@code /cakedisplay edit}). Left: the elements (drawn top to bottom, later ones over earlier ones) and buttons to add,
 * move, copy and delete them. Middle: a sample mob's bar, zoomed; click to pick an element, drag to move it, drag its
 * corner to resize it. Right: the picked element's properties as CakeUI expressions. Done saves the design as the
 * player's own (or, in CakeUI's dev mode, into the layout) and switches the style to it.
 */
public final class DesignEditorScreen extends Screen {
	private static final int LIST_W = 112;
	private static final int PANEL_W = 160;
	private static final int ROW = 12;
	private static final int FIELD_H = 12;
	/** Below the canvas: the hint line, then the bottom buttons. */
	private static final int BOTTOM = 40;
	private static final int TOP = 26;
	private static final String[] SAMPLE_KEYS = {"hurt", "full", "absorption", "player", "named", "marked"};
	private static final List<String> STARTS = List.of("classic", "slim", "bold", "segmented", "numbers", "custom", "layout", "saved");

	private final Screen parent;
	private Design design;
	private DesignProgram program;
	private final Deque<Design> undo = new ArrayDeque<>();
	private final Deque<Design> redo = new ArrayDeque<>();
	private final Built built = new Built();
	private final MobValues sampleValues = new MobValues();
	private final Map<String, EditBox> fields = new LinkedHashMap<>();
	private int selected = -1;
	private int sample;
	private String start = "classic";
	private boolean toLayout;
	private boolean showNames;
	private boolean updating;
	private String editedField;
	private String message = "";
	// canvas: centre and zoom (GUI pixels per bar pixel)
	private int canvasX0, canvasX1, canvasY0, canvasY1;
	private float cx, cy, zoom = 2;
	private int dragMode;  // 0 none, 1 move, 2 resize
	private double dragStartX, dragStartY;
	private float[] dragStartBox;

	public DesignEditorScreen(Screen parent) {
		super(Component.translatable("cakedisplay.editor.title"));
		this.parent = parent;
		this.design = ActiveDesign.design().copy();
		this.toLayout = ActiveDesign.source() == ActiveDesign.Source.LAYOUT && CakeUIDesigns.devMode();
		this.selected = design.elements.isEmpty() ? -1 : 0;
		recompile();
	}

	// ---- model ----

	private void recompile() {
		Path folder = folderForImages();
		program = CakeUIDesigns.compile(design, sampleValues, folder);
		sampleValues.set(MobValues.sample(sample));
		program.build(sampleValues, true, built);
	}

	private Path folderForImages() {
		Path f = toLayout ? ActiveDesign.layoutFile() : ActiveDesign.personalFile();
		return f == null ? ActiveDesign.personalFile().getParent() : f.getParent();
	}

	private void checkpoint() {
		undo.push(design.copy());
		if (undo.size() > 100) {
			undo.removeLast();
		}
		redo.clear();
	}

	private Design.Element sel() {
		return selected >= 0 && selected < design.elements.size() ? design.elements.get(selected) : null;
	}

	private void changed() {
		recompile();
	}

	// ---- layout ----

	@Override
	protected void init() {
		fields.clear();
		int right = width - PANEL_W - 4;
		canvasX0 = LIST_W + 8;
		canvasX1 = right - 6;
		canvasY0 = TOP;
		canvasY1 = height - BOTTOM;
		// top row: start from + load, sample, saving target
		int loadW = font.width(Component.translatable("cakedisplay.editor.load")) + 10;
		addRenderableWidget(CycleButton.<String>builder(id -> Component.translatable("cakedisplay.editor.start." + id))
				.withValues(STARTS).withInitialValue(start).displayOnlyValue()
				.withTooltip(id -> Tooltip.create(Component.translatable("cakedisplay.editor.start.tooltip")))
				.create(4, 4, LIST_W - loadW - 2, 18, Component.empty(), (b, v) -> start = v));
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.load"), b -> loadStart())
				.bounds(4 + LIST_W - loadW, 4, loadW, 18).build());
		int namesW = font.width(Component.translatable("cakedisplay.editor.names")) + 10;
		int sampleW = Math.max(60, Math.min(110, canvasX1 - canvasX0 - namesW - 2));
		addRenderableWidget(CycleButton.<Integer>builder(i -> Component.translatable("cakedisplay.editor.sample." + SAMPLE_KEYS[i]))
				.withValues(0, 1, 2, 3, 4, 5).withInitialValue(sample).displayOnlyValue()
				.withTooltip(i -> Tooltip.create(Component.translatable("cakedisplay.editor.sample.tooltip")))
				.create(canvasX0, 4, sampleW, 18, Component.translatable("cakedisplay.editor.sample"), (b, v) -> {
					sample = v;
					recompile();
				}));
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.names"), b -> showNames = !showNames)
				.bounds(canvasX0 + sampleW + 2, 4, namesW, 18)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.editor.names.tooltip"))).build());
		if (CakeUIDesigns.devMode() && ActiveDesign.layoutFile() != null) {
			addRenderableWidget(CycleButton.booleanBuilder(Component.translatable("cakedisplay.editor.target.layout"),
							Component.translatable("cakedisplay.editor.target.mine"))
					.withInitialValue(toLayout).displayOnlyValue()
					.withTooltip(v -> Tooltip.create(Component.translatable("cakedisplay.editor.target.tooltip")))
					.create(right, 4, PANEL_W, 18, Component.empty(), (b, v) -> {
						toLayout = v;
						recompile();
					}));
		}
		// left: add, order, copy, delete (the list itself is drawn and clicked by hand)
		int by = height - BOTTOM - 2 * 20 - 22;
		String[] types = {"rect", "bar", "text", "image"};
		for (int i = 0; i < types.length; i++) {
			String type = types[i];
			addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.add." + type), b -> add(type))
					.bounds(4 + (i % 2) * 56, by + (i / 2) * 20, 54, 18).build());
		}
		by += 44;
		addRenderableWidget(Button.builder(Component.literal("↑"), b -> moveSelected(-1)).bounds(4, by, 26, 18)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.editor.up"))).build());
		addRenderableWidget(Button.builder(Component.literal("↓"), b -> moveSelected(1)).bounds(32, by, 26, 18)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.editor.down"))).build());
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.copy"), b -> copySelected()).bounds(60, by, 26, 18).build());
		addRenderableWidget(Button.builder(Component.literal("✕"), b -> deleteSelected()).bounds(88, by, 26, 18)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.editor.delete"))).build());
		// right: the picked element's properties
		Design.Element e = sel();
		if (e != null) {
			int y = TOP + 12;
			List<String> props = new ArrayList<>(Design.COMMON);
			if (e.type.equals("text")) {
				props.remove("width");
				props.remove("height");
			}
			props.addAll(Design.PROPS.get(e.type));
			for (String prop : props) {
				EditBox box = new EditBox(font, right + 54, y, PANEL_W - 54, FIELD_H, Component.literal(prop));
				box.setMaxLength(400);
				box.setBordered(true);
				box.setValue(e.get(prop) == null ? "" : e.get(prop));
				box.moveCursorToStart(false);
				box.setTooltip(Tooltip.create(Component.translatable("cakedisplay.editor.prop." + prop)));
				box.setResponder(v -> fieldChanged(prop, v));
				addRenderableWidget(box);
				fields.put(prop, box);
				y += FIELD_H + 2;
			}
			markProblems();
		}
		// bottom: done, cancel, undo, delete mine
		int bw = 70;
		int bx = width / 2 - (4 * bw + 12) / 2;
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.done"), b -> done()).bounds(bx, height - 24, bw, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.cancel"), b -> onClose()).bounds(bx + bw + 4, height - 24, bw, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cakedisplay.editor.undo"), b -> undo()).bounds(bx + 2 * (bw + 4), height - 24, bw, 20).build());
		Button deleteMine = Button.builder(Component.translatable("cakedisplay.editor.deleteMine"), b -> deleteMine())
				.bounds(bx + 3 * (bw + 4), height - 24, bw, 20)
				.tooltip(Tooltip.create(Component.translatable("cakedisplay.editor.deleteMine.tooltip"))).build();
		deleteMine.active = Files.isRegularFile(ActiveDesign.personalFile());
		addRenderableWidget(deleteMine);
	}

	private void markProblems() {
		Map<String, String> problems = program.problems();
		for (Map.Entry<String, EditBox> f : fields.entrySet()) {
			String p = problems.get(selected + "." + f.getKey());
			f.getValue().setTextColor(p == null ? 0xE0E0E0 : 0xFF6060);
			f.getValue().setTooltip(Tooltip.create(p == null
					? Component.translatable("cakedisplay.editor.prop." + f.getKey())
					: Component.literal(p)));
		}
	}

	private void fieldChanged(String prop, String value) {
		if (updating) {
			return;
		}
		Design.Element e = sel();
		if (e == null) {
			return;
		}
		if (!prop.equals(editedField)) {
			checkpoint();  // one undo step per field, not per key
			editedField = prop;
		}
		e.set(prop, value.isBlank() ? null : value);
		changed();
		markProblems();
	}

	private void setField(String prop, String value) {
		EditBox b = fields.get(prop);
		if (b != null) {
			updating = true;
			b.setValue(value);
			b.moveCursorToStart(false);
			updating = false;
		}
	}

	// ---- actions ----

	private void loadStart() {
		Design d = switch (start) {
			case "layout" -> read(ActiveDesign.layoutFile());
			case "saved" -> read(ActiveDesign.personalFile());
			default -> {
				Config c = CakeDisplay.config().copy();
				c.style = start;
				yield Designs.fromLook(Look.of(c));
			}
		};
		if (d == null) {
			message = Component.translatable("cakedisplay.editor.nothing").getString();
			return;
		}
		checkpoint();
		design = d;
		selected = design.elements.isEmpty() ? -1 : 0;
		editedField = null;
		changed();
		rebuildWidgets();
	}

	private static Design read(Path file) {
		if (file == null || !Files.isRegularFile(file)) {
			return null;
		}
		try {
			return Design.parse(Files.readString(file), new ArrayList<>());
		} catch (Exception e) {
			return null;
		}
	}

	private void add(String type) {
		checkpoint();
		Design.Element e = new Design.Element(type);
		switch (type) {
			case "rect" -> e.set("x", -20).set("y", -20).set("width", 40).set("height", 4).set("color", "#000000aa");
			case "bar" -> e.set("x", -50).set("y", -14).set("width", 100).set("height", 4).set("value", "mob.healthFraction")
					.set("color", "#e04040").set("background", "#00000080");
			case "text" -> e.set("x", 0).set("y", -24).set("text", "{mob.healthText}").set("align", "center")
					.set("color", "#ffffff").set("scale", 0.8);
			default -> e.set("x", -8).set("y", -40).set("width", 16).set("height", 16).set("src", "icon.png");
		}
		design.elements.add(e);
		selected = design.elements.size() - 1;
		editedField = null;
		changed();
		rebuildWidgets();
	}

	private void moveSelected(int by) {
		int to = selected + by;
		if (sel() == null || to < 0 || to >= design.elements.size()) {
			return;
		}
		checkpoint();
		Design.Element e = design.elements.remove(selected);
		design.elements.add(to, e);
		selected = to;
		changed();
	}

	private void copySelected() {
		if (sel() == null) {
			return;
		}
		checkpoint();
		design.elements.add(selected + 1, sel().copy());
		selected++;
		changed();
		rebuildWidgets();
	}

	private void deleteSelected() {
		if (sel() == null) {
			return;
		}
		checkpoint();
		design.elements.remove(selected);
		selected = Math.min(selected, design.elements.size() - 1);
		editedField = null;
		changed();
		rebuildWidgets();
	}

	private void undo() {
		if (undo.isEmpty()) {
			return;
		}
		redo.push(design.copy());
		design = undo.pop();
		selected = Math.min(selected, design.elements.size() - 1);
		editedField = null;
		changed();
		rebuildWidgets();
	}

	private void done() {
		try {
			if (toLayout) {
				ActiveDesign.saveToLayout(design);
			} else {
				ActiveDesign.savePersonal(design);
			}
		} catch (Exception e) {
			message = e.getMessage();
			CakeDisplay.LOGGER.error("CakeDisplay: could not save the design", e);
			return;
		}
		if (!Look.CAKEUI.equals(CakeDisplay.config().style)) {
			Config c = CakeDisplay.config().copy();
			c.style = Look.CAKEUI;
			Config.saveAndApply(c);
		}
		ActiveDesign.invalidate();
		onClose();
	}

	private void deleteMine() {
		try {
			ActiveDesign.deletePersonal();
			design = ActiveDesign.design().copy();
			selected = design.elements.isEmpty() ? -1 : 0;
			changed();
			rebuildWidgets();
		} catch (Exception e) {
			message = e.getMessage();
		}
	}

	@Override
	public void onClose() {
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}

	// ---- canvas ----

	private void fitCanvas() {
		float[] b = built.bounds(font);
		float bx0 = -55, by0 = -45, bx1 = 55, by1 = 25;
		if (b != null) {
			bx0 = Math.min(bx0, b[0] - 4);
			by0 = Math.min(by0, b[1] - 4);
			bx1 = Math.max(bx1, b[2] + 4);
			by1 = Math.max(by1, b[3] + 4);
		}
		float w = canvasX1 - canvasX0;
		float h = canvasY1 - canvasY0;
		zoom = Math.max(0.5f, Math.min(4, Math.min(w / (2 * Math.max(-bx0, bx1)), h / (by1 - by0))));
		cx = (canvasX0 + canvasX1) / 2f;
		cy = canvasY0 + h / 2f - (by0 + by1) / 2f * zoom;
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		// drawn once at the start of render(); Screen.render would draw it again over the canvas
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.renderBackground(g, mouseX, mouseY, delta);
		if (dragMode == 0) {
			fitCanvas();
		}
		// canvas: sky, the head, the origin
		g.fill(canvasX0, canvasY0, canvasX1, canvasY1, 0xFF7FA8E0);
		double offset = CakeDisplay.config().offsetY / Math.max(1e-4, program.scale());
		int headTop = Math.round(cy + (float) offset * zoom);
		int headHalf = Math.round((float) (0.3 / Math.max(1e-4, program.scale())) * zoom);
		g.enableScissor(canvasX0, canvasY0, canvasX1, canvasY1);
		g.fill(Math.round(cx) - headHalf, headTop, Math.round(cx) + headHalf, headTop + 2 * headHalf, 0x809C7A4F);
		g.fill(Math.round(cx) - 3, Math.round(cy), Math.round(cx) + 4, Math.round(cy) + 1, 0x80FFFFFF);
		g.fill(Math.round(cx), Math.round(cy) - 3, Math.round(cx) + 1, Math.round(cy) + 4, 0x80FFFFFF);
		// the bar as the world draws it (same code), z flipped for the screen
		g.pose().pushPose();
		g.pose().translate(cx, cy, 50);
		g.pose().scale(zoom, zoom, -1);
		Matrix4f m = new Matrix4f(g.pose().last().pose());
		g.pose().popPose();
		int light = LightTexture.FULL_BRIGHT;
		DesignRenderer.quads(g.bufferSource(), m, built, light);
		DesignRenderer.images(g.bufferSource(), m, built, light);
		DesignRenderer.texts(g.bufferSource(), m, built, font, light);
		g.flush();
		// the picked element's box and its resize corner
		float[] box = program.box(selected);
		if (box != null) {
			int x0 = Math.round(cx + box[0] * zoom), y0 = Math.round(cy + box[1] * zoom);
			int x1 = Math.round(cx + (box[0] + box[2]) * zoom), y1 = Math.round(cy + (box[1] + box[3]) * zoom);
			g.pose().pushPose();
			g.pose().translate(0, 0, 200);
			g.renderOutline(x0 - 1, y0 - 1, x1 - x0 + 2, y1 - y0 + 2, 0xFFFFFF00);
			if (!"text".equals(sel().type)) {
				g.fill(x1 - 2, y1 - 2, x1 + 2, y1 + 2, 0xFFFFFF00);
			}
			g.pose().popPose();
		}
		g.disableScissor();
		g.renderOutline(canvasX0 - 1, canvasY0 - 1, canvasX1 - canvasX0 + 2, canvasY1 - canvasY0 + 2, 0xFF000000);
		// the list
		g.drawString(font, Component.translatable("cakedisplay.editor.elements"), 4, TOP, 0xFFFFFF);
		int listTop = TOP + 12;
		int listBottom = height - BOTTOM - 2 * 20 - 26;
		for (int i = design.elements.size() - 1, row = 0; i >= 0; i--, row++) {  // topmost first
			int y = listTop + row * ROW;
			if (y + ROW > listBottom) {
				break;
			}
			boolean bad = hasProblem(i);
			if (i == selected) {
				g.fill(4, y - 1, 4 + LIST_W, y + ROW - 2, 0x80FFFFFF);
			}
			String label = design.elements.get(i).label(i);
			g.drawString(font, font.plainSubstrByWidth(label, LIST_W - 4), 6, y + 1, bad ? 0xFF6060 : 0xFFFFFF);
		}
		// the panel's labels
		int right = width - PANEL_W - 4;
		Design.Element e = sel();
		if (e != null) {
			g.drawString(font, Component.translatable("cakedisplay.editor.type." + e.type), right, TOP, 0xFFFF80);
			for (Map.Entry<String, EditBox> f : fields.entrySet()) {
				g.drawString(font, Component.translatable("cakedisplay.editor.prop." + f.getKey() + ".label"), right,
						f.getValue().getY() + 2, 0xD0D0D0);
			}
		} else {
			g.drawWordWrap(font, Component.translatable("cakedisplay.editor.pick"), right, TOP, PANEL_W, 0xD0D0D0);
		}
		super.render(g, mouseX, mouseY, delta);
		String hint = !message.isEmpty() ? message : program.dynamic()
				? Component.translatable("cakedisplay.editor.dynamic").getString()
				: Component.translatable("cakedisplay.editor.hint").getString();
		g.drawCenteredString(font, font.plainSubstrByWidth(hint, width - 8), width / 2, canvasY1 + 3,
				message.isEmpty() ? 0xA0A0A0 : 0xFF8080);
		if (showNames) {
			renderNames(g);
		}
	}

	private boolean hasProblem(int i) {
		String prefix = i + ".";
		return program.problems().keySet().stream().anyMatch(k -> k.startsWith(prefix));
	}

	/** The names a design can use, over the canvas; a click puts one into the focused field. */
	private void renderNames(GuiGraphics g) {
		int x = canvasX0 + 4;
		int y = canvasY0 + 4;
		int w = canvasX1 - canvasX0 - 8;
		int h = (MobValues.NAMES.size() + 2) * 10 + 4;
		g.pose().pushPose();
		g.pose().translate(0, 0, 300);
		g.fill(x, y, x + w, y + h, 0xE0101010);
		g.drawString(font, Component.translatable("cakedisplay.editor.names.title"), x + 4, y + 4, 0xFFFF80);
		int row = y + 16;
		for (Map.Entry<String, String> n : MobValues.NAMES.entrySet()) {
			g.drawString(font, n.getKey(), x + 4, row, 0x80FF80);
			g.drawString(font, font.plainSubstrByWidth(n.getValue(), w - 130), x + 126, row, 0xC0C0C0);
			row += 10;
		}
		g.drawString(font, font.plainSubstrByWidth(Component.translatable("cakedisplay.editor.names.more").getString(), w - 8),
				x + 4, row, 0xA0A0A0);
		g.pose().popPose();
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (showNames && mx >= canvasX0 && mx < canvasX1 && my >= canvasY0 && my < canvasY1) {
			int row = (int) ((my - canvasY0 - 20) / 10);
			if (row >= 0 && row < MobValues.NAMES.size() && getFocused() instanceof EditBox box) {
				box.insertText(new ArrayList<>(MobValues.NAMES.keySet()).get(row));
			}
			showNames = false;
			return true;
		}
		if (super.mouseClicked(mx, my, button)) {
			return true;
		}
		// the list
		int listTop = TOP + 12;
		if (mx >= 4 && mx < 4 + LIST_W && my >= listTop) {
			int row = (int) ((my - listTop) / ROW);
			int i = design.elements.size() - 1 - row;
			if (row >= 0 && i >= 0) {
				select(i);
				return true;
			}
		}
		// the canvas: the corner, else the topmost element under the mouse
		if (button == 0 && mx >= canvasX0 && mx < canvasX1 && my >= canvasY0 && my < canvasY1) {
			float[] box = program.box(selected);
			if (box != null && !"text".equals(sel().type)) {
				float x1 = cx + (box[0] + box[2]) * zoom, y1 = cy + (box[1] + box[3]) * zoom;
				if (Math.abs(mx - x1) <= 4 && Math.abs(my - y1) <= 4) {
					startDrag(2, mx, my, box);
					return true;
				}
			}
			for (int i = design.elements.size() - 1; i >= 0; i--) {
				float[] b = program.box(i);
				if (b != null && inside(mx, my, b)) {
					if (i != selected) {
						select(i);
					}
					startDrag(1, mx, my, program.box(i));
					return true;
				}
			}
			select(-1);
			return true;
		}
		return false;
	}

	private boolean inside(double mx, double my, float[] b) {
		double x = (mx - cx) / zoom, y = (my - cy) / zoom;
		return x >= b[0] - 1 && x <= b[0] + b[2] + 1 && y >= b[1] - 1 && y <= b[1] + b[3] + 1;
	}

	private void select(int i) {
		selected = i;
		editedField = null;
		message = "";
		rebuildWidgets();
	}

	private void startDrag(int mode, double mx, double my, float[] box) {
		Design.Element e = sel();
		boolean movable = isNumber(e.get("x", "0")) && isNumber(e.get("y", "0"));
		boolean sizable = isNumber(e.get("width", "0")) && isNumber(e.get("height", "0"));
		if (mode == 1 && !movable || mode == 2 && !sizable) {
			message = Component.translatable("cakedisplay.editor.notNumber").getString();
			return;
		}
		checkpoint();
		editedField = null;
		dragMode = mode;
		dragStartX = mx;
		dragStartY = my;
		dragStartBox = new float[] {(float) Double.parseDouble(e.get("x", "0")), (float) Double.parseDouble(e.get("y", "0")),
				mode == 2 ? (float) Double.parseDouble(e.get("width", "0")) : 0,
				mode == 2 ? (float) Double.parseDouble(e.get("height", "0")) : 0};
	}

	private static boolean isNumber(String s) {
		return s.matches("-?\\d+(\\.\\d+)?");
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragMode != 0 && sel() != null) {
			float ddx = (float) Math.round((mx - dragStartX) / zoom * 2) / 2;  // half bar pixels
			float ddy = (float) Math.round((my - dragStartY) / zoom * 2) / 2;
			Design.Element e = sel();
			if (dragMode == 1) {
				e.set("x", (double) (dragStartBox[0] + ddx));
				e.set("y", (double) (dragStartBox[1] + ddy));
				setField("x", e.get("x"));
				setField("y", e.get("y"));
			} else {
				e.set("width", (double) Math.max(0.5f, dragStartBox[2] + ddx));
				e.set("height", (double) Math.max(0.5f, dragStartBox[3] + ddy));
				setField("width", e.get("width"));
				setField("height", e.get("height"));
			}
			changed();
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (dragMode != 0) {
			dragMode = 0;
			return true;
		}
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		boolean typing = getFocused() instanceof EditBox;
		if (key == GLFW.GLFW_KEY_Z && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
			undo();
			return true;
		}
		if (!typing && sel() != null) {
			float step = (mods & GLFW.GLFW_MOD_SHIFT) != 0 ? 5 : 0.5f;
			float dx = key == GLFW.GLFW_KEY_LEFT ? -step : key == GLFW.GLFW_KEY_RIGHT ? step : 0;
			float dy = key == GLFW.GLFW_KEY_UP ? -step : key == GLFW.GLFW_KEY_DOWN ? step : 0;
			if ((dx != 0 || dy != 0) && isNumber(sel().get("x", "0")) && isNumber(sel().get("y", "0"))) {
				if (!"nudge".equals(editedField)) {
					checkpoint();
					editedField = "nudge";
				}
				sel().set("x", (double) (Float.parseFloat(sel().get("x", "0")) + dx));
				sel().set("y", (double) (Float.parseFloat(sel().get("y", "0")) + dy));
				setField("x", sel().get("x"));
				setField("y", sel().get("y"));
				changed();
				return true;
			}
			if (key == GLFW.GLFW_KEY_DELETE) {
				deleteSelected();
				return true;
			}
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- for the self-test ----

	/** Moves the picked element by (dx, dy) bar pixels as a drag would. */
	public void selfTestMove(int element, float dx, float dy) {
		select(element);
		float[] box = program.box(element);
		startDrag(1, cx, cy, box);
		mouseDragged(cx + dx * zoom, cy + dy * zoom, 0, 0, 0);
		mouseReleased(cx, cy, 0);
	}

	public void selfTestDone() {
		done();
	}

	public Design selfTestDesign() {
		return design;
	}
}
