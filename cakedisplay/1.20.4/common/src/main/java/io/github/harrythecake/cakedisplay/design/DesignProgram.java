package io.github.harrythecake.cakedisplay.design;

import java.util.Map;

/** A compiled design (made by {@link CakeUIDesigns}, which needs CakeUI; this interface doesn't). */
public interface DesignProgram {
	/** Blocks per bar pixel. */
	double scale();

	/** Uses a value that changes without the mob's values changing (mob.distance, CakeUI's game values): build every frame. */
	boolean dynamic();

	/** Works the design out for {@code values} into {@code out} (cleared first). Text elements only with {@code showText}. */
	void build(MobValues values, boolean showText, Built out);

	/** Element index → the element's box (x, y, width, height in bar pixels) of the last build, for the editor. */
	float[] box(int element);

	/** Problems while compiling, keyed "element.property" ("2.color"), or "file" for the whole design. */
	Map<String, String> problems();
}
