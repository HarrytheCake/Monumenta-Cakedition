package io.github.harrythecake.cakemap;

import io.github.harrythecake.cakemap.core.MapSettings;
import io.github.harrythecake.cakemap.core.BuiltinEdits;
import io.github.harrythecake.cakemap.core.RegionData;
import io.github.harrythecake.cakemap.core.StaticCuts;
import io.github.harrythecake.cakemap.core.Waypoint;
import io.github.harrythecake.cakemap.core.WaypointKind;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * The world map (M): drag to move, scroll to zoom, left-click an icon for "Track this" and
 * "Nearest town", right-click for waypoints. Shows the shard's static map where it applies, else
 * what this game has seen; other dimensions with a map can be picked. Only the player's own marker.
 */
public final class WorldMapScreen extends Screen {
	private static double lastScale = 1;
	private static String lastDim;
	private static double lastX;
	private static double lastZ;

	private final Screen parent;
	private final MapGeometry.View view = new MapGeometry.View();
	private String dim;
	private boolean dragging;
	private double dragX;
	private double dragY;
	private Menu menu;
	/** The waypoint under the cursor when the left button went down (a click, unless it turns into a drag). */
	private Waypoint pressed;
	private double pressedMoved;
	/** A waypoint the map just jumped to: drawn larger for a moment. */
	private Waypoint flash;
	private long flashUntil;
	private Component message;
	private long messageUntil;
	private Button modeButton;
	private Button dimButton;
	/**
	 * Icons too close together under a left click (user, 2026-11-11): a picker on the left third of the window,
	 * one button per waypoint, nearest to the click first; a pick opens that icon's popup. Null = closed.
	 */
	@Nullable
	private List<Waypoint> crowd;
	private int crowdScroll;
	/** Icons count as crowded when their centres are closer than this many icon widths (user, 2026-11-23: 1 was too tight). */
	private static final double CROWD_RADIUS = 1.5;
	private static final int CROWD_ROW = 20;
	private static final int CROWD_TOP = 22;
	/** Dev mode: the selected area as block corners {ax, az, bx, bz} (Shift+drag), or null. */
	@Nullable
	private int[] selection;
	private boolean selecting;

	private record Item(Component label, Runnable action) {
	}

	private static final class Menu {
		double x;
		double y;
		/** Drawn as a column of buttons (the left-click popup) instead of a plain list. */
		boolean buttons;
		final List<Item> items = new ArrayList<>();

		int rowHeight() {
			return buttons ? 20 : 12;
		}
	}

	public WorldMapScreen(@Nullable Screen parent) {
		super(Component.translatable("cakemap.map.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		MapSession s = CakeMap.session();
		LocalPlayer p = Minecraft.getInstance().player;
		if (dim == null) {
			dim = s == null ? "" : s.dimension();
			view.scale = lastScale;
			if (dim.equals(lastDim)) {
				view.centerX = lastX;
				view.centerZ = lastZ;
			} else if (p != null) {
				view.centerX = p.getX();
				view.centerZ = p.getZ();
			}
		}
		view.screenX = width / 2.0;
		view.screenY = height / 2.0;
		// right: Done, Waypoints; left: map mode, Center; the dimension picker takes what is left
		int doneW = Math.min(80, Math.max(50, width / 8));
		int listW = Math.min(80, Math.max(60, width / 7));
		int modeW = Math.min(110, Math.max(60, width / 7));
		int centerW = Math.min(70, Math.max(50, width / 9));
		int right = width - 4 - doneW - 4 - listW - 4;
		int x = 4;
		modeButton = addRenderableWidget(Button.builder(modeLabel(), b -> {
			MapSettings st = CakeMap.settings();
			st.mode = st.mode == MapSettings.Mode.STATIC ? MapSettings.Mode.DYNAMIC : MapSettings.Mode.STATIC;
			CakeMap.saveSettings();
			b.setMessage(modeLabel());
		}).bounds(x, 4, modeW, 20).build());
		x += modeW + 4;
		addRenderableWidget(Button.builder(Component.translatable("cakemap.map.center"), b -> center()).bounds(x, 4, centerW, 20).build());
		x += centerW + 4;
		dimButton = addRenderableWidget(Button.builder(Component.literal(dim), b -> nextDimension()).bounds(x, 4, Math.max(40, right - x), 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cakemap.waypoints.title"), b -> minecraft.setScreen(new WaypointListScreen(this)))
				.bounds(width - 4 - doneW - 4 - listW, 4, listW, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width - 4 - doneW, 4, doneW, 20).build());
		if (dev()) {
			// dev mode's second row: cut the static map, and the two packs
			String[] keys = {"cut", "crop", "undo", "save_pack", "waypoint_pack"};
			Runnable[] actions = {() -> cut(StaticCuts.CUT), () -> cut(StaticCuts.CROP), this::undoCut, this::saveStaticPack, this::saveWaypointPack};
			int bw = Math.min(120, (width - 8 - 4 * (keys.length - 1)) / keys.length);
			for (int i = 0; i < keys.length; i++) {
				Runnable a = actions[i];
				addRenderableWidget(Button.builder(Component.translatable("cakemap.dev." + keys[i]), b -> a.run())
						.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("cakemap.dev." + keys[i] + ".tooltip")))
						.bounds(4 + i * (bw + 4), 28, bw, 20).build());
			}
		}
	}

	private static boolean dev() {
		return CakeMap.settings().devMode;
	}

	/** The height of the toolbar (two rows in dev mode). */
	private int bar() {
		return dev() ? 52 : 28;
	}

	private Component modeLabel() {
		return Component.translatable("cakemap.settings.mode." + CakeMap.settings().mode.name().toLowerCase(java.util.Locale.ROOT));
	}

	private void nextDimension() {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		List<String> dims = s.dimensions();
		int i = dims.indexOf(dim);
		dim = dims.get((i + 1) % dims.size());
		dimButton.setMessage(Component.literal(dim));
		center();
	}

	private void center() {
		LocalPlayer p = Minecraft.getInstance().player;
		MapSession s = CakeMap.session();
		if (p != null && s != null && dim.equals(s.dimension())) {
			view.centerX = p.getX();
			view.centerZ = p.getZ();
		} else if (s != null) {
			// another dimension: the middle of what is known there
			List<long[]> known = s.store(dim).knownRegions();
			if (!known.isEmpty()) {
				view.centerX = known.get(0)[0] * RegionData.SIZE + 256;
				view.centerZ = known.get(0)[1] * RegionData.SIZE + 256;
			}
		}
	}

	@Override
	public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		MapSession s = CakeMap.session();
		ctx.fill(0, 0, width, height, 0xFF16181B);
		MapDraw.map(ctx, view, MapDraw.rect(0, 0, width, height), s, dim, 1F, false);
		if (s == null) {
			return;
		}
		Waypoint hovered = crowd != null ? crowdRowAt(mouseX, mouseY) : menu == null ? hoveredWaypoint(mouseX, mouseY) : null;
		float size = iconSize();
		boolean flashing = flash != null && System.currentTimeMillis() < flashUntil;
		for (Waypoint w : s.shownWaypoints(dim)) {
			if (w == hovered || (flashing && w.id.equals(flash.id))) {
				continue; // drawn last, on top
			}
			drawWaypoint(ctx, w, size);
		}
		if (flashing) {
			double pulse = 1 + 0.25 * Math.abs(Math.sin((flashUntil - System.currentTimeMillis()) / 160.0));
			drawWaypoint(ctx, flash, (float) (size * 1.3 * pulse));
		}
		if (hovered != null) {
			if (crowd != null) {
				// the picker's row under the mouse: its icon on the map, bigger and ringed
				double[] hp = view.toScreen(hovered.x + 0.5, hovered.z + 0.5);
				MapDraw.outline(ctx.pose().last().pose(), MapDraw.circle(hp[0], hp[1], (size + 6) / 2.0 + 2.5, 24), 1.5, 0xFFFFFF, 1F);
				drawWaypoint(ctx, hovered, size + 6);
			} else {
				drawWaypoint(ctx, hovered, size + 3);
			}
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && dim.equals(s.dimension())) {
			double[] p = view.toScreen(player.getX(), player.getZ());
			if (CakeMap.settings().marker == MapSettings.Marker.HEAD) {
				PlayerFaceRenderer.draw(ctx, player.getSkin(), (int) Math.round(p[0]) - 5, (int) Math.round(p[1]) - 5, 10);
			} else {
				Icons.arrow(ctx, p[0], p[1], 12, player.getYRot() + 180);
			}
		}
		if (dev()) {
			drawCuts(ctx, s);
		}
		ctx.fill(0, 0, width, bar(), 0x80000000);
	}

	/** Dev mode: the cuts (red) and crops (cyan) made in this dimension, and the selection (yellow). */
	private void drawCuts(GuiGraphics ctx, MapSession s) {
		for (StaticCuts.Cut c : DevMap.cuts(s.server).of(dim)) {
			int[] r = screenRect(c.x1(), c.z1(), c.x2(), c.z2());
			ctx.renderOutline(r[0], r[1], r[2] - r[0], r[3] - r[1], c.op().equals(StaticCuts.CUT) ? 0xC0FF5050 : 0xC040E0FF);
		}
		if (selection != null) {
			int[] r = screenRect(selection[0], selection[1], selection[2], selection[3]);
			ctx.fill(r[0], r[1], r[2], r[3], 0x40FFD24A);
			ctx.renderOutline(r[0], r[1], r[2] - r[0], r[3] - r[1], 0xFFFFD24A);
			String size = Component.translatable("cakemap.dev.size", Math.abs(selection[2] - selection[0]) + 1, Math.abs(selection[3] - selection[1]) + 1).getString();
			ctx.drawString(font, size, r[0] + 3, r[1] + 3, 0xFFFFD24A);
		}
	}

	/** Blocks (x1, z1)..(x2, z2), both inclusive, as a screen rectangle {left, top, right, bottom}. */
	private int[] screenRect(int x1, int z1, int x2, int z2) {
		double[] a = view.toScreen(Math.min(x1, x2), Math.min(z1, z2));
		double[] b = view.toScreen(Math.max(x1, x2) + 1, Math.max(z1, z2) + 1);
		return new int[] {(int) Math.floor(Math.min(a[0], b[0])), (int) Math.floor(Math.min(a[1], b[1])),
				(int) Math.ceil(Math.max(a[0], b[0])), (int) Math.ceil(Math.max(a[1], b[1]))};
	}

	private int[] blockAt(double mx, double my) {
		double[] w = view.toWorld(mx, my);
		return new int[] {(int) Math.floor(w[0]), (int) Math.floor(w[1])};
	}

	// ---- dev mode: static map cuts and the packs ----

	private void cut(String op) {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		if (selection == null) {
			showMessage(Component.translatable("cakemap.dev.select_first"));
			return;
		}
		StaticCuts.Cut c = StaticCuts.Cut.of(dim, op, selection[0], selection[1], selection[2], selection[3]);
		DevMap.cuts(s.server).add(c);
		if (!saveCuts(s)) {
			return;
		}
		selection = null;
		Component done = Component.translatable(op.equals(StaticCuts.CUT) ? "cakemap.dev.cut_done" : "cakemap.dev.crop_done",
				c.x2() - c.x1() + 1, c.z2() - c.z1() + 1, dim);
		showMessage(staticShown(s) ? done : done.copy().append(" ").append(Component.translatable("cakemap.dev.static_hidden")));
	}

	private void undoCut() {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		StaticCuts.Cut c = DevMap.cuts(s.server).undo(dim);
		if (c == null) {
			showMessage(Component.translatable("cakemap.dev.nothing_to_undo"));
			return;
		}
		if (saveCuts(s)) {
			showMessage(Component.translatable("cakemap.dev.undone", Component.translatable("cakemap.dev." + c.op()),
					c.x2() - c.x1() + 1, c.z2() - c.z1() + 1));
		}
	}

	private boolean saveCuts(MapSession s) {
		try {
			DevMap.cutsChanged(s.server);
			return true;
		} catch (java.io.IOException e) {
			CakeMap.LOG.error("CakeMap: saving the cuts failed", e);
			showMessage(Component.translatable("cakemap.dev.save_failed", e.toString()));
			return false;
		}
	}

	private boolean staticShown(MapSession s) {
		return CakeMap.settings().mode == MapSettings.Mode.STATIC && StaticMaps.shard(s.server, dim) != null && s.showStatic(dim);
	}

	private void saveStaticPack() {
		MapSession s = CakeMap.session();
		if (s != null) {
			DevMap.saveStaticPack(s.server, DevMap::say);
		}
	}

	private void saveWaypointPack() {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		try {
			java.nio.file.Path zip = DevMap.writeWaypointPack(s.server);
			BuiltinEdits e = DevMap.edits(s.server);
			DevMap.say(zip == null ? Component.translatable("cakemap.dev.waypoint_pack_empty")
					: Component.translatable("cakemap.dev.waypoint_pack_saved", zip.toString(), e.newCount(), e.fixedCount(), e.removedCount()));
		} catch (java.io.IOException ex) {
			CakeMap.LOG.error("CakeMap: writing the waypoints pack failed", ex);
			DevMap.say(Component.translatable("cakemap.dev.save_failed", ex.toString()));
		}
	}

	/** Dev mode: changes the built-in waypoint edits, saves them and shows the waypoints again. */
	private void editBuiltins(MapSession s, java.util.function.Consumer<BuiltinEdits> change) {
		change.accept(DevMap.edits(s.server));
		try {
			DevMap.editsChanged(s.server);
		} catch (java.io.IOException e) {
			CakeMap.LOG.error("CakeMap: saving the built-in waypoint edits failed", e);
			showMessage(Component.translatable("cakemap.dev.save_failed", e.toString()));
		}
	}

	/** A line under the toolbar for a few seconds (also from {@link DevMap#say}). */
	void showMessage(Component text) {
		message = text;
		messageUntil = System.currentTimeMillis() + 5000;
	}

	private float iconSize() {
		return (float) Math.max(9, Math.min(16, 8 + view.scale * 4));
	}

	private void drawWaypoint(GuiGraphics ctx, Waypoint w, float size) {
		double[] p = view.toScreen(w.x + 0.5, w.z + 0.5);
		if (p[0] < -16 || p[1] < -16 || p[0] > width + 16 || p[1] > height + 16) {
			return;
		}
		MapSession s = CakeMap.session();
		if (s != null && s.waypoints.isTracked(w)) {
			// a yellow ring around the tracked waypoint
			MapDraw.outline(ctx.pose().last().pose(), MapDraw.circle(p[0], p[1], size / 2.0 + 2.5, 24), 1.2, 0xFFE15A, 1F);
		}
		Icons.draw(ctx, w, p[0], p[1], size, 1F);
	}

	@Override
	public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		MapTextures.frame();
		double[] w = view.toWorld(mouseX, mouseY);
		int bx = (int) Math.floor(w[0]);
		int bz = (int) Math.floor(w[1]);
		String y = heightAt(bx, bz);
		String coords = bx + ", " + (y == null ? "?" : y) + ", " + bz;
		ctx.fill(0, height - 14, font.width(coords) + 8, height, 0x80000000);
		ctx.drawString(font, coords, 4, height - 11, 0xFFFFFFFF);
		Component hint = Component.translatable("cakemap.map.hint");
		int hintW = font.width(hint);
		// next to the coordinates when it fits, else a line above them
		int hintY = font.width(coords) + 8 + 12 + hintW <= width ? height - 11 : height - 25;
		if (hintY != height - 11 && crowd == null) {
			ctx.fill(width - hintW - 8, hintY - 3, width, hintY + 11, 0x80000000);
		}
		if (crowd == null) { // the picker covers the bottom left; its own title says what to do
			ctx.drawString(font, hint, width - hintW - 4, hintY, 0xFFB0B0B0);
			if (dev()) {
				Component devHint = Component.translatable("cakemap.dev.hint");
				int dy = hintY == height - 11 ? height - 25 : height - 39;
				ctx.fill(0, dy - 3, font.width(devHint) + 8, dy + 11, 0x80000000);
				ctx.drawString(font, devHint, 4, dy, 0xFFFFD24A);
			}
		}
		MapSession s = CakeMap.session();
		if (s != null && StaticMaps.shard(s.server, dim) != null && !s.showStatic(dim) && CakeMap.settings().mode == MapSettings.Mode.STATIC) {
			Component why = !s.revealed(dim) ? Component.translatable("cakemap.static.not_revealed") : Component.translatable("cakemap.static.mismatch");
			ctx.drawCenteredString(font, why, width / 2, bar() + 4, 0xFFFFD27F);
		}
		Waypoint hovered = menu == null && crowd == null ? hoveredWaypoint(mouseX, mouseY) : null;
		if (hovered != null) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal(hovered.name.isEmpty() ? Component.translatable(hovered.kind().translationKey()).getString() : hovered.name));
			lines.add(Component.translatable(hovered.kind().translationKey()).withStyle(st -> st.withColor(0xA0A0A0)));
			lines.add(Component.literal(hovered.x + ", " + hovered.y + ", " + hovered.z).withStyle(st -> st.withColor(0xA0A0A0)));
			LocalPlayer p = Minecraft.getInstance().player;
			if (p != null && s != null && hovered.dimension.equals(s.dimension())) {
				lines.add(Component.translatable("cakemap.waypoint.distance", Math.round(Math.sqrt(hovered.distanceSq(p.getX(), p.getY(), p.getZ())))));
			}
			ctx.renderComponentTooltip(font, lines, mouseX, mouseY);
		}
		if (crowd != null) {
			drawCrowd(ctx, mouseX, mouseY);
		}
		if (menu != null) {
			drawMenu(ctx, mouseX, mouseY);
		}
		if (message != null && System.currentTimeMillis() < messageUntil) {
			ctx.drawCenteredString(font, message, width / 2, bar() + 16, 0xFFFFD27F);
		}
	}

	private String heightAt(int x, int z) {
		MapSession s = CakeMap.session();
		if (s == null) {
			return null;
		}
		RegionData r = s.store(dim).peek(Math.floorDiv(x, RegionData.SIZE), Math.floorDiv(z, RegionData.SIZE));
		if (r == null) {
			return null;
		}
		int i = RegionData.index(Math.floorMod(x, RegionData.SIZE), Math.floorMod(z, RegionData.SIZE));
		return r.known(i) ? String.valueOf(r.height[i]) : null;
	}

	@Nullable
	private Waypoint hoveredWaypoint(double mx, double my) {
		MapSession s = CakeMap.session();
		if (s == null || my < bar()) {
			return null;
		}
		Waypoint best = null;
		double reach = Math.max(7, iconSize() / 2 + 1);
		double bestD = reach * reach;
		List<Waypoint> shown = s.shownWaypoints(dim);
		// top layer first: where icons overlap, the one drawn on top wins
		for (int i = shown.size() - 1; i >= 0; i--) {
			Waypoint w = shown.get(i);
			double[] p = view.toScreen(w.x + 0.5, w.z + 0.5);
			double d = (p[0] - mx) * (p[0] - mx) + (p[1] - my) * (p[1] - my);
			if (d < bestD) {
				bestD = d;
				best = w;
			}
		}
		return best;
	}

	// ---- right-click menu ----

	private void openMenu(double mx, double my) {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		Menu m = new Menu();
		m.x = mx;
		m.y = my;
		Waypoint w = hoveredWaypoint(mx, my);
		double[] wp = view.toWorld(mx, my);
		int bx = (int) Math.floor(wp[0]);
		int bz = (int) Math.floor(wp[1]);
		String hy = heightAt(bx, bz);
		int by = hy == null ? (minecraft.player == null ? 64 : minecraft.player.getBlockY()) : Integer.parseInt(hy) + 1;
		if (w != null) {
			m.items.add(trackItem(s, w));
			m.items.add(new Item(Component.translatable(w.bookmarked ? "cakemap.waypoint.unbookmark" : "cakemap.waypoint.bookmark"), () -> s.waypoints.setBookmarked(w, !w.bookmarked)));
			if (!w.builtin) {
				m.items.add(new Item(Component.translatable("cakemap.waypoint.edit"), () -> minecraft.setScreen(new WaypointEditScreen(this, w, false))));
				m.items.add(new Item(Component.translatable("cakemap.waypoint.delete"), () -> s.waypoints.remove(w)));
			} else {
				m.items.add(new Item(Component.translatable("cakemap.waypoint.hide"), () -> s.waypoints.setHidden(w, true)));
				if (dev()) {
					m.items.add(new Item(Component.translatable("cakemap.dev.builtin_edit"), () -> minecraft.setScreen(new WaypointEditScreen(this, w, false,
							edited -> editBuiltins(s, e -> e.update(w.id, edited))))));
					m.items.add(new Item(Component.translatable("cakemap.dev.builtin_remove"), () -> editBuiltins(s, e -> e.remove(w.id))));
					if (DevMap.edits(s.server).isFixed(w.id)) {
						m.items.add(new Item(Component.translatable("cakemap.dev.builtin_reset"), () -> editBuiltins(s, e -> e.resetFix(w.id))));
					}
				}
			}
		}
		m.items.add(new Item(Component.translatable("cakemap.map.add_here"), () -> minecraft.setScreen(new WaypointEditScreen(this,
				new Waypoint("", WaypointKind.PLAYER, dim, bx, by, bz), true))));
		m.items.add(new Item(Component.translatable("cakemap.map.add_temporary_here"), () -> {
			Waypoint t = new Waypoint(Component.translatable("cakemap.kind.player_temporary").getString(), WaypointKind.PLAYER_TEMPORARY, dim, bx, by, bz);
			s.waypoints.add(t);
		}));
		if (dev()) {
			m.items.add(new Item(Component.translatable("cakemap.dev.builtin_new"), () -> minecraft.setScreen(new WaypointEditScreen(this,
					new Waypoint("", WaypointKind.POI, dim, bx, by, bz), true, edited -> editBuiltins(s, e -> e.addNew(edited))))));
			int removed = DevMap.edits(s.server).removedCount();
			if (removed > 0) {
				m.items.add(new Item(Component.translatable("cakemap.dev.builtin_restore", removed), () -> editBuiltins(s, BuiltinEdits::restoreRemoved)));
			}
		}
		menu = m;
	}

	private Item trackItem(MapSession s, Waypoint w) {
		boolean on = s.waypoints.isTracked(w);
		return new Item(Component.translatable(on ? "cakemap.waypoint.untrack" : "cakemap.waypoint.track"), () -> {
			s.waypoints.track(on ? null : w);
			CakeMap.notice(Component.translatable(on ? "cakemap.waypoint.untracked" : "cakemap.waypoint.tracked", label(w)));
		});
	}

	private static String label(Waypoint w) {
		return w.name.isEmpty() ? Component.translatable(w.kind().translationKey()).getString() : w.name;
	}

	/** Left click on an icon: two buttons next to it. */
	private void openIconMenu(Waypoint w) {
		MapSession s = CakeMap.session();
		if (s == null) {
			return;
		}
		double[] p = view.toScreen(w.x + 0.5, w.z + 0.5);
		Menu m = new Menu();
		m.buttons = true;
		m.x = p[0] + iconSize() / 2 + 4;
		m.y = p[1] - 10;
		m.items.add(trackItem(s, w));
		m.items.add(new Item(Component.translatable("cakemap.map.nearest_town"), () -> nearestTown(s, w)));
		menu = m;
	}

	/** A left click on an icon: its popup, or the picker when other icons overlap it. */
	private void clickIcon(Waypoint w) {
		List<Waypoint> near = crowdNear(w);
		if (near.size() < 2) {
			openIconMenu(w);
			return;
		}
		crowd = near;
		crowdScroll = 0;
		// keep the crowded spot visible: out from under the picker, into the middle of the free part
		double[] p = view.toScreen(w.x + 0.5, w.z + 0.5);
		int[] b = crowdBox();
		if (p[0] < b[2] + iconSize()) {
			double[] from = view.toWorld(p[0], p[1]);
			double[] to = view.toWorld(b[2] + (width - b[2]) / 2.0, p[1]);
			view.centerX += from[0] - to[0];
			view.centerZ += from[1] - to[1];
		}
	}

	/** The shown waypoints whose icons overlap {@code w}'s (centres closer than 1.5 icons): {@code w} first, then nearest. */
	private List<Waypoint> crowdNear(Waypoint w) {
		MapSession s = CakeMap.session();
		List<Waypoint> out = new ArrayList<>();
		if (s == null) {
			return out;
		}
		double[] c = view.toScreen(w.x + 0.5, w.z + 0.5);
		double r = iconSize() * CROWD_RADIUS;
		java.util.Map<Waypoint, Double> dist = new java.util.IdentityHashMap<>();
		for (Waypoint o : s.shownWaypoints(dim)) {
			double[] p = view.toScreen(o.x + 0.5, o.z + 0.5);
			double d = Math.hypot(p[0] - c[0], p[1] - c[1]);
			if (o == w || d < r) {
				out.add(o);
				dist.put(o, o == w ? -1 : d);
			}
		}
		out.sort(java.util.Comparator.comparingDouble(dist::get));
		return out;
	}

	/** {left, top, right, bottom} of the picker: the left third of the window under the toolbar. */
	private int[] crowdBox() {
		return new int[] {0, bar(), Math.max(150, width / 3), height - 15};
	}

	private int crowdRows() {
		int[] b = crowdBox();
		return Math.max(1, (b[3] - 4 - (b[1] + CROWD_TOP)) / CROWD_ROW);
	}

	@Nullable
	private Waypoint crowdRowAt(double mx, double my) {
		if (crowd == null) {
			return null;
		}
		int[] b = crowdBox();
		int top = b[1] + CROWD_TOP;
		if (mx < b[0] + 4 || mx >= b[2] - 4 || my < top) {
			return null;
		}
		int i = (int) ((my - top) / CROWD_ROW);
		if (i >= crowdRows() || crowdScroll + i >= crowd.size()) {
			return null;
		}
		return crowd.get(crowdScroll + i);
	}

	private boolean inCrowdBox(double mx, double my) {
		int[] b = crowdBox();
		return crowd != null && mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3];
	}

	private void drawCrowd(GuiGraphics ctx, int mx, int my) {
		int[] b = crowdBox();
		ctx.pose().pushPose();
		ctx.pose().translate(0, 0, 400);
		ctx.fill(b[0], b[1], b[2], b[3], 0xB0000000);
		ctx.renderOutline(b[0], b[1], b[2] - b[0], b[3] - b[1], 0xFFFFFFFF);
		ctx.drawString(font, font.plainSubstrByWidth(Component.translatable("cakemap.map.nearby", crowd.size()).getString(), b[2] - b[0] - 12),
				b[0] + 6, b[1] + 7, 0xFFFFFFFF);
		int rows = crowdRows();
		crowdScroll = Math.max(0, Math.min(crowdScroll, crowd.size() - rows));
		int top = b[1] + CROWD_TOP;
		LocalPlayer p = Minecraft.getInstance().player;
		MapSession s = CakeMap.session();
		Waypoint over = crowdRowAt(mx, my);
		for (int i = 0; i < rows && crowdScroll + i < crowd.size(); i++) {
			Waypoint w = crowd.get(crowdScroll + i);
			int x0 = b[0] + 4;
			int x1 = b[2] - (crowd.size() > rows ? 8 : 4);
			int y0 = top + i * CROWD_ROW;
			boolean hover = w == over;
			ctx.fill(x0, y0 + 1, x1, y0 + CROWD_ROW - 1, hover ? 0xFF3C4658 : 0xFF262B34);
			ctx.renderOutline(x0, y0 + 1, x1 - x0, CROWD_ROW - 2, hover ? 0xFFFFFFFF : 0xFF6A7080);
			Icons.draw(ctx, w, x0 + 11, y0 + CROWD_ROW / 2.0, 14, 1F);
			String dist = "";
			if (p != null && s != null && w.dimension.equals(s.dimension())) {
				dist = Math.round(Math.sqrt(w.distanceSq(p.getX(), p.getY(), p.getZ()))) + "m";
			}
			int textX = x0 + 22;
			int right = x1 - 6 - font.width(dist) - 6;
			String name = font.plainSubstrByWidth(label(w), Math.max(0, right - textX));
			int nameColor = hover ? 0xFFFFFF7F : (w.color != 0 ? 0xFF000000 | w.color : 0xFFFFFFFF);
			ctx.drawString(font, name, textX, y0 + 6, nameColor);
			int kindX = textX + font.width(name) + 6;
			String kind = Component.translatable(w.kind().translationKey()).getString();
			if (kindX + font.width(kind) <= right) { // the kind only when it fits whole
				ctx.drawString(font, kind, kindX, y0 + 6, 0xFF9A9A9A);
			}
			ctx.drawString(font, dist, x1 - 5 - font.width(dist), y0 + 6, 0xFFC8C8C8);
		}
		if (crowd.size() > rows) {
			// a thin scroll bar on the right
			int trackH = rows * CROWD_ROW;
			int barH = Math.max(8, trackH * rows / crowd.size());
			int barY = top + (trackH - barH) * crowdScroll / Math.max(1, crowd.size() - rows);
			ctx.fill(b[2] - 6, top, b[2] - 3, top + trackH, 0x40FFFFFF);
			ctx.fill(b[2] - 6, barY, b[2] - 3, barY + barH, 0xFFFFFFFF);
		}
		ctx.pose().popPose();
	}

	/** Moves the map to the town nearest to {@code from} and puts the mouse cursor on it. */
	private void nearestTown(MapSession s, Waypoint from) {
		Waypoint town = s.waypoints.nearest(dim, WaypointKind.TOWN, from.x + 0.5, from.z + 0.5, from);
		if (town == null) {
			message = Component.translatable("cakemap.map.no_town");
			messageUntil = System.currentTimeMillis() + 3000;
			return;
		}
		view.centerX = town.x + 0.5;
		view.centerZ = town.z + 0.5;
		flash = town;
		flashUntil = System.currentTimeMillis() + 2000;
		com.mojang.blaze3d.platform.Window win = minecraft.getWindow();
		// vanilla's own cursor call (mods that move GLFW to another thread, like Ixeris, handle it)
		com.mojang.blaze3d.platform.InputConstants.grabOrReleaseMouse(win.getWindow(), org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL,
				view.screenX * win.getScreenWidth() / win.getGuiScaledWidth(), view.screenY * win.getScreenHeight() / win.getGuiScaledHeight());
	}

	private int[] menuBox() {
		int w = 0;
		for (Item i : menu.items) {
			w = Math.max(w, font.width(i.label));
		}
		w += menu.buttons ? 20 : 12;
		int h = menu.items.size() * menu.rowHeight() + 4;
		int x = (int) Math.min(menu.x, width - w - 2);
		int y = (int) Math.min(menu.y, height - h - 2);
		return new int[] {x, y, w, h};
	}

	private void drawMenu(GuiGraphics ctx, int mx, int my) {
		int[] b = menuBox();
		ctx.pose().pushPose();
		ctx.pose().translate(0, 0, 400);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], 0xF0101214);
		ctx.renderOutline(b[0], b[1], b[2], b[3], 0xFF5A6070);
		int rh = menu.rowHeight();
		for (int i = 0; i < menu.items.size(); i++) {
			int iy = b[1] + 2 + i * rh;
			boolean hover = mx >= b[0] && mx < b[0] + b[2] && my >= iy && my < iy + rh;
			if (menu.buttons) {
				ctx.fill(b[0] + 2, iy + 1, b[0] + b[2] - 2, iy + rh - 1, hover ? 0xFF3C4658 : 0xFF262B34);
				ctx.renderOutline(b[0] + 2, iy + 1, b[2] - 4, rh - 2, hover ? 0xFFFFFFFF : 0xFF6A7080);
				ctx.drawCenteredString(font, menu.items.get(i).label, b[0] + b[2] / 2, iy + (rh - 8) / 2,
						hover ? 0xFFFFFF7F : 0xFFFFFFFF);
				continue;
			}
			if (hover) {
				ctx.fill(b[0] + 1, iy, b[0] + b[2] - 1, iy + rh, 0xFF2E3440);
			}
			ctx.drawString(font, menu.items.get(i).label, b[0] + 6, iy + 2, hover ? 0xFFFFFF7F : 0xFFFFFFFF);
		}
		ctx.pose().popPose();
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (crowd != null) {
			// a row picks that waypoint (its popup); elsewhere in the picker nothing; outside it closes
			if (inCrowdBox(mx, my)) {
				Waypoint w = button == 0 ? crowdRowAt(mx, my) : null;
				if (w != null) {
					crowd = null;
					openIconMenu(w);
				}
				return true;
			}
			crowd = null;
			return true;
		}
		if (menu != null) {
			int[] b = menuBox();
			Menu m = menu;
			menu = null;
			if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] + 2 && my < b[1] + b[3] - 2) {
				int i = (int) ((my - b[1] - 2) / m.rowHeight());
				if (i >= 0 && i < m.items.size()) {
					m.items.get(i).action.run();
				}
			}
			return true;
		}
		if (super.mouseClicked(mx, my, button)) {
			return true;
		}
		if (button == 1) {
			openMenu(mx, my);
			return true;
		}
		if (button == 0 && my >= bar() && dev() && hasShiftDown()) {
			// dev mode: Shift+drag selects an area for Cut / Crop
			int[] b = blockAt(mx, my);
			selection = new int[] {b[0], b[1], b[0], b[1]};
			selecting = true;
			return true;
		}
		if (button == 0 && my >= bar()) {
			dragging = true;
			dragX = mx;
			dragY = my;
			pressed = hoveredWaypoint(mx, my);
			pressedMoved = 0;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (selecting && button == 0) {
			selecting = false;
			return true;
		}
		if (button == 0 && dragging && pressed != null && pressedMoved < 4) {
			clickIcon(pressed);
		}
		pressed = null;
		dragging = false;
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (selecting && button == 0 && selection != null) {
			int[] b = blockAt(mx, my);
			selection[2] = b[0];
			selection[3] = b[1];
			return true;
		}
		if (dragging && button == 0) {
			pressedMoved += Math.abs(mx - dragX) + Math.abs(my - dragY);
			double[] a = view.toWorld(dragX, dragY);
			double[] b = view.toWorld(mx, my);
			view.centerX += a[0] - b[0];
			view.centerZ += a[1] - b[1];
			dragX = mx;
			dragY = my;
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (inCrowdBox(mx, my)) {
			crowdScroll -= (int) Math.signum(vertical);
			return true;
		}
		double[] before = view.toWorld(mx, my);
		double next = view.scale * Math.pow(2, vertical * 0.5);
		view.scale = Math.max(1 / 16.0, Math.min(16, next));
		double[] after = view.toWorld(mx, my);
		// keep the point under the cursor in place
		view.centerX += before[0] - after[0];
		view.centerZ += before[1] - after[1];
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (crowd != null && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
			crowd = null; // Esc closes the picker first, then the map
			return true;
		}
		if (selection != null && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
			selection = null; // then the dev selection
			return true;
		}
		if (CakeMap.KEYS.get("world_map").matches(keyCode, scanCode) && menu == null) {
			onClose();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		lastScale = view.scale;
		lastDim = dim;
		lastX = view.centerX;
		lastZ = view.centerZ;
		minecraft.setScreen(parent);
	}

	/** For the self-test: dev mode's selection (block corners). */
	void selectForTest(int ax, int az, int bx, int bz) {
		selection = new int[] {ax, az, bx, bz};
	}

	/** For the self-test: the Cut / Crop button. */
	void cutForTest(String op) {
		cut(op);
	}

	/** For the self-test: the Undo cut button. */
	void undoForTest() {
		undoCut();
	}

	/** For the self-test: "New built-in waypoint here" saved. */
	void newBuiltinForTest(Waypoint w) {
		MapSession s = CakeMap.session();
		if (s != null) {
			editBuiltins(s, e -> e.addNew(w));
		}
	}

	/** For the self-test: "Remove built-in". */
	void removeBuiltinForTest(String id) {
		MapSession s = CakeMap.session();
		if (s != null) {
			editBuiltins(s, e -> e.remove(id));
		}
	}

	/** For the self-test. */
	MapGeometry.View view() {
		return view;
	}

	/** For the self-test: what a left click on {@code w} does. */
	void openIconMenuForTest(Waypoint w) {
		openIconMenu(w);
	}

	/** For the self-test: a left click on the waypoint with the most icons over it; the picker's rows (0 = none). */
	int openCrowdForTest() {
		MapSession s = CakeMap.session();
		if (s == null) {
			return 0;
		}
		Waypoint best = null;
		int most = 0;
		for (Waypoint w : s.shownWaypoints(dim)) {
			int n = crowdNear(w).size();
			if (n > most) {
				most = n;
				best = w;
			}
		}
		if (best != null) {
			clickIcon(best);
		}
		return crowd == null ? 0 : crowd.size();
	}

	/** For the self-test: picks row i of the picker; true when that icon's popup opened. */
	boolean pickForTest(int i) {
		if (crowd == null || i >= crowd.size()) {
			return false;
		}
		Waypoint w = crowd.get(i);
		crowd = null;
		openIconMenu(w);
		return menu != null && menu.buttons;
	}

	/** For the self-test: the popup's second button. */
	void nearestTownForTest(Waypoint w) {
		menu = null;
		MapSession s = CakeMap.session();
		if (s != null) {
			nearestTown(s, w);
		}
	}
}
