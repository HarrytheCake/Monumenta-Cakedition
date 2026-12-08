package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.game.Terminal;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A script pack's own screen ({@link PackScreen}): a dark panel in the middle with the pack's title and widgets.
 * Buttons and Enter in an input are presses (the handler may send once); typing reaches the script as onChange; Esc
 * closes it (onClose). Never pauses the game. Widgets are rebuilt when the script changes one.
 * <p>
 * Terminals ({@link Terminal}) are drawn cell by cell, each character centred in a fixed 6 × 9 cell so columns line up.
 * The focused terminal (the first, or the one last clicked, while no text input has the focus) gets every key but Esc:
 * onKey, onChar, onPaste (Ctrl+V), plus onClick and onScroll over it. Enter and clicks are presses.
 */
public final class LuaScreen extends Screen {
	private final PackScreen model;
	private int builtVersion = -1;
	private int left;
	private int top;
	private final Map<String, EditBox> inputs = new HashMap<>();
	/** The terminal that gets the keys (null: none on the screen). */
	private @Nullable String termFocus;
	private final Set<Integer> keysDown = new HashSet<>();
	private char highSurrogate;

	LuaScreen(PackScreen model) {
		super(model.title == null ? Component.literal(model.pack) : Texts.component(model.title));
		this.model = model;
	}

	public PackScreen model() {
		return model;
	}

	@Override
	protected void init() {
		build();
	}

	private void build() {
		String focused = null;
		for (Map.Entry<String, EditBox> e : inputs.entrySet()) if (e.getValue().isFocused()) focused = e.getKey();
		clearWidgets();
		inputs.clear();
		builtVersion = model.version();
		left = (width - model.width) / 2;
		top = (height - model.height) / 2;
		PackManager m = CakeLuaClient.manager();
		for (PackScreen.Widget w : model.widgets()) {
			if (!w.visible) continue;
			int x = left + w.x;
			int y = top + w.y;
			switch (w.kind) {
				case BUTTON -> {
					Button b = Button.builder(w.text == null ? Component.literal(w.id) : Texts.component(w.text), btn -> {
						if (m != null) m.screenPress(model, w.id, false);
					}).bounds(x, y, w.width, w.height).build();
					b.active = w.active;
					if (w.tooltip != null) b.setTooltip(Tooltip.create(Texts.component(w.tooltip)));
					addRenderableWidget(b);
				}
				case INPUT -> {
					EditBox box = new EditBox(font, x, y, w.width, w.height, w.text == null ? Component.empty() : Texts.component(w.text));
					box.setMaxLength(w.maxLength);
					box.setValue(w.value);
					box.setEditable(w.active);
					box.setResponder(v -> {
						if (m != null && !v.equals(w.value)) m.screenTyped(model, w.id, v);
					});
					if (w.tooltip != null) box.setTooltip(Tooltip.create(Texts.component(w.tooltip)));
					inputs.put(w.id, box);
					addRenderableWidget(box);
					if (w.id.equals(focused)) setFocused(box);
				}
				default -> {
				}
			}
		}
	}

	@Override
	public void tick() {
		if (model.closed()) {
			if (minecraft != null && minecraft.screen == this) minecraft.setScreen(null);
			return;
		}
		if (model.version() != builtVersion) build();
	}

	// region Terminals

	private @Nullable PackScreen.Widget focusedTerminal() {
		if (getFocused() instanceof EditBox) return null;
		PackScreen.Widget w = termFocus == null ? null : model.widget(termFocus);
		if (w == null || w.term == null || !w.visible) {
			w = null;
			for (PackScreen.Widget x : model.widgets()) {
				if (x.term != null && x.visible) {
					w = x;
					break;
				}
			}
			termFocus = w == null ? null : w.id;
		}
		return w;
	}

	private @Nullable PackScreen.Widget terminalAt(double mx, double my) {
		for (PackScreen.Widget w : model.widgets()) {
			if (w.term == null || !w.visible) continue;
			int x = left + w.x;
			int y = top + w.y;
			if (mx >= x && my >= y && mx < x + w.width && my < y + w.height) return w;
		}
		return null;
	}

	private void termEvent(PackScreen.Widget w, String event, boolean press, Object... values) {
		PackManager m = CakeLuaClient.manager();
		if (m != null) m.terminalEvent(model, w.id, event, press, values);
	}

	private static Map<String, Object> mods(int mods) {
		return Map.of("ctrl", (mods & GLFW.GLFW_MOD_CONTROL) != 0, "shift", (mods & GLFW.GLFW_MOD_SHIFT) != 0, "alt", (mods & GLFW.GLFW_MOD_ALT) != 0);
	}

	@Override
	public boolean charTyped(char c, int mods) {
		PackScreen.Widget w = focusedTerminal();
		if (w == null) return super.charTyped(c, mods);
		if (Character.isHighSurrogate(c)) {
			highSurrogate = c;
			return true;
		}
		String text = Character.isLowSurrogate(c) && highSurrogate != 0 ? new String(new char[]{highSurrogate, c}) : String.valueOf(c);
		highSurrogate = 0;
		if (c >= 32 && c != 127) termEvent(w, "char", false, text);
		return true;
	}

	@Override
	public boolean keyReleased(int key, int scan, int mods) {
		keysDown.remove(key);
		return super.keyReleased(key, scan, mods);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		PackScreen.Widget w = terminalAt(mx, my);
		if (w == null || button > 2) return super.mouseClicked(mx, my, button);
		setFocused(null);
		termFocus = w.id;
		int cx = (int) Math.floor((mx - left - w.x) / Terminal.CELL_WIDTH) + 1;
		int cy = (int) Math.floor((my - top - w.y) / Terminal.CELL_HEIGHT) + 1;
		termEvent(w, "click", true, button == 0 ? 1 : button == 1 ? 2 : 3, cx, cy);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
		PackScreen.Widget w = terminalAt(mx, my);
		if (w == null || dy == 0) return super.mouseScrolled(mx, my, dx, dy);
		int cx = (int) Math.floor((mx - left - w.x) / Terminal.CELL_WIDTH) + 1;
		int cy = (int) Math.floor((my - top - w.y) / Terminal.CELL_HEIGHT) + 1;
		termEvent(w, "scroll", false, dy > 0 ? -1 : 1, cx, cy);
		return true;
	}

	private void renderTerminal(GuiGraphics g, PackScreen.Widget w, int x, int y) {
		Terminal t = w.term;
		int cols = t.cols();
		int rows = t.rows();
		g.drawManaged(() -> {
			for (int r = 0; r < rows; r++) {
				int c = 0;
				while (c < cols) {
					int bg = t.bgAt(c, r);
					int end = c + 1;
					while (end < cols && t.bgAt(end, r) == bg) end++;
					g.fill(x + c * Terminal.CELL_WIDTH, y + r * Terminal.CELL_HEIGHT, x + end * Terminal.CELL_WIDTH, y + (r + 1) * Terminal.CELL_HEIGHT, 0xFF000000 | bg);
					c = end;
				}
			}
		});
		g.drawManaged(() -> {
			for (int r = 0; r < rows; r++) {
				for (int c = 0; c < cols; c++) {
					int cp = t.charAt(c, r);
					if (cp == ' ') continue;
					String ch = Character.toString(cp);
					int cx = x + c * Terminal.CELL_WIDTH + (Terminal.CELL_WIDTH - font.width(ch)) / 2;
					g.drawString(font, ch, cx, y + r * Terminal.CELL_HEIGHT + 1, 0xFF000000 | t.fgAt(c, r), false);
				}
			}
			boolean focused = w.id.equals(termFocus) && !(getFocused() instanceof EditBox);
			int curX = t.cursorX() - 1;
			int curY = t.cursorY() - 1;
			if (t.blink() && focused && (net.minecraft.Util.getMillis() / 400) % 2 == 0 && curX >= 0 && curX < cols && curY >= 0 && curY < rows) {
				g.drawString(font, "_", x + curX * Terminal.CELL_WIDTH, y + curY * Terminal.CELL_HEIGHT + 1, 0xFF000000 | Terminal.PALETTE[t.textColor()], false);
			}
		});
	}

	// endregion

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		PackScreen.Widget term = key == GLFW.GLFW_KEY_ESCAPE ? null : focusedTerminal();
		if (term != null) {
			boolean held = !keysDown.add(key);
			if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0 && minecraft != null) {
				String clip = minecraft.keyboardHandler.getClipboard();
				if (clip.length() > 4096) clip = clip.substring(0, 4096);
				if (!clip.isEmpty()) termEvent(term, "paste", false, clip);
				return true;
			}
			String name = KeyNames.name(key);
			if (name != null) termEvent(term, "key", name.equals("enter") && !held, name, held, mods(mods));
			return true;
		}
		if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() instanceof EditBox box) {
			for (Map.Entry<String, EditBox> e : inputs.entrySet()) {
				if (e.getValue() == box) {
					PackManager m = CakeLuaClient.manager();
					if (m != null) m.screenPress(model, e.getKey(), true);
					return true;
				}
			}
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta); // the background (with the panel, below), then buttons and inputs
		for (PackScreen.Widget w : model.widgets()) {
			if (!w.visible || w.tooltip == null || !(w.kind == PackScreen.Kind.LABEL || w.kind == PackScreen.Kind.IMAGE || w.kind == PackScreen.Kind.ITEM)) continue;
			int x = left + w.x;
			int y = top + w.y;
			if (mouseX >= x && mouseY >= y && mouseX < x + w.width && mouseY < y + w.height) {
				g.renderTooltip(font, Texts.component(w.tooltip), mouseX, mouseY);
				break;
			}
		}
	}

	/** Screen.render darkens the world first (1.20.2+): the panel and the drawn widgets go on top of that, once. */
	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.renderBackground(g, mouseX, mouseY, delta);
		g.fill(left - 4, top - 16, left + model.width + 4, top + model.height + 4, 0xC0101010);
		g.fill(left - 4, top - 16, left + model.width + 4, top - 15, 0xFFFFAA00);
		g.drawCenteredString(font, title, left + model.width / 2, top - 12, 0xFFFFFF);
		for (PackScreen.Widget w : model.widgets()) {
			if (!w.visible) continue;
			int x = left + w.x;
			int y = top + w.y;
			switch (w.kind) {
				case LABEL -> {
					if (w.text != null) g.drawString(font, Texts.component(w.text), x, y, w.color, true);
				}
				case IMAGE -> {
					PackImages.Image img = w.image == null ? null : PackImages.get(model.pack, w.image);
					if (img != null) g.blit(img.id(), x, y, w.width, w.height, 0, 0, img.width(), img.height(), img.width(), img.height());
				}
				case ITEM -> {
					ItemStack stack = stack(w.item);
					if (stack != null) g.renderItem(stack, x, y);
				}
				case TERMINAL -> renderTerminal(g, w, x, y);
				default -> {
				}
			}
		}
	}

	static @Nullable ItemStack stack(@Nullable String id) {
		if (id == null) return null;
		ResourceLocation rl = ResourceLocation.tryParse(id);
		if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return null;
		return new ItemStack(BuiltInRegistries.ITEM.get(rl));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		PackManager m = CakeLuaClient.manager();
		if (m != null && !model.closed()) m.screenClosed(model);
	}
}
