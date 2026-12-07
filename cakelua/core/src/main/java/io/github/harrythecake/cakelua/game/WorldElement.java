package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * One thing a script draws in the world ({@code client.draw3d}): a {@code box} (outline, or filled), a {@code line} or
 * a {@code text} label, in world coordinates. Set up once, drawn by CakeLua every frame. {@link #throughWalls} is
 * honoured only in {@link Mode#OPEN}; in strict mode everything is hidden behind blocks like any other world drawing
 * (ADR 0017).
 */
public final class WorldElement {
	public enum Kind {BOX, LINE, TEXT}

	public static final Set<String> PROPS_BOX = Set.of("x1", "y1", "z1", "x2", "y2", "z2", "color", "fill", "throughWalls", "visible");
	public static final Set<String> PROPS_LINE = PROPS_BOX;
	public static final Set<String> PROPS_TEXT = Set.of("x", "y", "z", "text", "color", "scale", "background", "throughWalls", "visible");
	/** World drawings further than this from the player aren't drawn. */
	public static final double MAX_DISTANCE = 256;

	public final int id;
	public final Kind kind;
	public double x1, y1, z1, x2, y2, z2;
	public int color = 0xFFFFFFFF;
	public int background = 0x40000000;
	public boolean fill;
	public @Nullable TextData text;
	public float scale = 1;
	public boolean throughWalls;
	public boolean visible = true;

	WorldElement(int id, Kind kind) {
		this.id = id;
		this.kind = kind;
	}

	void apply(Props p) throws LuaError {
		double big = 30_000_000;
		if (kind == Kind.TEXT) {
			x1 = p.number("x", x1, -big, big);
			y1 = p.number("y", y1, -big, big);
			z1 = p.number("z", z1, -big, big);
			if (p.has("text")) text = p.text("text", text);
			scale = (float) p.number("scale", scale, 0.1, 16);
			background = p.argb("background", background);
		} else {
			x1 = p.number("x1", x1, -big, big);
			y1 = p.number("y1", y1, -big, big);
			z1 = p.number("z1", z1, -big, big);
			x2 = p.number("x2", x2, -big, big);
			y2 = p.number("y2", y2, -big, big);
			z2 = p.number("z2", z2, -big, big);
			fill = p.bool("fill", fill);
		}
		color = p.argb("color", color);
		throughWalls = p.bool("throughWalls", throughWalls);
		visible = p.bool("visible", visible);
	}
}
