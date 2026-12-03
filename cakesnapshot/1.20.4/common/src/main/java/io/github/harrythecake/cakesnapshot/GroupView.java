package io.github.harrythecake.cakesnapshot;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakesnapshot.mixin.ContainerScreenAccessor;
import io.github.harrythecake.cakesnapshot.mixin.ScreenInvoker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The group view on a live container screen: a bar at the top (group tabs, pick mode, messages, the search bar)
 * and the shown group's snapshots tiled around the panel, each with a header (name, age). Hover = the item's
 * tooltip; a click on a tile = a switch to it (one press, {@link Navigator}); in pick mode a click on a shulker box
 * adds it. The search frames matching slots in red, live screen and tiles alike; focus mode (double click on the
 * bar) also greys out the rest.
 */
public final class GroupView {
	private static final ResourceLocation CHEST = new ResourceLocation("textures/gui/container/generic_54.png");
	static final int TILE_W = 176;
	static final int HEADER = 11;
	static final int BAR = 14;

	/** Keys, registered by the loader part: show/hide, pick mode, groups 1–9. */
	public static KeyMapping keyToggle;
	public static KeyMapping keyPick;
	public static final KeyMapping[] KEY_GROUP = new KeyMapping[9];

	/** One snapshot tile: what it shows and where a click goes. rows 0 = a note instead of slots. */
	record Tile(Component label, Component title, int rows, ItemStack[] items, long time, Component note,
			Planner.Target target, CakeSnapshot.BoxRef box, boolean blocked) {
		int height() {
			return HEADER + (rows > 0 ? 17 + rows * 18 + 7 : 22);
		}
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean in(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private static final List<Hit> HITS = new ArrayList<>();
	private static boolean releaseTaken;
	/** Tiles drawn last frame (for the self-test). */
	static int lastTileCount;
	static int lastPages = 1;
	static double lastScale = 1;
	/** Matches drawn last frame, live screen + tiles (for the self-test). */
	static int lastMatches;

	/** The search bar: its text lasts for the session (it stays while a switch closes and opens screens). */
	static String query = "";
	private static List<String> words = List.of();
	static EditBox searchBox;
	private static Screen searchScreen;
	/** Focus mode (double click on the search bar, like JEI's): gold bar, everything not matching greyed out. */
	static boolean focusMode;
	private static long lastSearchClick;
	private static int lastMatchesShown;
	static final int MATCH_FRAME = 0xFFFF2020;
	static final int GREY_OUT = 0xB0383838;
	private static final int GOLD = 0xFFFFC020;
	private static final int DOUBLE_CLICK_MS = 300;

	private GroupView() {
	}

	/** A host screen was (re)built: give it a fresh search box (init clears the screen's widgets). */
	public static void onInit(Screen screen) {
		Minecraft mc = Minecraft.getInstance();
		int w = searchWidth(screen);
		EditBox box = new EditBox(mc.font, 2, 1, w, 12, Component.translatable("cakesnapshot.bar.search"));
		box.setMaxLength(64);
		box.setHint(Component.translatable("cakesnapshot.bar.search").withStyle(ChatFormatting.DARK_GRAY));
		box.setValue(query);
		box.setResponder(GroupView::setQuery);
		box.setX(-1000); // placed when the bar is drawn
		((ScreenInvoker) screen).cakesnapshot$addWidget(box); // a child, so typed characters reach it while focused
		searchBox = box;
		searchScreen = screen;
	}

	static void setQuery(String q) {
		query = q == null ? "" : q;
		words = Search.words(query);
	}

	private static int searchWidth(Screen screen) {
		return Math.max(60, Math.min(110, screen.width / 5));
	}

	private static EditBox box(Screen screen) {
		return screen == searchScreen ? searchBox : null;
	}

	private static boolean typing(Screen screen) {
		EditBox b = box(screen);
		return b != null && b.isFocused();
	}

	/**
	 * Search highlight over one 16×16 slot at (x, y), drawn above items: a match (the item, or a shulker box with
	 * one inside) gets a red frame; in focus mode everything else is greyed out. Returns 1 for a match.
	 */
	private static int highlight(GuiGraphics g, ItemStack st, int x, int y) {
		Items.Match m = Items.match(st, words);
		if (m == Items.Match.NONE) {
			if (focusMode) {
				g.fill(x, y, x + 16, y + 16, GREY_OUT);
			}
			return 0;
		}
		g.renderOutline(x - 1, y - 1, 18, 18, MATCH_FRAME);
		return 1;
	}

	/** The live screen's slots under the search: matches outlined, the rest dimmed. */
	private static int highlightLive(AbstractContainerScreen<?> cs, GuiGraphics g) {
		ContainerScreenAccessor acc = (ContainerScreenAccessor) cs;
		int found = 0;
		g.pose().pushPose();
		g.pose().translate(acc.cakesnapshot$left(), acc.cakesnapshot$top(), 300);
		for (Slot s : cs.getMenu().slots) {
			if (s.isActive()) {
				found += highlight(g, s.getItem(), s.x, s.y);
			}
		}
		g.pose().popPose();
		return found;
	}

	// ---------------------------------------------------------------- tiles

	static List<Tile> tiles(Minecraft mc, Screen screen, Group g) {
		List<Tile> out = new ArrayList<>();
		Inventory inv = mc.player.getInventory();
		Planner.Live live = CakeSnapshot.live(screen);
		AbstractContainerScreen<?> cs = screen instanceof AbstractContainerScreen<?> c ? c : null;
		for (Member m : g.members) {
			switch (m.kind) {
				case SHULKER -> shulkerTiles(m, live, cs, inv, out);
				case COMMAND -> {
					String key = m.snapshotKey();
					if (live == Planner.Live.COMMAND && key.equals("cmd:" + CakeSnapshot.liveCommand)) {
						continue;
					}
					Snapshots.Snapshot s = CakeSnapshot.snapshots.get(key);
					Component label = Component.literal("/" + m.command);
					Planner.Target t = new Planner.Target(Member.Kind.COMMAND, null, -1, m.command);
					if (s == null) {
						out.add(new Tile(label, null, 0, null, -1, Component.translatable("cakesnapshot.tile.never_seen"), t, null, false));
					} else {
						out.add(new Tile(label, title(s), s.rows, Items.of(s), s.time, null, t, null, false));
					}
				}
				case ENDER_CHEST -> {
					if (live == Planner.Live.ENDER_CHEST) {
						continue;
					}
					Snapshots.Snapshot s = CakeSnapshot.snapshots.get(Snapshots.ENDER_CHEST);
					Component label = Component.translatable("cakesnapshot.member.ender_chest");
					Planner.Target t = new Planner.Target(Member.Kind.ENDER_CHEST, null, -1, null);
					out.add(s == null
							? new Tile(label, null, 0, null, -1, Component.translatable("cakesnapshot.tile.open_ender_chest"), t, null, false)
							: new Tile(label, title(s), s.rows, Items.of(s), s.time, null, t, null, false));
				}
				case INVENTORY -> {
					if (live == Planner.Live.INVENTORY) {
						continue;
					}
					ItemStack[] items = new ItemStack[45];
					java.util.Arrays.fill(items, ItemStack.EMPTY);
					for (int i = 0; i < 4; i++) {
						items[i] = inv.armor.get(3 - i); // head, chest, legs, feet
					}
					items[4] = inv.offhand.get(0);
					for (int i = 9; i < 36; i++) {
						items[i] = inv.items.get(i);
					}
					for (int i = 0; i < 9; i++) {
						items[36 + i] = inv.items.get(i);
					}
					out.add(new Tile(Component.translatable("cakesnapshot.member.inventory"), inv.getDisplayName(), 5, items, -1, null,
							new Planner.Target(Member.Kind.INVENTORY, null, -1, null), null, false));
				}
			}
		}
		return out;
	}

	private static void shulkerTiles(Member m, Planner.Live live, AbstractContainerScreen<?> cs, Inventory inv, List<Tile> out) {
		List<Boxes.Box> boxes = new ArrayList<>();
		List<ItemStack> stacks = new ArrayList<>();
		long time = -1;
		boolean inEc = m.parent == Member.Parent.ENDER_CHEST;
		if (inEc) {
			if (live == Planner.Live.ENDER_CHEST && cs != null) {
				List<Slot> top = Items.topSlots(cs.getMenu(), inv);
				for (int i = 0; i < top.size(); i++) {
					stacks.add(top.get(i).getItem());
				}
			} else {
				Snapshots.Snapshot s = CakeSnapshot.snapshots.get(Snapshots.ENDER_CHEST);
				if (s == null) {
					out.add(new Tile(label(m, 0, 0), null, 0, null, -1, Component.translatable("cakesnapshot.tile.open_ender_chest"),
							null, null, false));
					return;
				}
				stacks.addAll(List.of(Items.of(s)));
				time = s.time;
			}
		} else {
			stacks.addAll(inv.items);
		}
		for (int i = 0; i < stacks.size(); i++) {
			if (Items.isShulker(stacks.get(i))) {
				boxes.add(Items.box(i, stacks.get(i)));
			}
		}
		Boxes.Found f = Boxes.find(m, boxes);
		if (f.boxes().isEmpty()) {
			out.add(new Tile(label(m, 0, 0), null, 0, null, time, Component.translatable(f.moved() ? "cakesnapshot.tile.moved" : "cakesnapshot.tile.none"),
					null, null, false));
			return;
		}
		int n = f.boxes().size();
		for (int i = 0; i < n; i++) {
			Boxes.Box b = f.boxes().get(i);
			CakeSnapshot.BoxRef ref = new CakeSnapshot.BoxRef(m.parent, b.slot());
			if (live == Planner.Live.SHULKER && ref.equals(CakeSnapshot.liveBox)) {
				continue;
			}
			ItemStack box = stacks.get(b.slot());
			boolean blocked = Boxes.neverClick(b, inEc);
			out.add(new Tile(label(m, n > 1 ? i + 1 : 0, n), box.getHoverName(), 3, Items.contentsCached(box), time, null,
					new Planner.Target(Member.Kind.SHULKER, m.parent, b.slot(), null), ref, blocked));
		}
	}

	private static Component label(Member m, int i, int n) {
		String name = m.name != null && !m.name.isEmpty() ? m.name : Component.translatable("cakesnapshot.member.box").getString();
		Component where = Component.translatable(m.parent == Member.Parent.ENDER_CHEST ? "cakesnapshot.where.ender_chest" : "cakesnapshot.where.inventory");
		String count = i > 0 ? " " + i + "/" + n : "";
		return Component.literal(name + count + " ").append(where.copy().withStyle(ChatFormatting.GRAY));
	}

	private static Component title(Snapshots.Snapshot s) {
		try {
			return s.title == null ? null : Component.Serializer.fromJson(s.title);
		} catch (RuntimeException e) {
			return null;
		}
	}

	// ---------------------------------------------------------------- drawing

	public static void render(Screen screen, GuiGraphics g, int mx, int my) {
		HITS.clear();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !CakeSnapshot.hosts(screen)) {
			return;
		}
		Font font = mc.font;
		lastMatchesShown = lastMatches; // the bar is drawn before the tiles: it shows the last frame's count
		lastMatches = 0;
		if (!words.isEmpty() && screen instanceof AbstractContainerScreen<?> cs) {
			lastMatches += highlightLive(cs, g);
		}
		drawBar(screen, g, font, mx, my);
		Group group = CakeSnapshot.shown();
		lastTileCount = 0;
		if (group == null) {
			return;
		}
		ContainerScreenAccessor acc = (ContainerScreenAccessor) screen;
		TileLayout.Rect panel = new TileLayout.Rect(acc.cakesnapshot$left(), acc.cakesnapshot$top(), acc.cakesnapshot$width(), acc.cakesnapshot$height());
		TileLayout.Rect area = new TileLayout.Rect(2, BAR + 2, screen.width - 4, screen.height - BAR - 4);
		List<Tile> tiles = tiles(mc, screen, group);
		List<int[]> sizes = new ArrayList<>();
		for (Tile t : tiles) {
			sizes.add(new int[] {TILE_W, t.height()});
		}
		TileLayout.Result r = TileLayout.layout(sizes, area, panel, CakeSnapshot.settings.sides(), CakeSnapshot.settings.minScale, CakeSnapshot.page);
		if (CakeSnapshot.page >= r.pages()) {
			CakeSnapshot.page = r.pages() - 1;
		}
		lastTileCount = r.places().size();
		lastPages = r.pages();
		lastScale = r.scale();
		ItemStack hoverItem = ItemStack.EMPTY;
		for (TileLayout.Place p : r.places()) {
			Tile t = tiles.get(p.index());
			ItemStack h = drawTile(g, font, t, p.x(), p.y(), r.scale(), mx, my);
			if (!h.isEmpty()) {
				hoverItem = h;
			}
			int w = (int) Math.ceil(TILE_W * r.scale());
			int ht = (int) Math.ceil(t.height() * r.scale());
			HITS.add(new Hit((int) p.x(), (int) p.y(), w, ht, () -> switchTo(t)));
		}
		if (r.pages() > 1) {
			String pg = (CakeSnapshot.page + 1) + "/" + r.pages();
			int x = screen.width - 60;
			int y = screen.height - 14;
			button(g, font, x, y, 14, "<", mx, my, () -> CakeSnapshot.page = Math.max(0, CakeSnapshot.page - 1));
			g.drawString(font, pg, x + 18, y + 3, 0xFFFFFF);
			button(g, font, x + 40, y, 14, ">", mx, my, () -> CakeSnapshot.page = Math.min(lastPages - 1, CakeSnapshot.page + 1));
		}
		if (!hoverItem.isEmpty()) {
			g.renderTooltip(font, hoverItem, mx, my);
		}
	}

	private static void drawBar(Screen screen, GuiGraphics g, Font font, int mx, int my) {
		int x = 2;
		EditBox sb = box(screen);
		int end = screen.width - 2;
		if (CakeSnapshot.pickMode) {
			Group pg = CakeSnapshot.pickGroup;
			Component what = Component.translatable("cakesnapshot.bar.picking", pg == null ? "" : pg.name, pg == null ? 0 : pg.members.size());
			g.fill(0, 0, screen.width, BAR, 0xC0302000);
			// buttons and search first: on a narrow window the label may run under a toast, they never do
			x += button(g, font, x, 1, -1, Component.translatable("cakesnapshot.bar.done").getString(), mx, my, () -> CakeSnapshot.finishPick(true)) + 4;
			x += button(g, font, x, 1, -1, Component.translatable("cakesnapshot.bar.cancel").getString(), mx, my, () -> CakeSnapshot.finishPick(false)) + 4;
			x += button(g, font, x, 1, -1, Component.translatable("cakesnapshot.bar.add_screen").getString(), mx, my, () -> addThisScreen(screen)) + 6;
			x += drawSearch(g, font, sb, x, mx, my);
			if (end - x > 10) {
				g.drawString(font, font.plainSubstrByWidth(what.getString(), end - x), x, 3, 0xFFE080);
			}
		} else {
			x += button(g, font, x, 1, -1, Component.translatable("cakesnapshot.bar.pick").getString(), mx, my, CakeSnapshot::startPick) + 4;
			x += drawSearch(g, font, sb, x, mx, my);
			List<Group> gs = CakeSnapshot.groups.groups;
			for (int i = 0; i < gs.size() && x < end - 40; i++) {
				final int index = i;
				String name = gs.get(i).name.isEmpty() ? "#" + (i + 1) : gs.get(i).name;
				boolean on = i == CakeSnapshot.shownGroup;
				x += tab(g, font, x, 1, name, on, mx, my, () -> CakeSnapshot.show(index)) + 2;
			}
		}
		if (CakeSnapshot.message != null && CakeSnapshot.ticks < CakeSnapshot.messageUntil) {
			int w = font.width(CakeSnapshot.message);
			int mx0 = screen.width - w - 4;
			g.fill(mx0 - 2, BAR + 1, screen.width - 2, BAR + 12, 0xC0000000);
			g.drawString(font, CakeSnapshot.message, mx0, BAR + 3, 0xFFFFFF);
		}
	}

	/**
	 * The search bar at x (left side of the bar: toasts cover the right end) and, while searching, the match count
	 * after it; returns the width used. Gold in focus mode.
	 */
	private static int drawSearch(GuiGraphics g, Font font, EditBox sb, int x, int mx, int my) {
		if (sb == null) {
			return 0;
		}
		sb.setX(x);
		g.pose().pushPose();
		g.pose().translate(0, 0, 300); // above the live screen's search highlight
		sb.setTextColor(focusMode ? 0xFFD040 : 0xE0E0E0);
		sb.render(g, mx, my, 0);
		if (focusMode) {
			g.renderOutline(sb.getX() - 1, sb.getY() - 1, sb.getWidth() + 2, sb.getHeight() + 2, GOLD);
			g.renderOutline(sb.getX(), sb.getY(), sb.getWidth(), sb.getHeight(), GOLD);
		}
		int w = sb.getWidth() + 4;
		if (!words.isEmpty()) { // live + tiles, last frame
			String n = String.valueOf(lastMatchesShown);
			g.drawString(font, n, x + w, 3, lastMatchesShown > 0 ? 0xFF6060 : 0x909090);
			w += font.width(n) + 6;
		}
		g.pose().popPose();
		return w;
	}

	/** A small button; returns its width. width -1 = fit the text. */
	private static int button(GuiGraphics g, Font font, int x, int y, int w, String text, int mx, int my, Runnable action) {
		int bw = w < 0 ? font.width(text) + 8 : w;
		boolean hover = mx >= x && mx < x + bw && my >= y && my < y + 12;
		g.fill(x, y, x + bw, y + 12, hover ? 0xE0505050 : 0xC0202020);
		g.renderOutline(x, y, bw, 12, 0xFF808080);
		g.drawString(font, text, x + (bw - font.width(text)) / 2, y + 2, 0xFFFFFF);
		HITS.add(new Hit(x, y, bw, 12, action));
		return bw;
	}

	private static int tab(GuiGraphics g, Font font, int x, int y, String text, boolean on, int mx, int my, Runnable action) {
		int bw = font.width(text) + 8;
		boolean hover = mx >= x && mx < x + bw && my >= y && my < y + 12;
		g.fill(x, y, x + bw, y + 12, on ? 0xE0806010 : hover ? 0xE0505050 : 0xC0202020);
		g.drawString(font, text, x + 4, y + 2, on ? 0xFFFFA0 : 0xE0E0E0);
		HITS.add(new Hit(x, y, bw, 12, action));
		return bw;
	}

	/** Draws a tile at (x, y) and scale s; returns the item under the mouse, if any. */
	private static ItemStack drawTile(GuiGraphics g, Font font, Tile t, double x, double y, double s, int mx, int my) {
		ItemStack hovered = ItemStack.EMPTY;
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale((float) s, (float) s, 1);
		int h = t.height();
		// header
		g.fill(0, 0, TILE_W, HEADER, 0xE0101010);
		Component age = t.time() < 0 ? Component.translatable("cakesnapshot.age.live")
				: ageText(Age.of(t.time(), System.currentTimeMillis()));
		String ageStr = (t.target() != null && t.target().kind() == Member.Kind.COMMAND ? "⟳ " : "") + age.getString();
		int ageW = font.width(ageStr);
		String label = font.plainSubstrByWidth(t.label().getString(), TILE_W - ageW - 8);
		g.drawString(font, label, 3, 2, t.blocked() ? 0xFF8080 : 0xFFFFFF);
		g.drawString(font, ageStr, TILE_W - ageW - 3, 2, 0xA0A0A0);
		int top = HEADER;
		if (t.rows() > 0) {
			int body = 17 + t.rows() * 18;
			g.blit(CHEST, 0, top, 0, 0, TILE_W, Math.min(body, 125));
			if (body > 125) { // more than 6 rows can't come from the texture's top part: repeat the last row
				for (int yy = 125; yy < body; yy += 18) {
					g.blit(CHEST, 0, top + yy, 0, 107, TILE_W, Math.min(18, body - yy));
				}
			}
			g.blit(CHEST, 0, top + body, 0, 215, TILE_W, 7);
			if (t.title() != null) {
				g.drawString(font, t.title(), 8, top + 6, 0x404040, false);
			}
			ItemStack[] items = t.items();
			for (int i = 0; items != null && i < Math.min(items.length, t.rows() * 9); i++) {
				ItemStack st = items[i];
				int ix = 8 + (i % 9) * 18;
				int iy = top + 18 + (i / 9) * 18;
				if (!st.isEmpty()) {
					g.renderItem(st, ix, iy);
					g.renderItemDecorations(font, st, ix, iy);
					double sx = x + ix * s;
					double sy = y + iy * s;
					if (mx >= sx && mx < sx + 16 * s && my >= sy && my < sy + 16 * s) {
						hovered = st;
					}
				}
			}
		} else {
			g.fill(0, top, TILE_W, h, 0xD0303030);
			if (t.note() != null) {
				g.drawString(font, font.plainSubstrByWidth(t.note().getString(), TILE_W - 8), 4, top + 7, 0xD0D0D0);
			}
		}
		// drawn like the live screen (not greyed); never-click boxes get a red tint
		g.pose().translate(0, 0, 300);
		if (t.blocked()) {
			g.fill(0, HEADER, TILE_W, h, 0x70500000);
		}
		int found = 0;
		if (!words.isEmpty() && t.rows() > 0 && t.items() != null) {
			ItemStack[] items = t.items();
			for (int i = 0; i < Math.min(items.length, t.rows() * 9); i++) {
				found += highlight(g, items[i], 8 + (i % 9) * 18, top + 18 + (i / 9) * 18);
			}
			lastMatches += found;
		}
		boolean hover = mx >= x && mx < x + TILE_W * s && my >= y && my < y + h * s;
		g.renderOutline(0, 0, TILE_W, h, hover && t.target() != null && !t.blocked() ? 0xFFFFD040 : found > 0 ? MATCH_FRAME : 0xFF404040);
		g.pose().popPose();
		return hovered;
	}

	static Component ageText(Age a) {
		return a.amount() == 0 ? Component.translatable(a.key()) : Component.translatable(a.key(), a.amount());
	}

	// ---------------------------------------------------------------- input

	/** A mouse press on a host screen; false = CakeSnapshot took it (the screen never sees it). */
	public static boolean mouseClicked(Screen screen, double mx, double my, int button) {
		releaseTaken = false;
		if (!CakeSnapshot.hosts(screen) || Minecraft.getInstance().player == null) {
			return true;
		}
		EditBox sb = box(screen);
		if (sb != null) {
			if (mx >= sb.getX() && mx < sb.getX() + sb.getWidth() && my >= sb.getY() && my < sb.getY() + sb.getHeight()) {
				if (button == 0) {
					long now = Util.getMillis();
					if (now - lastSearchClick <= DOUBLE_CLICK_MS) {
						focusMode = !focusMode; // double click: focus mode on/off (like JEI)
						lastSearchClick = 0;
					} else {
						lastSearchClick = now;
					}
					screen.setFocused(sb);
					sb.mouseClicked(mx, my, 0);
				} else if (button == 1) { // right click clears
					sb.setValue("");
					screen.setFocused(sb);
				}
				releaseTaken = true;
				return false;
			}
			if (sb.isFocused()) {
				screen.setFocused(null); // a click elsewhere ends typing; the click itself goes on as usual
			}
		}
		for (int i = HITS.size() - 1; i >= 0; i--) {
			Hit h = HITS.get(i);
			if (h.in(mx, my)) {
				if (button == 0) {
					h.action().run();
				}
				releaseTaken = true;
				return false;
			}
		}
		if (CakeSnapshot.pickMode && screen instanceof AbstractContainerScreen<?> cs) {
			Slot slot = ((ContainerScreenAccessor) cs).cakesnapshot$hovered();
			if (slot != null) {
				if (button == 0) {
					pick(cs, slot);
				}
				releaseTaken = true;
				return false; // in pick mode a click never moves items
			}
		}
		return true;
	}

	public static boolean mouseReleased(Screen screen, double mx, double my, int button) {
		if (releaseTaken) {
			releaseTaken = false;
			return false;
		}
		return true;
	}

	/** A key on a host screen; false = CakeSnapshot used it. */
	public static boolean keyPressed(Screen screen, int key, int scancode, int modifiers) {
		if (!CakeSnapshot.hosts(screen) || key == InputConstants.UNKNOWN.getValue()) {
			return true;
		}
		EditBox sb = box(screen);
		if (sb != null && sb.isFocused()) {
			if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				screen.setFocused(null);
				return false;
			}
			sb.keyPressed(key, scancode, modifiers);
			return false; // while typing no key reaches the screen: E, Q (drop) and 1–9 (hotbar swap) do nothing
		}
		if (sb != null && key == InputConstants.KEY_F && Screen.hasControlDown()) {
			screen.setFocused(sb);
			return false;
		}
		if (keyToggle != null && keyToggle.matches(key, scancode)) {
			CakeSnapshot.toggle();
			return false;
		}
		if (keyPick != null && keyPick.matches(key, scancode)) {
			if (CakeSnapshot.pickMode) {
				CakeSnapshot.finishPick(true);
			} else {
				CakeSnapshot.startPick();
			}
			return false;
		}
		for (int i = 0; i < KEY_GROUP.length; i++) {
			if (KEY_GROUP[i] != null && KEY_GROUP[i].matches(key, scancode)) {
				CakeSnapshot.show(i);
				return false;
			}
		}
		if (CakeSnapshot.pickMode && key == InputConstants.KEY_ESCAPE) {
			CakeSnapshot.finishPick(false);
			return false;
		}
		return true;
	}

	/** Keys pressed with no screen open: open the inventory with the group view on it (opening the inventory sends nothing). */
	public static void tickKeys(Minecraft mc) {
		if (mc.player == null) {
			return;
		}
		int show = -2;
		boolean pick = false;
		while (keyToggle != null && keyToggle.consumeClick()) {
			show = -1;
		}
		while (keyPick != null && keyPick.consumeClick()) {
			pick = true;
		}
		for (int i = 0; i < KEY_GROUP.length; i++) {
			while (KEY_GROUP[i] != null && KEY_GROUP[i].consumeClick()) {
				show = i;
			}
		}
		if (mc.screen != null || (show == -2 && !pick)) {
			return;
		}
		mc.setScreen(new InventoryScreen(mc.player));
		if (pick) {
			CakeSnapshot.startPick();
		} else if (show == -1) {
			CakeSnapshot.toggle();
		} else {
			CakeSnapshot.shownGroup = -1;
			CakeSnapshot.show(show);
		}
	}

	// ---------------------------------------------------------------- actions

	static void switchTo(Tile t) {
		Minecraft mc = Minecraft.getInstance();
		if (CakeSnapshot.pickMode) {
			return;
		}
		if (t.target() == null) {
			return;
		}
		if (t.blocked()) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.never_click"));
			return;
		}
		if (CakeSnapshot.NAV.active()) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.busy"));
			return;
		}
		if (mc.screen instanceof AbstractContainerScreen<?> cs && !cs.getMenu().getCarried().isEmpty()) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.cursor"));
			return;
		}
		Planner.Plan plan = Planner.plan(CakeSnapshot.live(mc.screen), t.target(), CakeSnapshot.enderItem(mc.player.getInventory()));
		if (plan.unreachable() != null) {
			CakeSnapshot.say(Component.translatable(plan.unreachable()));
			return;
		}
		if (plan.alreadyLive()) {
			return;
		}
		CakeSnapshot.NAV.start(plan, t.box());
	}

	static void pick(AbstractContainerScreen<?> cs, Slot slot) {
		Minecraft mc = Minecraft.getInstance();
		Group g = CakeSnapshot.pickGroup;
		ItemStack st = slot.getItem();
		if (g == null) {
			return;
		}
		if (!Items.isShulker(st)) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.pick_box"));
			return;
		}
		Inventory inv = mc.player.getInventory();
		Member.Parent parent;
		int index = slot.getContainerSlot();
		if (slot.container == inv) {
			if (index < 0 || index > 35) {
				CakeSnapshot.say(Component.translatable("cakesnapshot.msg.pick_where"));
				return;
			}
			parent = Member.Parent.INVENTORY;
		} else if (CakeSnapshot.isEnderChest(cs)) {
			parent = Member.Parent.ENDER_CHEST;
		} else {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.pick_where"));
			return;
		}
		Boxes.Box b = Items.box(index, st);
		if (Boxes.neverClick(b, parent == Member.Parent.ENDER_CHEST)) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.never_click"));
			return;
		}
		Member m = Member.shulker(parent, index, b.itemId(), b.customName());
		CakeSnapshot.say(Component.translatable(g.add(m) ? "cakesnapshot.msg.added" : "cakesnapshot.msg.already", st.getHoverName()));
	}

	static void addThisScreen(Screen screen) {
		Group g = CakeSnapshot.pickGroup;
		if (g == null) {
			return;
		}
		Member m = switch (CakeSnapshot.live(screen)) {
			case INVENTORY -> Member.of(Member.Kind.INVENTORY);
			case ENDER_CHEST -> Member.of(Member.Kind.ENDER_CHEST);
			case COMMAND -> Member.command(CakeSnapshot.liveCommandTyped, screen.getTitle().getString());
			default -> null;
		};
		if (m == null) {
			CakeSnapshot.say(Component.translatable("cakesnapshot.msg.screen_unknown"));
			return;
		}
		CakeSnapshot.say(Component.translatable(g.add(m) ? "cakesnapshot.msg.added" : "cakesnapshot.msg.already", screen.getTitle()));
	}
}
