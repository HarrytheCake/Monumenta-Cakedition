package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakedisplay.BarColors;
import io.github.harrythecake.cakedisplay.Look;

/**
 * Built-in styles as designs: the editor starts from one of them, and {@link #fromLook} draws the same picture as the
 * built-in renderer (checked by the self-test), so a player can begin with Classic and change only what they want.
 */
public final class Designs {
	/** Health text colour by health, as Look.textColor: green, yellow at half, red. */
	static final String TEXT_BY_HEALTH = "mob.healthFraction >= 0.5 ? mix(#ffff55, #55ff55, (mob.healthFraction - 0.5) * 2)"
			+ " : mix(#ff5555, #ffff55, mob.healthFraction * 2)";

	private Designs() {
	}

	public static Design fromLook(Look l) {
		Design d = new Design();
		d.scale = l.scale;
		BarColors c = new BarColors(l);
		float hw = l.halfWidth;
		float hh = l.halfHeight;
		float b = l.borderWidth;
		float up = Look.BAR_RAISE;
		if (l.bar) {
			float frame = b / 2;
			if (frame > 0) {
				box(d, "rect", "Frame", -hw - frame, -hh - frame - up, 2 * hw + 2 * frame, 2 * hh + 2 * frame)
						.set("color", "mob.marked ? mob.markColor : " + Design.color(c.border));
			}
			box(d, "bar", "Absorption", -hw - b, -hh - b - up, 2 * hw + 2 * b, 2 * hh + 2 * b)
					.set("value", "mob.absorptionFraction")
					.set("color", Design.color(c.absorption))
					.set("visible", "mob.absorption > 0");
			Design.Element health = box(d, "bar", "Health", -hw, -hh - up, 2 * hw, 2 * hh)
					.set("value", "mob.healthFraction")
					.set("background", Design.color(c.background));
			if (c.dynamic) {
				health.set("color", mix(BarColors.shade(c.empty, l.shadeTop), BarColors.shade(c.full, l.shadeTop)));
				health.set("colorBottom", mix(BarColors.shade(c.empty, l.shadeBottom), BarColors.shade(c.full, l.shadeBottom)));
			} else {
				health.set("color", Design.color(BarColors.shade(c.fixed, l.shadeTop)));
				health.set("colorBottom", Design.color(BarColors.shade(c.fixed, l.shadeBottom)));
			}
			if (l.segments > 1) {
				health.set("segments", l.segments);
			}
			text(d, "Health text", 0, l.textOffsetY, l.textScale, "center", "{mob.healthText}",
					l.textByHealth ? TEXT_BY_HEALTH : "#ffffff");
			text(d, "Absorption text", -hw + 1, l.textOffsetY, l.textScale, "left", "{mob.absorptionText}", "#ffff00")
					.set("visible", "mob.absorption > 0");
		} else {
			Design.Element t = text(d, "Health text", 0, l.textOffsetY, l.textScale, "center",
					"= mob.absorption > 0 ? mob.healthText + ' §e+' + mob.absorptionText : mob.healthText",
					l.textByHealth ? TEXT_BY_HEALTH : "#ffffff");
			if (l.textBox) {
				t.set("background", "mob.marked ? alpha(mob.markColor, 0.53) : #00000055");
			}
		}
		return d;
	}

	private static Design.Element box(Design d, String type, String name, float x, float y, float w, float h) {
		Design.Element e = new Design.Element(type).set("name", name).set("x", (double) x).set("y", (double) y)
				.set("width", (double) w).set("height", (double) h);
		d.elements.add(e);
		return e;
	}

	private static Design.Element text(Design d, String name, float x, float y, float scale, String align, String text, String color) {
		Design.Element e = new Design.Element("text").set("name", name).set("x", (double) x).set("y", (double) y)
				.set("text", text).set("color", color).set("scale", (double) scale).set("align", align);
		d.elements.add(e);
		return e;
	}

	private static String mix(int empty, int full) {
		return "mix(" + Design.color(empty) + ", " + Design.color(full) + ", mob.healthFraction)";
	}
}
