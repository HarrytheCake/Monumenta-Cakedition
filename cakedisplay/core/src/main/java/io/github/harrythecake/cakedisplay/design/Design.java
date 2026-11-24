package io.github.harrythecake.cakedisplay.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A health bar design (needs CakeUI to draw): elements in CakeUI's vocabulary, drawn in list order, each property an
 * expression or text template in CakeUI's language as text. Units are the bar's own pixels (one pixel = {@link #scale}
 * blocks); (0, 0) is the point above the mob's head, x to the right, y down. Plain Java (no Minecraft, no CakeUI), so the
 * file format is unit-tested.
 *
 * <pre>
 * { format: 1, scale: 0.015, elements: [
 *   { type: "rect", x: -51, y: -5, width: 102, height: 8, color: "#60606055" },
 *   { type: "bar", x: -50, y: -4, width: 100, height: 6, value: "mob.healthFraction",
 *     color: "mix(#800000b4, #008000b4, mob.healthFraction)", background: "#40404033" },
 *   { type: "text", x: 0, y: -2.75, text: "{mob.healthText}", align: "center", scale: 0.8, visible: "mob.health > 0" } ] }
 * </pre>
 */
public final class Design {
	public static final int FORMAT = 1;
	public static final List<String> TYPES = List.of("rect", "bar", "text", "image");
	/** Properties every element has. */
	public static final List<String> COMMON = List.of("name", "x", "y", "width", "height", "visible");
	/** Each type's own properties, in the order the editor shows them. */
	public static final Map<String, List<String>> PROPS = Map.of(
			"rect", List.of("color", "colorBottom"),
			"bar", List.of("value", "color", "colorBottom", "background", "segments"),
			"text", List.of("text", "color", "scale", "align", "background"),
			"image", List.of("src", "color"));
	/** Text, not expressions: never compiled. */
	public static final Set<String> PLAIN = Set.of("name", "src", "align");
	/** Templates ("{mob.health}/{mob.maxHealth}"), not single expressions. */
	public static final Set<String> TEMPLATES = Set.of("text");

	public double scale = 0.015;
	public final List<Element> elements = new ArrayList<>();

	/** One element: its type and its properties as text, in the file's order. */
	public static final class Element {
		public String type;
		public final Map<String, String> props = new LinkedHashMap<>();

		public Element(String type) {
			this.type = type;
		}

		public String get(String key) {
			return props.get(key);
		}

		public String get(String key, String fallback) {
			String v = props.get(key);
			return v == null || v.isBlank() ? fallback : v;
		}

		public Element set(String key, Object value) {
			if (value == null) {
				props.remove(key);
			} else {
				props.put(key, value instanceof Double || value instanceof Float ? num(((Number) value).doubleValue()) : value.toString());
			}
			return this;
		}

		public Element copy() {
			Element e = new Element(type);
			e.props.putAll(props);
			return e;
		}

		/** The editor's label: its name, else its type and number. */
		public String label(int index) {
			String n = props.get("name");
			return n != null && !n.isBlank() ? n : type + " " + (index + 1);
		}
	}

	public Design copy() {
		Design d = new Design();
		d.scale = scale;
		for (Element e : elements) {
			d.elements.add(e.copy());
		}
		return d;
	}

	/** Reads a design file (JSON5 comments and unquoted keys allowed); problems go to {@code problems}, broken elements are skipped. */
	public static Design parse(String text, List<String> problems) {
		JsonReader reader = new JsonReader(new StringReader(dropTrailingCommas(text)));
		reader.setLenient(true);
		JsonElement root = JsonParser.parseReader(reader);
		Design d = new Design();
		if (!root.isJsonObject()) {
			problems.add("the file is not an object { … }");
			return d;
		}
		JsonObject o = root.getAsJsonObject();
		if (o.has("format") && o.get("format").getAsInt() > FORMAT) {
			problems.add("made for a newer CakeDisplay (format " + o.get("format").getAsInt() + ")");
		}
		if (o.has("scale")) {
			d.scale = o.get("scale").getAsDouble();
		}
		if (o.has("elements") && o.get("elements").isJsonArray()) {
			JsonArray list = o.getAsJsonArray("elements");
			for (int i = 0; i < list.size(); i++) {
				if (!list.get(i).isJsonObject()) {
					problems.add("element " + (i + 1) + ": not an object");
					continue;
				}
				JsonObject eo = list.get(i).getAsJsonObject();
				String type = eo.has("type") ? eo.get("type").getAsString() : "";
				if (!TYPES.contains(type)) {
					problems.add("element " + (i + 1) + ": unknown type '" + type + "' (rect, bar, text, image)");
					continue;
				}
				Element e = new Element(type);
				for (Map.Entry<String, JsonElement> p : eo.entrySet()) {
					if (p.getKey().equals("type")) {
						continue;
					}
					if (!COMMON.contains(p.getKey()) && !PROPS.get(type).contains(p.getKey())) {
						problems.add("element " + (i + 1) + " (" + type + "): unknown property '" + p.getKey() + "'");
						continue;
					}
					JsonElement v = p.getValue();
					if (v.isJsonPrimitive()) {
						JsonPrimitive prim = v.getAsJsonPrimitive();
						e.props.put(p.getKey(), prim.isNumber() ? num(prim.getAsDouble()) : prim.getAsString());
					} else {
						problems.add("element " + (i + 1) + ": '" + p.getKey() + "' must be a number, text or true/false");
					}
				}
				d.elements.add(e);
			}
		}
		return d;
	}

	/** JSON5 allows a comma before } and ]; Gson doesn't. Strings and comments are left alone. */
	static String dropTrailingCommas(String s) {
		StringBuilder out = new StringBuilder(s.length());
		char quote = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (quote != 0) {
				out.append(c);
				if (c == '\\' && i + 1 < s.length()) {
					out.append(s.charAt(++i));
				} else if (c == quote) {
					quote = 0;
				}
				continue;
			}
			if (c == '"' || c == '\'') {
				quote = c;
			} else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
				int end = s.indexOf('\n', i);
				end = end < 0 ? s.length() : end;
				out.append(s, i, end);
				i = end - 1;
				continue;
			} else if (c == ',') {
				int j = i + 1;
				while (j < s.length()) {
					if (Character.isWhitespace(s.charAt(j))) {
						j++;
					} else if (s.startsWith("//", j)) {
						int end = s.indexOf('\n', j);
						j = end < 0 ? s.length() : end;
					} else {
						break;
					}
				}
				if (j < s.length() && (s.charAt(j) == '}' || s.charAt(j) == ']')) {
					continue;  // drop it
				}
			}
			out.append(c);
		}
		return out.toString();
	}

	/** The file text: plain numbers stay numbers, everything else is quoted. */
	public String write() {
		StringBuilder sb = new StringBuilder();
		sb.append("// CakeDisplay health bar design (needs CakeUI). Units: the bar's own pixels, (0, 0) above the head, y down.\n");
		sb.append("// Elements are drawn in this order; text is always drawn over rects, bars and images.\n");
		sb.append("{\n  format: ").append(FORMAT).append(",\n  scale: ").append(num(scale)).append(",\n  elements: [\n");
		for (int i = 0; i < elements.size(); i++) {
			Element e = elements.get(i);
			sb.append("    { type: ").append(quote(e.type));
			for (Map.Entry<String, String> p : e.props.entrySet()) {
				sb.append(", ").append(p.getKey()).append(": ").append(value(p.getKey(), p.getValue()));
			}
			sb.append(" }").append(i < elements.size() - 1 ? "," : "").append('\n');
		}
		sb.append("  ],\n}\n");
		return sb.toString();
	}

	private static String value(String key, String v) {
		if (!PLAIN.contains(key) && !TEMPLATES.contains(key) && v.matches("-?\\d+(\\.\\d+)?")) {
			return v;
		}
		return quote(v);
	}

	private static String quote(String s) {
		StringBuilder sb = new StringBuilder("\"");
		for (char c : s.toCharArray()) {
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				default -> sb.append(c);
			}
		}
		return sb.append('"').toString();
	}

	/** A number as short text: 2 not 2.0, at most 4 decimals, never a decimal comma. */
	public static String num(double d) {
		if (d == Math.rint(d) && Math.abs(d) < 1e9) {
			return Long.toString((long) d);
		}
		String s = String.format(Locale.ROOT, "%.4f", d);
		s = s.replaceAll("0+$", "");
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}

	/** ARGB as CakeUI's "#RRGGBBAA". */
	public static String color(int argb) {
		return String.format(Locale.ROOT, "#%06x%02x", argb & 0xFFFFFF, argb >>> 24);
	}
}
