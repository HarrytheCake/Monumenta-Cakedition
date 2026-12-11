package io.github.harrythecake.cakechat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * The "+" tab's screen: a channel name and "join it when selected" (on by default), nothing else. Add makes the tab
 * ({@link ChatEdits#channelTab}) at the end of the window, goes back to the chat and selects it (which joins the
 * channel when that's on). Every other setting is in the tab's own Edit screen (right-click the tab).
 */
public final class AddTabScreen extends Screen {
	private final Screen parent;
	private final int window;
	private EditBox name;
	private Checkbox join;
	private Button add;
	/** Below the field: what the tab will show, or why the name can't be used. */
	private Component hint = Component.empty();

	AddTabScreen(Screen parent, int window) {
		super(Component.translatable("cakechat.addTab.title"));
		this.parent = parent;
		this.window = window;
	}

	@Override
	protected void init() {
		int x = width / 2 - 100;
		int y = height / 2 - 50;
		String typed = name == null ? "" : name.getValue();
		boolean joinOn = join == null || join.selected();
		name = new EditBox(font, x, y, 200, 20, Component.translatable("cakechat.addTab.name"));
		name.setMaxLength(ChatEdits.MAX_CHANNEL);
		name.setValue(typed);
		name.setResponder(v -> update());
		addRenderableWidget(name);
		join = Checkbox.builder(Component.translatable("cakechat.addTab.join"), font).pos(x, y + 38).selected(joinOn).build();
		addRenderableWidget(join);
		add = addRenderableWidget(Button.builder(Component.translatable("cakechat.addTab.add"), b -> confirm())
				.bounds(x, y + 70, 98, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(x + 102, y + 70, 98, 20).build());
		setInitialFocus(name);
		update();
	}

	/** Self-test: types a name and ticks/unticks the join box as a player would. */
	void fill(String channel, boolean joinIt) {
		name.setValue(channel);
		if (join.selected() != joinIt) {
			join.onPress();
		}
	}

	boolean canAdd() {
		return add.active;
	}

	private void update() {
		String channel = name.getValue().strip();
		ChatConfig.Window w = window();
		boolean valid = ChatEdits.validChannel(channel);
		boolean exists = valid && w != null && ChatEdits.hasChannelTab(w, channel);
		add.active = valid && !exists && w != null;
		if (channel.isEmpty()) {
			hint = Component.empty();
		} else if (!valid) {
			hint = Component.translatable("cakechat.addTab.invalid").withStyle(ChatFormatting.RED);
		} else if (exists) {
			hint = Component.translatable("cakechat.addTab.exists").withStyle(ChatFormatting.RED);
		} else {
			hint = Component.translatable("cakechat.addTab.hint", channel).withStyle(ChatFormatting.GRAY);
		}
	}

	private ChatConfig.Window window() {
		var windows = CakeChat.config().windows;
		return window < windows.size() ? windows.get(window) : null;
	}

	/** Adds the tab, back to the chat, and selects it (joins the channel when that's ticked). */
	void confirm() {
		if (!add.active) {
			return;
		}
		ChatConfig.Window w = window();
		w.tabs.add(ChatEdits.channelTab(name.getValue(), join.selected(), CakeChat.windows().newTabServer()));
		int tab = w.tabs.size() - 1;
		CakeChat.saveConfig();
		minecraft.setScreen(parent);
		CakeChat.windows().selectTab(window, tab);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && add.active) {
			confirm();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		int x = width / 2 - 100;
		int y = height / 2 - 50;
		context.drawCenteredString(font, title, width / 2, y - 36, 0xFFFFFF);
		context.drawString(font, Component.translatable("cakechat.addTab.name"), x, y - 12, 0xA0A0A0);
		context.drawString(font, hint, x, y + 24, 0xFFFFFF);
	}
}
