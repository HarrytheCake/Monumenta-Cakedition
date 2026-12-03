package io.github.harrythecake.cakesnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Places snapshot tiles around the live screen's panel: the sides in the settings' order (right, left, below), each
 * filled in columns (top to bottom, then the next column outward from the panel), all tiles at one scale: the
 * largest of 1, 0.95, … down to the minimum at which every tile fits. When they don't fit even at the minimum, the
 * tiles are split into pages at the minimum scale.
 */
public final class TileLayout {
	public static final int GAP = 4;

	public record Rect(int x, int y, int w, int h) {
		int right() {
			return x + w;
		}

		int bottom() {
			return y + h;
		}
	}

	/** Tile {@code index} (into the input list) at x, y (screen, unscaled) drawn at {@link Result#scale}. */
	public record Place(int index, double x, double y) {
	}

	/** The placed tiles of the page asked for, the scale, and how many pages there are. */
	public record Result(double scale, List<Place> places, int pages) {
	}

	private TileLayout() {
	}

	/**
	 * @param sizes   each tile's width and height at scale 1
	 * @param screen  the area tiles may use (screen minus the top bar)
	 * @param panel   the live screen's panel
	 * @param sides   "right", "left", "below" in order
	 * @param page    which page to return (clamped)
	 */
	public static Result layout(List<int[]> sizes, Rect screen, Rect panel, List<String> sides, double minScale, int page) {
		if (sizes.isEmpty()) {
			return new Result(1, List.of(), 1);
		}
		List<Rect> regions = regions(screen, panel, sides);
		minScale = Math.max(0.1, Math.min(1, minScale));
		for (int step = 0; ; step++) {
			double s = Math.round((1.0 - step * 0.05) * 100) / 100.0;
			if (s < minScale - 1e-9) {
				break;
			}
			List<Place> p = pack(sizes, 0, regions, s, sides);
			if (p.size() == sizes.size()) {
				return new Result(s, p, 1);
			}
		}
		// pages at the minimum scale
		List<List<Place>> pages = new ArrayList<>();
		int from = 0;
		while (from < sizes.size()) {
			List<Place> p = pack(sizes, from, regions, minScale, sides);
			if (p.isEmpty()) { // a tile bigger than every region: put it alone at the first region's corner
				Rect r = regions.isEmpty() ? screen : regions.get(0);
				p = List.of(new Place(from, r.x(), r.y()));
			}
			pages.add(p);
			from += p.size();
		}
		int pg = Math.max(0, Math.min(page, pages.size() - 1));
		return new Result(minScale, pages.get(pg), pages.size());
	}

	static List<Rect> regions(Rect screen, Rect panel, List<String> sides) {
		List<Rect> out = new ArrayList<>();
		for (String side : sides) {
			Rect r = switch (side) {
				case "right" -> new Rect(panel.right() + GAP, screen.y(), screen.right() - panel.right() - GAP, screen.h());
				case "left" -> new Rect(screen.x(), screen.y(), panel.x() - GAP - screen.x(), screen.h());
				case "below" -> new Rect(panel.x(), panel.bottom() + GAP, panel.w(), screen.bottom() - panel.bottom() - GAP);
				default -> null;
			};
			out.add(r != null && r.w() > 0 && r.h() > 0 ? r : new Rect(0, 0, 0, 0));
		}
		return out;
	}

	/** Places tiles from {@code from} on until one doesn't fit anywhere; returns the placed ones (in order). */
	static List<Place> pack(List<int[]> sizes, int from, List<Rect> regions, double s, List<String> sides) {
		List<Place> out = new ArrayList<>();
		int i = from;
		for (int r = 0; r < regions.size() && i < sizes.size(); r++) {
			Rect reg = regions.get(r);
			if (reg.w() <= 0 || reg.h() <= 0) {
				continue;
			}
			boolean leftward = "left".equals(sides.get(r));
			double colStart = leftward ? reg.right() : reg.x();
			double cy = reg.y();
			double colW = 0;
			while (i < sizes.size()) {
				double tw = sizes.get(i)[0] * s;
				double th = sizes.get(i)[1] * s;
				if (th > reg.h() || tw > reg.w()) {
					break; // too big for this region at this scale
				}
				if (cy + th > reg.bottom()) { // next column, outward from the panel
					colStart = leftward ? colStart - colW - GAP : colStart + colW + GAP;
					cy = reg.y();
					colW = 0;
				}
				double x = leftward ? colStart - tw : colStart;
				if (x < reg.x() - 1e-9 || x + tw > reg.right() + 1e-9) {
					break; // this region is full
				}
				out.add(new Place(i, x, cy));
				cy += th + GAP;
				colW = Math.max(colW, tw);
				i++;
			}
		}
		return out;
	}
}
