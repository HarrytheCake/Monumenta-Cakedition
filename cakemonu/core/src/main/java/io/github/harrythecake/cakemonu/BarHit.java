package io.github.harrythecake.cakemonu;

/**
 * Which icon of UMM's ability bar is at a point: for a right-click on the bar in CakeUI's HUD editor, which opens
 * CakeMonu's settings at that ability. The bar holds the abilities without their own place, in UMM's order.
 */
public final class BarHit {
	private BarHit() {
	}

	/**
	 * The index of the icon at (x, y), or -1 when the point is off the bar. {@code bar} = {x, y, w, h} (GUI px);
	 * {@code count} icons of {@code size} px with {@code gap} px between them along the bar. When the bar's length
	 * doesn't match that (UMM laid it out some other way), the bar is split evenly between the icons.
	 */
	public static int index(double[] bar, int count, int size, int gap, boolean horizontal, double x, double y) {
		if (bar == null || count <= 0) {
			return -1;
		}
		double along = horizontal ? bar[2] : bar[3];
		double across = horizontal ? bar[3] : bar[2];
		double pos = horizontal ? x - bar[0] : y - bar[1];
		double off = horizontal ? y - bar[1] : x - bar[0];
		if (pos < 0 || pos >= along || off < 0 || off >= across) {
			return -1;
		}
		double laidOut = count * (double) size + (count - 1) * (double) gap;
		double step = Math.abs(laidOut - along) < 1 ? size + gap : along / count;
		return (int) Math.min(count - 1, Math.floor(pos / step));
	}
}
