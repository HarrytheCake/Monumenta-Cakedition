package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.Expression;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** API 5: expressions and texts with a mod's own names (CakeDisplay's mob.*). */
class ExpressionApiTest {
	@Test
	void ownNamesConstantsAndErrors() {
		float[] health = {10};
		Map<String, Supplier<?>> locals = Map.of("mob.health", () -> health[0], "mob.maxHealth", () -> 20f);
		Expression fraction = CakeUIApi.get().compileExpression("mob.health / mob.maxHealth", locals::get);
		assertEquals(0.5, fraction.number(), 1e-9);
		health[0] = 15;
		assertEquals(0.75, fraction.number(), 1e-9);
		assertFalse(fraction.constant());
		assertFalse(fraction.usesGameValues());

		Expression text = CakeUIApi.get().compileText("{mob.health}/{mob.maxHealth}", locals::get);
		assertEquals("15/20", text.text());

		Expression color = CakeUIApi.get().compileExpression("#ff000080", locals::get);
		assertTrue(color.constant());
		assertEquals(0x80FF0000, color.color());
		assertEquals(0xFF808080, CakeUIApi.get().compileExpression("mix(#000000, #ffffff, 0.5)", null).color());

		assertTrue(CakeUIApi.get().compileExpression("10px + 2", null).number() == 12);
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
				() -> CakeUIApi.get().compileExpression("mob.nope + 1", locals::get));
		assertTrue(e.getMessage().contains("column"), e.getMessage());
	}
}
