package io.github.harrythecake.cakedisplay;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How a bar looks: one of the templates ({@link #TEMPLATES}) or, with style "custom", the size and colour settings in
 * the config file. Everything here is in the bar's own pixels (one pixel = {@link #scale} blocks). The height above the
 * head ({@code offsetY}) and the distance are not part of a look: they stay the player's with every template.
 */
public final class Look {
	public static final String CUSTOM = "custom";
	public static final String CLASSIC = "classic";
	/** The style that draws a CakeUI design (only offered with CakeUI 0.5+). */
	public static final String CAKEUI = "cakeui";
	/** The bar sits this many bar pixels above the text's line (measured against AsteorBar's look, 2026-11-24). */
	public static final float BAR_RAISE = 1;

	/** No bar, only the health text (style "numbers"). */
	public boolean bar = true;
	public float halfWidth = 50;
	public float halfHeight = 3;
	/** The frame is half of this thick, the absorption frame all of it. */
	public float borderWidth = 2;
	public float scale = 0.015f;
	public float textScale = 0.8f;
	/** Text height relative to the bar, in bar pixels (negative = up). */
	public float textOffsetY = -2.75f;
	/** Shading of the health fill, top and bottom (1 = flat). */
	public float shadeTop = 0.85f;
	public float shadeBottom = 1.15f;
	/** The fill cut into this many parts with 1-pixel gaps (0 = one piece). */
	public int segments;
	/** The text coloured by health (green, yellow, red) instead of white. */
	public boolean textByHealth;
	/** A dark box behind the text. */
	public boolean textBox;

	public String healthColorFull = "#AA008000";
	public String healthColorEmpty = "#AA800000";
	public boolean dynamicColor = true;
	public String healthColor = "#AA008000";
	public String absorptionColor = "#AAFFFF00";
	public String borderColor = "#55606060";
	public String emptyColor = "#33404040";
	/** Replaces the health and absorption colours' alpha unless 0. */
	public int alpha = 180;

	/** Template ids in the order the settings screen cycles through them; "custom" comes last. */
	public static final List<String> STYLES = List.of(CLASSIC, "slim", "bold", "segmented", "numbers", CUSTOM);

	public static final Map<String, Look> TEMPLATES = new LinkedHashMap<>();

	static {
		// The pack's AsteorBar look (also the custom style's defaults, so a new config file draws the same).
		TEMPLATES.put(CLASSIC, new Look());

		// A thin line with a small number above it: less in the way in a crowd.
		Look slim = new Look();
		slim.halfWidth = 30;
		slim.halfHeight = 1;
		slim.borderWidth = 2;
		slim.textScale = 0.6f;
		slim.textOffsetY = -10;
		slim.shadeTop = 1;
		slim.shadeBottom = 1;
		slim.borderColor = "#AA000000";
		slim.emptyColor = "#66202020";
		slim.healthColorFull = "#FF30C030";
		slim.healthColorEmpty = "#FFC03030";
		slim.alpha = 230;
		TEMPLATES.put("slim", slim);

		// Solid and dark-framed, like a boss bar: red on dark red, easy to read in bright places.
		Look bold = new Look();
		bold.halfWidth = 50;
		bold.halfHeight = 4;
		bold.borderWidth = 2;
		bold.textOffsetY = -3.5f;
		bold.shadeTop = 1.25f;
		bold.shadeBottom = 0.8f;
		bold.dynamicColor = false;
		bold.healthColor = "#FFD02020";
		bold.borderColor = "#FF000000";
		bold.emptyColor = "#FF3A0A0A";
		bold.absorptionColor = "#FFFFD700";
		bold.alpha = 255;
		TEMPLATES.put("bold", bold);

		// The classic bar cut into ten parts, number above: a tenth of the health at a glance.
		Look segmented = new Look();
		segmented.halfHeight = 2.5f;
		segmented.segments = 10;
		segmented.textScale = 0.7f;
		segmented.textOffsetY = -11.5f;
		segmented.borderColor = "#99000000";
		segmented.emptyColor = "#55303030";
		segmented.alpha = 220;
		TEMPLATES.put("segmented", segmented);

		// No bar: the numbers only, coloured by health, on a dark box like a name tag.
		Look numbers = new Look();
		numbers.bar = false;
		numbers.textScale = 1;
		numbers.textOffsetY = -4.5f;
		numbers.textByHealth = true;
		numbers.textBox = true;
		TEMPLATES.put("numbers", numbers);
	}

	/** The look the config asks for: its template, or the file's own settings with style "custom" (or an unknown one). */
	public static Look of(Config c) {
		if (CAKEUI.equals(c.style)) {
			return TEMPLATES.get(CLASSIC);  // a CakeUI design draws itself; without CakeUI it falls back to Classic
		}
		Look t = TEMPLATES.get(c.style);
		if (t != null) {
			return t;
		}
		Look l = new Look();
		l.halfWidth = c.barHalfWidth;
		l.halfHeight = c.barHalfHeight;
		l.borderWidth = c.borderWidth;
		l.scale = (float) c.scale;
		l.textScale = (float) c.textScale;
		l.textOffsetY = (float) c.textOffsetY;
		l.healthColorFull = c.healthColorFull;
		l.healthColorEmpty = c.healthColorEmpty;
		l.dynamicColor = c.dynamicColor;
		l.healthColor = c.healthColor;
		l.absorptionColor = c.absorptionColor;
		l.borderColor = c.borderColor;
		l.emptyColor = c.emptyColor;
		l.alpha = c.alpha;
		return l;
	}

	/** Text colour for a health fraction: green when full, yellow at half, red when empty (opaque). */
	public static int textColor(float fraction) {
		float f = Math.max(0, Math.min(1, fraction));
		return f >= 0.5f
				? BarColors.lerp(0xFFFFFF55, 0xFF55FF55, (f - 0.5f) * 2)
				: BarColors.lerp(0xFFFF5555, 0xFFFFFF55, f * 2);
	}
}
