package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A character grid for a pack screen's {@code terminal} widget, driven like ComputerCraft's {@code term}: a cursor,
 * a text and a background colour from 16 colours, write / blit / clear / scroll. Positions are 1-based like CC's;
 * writing outside the grid is clipped. The game side draws every cell in a fixed-width cell
 * ({@link #CELL_WIDTH} × {@link #CELL_HEIGHT} GUI pixels), so columns line up whatever the font's letter widths.
 */
public final class Terminal {
	public static final int CELL_WIDTH = 6;
	public static final int CELL_HEIGHT = 9;
	public static final int MAX_COLS = 120;
	public static final int MAX_ROWS = 60;
	public static final int DEFAULT_COLS = 51;
	public static final int DEFAULT_ROWS = 19;

	/** CC's colour names in palette order (0 = white … 15 = black); the API value of colour i is 2^i, as in CC. */
	public static final String[] NAMES = {"white", "orange", "magenta", "lightBlue", "yellow", "lime", "pink", "gray",
			"lightGray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
	/** CC's default palette (RGB). */
	public static final int[] PALETTE = {0xF0F0F0, 0xF2B233, 0xE57FD8, 0x99B2F2, 0xDEDE6C, 0x7FCC19, 0xF2B2CC, 0x4C4C4C,
			0x999999, 0x4C99B2, 0xB266E5, 0x3366CC, 0x7F664C, 0x57A64E, 0xCC4C4C, 0x111111};
	private static final String HEX = "0123456789abcdef";
	private static final int WHITE = 0;
	private static final int BLACK = 15;

	private int cols;
	private int rows;
	private int[] chars;
	private byte[] fg;
	private byte[] bg;
	private int cursorX = 1;
	private int cursorY = 1;
	private int text = WHITE;
	private int back = BLACK;
	private boolean blink;

	public Terminal(int cols, int rows) {
		resize(cols, rows);
	}

	/** Colour names → CC values (white = 1 … black = 32768), with the "grey" spellings too. */
	public static Map<String, Integer> colors() {
		Map<String, Integer> m = new LinkedHashMap<>();
		for (int i = 0; i < NAMES.length; i++) m.put(NAMES[i], 1 << i);
		m.put("grey", 1 << 7);
		m.put("lightGrey", 1 << 8);
		return m;
	}

	/** New size; what fits is kept. */
	public void resize(int newCols, int newRows) {
		newCols = Math.max(1, Math.min(MAX_COLS, newCols));
		newRows = Math.max(1, Math.min(MAX_ROWS, newRows));
		int[] c = new int[newCols * newRows];
		byte[] f = new byte[c.length];
		byte[] b = new byte[c.length];
		Arrays.fill(c, ' ');
		Arrays.fill(f, (byte) WHITE);
		Arrays.fill(b, (byte) BLACK);
		if (chars != null) {
			for (int y = 0; y < Math.min(rows, newRows); y++) {
				for (int x = 0; x < Math.min(cols, newCols); x++) {
					c[y * newCols + x] = chars[y * cols + x];
					f[y * newCols + x] = fg[y * cols + x];
					b[y * newCols + x] = bg[y * cols + x];
				}
			}
		}
		cols = newCols;
		rows = newRows;
		chars = c;
		fg = f;
		bg = b;
	}

	public int cols() {
		return cols;
	}

	public int rows() {
		return rows;
	}

	// region What scripts use (term.*)

	/** Writes at the cursor in the current colours and moves the cursor right. */
	public void write(String s) {
		int[] cps = s.codePoints().toArray();
		int y = cursorY - 1;
		if (y >= 0 && y < rows) {
			for (int i = 0; i < cps.length; i++) {
				int x = cursorX - 1 + i;
				if (x < 0) continue;
				if (x >= cols) break;
				put(x, y, cps[i], text, back);
			}
		}
		cursorX += cps.length;
	}

	/** Writes text with a colour per character: fg and bg are strings of hex digits (0 = white … f = black), as long as the text. */
	public void blit(String s, String fgs, String bgs) throws LuaError {
		int[] cps = s.codePoints().toArray();
		if (fgs.length() != cps.length || bgs.length() != cps.length) throw new LuaError("blit: the colour strings must be as long as the text");
		byte[] f = hexes(fgs);
		byte[] b = hexes(bgs);
		int y = cursorY - 1;
		if (y >= 0 && y < rows) {
			for (int i = 0; i < cps.length; i++) {
				int x = cursorX - 1 + i;
				if (x < 0) continue;
				if (x >= cols) break;
				put(x, y, cps[i], f[i], b[i]);
			}
		}
		cursorX += cps.length;
	}

	private static byte[] hexes(String s) throws LuaError {
		byte[] out = new byte[s.length()];
		for (int i = 0; i < s.length(); i++) {
			int v = HEX.indexOf(Character.toLowerCase(s.charAt(i)));
			if (v < 0) throw new LuaError("blit: '" + s.charAt(i) + "' isn't a colour (0-9, a-f)");
			out[i] = (byte) v;
		}
		return out;
	}

	private void put(int x, int y, int cp, int f, int b) {
		int i = y * cols + x;
		chars[i] = cp < 32 || cp == 127 ? '?' : cp;
		fg[i] = (byte) f;
		bg[i] = (byte) b;
	}

	/** Fills the whole grid with spaces in the current background colour (the cursor stays). */
	public void clear() {
		Arrays.fill(chars, ' ');
		Arrays.fill(fg, (byte) text);
		Arrays.fill(bg, (byte) back);
	}

	/** Clears the cursor's line. */
	public void clearLine() {
		int y = cursorY - 1;
		if (y < 0 || y >= rows) return;
		int from = y * cols;
		Arrays.fill(chars, from, from + cols, ' ');
		Arrays.fill(fg, from, from + cols, (byte) text);
		Arrays.fill(bg, from, from + cols, (byte) back);
	}

	/** Moves everything up n lines (down for a negative n); the new lines are blank in the current background. */
	public void scroll(int n) {
		if (n == 0) return;
		if (Math.abs(n) >= rows) {
			Arrays.fill(chars, ' ');
			Arrays.fill(fg, (byte) text);
			Arrays.fill(bg, (byte) back);
			return;
		}
		int shift = Math.abs(n) * cols;
		int keep = chars.length - shift;
		if (n > 0) {
			System.arraycopy(chars, shift, chars, 0, keep);
			System.arraycopy(fg, shift, fg, 0, keep);
			System.arraycopy(bg, shift, bg, 0, keep);
			Arrays.fill(chars, keep, chars.length, ' ');
			Arrays.fill(fg, keep, fg.length, (byte) text);
			Arrays.fill(bg, keep, bg.length, (byte) back);
		} else {
			System.arraycopy(chars, 0, chars, shift, keep);
			System.arraycopy(fg, 0, fg, shift, keep);
			System.arraycopy(bg, 0, bg, shift, keep);
			Arrays.fill(chars, 0, shift, ' ');
			Arrays.fill(fg, 0, shift, (byte) text);
			Arrays.fill(bg, 0, shift, (byte) back);
		}
	}

	public void setCursorPos(int x, int y) {
		cursorX = Math.max(-100_000, Math.min(100_000, x));
		cursorY = Math.max(-100_000, Math.min(100_000, y));
	}

	public int cursorX() {
		return cursorX;
	}

	public int cursorY() {
		return cursorY;
	}

	public boolean blink() {
		return blink;
	}

	public void setBlink(boolean on) {
		blink = on;
	}

	/** The current text colour's palette index (0-15). */
	public int textColor() {
		return text;
	}

	public int backgroundColor() {
		return back;
	}

	public void setTextColor(int index) {
		text = index;
	}

	public void setBackgroundColor(int index) {
		back = index;
	}

	/** A colour argument: CC's value (1, 2, 4 … 32768) or a name ("lightBlue", "grey"). @return its palette index. */
	public static int colorIndex(Object v, String fn) throws LuaError {
		if (v instanceof Number n) {
			double d = n.doubleValue();
			for (int i = 0; i < 16; i++) if (d == (1 << i)) return i;
			throw new LuaError(fn + ": " + (d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d)) + " isn't a colour (1, 2, 4 … 32768)");
		}
		if (v instanceof String s) {
			Integer value = colors().get(s);
			if (value == null) {
				for (Map.Entry<String, Integer> e : colors().entrySet()) if (e.getKey().equalsIgnoreCase(s)) value = e.getValue();
			}
			if (value == null) throw new LuaError(fn + ": unknown colour '" + (s.length() > 32 ? s.substring(0, 32) : s) + "'");
			return Integer.numberOfTrailingZeros(value);
		}
		throw new LuaError(fn + ": a colour must be a number or a name");
	}

	// endregion
	// region What the game side draws

	/** The code point at (x, y), 0-based. */
	public int charAt(int x, int y) {
		return chars[y * cols + x];
	}

	/** The text colour at (x, y) as RGB. */
	public int fgAt(int x, int y) {
		return PALETTE[fg[y * cols + x]];
	}

	public int bgAt(int x, int y) {
		return PALETTE[bg[y * cols + x]];
	}

	/** One line as plain text (tests, the self-test). */
	public String line(int y) {
		StringBuilder sb = new StringBuilder();
		for (int x = 0; x < cols; x++) sb.appendCodePoint(chars[(y - 1) * cols + x]);
		return sb.toString();
	}

	/** One line's text colours as hex digits (tests). */
	public String fgLine(int y) {
		StringBuilder sb = new StringBuilder();
		for (int x = 0; x < cols; x++) sb.append(HEX.charAt(fg[(y - 1) * cols + x]));
		return sb.toString();
	}

	public String bgLine(int y) {
		StringBuilder sb = new StringBuilder();
		for (int x = 0; x < cols; x++) sb.append(HEX.charAt(bg[(y - 1) * cols + x]));
		return sb.toString();
	}

	// endregion
}
