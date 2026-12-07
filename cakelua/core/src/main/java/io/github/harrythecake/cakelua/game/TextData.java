package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A text component a script builds (chat lines, titles, toasts, HUD and screen text): a string, or a table
 * {@code {text = "...", color = "gold" | "#ff8800", bold, italic, underline, strike, obfuscated, hover = <text>,
 * extra = {<text>, ...}}}. M2 question 8: <b>no click actions</b> (a click could run a command or open a link).
 * <p>
 * Read once from Lua into this Java copy (nothing is shared with the script), with caps on size and depth. The game
 * side turns it into a Minecraft component; incoming components (chat) come back as the same table shape
 * ({@link #toData}).
 */
public record TextData(String text, @Nullable Integer color, boolean bold, boolean italic, boolean underline,
                       boolean strike, boolean obfuscated, @Nullable TextData hover, List<TextData> extra) {
	public static final int MAX_NODES = 256;
	public static final int MAX_DEPTH = 8;
	public static final int MAX_CHARS = 32_768;

	/** The 16 chat colour names, as Minecraft knows them, with their RGB. */
	public static final Map<String, Integer> COLORS = new LinkedHashMap<>();

	static {
		String[][] c = {{"black", "000000"}, {"dark_blue", "0000AA"}, {"dark_green", "00AA00"}, {"dark_aqua", "00AAAA"},
				{"dark_red", "AA0000"}, {"dark_purple", "AA00AA"}, {"gold", "FFAA00"}, {"gray", "AAAAAA"},
				{"dark_gray", "555555"}, {"blue", "5555FF"}, {"green", "55FF55"}, {"aqua", "55FFFF"}, {"red", "FF5555"},
				{"light_purple", "FF55FF"}, {"yellow", "FFFF55"}, {"white", "FFFFFF"}};
		for (String[] e : c) COLORS.put(e[0], Integer.parseInt(e[1], 16));
	}

	public static TextData plain(String text) {
		return new TextData(text, null, false, false, false, false, false, null, List.of());
	}

	/** All the text, without styles. */
	public String plainText() {
		StringBuilder sb = new StringBuilder();
		append(sb);
		return sb.toString();
	}

	private void append(StringBuilder sb) {
		sb.append(text);
		for (TextData e : extra) e.append(sb);
	}

	/** Read a script's text (a string, number or table). */
	public static TextData fromLua(LuaValue v, String what) throws LuaError {
		int[] budget = {MAX_NODES, MAX_CHARS};
		return read(v, what, 0, budget);
	}

	private static TextData read(LuaValue v, String what, int depth, int[] budget) throws LuaError {
		if (--budget[0] < 0) throw new LuaError(what + ": too many text parts (the limit is " + MAX_NODES + ")");
		if (v instanceof LuaString s) return plain(take(LuaData.string(s), what, budget));
		if (v.type() == Constants.TNUMBER) return plain(take(v.toString(), what, budget));
		if (!(v instanceof LuaTable t)) throw new LuaError(what + ": text must be a string or a table like {text = \"...\", color = \"gold\"}");
		if (depth >= MAX_DEPTH) throw new LuaError(what + ": text nested too deep (the limit is " + MAX_DEPTH + ")");
		for (String no : List.of("click", "clickEvent", "click_event")) {
			if (!t.rawget(no).isNil()) throw new LuaError(what + ": text can't have click actions");
		}
		LuaValue tx = t.rawget("text");
		String text = tx.isNil() ? "" : take(tx instanceof LuaString s ? LuaData.string(s) : tx.toString(), what, budget);
		Integer color = color(t.rawget("color"), what);
		TextData hover = null;
		LuaValue h = t.rawget("hover");
		if (!h.isNil()) hover = read(h, what, depth + 1, budget);
		List<TextData> extra = new ArrayList<>();
		LuaValue ex = t.rawget("extra");
		if (ex instanceof LuaTable list) {
			int n = list.length();
			for (int i = 1; i <= n; i++) extra.add(read(list.rawget(i), what, depth + 1, budget));
		} else if (!ex.isNil()) {
			throw new LuaError(what + ": extra must be a list of texts");
		}
		return new TextData(text, color, flag(t, "bold"), flag(t, "italic"), flag(t, "underline"), flag(t, "strike"),
				flag(t, "obfuscated"), hover, List.copyOf(extra));
	}

	private static String take(String s, String what, int[] budget) throws LuaError {
		budget[1] -= s.length();
		if (budget[1] < 0) throw new LuaError(what + ": text too long (the limit is " + MAX_CHARS + " characters)");
		return s;
	}

	private static boolean flag(LuaTable t, String key) {
		return t.rawget(key).toBoolean();
	}

	/**
	 * A colour: a name ({@link #COLORS}), {@code "#rrggbb"}, or a number {@code 0xRRGGBB}; nil = none.
	 *
	 * @return RGB, or null for nil.
	 */
	public static @Nullable Integer color(LuaValue v, String what) throws LuaError {
		if (v.isNil()) return null;
		if (v.type() == Constants.TNUMBER) return (int) (v.toDouble()) & 0xFFFFFF;
		if (v instanceof LuaString s) {
			String c = LuaData.string(s).toLowerCase(Locale.ROOT);
			Integer named = COLORS.get(c);
			if (named != null) return named;
			if (c.matches("#[0-9a-f]{6}")) return Integer.parseInt(c.substring(1), 16);
		}
		throw new LuaError(what + ": unknown colour (use a name like \"gold\", \"#ff8800\" or 0xff8800)");
	}

	/** Back to plain data for scripts ({@code {text, color = "#rrggbb", bold = true, extra = {...}}}). */
	public Map<String, Object> toData() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("text", text);
		if (color != null) {
			String name = null;
			for (Map.Entry<String, Integer> e : COLORS.entrySet()) {
				if (e.getValue().equals(color)) name = e.getKey();
			}
			m.put("color", name != null ? name : String.format(Locale.ROOT, "#%06x", color));
		}
		if (bold) m.put("bold", true);
		if (italic) m.put("italic", true);
		if (underline) m.put("underline", true);
		if (strike) m.put("strike", true);
		if (obfuscated) m.put("obfuscated", true);
		if (hover != null) m.put("hover", hover.toData());
		if (!extra.isEmpty()) {
			List<Object> l = new ArrayList<>();
			for (TextData e : extra) l.add(e.toData());
			m.put("extra", l);
		}
		return m;
	}
}
