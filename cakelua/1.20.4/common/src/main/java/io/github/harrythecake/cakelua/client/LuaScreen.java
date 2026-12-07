package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.PackScreen;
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
import java.util.Map;

/**
 * A script pack's own screen ({@link PackScreen}): a dark panel in the middle with the pack's title and widgets.
 * Buttons and Enter in an input are presses (the handler may send once); typing reaches the script as onChange; Esc
 * closes it (onClose). Never pauses the game. Widgets are rebuilt when the script changes one.
 */
public final class LuaScreen extends Screen {
	private final PackScreen model;
	private int builtVersion = -1;
	private int left;
	private int top;
	private final Map<String, EditBox> inputs = new HashMap<>();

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

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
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
		renderBackground(g, mouseX, mouseY, delta);
		g.fill(left - 4, top - 16, left + model.width + 4, top + model.height + 4, 0xC0101010);
		g.fill(left - 4, top - 16, left + model.width + 4, top - 15, 0xFFFFAA00);
		g.drawCenteredString(font, title, left + model.width / 2, top - 12, 0xFFFFFF);
		PackScreen.Widget hovered = null;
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
				default -> {
				}
			}
			if (w.tooltip != null && (w.kind == PackScreen.Kind.LABEL || w.kind == PackScreen.Kind.IMAGE || w.kind == PackScreen.Kind.ITEM)
					&& mouseX >= x && mouseY >= y && mouseX < x + w.width && mouseY < y + w.height) {
				hovered = w;
			}
		}
		super.render(g, mouseX, mouseY, delta);
		if (hovered != null) g.renderTooltip(font, Texts.component(hovered.tooltip), mouseX, mouseY);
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
