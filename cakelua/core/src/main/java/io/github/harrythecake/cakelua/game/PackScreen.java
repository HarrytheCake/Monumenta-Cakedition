package io.github.harrythecake.cakelua.game;

import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A simple screen of a pack's own ({@code client.screen.open}, permission {@code screens}): a panel with a title and
 * widgets (labels, buttons, images, items, text inputs) at positions inside the panel. The game side shows it like any
 * screen (Esc closes it) and calls back: a button press or Enter in an input is a <b>press</b> (the handler may use the
 * send gate once); typing and closing are ordinary events.
 */
public final class PackScreen {
	public enum Kind {LABEL, BUTTON, IMAGE, ITEM, INPUT}

	public static final Set<String> SCREEN_PROPS = Set.of("title", "width", "height", "widgets", "onClose");
	public static final Set<String> WIDGET_PROPS = Set.of("id", "kind", "x", "y", "width", "height", "text", "color",
			"image", "item", "value", "maxLength", "active", "visible", "onPress", "onChange", "onSubmit", "tooltip");
	public static final Set<String> KINDS = Set.of("label", "button", "image", "item", "input");
	public static final int MAX_WIDGETS = 128;

	/** One widget; the game side reads these fields. */
	public static final class Widget {
		public final String id;
		public final Kind kind;
		public int x;
		public int y;
		public int width = 80;
		public int height = 20;
		public @Nullable TextData text;
		public @Nullable TextData tooltip;
		public int color = 0xFFFFFFFF;
		public @Nullable String image;
		public @Nullable String item;
		public String value = "";
		public int maxLength = 256;
		public boolean active = true;
		public boolean visible = true;
		@Nullable LuaFunction onPress;
		@Nullable LuaFunction onChange;
		@Nullable LuaFunction onSubmit;

		Widget(String id, Kind kind) {
			this.id = id;
			this.kind = kind;
		}

		public @Nullable LuaFunction onPress() {
			return onPress;
		}

		public @Nullable LuaFunction onChange() {
			return onChange;
		}

		public @Nullable LuaFunction onSubmit() {
			return onSubmit;
		}

		void apply(Props p) throws LuaError {
			x = p.integer("x", x, -2000, 2000);
			y = p.integer("y", y, -2000, 2000);
			width = p.integer("width", width, 0, 2000);
			height = p.integer("height", height, 0, 2000);
			if (p.has("text")) text = p.text("text", text);
			if (p.has("tooltip")) tooltip = p.text("tooltip", tooltip);
			color = p.argb("color", color);
			if (p.has("image")) image = ImagePath.check(p.string("image", null, 256));
			if (p.has("item")) item = ItemIds.check(p.string("item", null, 128));
			maxLength = p.integer("maxLength", maxLength, 1, 1024);
			if (p.has("value")) {
				String v = p.string("value", value, 1024);
				value = v == null ? "" : (v.length() > maxLength ? v.substring(0, maxLength) : v);
			}
			active = p.bool("active", active);
			visible = p.bool("visible", visible);
			onPress = fn(p, "onPress", onPress);
			onChange = fn(p, "onChange", onChange);
			onSubmit = fn(p, "onSubmit", onSubmit);
		}
	}

	public final String pack;
	public @Nullable TextData title;
	public int width = 200;
	public int height = 150;
	private final Map<String, Widget> widgets = new LinkedHashMap<>();
	@Nullable LuaFunction onClose;
	private boolean closed;
	private int version;

	PackScreen(String pack) {
		this.pack = pack;
	}

	/** Read a screen definition. */
	static PackScreen read(String pack, LuaValue def) throws LuaError {
		Props p = Props.of(def, "client.screen.open", SCREEN_PROPS);
		PackScreen s = new PackScreen(pack);
		s.title = p.text("title", null);
		s.width = p.integer("width", s.width, 32, 1000);
		s.height = p.integer("height", s.height, 32, 1000);
		s.onClose = fn(p, "onClose", null);
		LuaValue w = p.raw("widgets");
		if (w instanceof LuaTable list) {
			int n = list.length();
			if (n > MAX_WIDGETS) throw new LuaError("client.screen.open: at most " + MAX_WIDGETS + " widgets");
			for (int i = 1; i <= n; i++) s.add(list.rawget(i));
		} else if (!w.isNil()) {
			throw new LuaError("client.screen.open: widgets must be a list");
		}
		return s;
	}

	private void add(LuaValue v) throws LuaError {
		Props p = Props.of(v, "screen widget", WIDGET_PROPS);
		String id = p.string("id", null, 64);
		if (id == null) id = "#" + (widgets.size() + 1);
		if (widgets.containsKey(id)) throw new LuaError("screen widget id '" + id + "' appears twice");
		Widget w = new Widget(id, Kind.valueOf(p.choice("kind", "label", KINDS).toUpperCase(java.util.Locale.ROOT)));
		w.apply(p);
		widgets.put(id, w);
		version++;
	}

	/** {@code handle:set(id, props)}. */
	void set(String id, LuaValue props) throws LuaError {
		Widget w = widgets.get(id);
		if (w == null) throw new LuaError("no widget '" + (id.length() > 64 ? id.substring(0, 64) : id) + "' on this screen");
		Props p = Props.of(props, "screen widget " + id, WIDGET_PROPS);
		if (p.has("id") || p.has("kind")) throw new LuaError("a widget's id and kind can't change");
		w.apply(p);
		version++;
	}

	@Nullable Widget widget(String id) {
		return widgets.get(id);
	}

	public List<Widget> widgets() {
		return Collections.unmodifiableList(new ArrayList<>(widgets.values()));
	}

	/** Goes up whenever a widget changes (the game side rebuilds then). */
	public int version() {
		return version;
	}

	public boolean closed() {
		return closed;
	}

	void markClosed() {
		closed = true;
	}

	/** Closed while its pack's state is already gone. */
	public void closedByGame() {
		closed = true;
	}

	public @Nullable LuaFunction onClose() {
		return onClose;
	}

	/** The game side: an input's text changed (typing); kept so {@code handle:get(id)} sees it. */
	public void typed(String id, String text) {
		Widget w = widgets.get(id);
		if (w != null && w.kind == Kind.INPUT) w.value = text.length() > w.maxLength ? text.substring(0, w.maxLength) : text;
	}

	private static @Nullable LuaFunction fn(Props p, String key, @Nullable LuaFunction def) throws LuaError {
		LuaValue v = p.raw(key);
		if (v.isNil()) return def;
		if (!(v instanceof LuaFunction f)) throw new LuaError(key + " must be a function");
		return f;
	}

	static String name(LuaValue v) throws LuaError {
		if (!(v instanceof io.github.harrythecake.cakelua.shadow.cobalt.LuaString s)) throw new LuaError("a widget id must be a string");
		return LuaData.string(s);
	}
}
