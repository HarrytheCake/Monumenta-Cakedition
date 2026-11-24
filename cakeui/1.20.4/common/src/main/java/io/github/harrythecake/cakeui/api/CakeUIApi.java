package io.github.harrythecake.cakeui.api;

import io.github.harrythecake.cakeui.model.GameValues;
import io.github.harrythecake.cakeui.model.PropKinds;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * What other mods can add to CakeUI: game values, element types, button actions and port fillers. Register from
 * a {@link CakeUIPlugin} (before the first layout loads); anything registered later is used from
 * the next reload ({@link #reload()}).
 */
public final class CakeUIApi {
	/**
	 * Changes when the API changes in a way plugins must know about. 2: {@link #fillPort}, {@link #addHudPiece} (CakeUI
	 * 0.2.0). 3: {@link #addMovables}, {@link #openHudEditor} (0.3.0). 4: container screens: {@link #registerMenuValue},
	 * {@link #addContainerLayouts}, {@link ElementContext#menu()}, {@link ElementType#tooltip}. 5 (0.5.0, 1.20.4 only):
	 * {@link #compileExpression}, {@link #compileText}, {@link #layoutFolder}, {@link #devMode}, {@link #onReload},
	 * {@link #addEditorLink} (for CakeDisplay's health bar designs).
	 */
	public static final int VERSION = 5;
	private static final CakeUIApi INSTANCE = new CakeUIApi();
	private static final Pattern VALUE_NAME = Pattern.compile("[a-z0-9_]+(\\.[a-zA-Z0-9_]+)+");
	private static final Pattern NAMESPACED = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");
	private static final Map<String, ElementType> ELEMENTS = new ConcurrentHashMap<>();
	private static final Map<String, ButtonAction> ACTIONS = new ConcurrentHashMap<>();
	private static Runnable reloader = () -> {
	};
	private static final java.util.List<Runnable> RELOAD_LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
	private static final java.util.List<EditorLink> EDITOR_LINKS = new java.util.concurrent.CopyOnWriteArrayList<>();
	private static final io.github.harrythecake.cakeui.expr.Env ENV = new io.github.harrythecake.cakeui.expr.Env();

	/** A button in the HUD editor's toolbar that opens a mod's own editor ({@link #addEditorLink}). */
	public record EditorLink(String owner, Supplier<net.minecraft.network.chat.Component> label,
			java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> open) {
	}

	private CakeUIApi() {
	}

	public static CakeUIApi get() {
		return INSTANCE;
	}

	/**
	 * A read-only value for every expression, like "mymod.mana". The supplier runs on the render
	 * thread, often every frame: keep it cheap. Numbers, booleans and strings work; anything else is
	 * shown as text.
	 */
	public CakeUIApi registerValue(String name, Supplier<?> value) {
		if (!VALUE_NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("CakeUI value names look like 'mymod.value' (lowercase prefix, a dot): " + name);
		}
		Objects.requireNonNull(value, "value");
		GameValues.register(name, value::get);
		return this;
	}

	/**
	 * A value read from the open container screen's menu (API version 4), like "mymod.press.progress": while a screen
	 * whose menu is a {@code menuClass} is open, {@code value} gets that menu (on the render thread, often every frame:
	 * keep it cheap); otherwise the value is 0. Use it for numbers your menu syncs itself or keeps in more than one
	 * data slot (vanilla syncs each data slot as a 16-bit number).
	 */
	public <M extends net.minecraft.world.inventory.AbstractContainerMenu> CakeUIApi registerMenuValue(String name, Class<M> menuClass,
			java.util.function.Function<? super M, ?> value) {
		return registerMenuValue(name, menuClass, value, 0.0);
	}

	/** {@link #registerMenuValue(String, Class, java.util.function.Function)} with the value to use while no such menu is open. */
	public <M extends net.minecraft.world.inventory.AbstractContainerMenu> CakeUIApi registerMenuValue(String name, Class<M> menuClass,
			java.util.function.Function<? super M, ?> value, Object whenClosed) {
		if (!VALUE_NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("CakeUI value names look like 'mymod.value' (lowercase prefix, a dot): " + name);
		}
		Objects.requireNonNull(menuClass, "menuClass");
		Objects.requireNonNull(value, "value");
		GameValues.register(name, io.github.harrythecake.cakeui.ContainerPart.menuValue(menuClass, value, whenClosed));
		return this;
	}

	/**
	 * A folder of default container layouts (API version 4), laid out like a mod's {@code assets/<modid>/cakeui/}
	 * (which CakeUI finds by itself): {@code container/<namespace>/<path>/layout.json5} for each menu, plus optional
	 * window.json5, declaration.json5, assets/ and lang/. Used whenever the active layout doesn't mention a menu,
	 * also with no layout chosen. Read at the next reload; {@code owner} is your mod id.
	 */
	public CakeUIApi addContainerLayouts(String owner, java.nio.file.Path folder) {
		io.github.harrythecake.cakeui.ContainerPart.addFolder(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(folder, "folder"));
		return this;
	}

	/** An element type, used as { "type": "mymod:gauge" }. */
	public CakeUIApi registerElement(String type, ElementType element) {
		if (!NAMESPACED.matcher(type).matches()) {
			throw new IllegalArgumentException("CakeUI element types need a namespace, like 'mymod:gauge': " + type);
		}
		Objects.requireNonNull(element, "element");
		Map<String, PropKinds.Kind> kinds = new LinkedHashMap<>();
		for (Map.Entry<String, PropKind> e : element.properties().entrySet()) {
			kinds.put(e.getKey(), PropKinds.Kind.valueOf(e.getValue().name()));
		}
		PropKinds.registerType(type, kinds);
		ELEMENTS.put(type, element);
		return this;
	}

	/** A button action, used as "action": "mymod:open_map" or { "mymod:open_map": "argument" }. */
	public CakeUIApi registerAction(String name, ButtonAction action) {
		if (!NAMESPACED.matcher(name).matches()) {
			throw new IllegalArgumentException("CakeUI actions need a namespace, like 'mymod:open_map': " + name);
		}
		ACTIONS.put(name, Objects.requireNonNull(action, "action"));
		io.github.harrythecake.cakeui.model.PluginNames.addAction(name);
		return this;
	}

	/**
	 * Draws a port in vanilla's place whenever the active layout doesn't mention that port, also
	 * with no layout at all (a layout that mentions it wins). Ports: "main_menu/background" (the
	 * panorama and its overlay), "loading_screen/background" (every loading screen's background).
	 * One filler per port: a second one throws IllegalStateException. {@code owner} is your mod id,
	 * for logs.
	 */
	public CakeUIApi fillPort(String port, String owner, PortFiller filler) {
		Objects.requireNonNull(owner, "owner");
		io.github.harrythecake.cakeui.PluginPorts.register(port, owner, Objects.requireNonNull(filler, "filler"));
		return this;
	}

	/**
	 * A HUD piece of your own, like a minimap. CakeUI draws it every HUD frame (not with F1) and a
	 * layout's "hud" part can name it as a port ({@code "ports": { "minimap": { "x": 10 } }}) to
	 * hide, move, scale or fade it and draw elements with it, just like vanilla's pieces. {@code name}
	 * is one word, not a vanilla port's; one piece per name (a second throws IllegalStateException).
	 * Register it from your plugin so layouts that name it load without a problem.
	 */
	public CakeUIApi addHudPiece(String name, String owner, HudPiece piece) {
		Objects.requireNonNull(owner, "owner");
		io.github.harrythecake.cakeui.PluginHud.register(name, owner, Objects.requireNonNull(piece, "piece"));
		return this;
	}

	/**
	 * Things your mod places itself on the HUD (API version 3), so CakeUI's HUD editor can move and maybe
	 * resize them while your mod keeps storing their place (see {@link Movable}). Asked again whenever the
	 * editor needs them; one source per mod.
	 */
	public CakeUIApi addMovables(String owner, MovableSource source) {
		io.github.harrythecake.cakeui.HudMovables.register(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(source, "source"));
		return this;
	}

	/**
	 * Opens CakeUI's HUD editor (API version 3), e.g. from an "Edit HUD" button of your own; Done or Cancel
	 * goes back to {@code parent} (may be null). False when it can't open now (not in a world).
	 */
	public boolean openHudEditor(@Nullable net.minecraft.client.gui.screens.Screen parent) {
		return io.github.harrythecake.cakeui.HudEditorScreen.open(parent);
	}

	/**
	 * Compiles an expression in CakeUI's language (API version 5), e.g. {@code "mob.health / mob.maxHealth"} or
	 * {@code "mix(#800000aa, #008000aa, mob.healthFraction)"}. {@code locals} gives your own names (null = not yours);
	 * every other name is one of CakeUI's game values. Lengths with units come back as plain numbers (r = px = 1).
	 * Throws IllegalArgumentException with a message (and the column) when it doesn't compile.
	 */
	public Expression compileExpression(String src, java.util.function.Function<String, Supplier<?>> locals) {
		return compile(src, locals, false);
	}

	/** A text with expressions in braces, like {@code "{mob.health}/{mob.maxHealth}"} (API version 5); see {@link #compileExpression}. */
	public Expression compileText(String template, java.util.function.Function<String, Supplier<?>> locals) {
		return compile(template, locals, true);
	}

	private static Expression compile(String src, java.util.function.Function<String, Supplier<?>> locals, boolean template) {
		Objects.requireNonNull(src, "src");
		boolean[] game = {false};
		io.github.harrythecake.cakeui.expr.Parser.Resolver resolver = name -> {
			Supplier<?> local = locals == null ? null : locals.apply(name);
			if (local != null) {
				return env -> {
					Object v = local.get();
					if (v instanceof Number n && !(v instanceof Double)) {
						return n.doubleValue();
					}
					return v == null ? "" : v;
				};
			}
			io.github.harrythecake.cakeui.expr.Expr g = GameValues.resolve(name);
			if (g != null) {
				game[0] = true;
			}
			return g;
		};
		io.github.harrythecake.cakeui.expr.Expr e;
		try {
			e = template ? io.github.harrythecake.cakeui.expr.Template.compile(src, resolver)
					: io.github.harrythecake.cakeui.expr.Parser.compile(src, resolver);
		} catch (io.github.harrythecake.cakeui.expr.ExprException ex) {
			throw new IllegalArgumentException(ex.getMessage() + " (column " + ex.column + ")");
		}
		io.github.harrythecake.cakeui.expr.Expr compiled = e;
		boolean constant = e.isConstant();
		boolean usesGame = game[0];
		return new Expression() {
			@Override
			public Object eval() {
				try {
					Object v = compiled.eval(ENV);
					return v instanceof io.github.harrythecake.cakeui.expr.Px px ? (Object) px.value() : v;
				} catch (RuntimeException ex) {
					return 0.0;
				}
			}

			@Override
			public boolean constant() {
				return constant;
			}

			@Override
			public boolean usesGameValues() {
				return usesGame;
			}
		};
	}

	/** The active layout's folder (API version 5), or null when no layout is chosen. Mods may keep their own files in it. */
	@Nullable
	public java.nio.file.Path layoutFolder() {
		return io.github.harrythecake.cakeui.Ui.config().layoutFolder();
	}

	/** CakeUI's dev mode is on (API version 5): layout makers, who may save into the layout. */
	public boolean devMode() {
		return io.github.harrythecake.cakeui.Ui.devMode();
	}

	/** Runs after every layout (re)load, also when no layout is chosen (API version 5; render thread). */
	public CakeUIApi onReload(Runnable listener) {
		RELOAD_LISTENERS.add(Objects.requireNonNull(listener, "listener"));
		return this;
	}

	/**
	 * A button in the HUD editor's toolbar (API version 5) that opens your own editor, e.g. CakeDisplay's health bar
	 * design. {@code open} gets the HUD editor as parent and returns your screen; the HUD editor stays open underneath
	 * with its unsaved edits.
	 */
	public CakeUIApi addEditorLink(String owner, Supplier<net.minecraft.network.chat.Component> label,
			java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> open) {
		EDITOR_LINKS.add(new EditorLink(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(label, "label"),
				Objects.requireNonNull(open, "open")));
		return this;
	}

	/** Loads the active layout again (render thread), e.g. after registering something late. */
	public void reload() {
		reloader.run();
	}

	// ---- for CakeUI itself ----

	@Nullable
	public static ElementType element(String type) {
		return ELEMENTS.get(type);
	}

	@Nullable
	public static ButtonAction action(String name) {
		return ACTIONS.get(name);
	}

	public static Set<String> actionNames() {
		return new TreeSet<>(ACTIONS.keySet());
	}

	public static void setReloader(Runnable r) {
		reloader = r;
	}

	public static java.util.List<EditorLink> editorLinks() {
		return EDITOR_LINKS;
	}

	/** After a layout (re)load: tells the mods that asked ({@link #onReload}); one that throws is logged. */
	public static void afterReload() {
		for (Runnable r : RELOAD_LISTENERS) {
			try {
				r.run();
			} catch (RuntimeException e) {
				io.github.harrythecake.cakeui.CakeUI.LOGGER.warn("CakeUI: a mod's reload listener failed", e);
			}
		}
	}
}
