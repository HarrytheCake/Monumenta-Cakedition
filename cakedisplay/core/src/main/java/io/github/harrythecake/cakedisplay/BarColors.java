package io.github.harrythecake.cakedisplay;

/** The bar's colours as ARGB ints, read once per look (not per frame). */
public final class BarColors {
	public final int full;
	public final int empty;
	public final int fixed;
	public final int absorption;
	public final int border;
	public final int background;
	public final boolean dynamic;
	/** The box behind the numbers (style "numbers"). */
	public final int textBox;

	public BarColors(Look c) {
		full = withAlpha(parse(c.healthColorFull, 0xAA008000), c.alpha);
		empty = withAlpha(parse(c.healthColorEmpty, 0xAA800000), c.alpha);
		fixed = withAlpha(parse(c.healthColor, 0xAA008000), c.alpha);
		absorption = withAlpha(parse(c.absorptionColor, 0xAAFFFF00), c.alpha);
		border = parse(c.borderColor, 0x55606060);  // the frame and the empty part keep their own alpha
		background = parse(c.emptyColor, 0x33404040);
		dynamic = c.dynamicColor;
		textBox = 0x55000000;
	}

	private BarColors(BarColors o, int frame) {
		full = o.full;
		empty = o.empty;
		fixed = o.fixed;
		absorption = o.absorption;
		background = o.background;
		dynamic = o.dynamic;
		border = frame;
		textBox = (Math.min(0x88, frame >>> 24) << 24) | (frame & 0xFFFFFF);
	}

	/** These colours with the frame (and the numbers' box, at most about half opaque) in {@code frame}. */
	public BarColors marked(int frame) {
		return new BarColors(this, frame);
	}

	/** {@code argb} with red, green and blue times {@code factor} (alpha kept), for the bar's top-to-bottom shading. */
	public static int shade(int argb, float factor) {
		int out = argb & 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			out |= Math.min(255, Math.round((argb >>> shift & 0xFF) * factor)) << shift;
		}
		return out;
	}

	/** The health colour for a fill of {@code fraction} (1 = full). */
	public int health(float fraction) {
		return dynamic ? lerp(empty, full, fraction) : fixed;
	}

	/** "#AARRGGBB" or "#RRGGBB" (opaque); anything else gives {@code fallback}. */
	public static int parse(String s, int fallback) {
		if (s == null) {
			return fallback;
		}
		String h = s.startsWith("#") ? s.substring(1) : s;
		try {
			if (h.length() == 8) {
				return (int) Long.parseLong(h, 16);
			}
			if (h.length() == 6) {
				return 0xFF000000 | Integer.parseInt(h, 16);
			}
		} catch (NumberFormatException ignored) {
			// fall through
		}
		return fallback;
	}

	static int withAlpha(int argb, int alpha) {
		return alpha <= 0 ? argb : (Math.min(alpha, 255) << 24) | (argb & 0xFFFFFF);
	}

	/** Channel by channel from {@code a} (t = 0) to {@code b} (t = 1). */
	public static int lerp(int a, int b, float t) {
		float u = Math.max(0, Math.min(1, t));
		int out = 0;
		for (int shift = 0; shift <= 24; shift += 8) {
			int ca = a >>> shift & 0xFF;
			int cb = b >>> shift & 0xFF;
			out |= Math.round(ca + (cb - ca) * u) << shift;
		}
		return out;
	}
}
