package io.github.harrythecake.cakedisplay.design;

import net.minecraft.resources.ResourceLocation;

/**
 * One mob's design, worked out: plain quads (rects, bars, text backgrounds) in element order, then images, then texts,
 * in bar pixels. Built only when the mob's values change (unless the design is per-frame), drawn every frame.
 */
public final class Built {
	int quads;
	float[] quad = new float[4 * 16];
	int[] quadColor = new int[2 * 16];  // top, bottom
	int images;
	float[] image = new float[4 * 2];
	int[] imageColor = new int[2];
	ResourceLocation[] imageTexture = new ResourceLocation[2];
	int texts;
	String[] text = new String[4];
	float[] textPlace = new float[3 * 4];  // x in text units, y in bar pixels, scale
	int[] textColor = new int[4];

	// what it was built from (rebuilt when any differs)
	DesignProgram program;
	float health = Float.NaN;
	float max;
	float absorption;
	int flags;
	Object name;
	boolean showText;
	public long seen;

	/** True when any of these differs from the last build (then build again). */
	/** {@code flags}: hurt 1, invisible 2, glowing 4, marked 8. */
	public boolean changed(DesignProgram p, float health, float max, float absorption, int flags, Object name, boolean showText) {
		return p != program || health != this.health || max != this.max || absorption != this.absorption
				|| flags != this.flags || name != this.name || showText != this.showText;
	}

	public void remember(DesignProgram p, float health, float max, float absorption, int flags, Object name, boolean showText) {
		program = p;
		this.health = health;
		this.max = max;
		this.absorption = absorption;
		this.flags = flags;
		this.name = name;
		this.showText = showText;
	}

	void clear() {
		quads = 0;
		images = 0;
		texts = 0;
	}

	void quad(float x0, float y0, float x1, float y1, int top, int bottom) {
		if (x1 <= x0 || y1 <= y0 || ((top | bottom) >>> 24) == 0) {
			return;
		}
		if (quads * 4 >= quad.length) {
			quad = java.util.Arrays.copyOf(quad, quad.length * 2);
			quadColor = java.util.Arrays.copyOf(quadColor, quadColor.length * 2);
		}
		int i = quads * 4;
		quad[i] = x0;
		quad[i + 1] = y0;
		quad[i + 2] = x1;
		quad[i + 3] = y1;
		quadColor[quads * 2] = top;
		quadColor[quads * 2 + 1] = bottom;
		quads++;
	}

	void image(ResourceLocation texture, float x0, float y0, float x1, float y1, int tint) {
		if (texture == null || x1 <= x0 || y1 <= y0) {
			return;
		}
		if (images >= imageTexture.length) {
			image = java.util.Arrays.copyOf(image, image.length * 2);
			imageColor = java.util.Arrays.copyOf(imageColor, imageColor.length * 2);
			imageTexture = java.util.Arrays.copyOf(imageTexture, imageTexture.length * 2);
		}
		int i = images * 4;
		image[i] = x0;
		image[i + 1] = y0;
		image[i + 2] = x1;
		image[i + 3] = y1;
		imageColor[images] = tint;
		imageTexture[images] = texture;
		images++;
	}

	void text(String s, float x, float y, float scale, int color) {
		if (texts >= text.length) {
			text = java.util.Arrays.copyOf(text, text.length * 2);
			textPlace = java.util.Arrays.copyOf(textPlace, textPlace.length * 2);
			textColor = java.util.Arrays.copyOf(textColor, textColor.length * 2);
		}
		text[texts] = s;
		textPlace[texts * 3] = x;
		textPlace[texts * 3 + 1] = y;
		textPlace[texts * 3 + 2] = scale;
		textColor[texts] = color;
		texts++;
	}

	/** For the editor: the box of everything built (bar pixels), or null when nothing. */
	public float[] bounds(net.minecraft.client.gui.Font font) {
		float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
		for (int i = 0; i < quads; i++) {
			x0 = Math.min(x0, quad[i * 4]);
			y0 = Math.min(y0, quad[i * 4 + 1]);
			x1 = Math.max(x1, quad[i * 4 + 2]);
			y1 = Math.max(y1, quad[i * 4 + 3]);
		}
		for (int i = 0; i < texts; i++) {
			float s = textPlace[i * 3 + 2];
			float x = textPlace[i * 3] * s;
			float y = textPlace[i * 3 + 1];
			x0 = Math.min(x0, x);
			y0 = Math.min(y0, y);
			x1 = Math.max(x1, x + font.width(text[i]) * s);
			y1 = Math.max(y1, y + font.lineHeight * s);
		}
		return x0 > x1 ? null : new float[] {x0, y0, x1, y1};
	}
}
