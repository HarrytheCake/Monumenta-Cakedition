package io.github.harrythecake.cakesnapshot;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** One group's members: find a shulker by slot or by name, order, remove. Adding is pick mode's job. */
final class MembersScreen extends Screen {
	private static final int ROW = 24;
	private final Screen parent;
	private final Group group;
	private int scroll;

	MembersScreen(Screen parent, Group group) {
		super(Component.translatable("cakesnapshot.members.title", group.name));
		this.parent = parent;
		this.group = group;
	}

	private int visibleRows() {
		return Math.max(1, (height - 80) / ROW);
	}

	@Override
	protected void init() {
		List<Member> ms = group.members;
		scroll = Math.max(0, Math.min(scroll, ms.size() - visibleRows()));
		int x = width / 2 - 170;
		for (int r = 0; r < visibleRows() && scroll + r < ms.size(); r++) {
			int i = scroll + r;
			Member m = ms.get(i);
			int y = 36 + r * ROW;
			if (m.kind == Member.Kind.SHULKER) {
				boolean canName = m.name != null && !m.name.isEmpty();
				Button find = Button.builder(Component.translatable(m.findBy == Member.FindBy.NAME ? "cakesnapshot.members.by_name" : "cakesnapshot.members.by_slot"), b -> {
					m.findBy = m.findBy == Member.FindBy.NAME ? Member.FindBy.SLOT : Member.FindBy.NAME;
					rebuildWidgets();
				}).bounds(x + 214, y, 70, 20).build();
				find.active = canName;
				addRenderableWidget(find);
			}
			addRenderableWidget(Button.builder(Component.literal("↑"), b -> move(i, -1)).bounds(x + 288, y, 16, 20).build()).active = i > 0;
			addRenderableWidget(Button.builder(Component.literal("↓"), b -> move(i, 1)).bounds(x + 306, y, 16, 20).build()).active = i < ms.size() - 1;
			addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
				ms.remove(i);
				rebuildWidgets();
			}).bounds(x + 324, y, 16, 20).build());
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 75, height - 28, 150, 20).build());
	}

	private void move(int i, int d) {
		int j = i + d;
		if (j < 0 || j >= group.members.size()) {
			return;
		}
		group.members.add(j, group.members.remove(i));
		rebuildWidgets();
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
		int max = Math.max(0, group.members.size() - visibleRows());
		int s = Math.max(0, Math.min(max, scroll - (int) Math.signum(dy)));
		if (s != scroll) {
			scroll = s;
			rebuildWidgets();
		}
		return true;
	}

	static Component describe(Member m) {
		return switch (m.kind) {
			case SHULKER -> Component.translatable(m.parent == Member.Parent.ENDER_CHEST ? "cakesnapshot.members.box_ec" : "cakesnapshot.members.box_inv",
					m.name != null && !m.name.isEmpty() ? m.name : Component.translatable("cakesnapshot.member.box").getString(), m.slot + 1);
			case COMMAND -> Component.literal("/" + m.command + (m.title != null ? "  (" + m.title + ")" : ""));
			case INVENTORY -> Component.translatable("cakesnapshot.member.inventory");
			case ENDER_CHEST -> Component.translatable("cakesnapshot.member.ender_chest");
		};
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
		g.drawCenteredString(font, Component.translatable("cakesnapshot.members.hint"), width / 2, 22, 0xA0A0A0);
		int x = width / 2 - 170;
		List<Member> ms = group.members;
		for (int r = 0; r < visibleRows() && scroll + r < ms.size(); r++) {
			String text = font.plainSubstrByWidth(describe(ms.get(scroll + r)).getString(), 206);
			g.drawString(font, text, x, 36 + r * ROW + 6, 0xFFFFFF);
		}
		if (ms.isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakesnapshot.members.empty"), width / 2, 50, 0xA0A0A0);
		}
	}

	@Override
	public void onClose() {
		CakeSnapshot.saveGroups();
		minecraft.setScreen(parent);
	}
}
