package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * One thing a script put on the HUD (M2 question 2: set up once, drawn by CakeLua every frame; no Lua runs per frame).
 * Kinds: {@code text}, {@code rect}, {@code bar} (a value 0–1 filling a rect), {@code image} (a PNG from the pack's
 * {@code assets/}), {@code item} (an item's icon). Positions are GUI pixels from the anchor; the game side draws
 * every running pack's elements, lowest {@link #z} first, and nothing while the HUD is hidden (F1).
 */
public final class HudElement {
	public enum Kind {TEXT, RECT, BAR, IMAGE, ITEM}

	public static final Set<String> KINDS = Set.of("text", "rect", "bar", "image", "item");
	public static final Set<String> ANCHORS = Set.of("top_left", "top", "top_right", "left", "center", "right",
			"bottom_left", "bottom", "bottom_right");
	public static final Set<String> PROPS = Set.of("kind", "x", "y", "anchor", "width", "height", "color", "background",
			"value", "text", "shadow", "scale", "image", "item", "z", "visible");

	public final int id;
	public final Kind kind;
	public int x;
	public int y;
	public String anchor = "top_left";
	public int width = 16;
	public int height = 16;
	public int color = 0xFFFFFFFF;
	public int background = 0x80000000;
	public double value = 1;
	public @Nullable TextData text;
	public boolean shadow = true;
	public float scale = 1;
	public @Nullable String image;
	public @Nullable String item;
	public int z;
	public boolean visible = true;

	HudElement(int id, Kind kind) {
		this.id = id;
		this.kind = kind;
	}

	/** Apply the properties present in the table (all for a new element, the changed ones for {@code set}). */
	void apply(Props p) throws LuaError {
		x = p.integer("x", x, -10_000, 10_000);
		y = p.integer("y", y, -10_000, 10_000);
		if (p.has("anchor")) anchor = p.choice("anchor", anchor, ANCHORS);
		width = p.integer("width", width, 0, 4096);
		height = p.integer("height", height, 0, 4096);
		color = p.argb("color", color);
		background = p.argb("background", background);
		value = p.number("value", value, 0, 1);
		if (p.has("text")) text = p.text("text", text);
		shadow = p.bool("shadow", shadow);
		scale = (float) p.number("scale", scale, 0.25, 8);
		if (p.has("image")) image = ImagePath.check(p.string("image", null, 256));
		if (p.has("item")) item = ItemIds.check(p.string("item", null, 128));
		z = p.integer("z", z, -1000, 1000);
		visible = p.bool("visible", visible);
	}

	/**
	 * Where the element's top-left corner goes on a screen of that size (GUI pixels).
	 *
	 * @param w The element's drawn width.
	 * @param h The element's drawn height.
	 */
	public int[] place(int screenW, int screenH, int w, int h) {
		int ax;
		int ay;
		switch (anchor) {
			case "top" -> { ax = (screenW - w) / 2; ay = 0; }
			case "top_right" -> { ax = screenW - w; ay = 0; }
			case "left" -> { ax = 0; ay = (screenH - h) / 2; }
			case "center" -> { ax = (screenW - w) / 2; ay = (screenH - h) / 2; }
			case "right" -> { ax = screenW - w; ay = (screenH - h) / 2; }
			case "bottom_left" -> { ax = 0; ay = screenH - h; }
			case "bottom" -> { ax = (screenW - w) / 2; ay = screenH - h; }
			case "bottom_right" -> { ax = screenW - w; ay = screenH - h; }
			default -> { ax = 0; ay = 0; }
		}
		boolean right = anchor.endsWith("right");
		boolean bottom = anchor.startsWith("bottom");
		return new int[]{ax + (right ? -x : x), ay + (bottom ? -y : y)};
	}
}
