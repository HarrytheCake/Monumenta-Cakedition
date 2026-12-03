package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** {@code /cakesnapshot} and Mod Menu: the groups (rename, trigger on/off, members, order, delete) and "clear snapshots". */
public final class GroupsScreen extends Screen {
	private static final int ROW = 24;
	private final Screen parent;
	private final List<EditBox> names = new ArrayList<>();
	private int scroll;
	private boolean confirmClear;

	public GroupsScreen(Screen parent) {
		super(Component.translatable("cakesnapshot.groups.title"));
		this.parent = parent;
	}

	private int visibleRows() {
		return Math.max(1, (height - 80) / ROW);
	}

	@Override
	protected void init() {
		keepNames();
		names.clear();
		List<Group> gs = CakeSnapshot.groups.groups;
		scroll = Math.max(0, Math.min(scroll, gs.size() - visibleRows()));
		int x = width / 2 - 170;
		for (int r = 0; r < visibleRows() && scroll + r < gs.size(); r++) {
			int i = scroll + r;
			Group g = gs.get(i);
			int y = 36 + r * ROW;
			EditBox name = new EditBox(font, x, y, 110, 20, Component.translatable("cakesnapshot.groups.name"));
			name.setMaxLength(40);
			name.setValue(g.name);
			name.setResponder(v -> g.name = v.trim());
			addRenderableWidget(name);
			names.add(name);
			addRenderableWidget(Button.builder(Component.translatable(g.showOnOpen ? "cakesnapshot.groups.trigger_on" : "cakesnapshot.groups.trigger_off"), b -> {
				g.showOnOpen = !g.showOnOpen;
				rebuildWidgets();
			}).bounds(x + 114, y, 96, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("cakesnapshot.groups.trigger_tip"))).build());
			addRenderableWidget(Button.builder(Component.translatable("cakesnapshot.groups.members", g.members.size()),
					b -> minecraft.setScreen(new MembersScreen(this, g))).bounds(x + 214, y, 70, 20).build());
			addRenderableWidget(Button.builder(Component.literal("↑"), b -> move(i, -1)).bounds(x + 288, y, 16, 20).build()).active = i > 0;
			addRenderableWidget(Button.builder(Component.literal("↓"), b -> move(i, 1)).bounds(x + 306, y, 16, 20).build()).active = i < gs.size() - 1;
			addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
				gs.remove(i);
				CakeSnapshot.shownGroup = -1;
				rebuildWidgets();
			}).bounds(x + 324, y, 16, 20).build());
		}
		int by = height - 28;
		addRenderableWidget(Button.builder(Component.translatable(confirmClear ? "cakesnapshot.groups.clear_sure" : "cakesnapshot.groups.clear"), b -> {
			if (confirmClear) {
				CakeSnapshot.clearSnapshots();
				confirmClear = false;
			} else {
				confirmClear = true;
			}
			rebuildWidgets();
		}).bounds(width / 2 - 154, by, 150, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 4, by, 150, 20).build());
	}

	private void keepNames() {
		// the responders already wrote the names into the groups
	}

	private void move(int i, int d) {
		List<Group> gs = CakeSnapshot.groups.groups;
		int j = i + d;
		if (j < 0 || j >= gs.size()) {
			return;
		}
		gs.add(j, gs.remove(i));
		CakeSnapshot.shownGroup = -1;
		rebuildWidgets();
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
		int max = Math.max(0, CakeSnapshot.groups.groups.size() - visibleRows());
		int s = Math.max(0, Math.min(max, scroll - (int) Math.signum(dy)));
		if (s != scroll) {
			scroll = s;
			rebuildWidgets();
		}
		return true;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
		if (CakeSnapshot.groups.groups.isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakesnapshot.groups.empty"), width / 2, 50, 0xA0A0A0);
			g.drawCenteredString(font, Component.translatable("cakesnapshot.groups.empty2"), width / 2, 62, 0xA0A0A0);
		} else {
			g.drawCenteredString(font, Component.translatable("cakesnapshot.groups.hint"), width / 2, 22, 0xA0A0A0);
		}
	}

	@Override
	public void onClose() {
		for (Group g : CakeSnapshot.groups.groups) {
			if (g.name.isEmpty()) {
				g.name = CakeSnapshot.groups.freshName(Component.translatable("cakesnapshot.group.default").getString());
			}
		}
		CakeSnapshot.saveGroups();
		minecraft.setScreen(parent);
	}
}
