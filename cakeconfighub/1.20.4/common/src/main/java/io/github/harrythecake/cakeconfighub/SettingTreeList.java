package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.CakeWidgets.Icon;
import io.github.harrythecake.cakeconfighub.CakeWidgets.IconButton;
import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The settings tree as a vanilla list (UI redesign 2026-12-09): one row per open folder and per setting, each with its
 * widgets (folder arrow, check box, This PC button; on a mod page the setting's own control and Reset). Shared by the
 * Shared settings page and the mod pages through {@link Host}. Boxes and This PC buttons read their look from the host
 * every frame, so a click needs no rebuild; opening or closing a folder rebuilds the rows ({@link #refill}).
 */
final class SettingTreeList extends ContainerObjectSelectionList<SettingTreeList.Row> {
	static final int ROW = 24;
	private static final int INDENT = 18;

	/** What the list shows and does. */
	interface Host {
		SettingTree.Node root();

		/** Whether a folder is open (a search opens every folder with a match). */
		boolean open(SettingTree.Node folder);

		void setOpen(SettingTree.Node folder, boolean open);

		/** Whether a row shows (the search: a matching setting, a folder with one inside). */
		boolean shown(SettingTree.Node n);

		/** The check box column (sharing on in this instance). */
		boolean checks();

		/** Whether a setting has a box (a mod page's option that isn't shared has none). */
		default boolean hasCheck(String id) {
			return true;
		}

		boolean ticked(String id);

		void setTicked(List<String> ids, boolean ticked);

		/** The This PC column. */
		boolean deviceColumn();

		boolean deviceOnly(String id);

		void setDeviceOnly(List<String> ids, boolean on);

		Component folderName(SettingTree.Node folder);

		/** The grey note after a folder's name ("options.txt, 9 of 12 travel"). */
		Component folderNote(SettingTree.Node folder, int travel, int total);

		/**
		 * The box texts' key prefix: {@code <prefix>check.<state>} for the tooltip, {@code <prefix>legend.travels|some|stays}
		 * for narration. The pages: "travels with your profile"; the import review: "comes into the profile".
		 */
		default String checkTexts() {
			return "cakeconfighub.ui.";
		}

		/** A folder or setting greyed out (its group is off in the profile). */
		default boolean greyed(SettingTree.Node n) {
			return false;
		}

		Component leafName(String id);

		List<Component> leafTooltip(String id);

		/** The value text on the right (Shared settings page), or null. */
		default Component leafValue(String id) {
			return null;
		}

		/** The setting's control (a mod page), made once and kept; null = none. */
		default AbstractWidget control(String id) {
			return null;
		}

		/** The setting's Reset button (a mod page; shown only when it differs), or null. */
		default AbstractWidget reset(String id) {
			return null;
		}
	}

	private final Host host;
	/** The leaves inside each folder (computed once per refill). */
	private final java.util.Map<String, List<String>> leaves = new java.util.HashMap<>();

	SettingTreeList(Minecraft mc, Host host, int x, int y, int w, int h) {
		super(mc, w, h, y, ROW);
		setX(x);
		this.host = host;
		refill();
	}

	@Override
	public int getRowWidth() {
		return width - 22;
	}

	@Override
	protected int getScrollbarPosition() {
		return getX() + width - 7;
	}

	/** Rebuilds the rows (after a folder opened or closed, a search, a column turning on or off); keeps the scroll. */
	void refill() {
		double scroll = getScrollAmount();
		leaves.clear();
		List<Row> rows = new ArrayList<>();
		walk(host.root(), rows);
		replaceEntries(rows);
		setScrollAmount(scroll);
	}

	private void walk(SettingTree.Node folder, List<Row> out) {
		for (SettingTree.Node n : folder.children) {
			if (!host.shown(n)) {
				continue;
			}
			if (n.leaf) {
				out.add(new LeafRow(n));
			} else {
				leaves.put(n.id, n.leaves());
				out.add(new FolderRow(n));
				if (host.open(n)) {
					walk(n, out);
				}
			}
		}
	}

	/** The row of a folder or setting (for the self-test). */
	Row row(String id) {
		for (Row r : children()) {
			if (r.node.id.equals(id)) {
				return r;
			}
		}
		return null;
	}

	abstract class Row extends ContainerObjectSelectionList.Entry<Row> {
		final SettingTree.Node node;
		final IconButton check;
		IconButton device;
		final List<AbstractWidget> widgets = new ArrayList<>();

		Row(SettingTree.Node node) {
			this.node = node;
			this.check = new IconButton(Component.empty(), b -> clickCheck());
			this.device = new IconButton(Component.empty(), b -> clickDevice());
		}

		abstract void clickCheck();

		abstract void clickDevice();

		int left(int rowLeft) {
			return rowLeft + Math.max(0, node.depth) * INDENT;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return widgets;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return widgets;
		}

		/** A setting's look of a box: ticked (green, tick), dash, empty. */
		void lookCheck(SettingTree.Check c, Component name, boolean folder) {
			String state = folder ? "folder." + c.name().toLowerCase(java.util.Locale.ROOT)
					: c == SettingTree.Check.ALL ? "leaf.on" : "leaf.off";
			String texts = host.checkTexts();
			Component tip = Component.translatable(texts + "check." + state);
			Component narration = Component.translatable(texts + (c == SettingTree.Check.ALL ? "legend.travels"
					: c == SettingTree.Check.SOME ? "legend.some" : "legend.stays")).append(": ").append(name);
			check.look(c, c == SettingTree.Check.ALL ? Icon.TICK : c == SettingTree.Check.SOME ? Icon.DASH : null,
					c == SettingTree.Check.ALL ? Tint.GREEN : Tint.NONE, narration, tip);
		}

		void lookDevice(SettingTree.Check c, Component name, boolean folder) {
			String state = folder ? "folder." + c.name().toLowerCase(java.util.Locale.ROOT)
					: c == SettingTree.Check.ALL ? "leaf.on" : "leaf.off";
			Component narration = Component.translatable(c == SettingTree.Check.NONE ? "cakeconfighub.ui.pc.narrate.off"
					: "cakeconfighub.ui.legend.thisPc").append(": ").append(name);
			device.look(c, c == SettingTree.Check.SOME ? Icon.DASH : Icon.MONITOR, c == SettingTree.Check.ALL ? Tint.AQUA : Tint.NONE,
					narration, Component.translatable("cakeconfighub.ui.pc." + state));
		}

		/** Draws a name (clipped) and an optional grey note after it; the name's tooltip when hovered. */
		void name(GuiGraphics g, Component name, Component note, int x, int y, int maxW, int color, int mouseX, int mouseY,
				List<Component> tip) {
			var font = minecraft.font;
			int nw;
			if (font.width(name) <= maxW) {
				g.drawString(font, name, x, y, color);  // keeps the parts' own colours (◆ gold, ⚔ aqua)
				nw = font.width(name);
			} else {
				String n = CakeWidgets.clip(font, name.getString(), maxW);
				g.drawString(font, Component.literal(n).withStyle(name.getStyle()), x, y, color);
				nw = font.width(n);
			}
			if (note != null && nw + 8 < maxW) {
				g.drawString(font, CakeWidgets.clip(font, note.getString(), maxW - nw - 8), x + nw + 8, y, 0x8A8A8A, false);
			}
			if (tip != null && !tip.isEmpty() && mouseX >= x && mouseX < x + Math.min(maxW, nw + 4) && mouseY >= y - 6 && mouseY < y + 14
					&& minecraft.screen != null) {
				List<FormattedCharSequence> lines = new ArrayList<>();
				tip.forEach(t -> lines.addAll(font.split(t, 280)));
				minecraft.screen.setTooltipForNextRenderPass(lines);
			}
		}
	}

	final class FolderRow extends Row {
		final IconButton arrow;

		FolderRow(SettingTree.Node node) {
			super(node);
			this.arrow = new IconButton(Component.empty(), b -> {
				host.setOpen(node, !host.open(node));
				refill();
			});
			widgets.add(arrow);
			if (host.checks()) {
				widgets.add(check);
				if (host.deviceColumn()) {
					widgets.add(device);
				}
			}
		}

		private List<String> inside() {
			List<String> l = leaves.get(node.id);
			return l == null ? node.leaves() : l;
		}

		private List<String> checkable() {
			return inside().stream().filter(host::hasCheck).toList();
		}

		@Override
		void clickCheck() {
			List<String> ids = checkable();
			host.setTicked(ids, SettingTree.clickTicks(SettingTree.checkOf(ids, host::ticked)));
		}

		@Override
		void clickDevice() {
			List<String> on = checkable().stream().filter(host::ticked).toList();
			SettingTree.Check c = SettingTree.checkOf(on, host::deviceOnly);
			host.setDeviceOnly(on, c != SettingTree.Check.ALL);
		}

		@Override
		public void render(GuiGraphics g, int index, int top, int rowLeft, int rowWidth, int rowHeight, int mouseX, int mouseY,
				boolean hovered, float delta) {
			if (hovered) {
				g.fill(rowLeft - 2, top - 2, rowLeft + rowWidth + 2, top + rowHeight - 2, 0x10FFFFFF);
			}
			Component name = host.folderName(node);
			boolean open = host.open(node);
			arrow.look(open, open ? Icon.CHEVRON_DOWN : Icon.CHEVRON_RIGHT, Tint.NONE,
					Component.translatable(open ? "cakeconfighub.ui.close" : "cakeconfighub.ui.open", name), null);
			int x = left(rowLeft);
			int y = top + (rowHeight - 4 - 20) / 2;
			arrow.setPosition(x, y);
			arrow.render(g, mouseX, mouseY, delta);
			x += 22;
			List<String> ids = checkable();
			Predicate<String> ticked = host::ticked;
			int travel = (int) ids.stream().filter(ticked).count();
			int right = rowLeft + rowWidth;
			if (host.checks() && !ids.isEmpty()) {
				lookCheck(SettingTree.checkOf(ids, ticked), name, true);
				check.visible = true;
				check.setPosition(x, y);
				check.render(g, mouseX, mouseY, delta);
			} else {
				check.visible = false;
			}
			if (host.checks()) {
				x += 24;
			}
			if (host.checks() && host.deviceColumn()) {
				List<String> on = ids.stream().filter(ticked).toList();
				device.visible = !on.isEmpty();
				if (device.visible) {
					lookDevice(SettingTree.checkOf(on, host::deviceOnly), name, true);
					device.setPosition(right - 20, y);
					device.render(g, mouseX, mouseY, delta);
				}
				right -= 24;
			}
			int color = host.greyed(node) ? 0x909090 : node.depth == 0 ? 0xFFFF55 : 0xFFFFFF;
			Component note = host.checks() && !ids.isEmpty() ? host.folderNote(node, travel, ids.size()) : host.folderNote(node, -1, ids.size());
			name(g, name, note, x, y + 6, right - x - 4, color, mouseX, mouseY, null);
		}
	}

	final class LeafRow extends Row {
		final AbstractWidget control;
		final AbstractWidget reset;

		LeafRow(SettingTree.Node node) {
			super(node);
			this.control = host.control(node.id);
			this.reset = host.reset(node.id);
			if (host.checks() && host.hasCheck(node.id)) {
				widgets.add(check);
			}
			if (control != null) {
				widgets.add(control);
			}
			if (reset != null) {
				widgets.add(reset);
			}
			if (host.checks() && host.deviceColumn() && host.hasCheck(node.id)) {
				widgets.add(device);
			}
		}

		@Override
		void clickCheck() {
			host.setTicked(List.of(node.id), !host.ticked(node.id));
		}

		@Override
		void clickDevice() {
			host.setDeviceOnly(List.of(node.id), !host.deviceOnly(node.id));
		}

		@Override
		public void render(GuiGraphics g, int index, int top, int rowLeft, int rowWidth, int rowHeight, int mouseX, int mouseY,
				boolean hovered, float delta) {
			if (hovered) {
				g.fill(rowLeft - 2, top - 2, rowLeft + rowWidth + 2, top + rowHeight - 2, 0x10FFFFFF);
			}
			Component name = host.leafName(node.id);
			int x = left(rowLeft) + 22;  // under the folder's box: a leaf has no arrow
			int y = top + (rowHeight - 4 - 20) / 2;
			int right = rowLeft + rowWidth;
			boolean has = host.checks() && host.hasCheck(node.id);
			boolean ticked = has && host.ticked(node.id);
			if (has) {
				lookCheck(ticked ? SettingTree.Check.ALL : SettingTree.Check.NONE, name, false);
				check.setPosition(x, y);
				check.render(g, mouseX, mouseY, delta);
			}
			if (host.checks()) {
				x += 24;
			}
			if (host.checks() && host.deviceColumn()) {
				device.visible = has && ticked;
				if (device.visible) {
					lookDevice(host.deviceOnly(node.id) ? SettingTree.Check.ALL : SettingTree.Check.NONE, name, false);
					device.setPosition(right - 20, y);
					device.render(g, mouseX, mouseY, delta);
				}
				right -= 24;
			}
			if (reset != null) {
				reset.setPosition(right - reset.getWidth(), y);
				reset.render(g, mouseX, mouseY, delta);
				right -= reset.getWidth() + 4;
			}
			if (control != null) {
				control.setPosition(right - control.getWidth(), y);
				control.render(g, mouseX, mouseY, delta);
				right -= control.getWidth() + 6;
			}
			Component value = host.leafValue(node.id);
			if (value != null) {
				var font = minecraft.font;
				String v = CakeWidgets.clip(font, value.getString(), 100);
				int vw = font.width(v);
				g.drawString(font, Component.literal(v).withStyle(value.getStyle()), right - vw, y + 6, 0xAAAAAA, false);
				right -= Math.max(vw, 40) + 8;
			}
			int color = host.greyed(node) || (has && !ticked) ? 0xBDBDBD : 0xFFFFFF;
			name(g, name, null, x, y + 6, right - x, color, mouseX, mouseY, host.leafTooltip(node.id));
		}
	}
}
