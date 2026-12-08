package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerminalTest {
	@Test
	void writeClipsAndMovesTheCursor() {
		Terminal t = new Terminal(5, 2);
		t.write("abcdefg");
		assertEquals("abcde", t.line(1));
		assertEquals(8, t.cursorX());
		t.setCursorPos(-1, 2);
		t.write("xyz");
		assertEquals("z    ", t.line(2), "columns left of 1 are skipped");
		t.setCursorPos(1, 3);
		t.write("off");
		assertEquals("abcde", t.line(1));
		assertEquals("z    ", t.line(2), "rows outside the grid write nothing");
		t.setCursorPos(1, 1);
		t.write("\té");
		assertEquals("?écde", t.line(1), "control characters show as ?, others as they are");
	}

	@Test
	void coloursBlitClearAndScroll() throws LuaError {
		Terminal t = new Terminal(4, 3);
		assertEquals("ffff", t.bgLine(1));
		t.setTextColor(Terminal.colorIndex(16.0, "x"));
		t.setBackgroundColor(Terminal.colorIndex("blue", "x"));
		t.write("hi");
		assertEquals("4400", t.fgLine(1), "yellow (16) is palette index 4");
		assertEquals("bbff", t.bgLine(1));
		t.setCursorPos(1, 2);
		t.blit("abcd", "0123", "fedc");
		assertEquals("abcd", t.line(2));
		assertEquals("0123", t.fgLine(2));
		assertEquals("fedc", t.bgLine(2));
		assertThrows(LuaError.class, () -> t.blit("ab", "0", "00"));
		assertThrows(LuaError.class, () -> t.blit("a", "g", "0"));

		t.scroll(1);
		assertEquals("abcd", t.line(1));
		assertEquals("    ", t.line(3));
		assertEquals("bbbb", t.bgLine(3), "new lines take the current background");
		t.scroll(-1);
		assertEquals("abcd", t.line(2));
		t.setCursorPos(1, 2);
		t.clearLine();
		assertEquals("    ", t.line(2));
		t.clear();
		assertEquals("bbbb", t.bgLine(1));
		assertEquals("    ", t.line(2));
	}

	@Test
	void colourArguments() throws LuaError {
		assertEquals(0, Terminal.colorIndex(1.0, "x"));
		assertEquals(15, Terminal.colorIndex(32768.0, "x"));
		assertEquals(3, Terminal.colorIndex("lightBlue", "x"));
		assertEquals(7, Terminal.colorIndex("grey", "x"));
		assertEquals(8, Terminal.colorIndex("LIGHTGRAY", "x"));
		assertTrue(assertThrows(LuaError.class, () -> Terminal.colorIndex(3.0, "setTextColor")).getMessage().contains("isn't a colour"));
		assertThrows(LuaError.class, () -> Terminal.colorIndex("mauve", "x"));
		assertThrows(LuaError.class, () -> Terminal.colorIndex(null, "x"));
	}

	@Test
	void resizeKeepsWhatFits() {
		Terminal t = new Terminal(4, 2);
		t.write("abcd");
		t.resize(2, 3);
		assertEquals("ab", t.line(1));
		assertEquals("  ", t.line(3));
		t.resize(999, 999);
		assertEquals(Terminal.MAX_COLS, t.cols());
		assertEquals(Terminal.MAX_ROWS, t.rows());
	}
}
