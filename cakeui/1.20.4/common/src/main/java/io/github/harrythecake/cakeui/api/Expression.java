package io.github.harrythecake.cakeui.api;

import io.github.harrythecake.cakeui.expr.Values;

/**
 * An expression or text template in CakeUI's language, compiled by {@link CakeUIApi#compileExpression} or
 * {@link CakeUIApi#compileText} (API version 5). Evaluate on the render thread. Never throws while evaluating: a value
 * that doesn't fit becomes 0, "" or false, like in a layout.
 */
public interface Expression {
	Object eval();

	default double number() {
		return Values.num(eval());
	}

	default boolean truth() {
		return Values.bool(eval());
	}

	default String text() {
		return Values.str(eval());
	}

	/** As an ARGB colour ("#RRGGBBAA" literals, mix(), rgba(), a number). */
	default int color() {
		return Values.color(eval());
	}

	/** The value never changes (only constants): compute it once. */
	boolean constant();

	/**
	 * It reads something besides your own names and constants (CakeUI's game values like player.health or time), so
	 * its value can change without your names changing.
	 */
	boolean usesGameValues();
}
