package io.github.harrythecake.cakeui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.CakeUIPlugin;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.UnaryOperator;

/**
 * CakeUI's client side, the same for both loaders: the loader's entry class calls {@link #start},
 * runs the plugins through {@link #runPlugin}, calls {@link #afterPlugins}, registers the two keys
 * and forwards its screen, HUD and tick events to the hooks below.
 */
public final class CakeUIClient {
	public static final KeyMapping RELOAD_KEY = new KeyMapping("key.cakeui.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.cakeui");
	public static final KeyMapping BUTTON_IDS_KEY = new KeyMapping("key.cakeui.buttonIds", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.cakeui");
	/** Opens the HUD editor (unbound by default). */
	public static final KeyMapping EDIT_HUD_KEY = new KeyMapping("key.cakeui.editHud", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.cakeui");
	/** The loader's mod list for the "modmenu" action (Mod Menu on Fabric, NeoForge's own list), or null. */
	@Nullable
	public static UnaryOperator<Screen> modsScreen;

	private CakeUIClient() {
	}

	/** First: CakeUI's own game values. */
	public static void start() {
		McValues.register();
		CakeUIApi.setReloader(Ui::reload);
	}

	/** A mod's plugin registers its values, elements and actions before the first layout is read. */
	public static void runPlugin(String owner, CakeUIPlugin plugin) {
		try {
			plugin.register(CakeUIApi.get());
		} catch (RuntimeException | LinkageError e) {
			CakeUI.LOGGER.error("CakeUI: the plugin of {} failed", owner, e);
		}
	}

	/** After every plugin: the first layout load (render thread). */
	public static void afterPlugins() {
		UmmAbilities.register(); // the Unofficial Monumenta Mod's ability bar in the HUD editor (if installed)
		AppleSkinOverlays.register(); // AppleSkin's HUD overlays off while the hunger/health ports are hidden or styled
		Ui.reload();
		SelfTest.init();
	}

	// ---- hooks the loaders call ----

	/** End of every client tick. */
	public static void endClientTick(Minecraft client) {
		SelfTest.tick(client);
		while (RELOAD_KEY.consumeClick()) {
			Ui.reload();
		}
		while (BUTTON_IDS_KEY.consumeClick()) {
			Ui.config().showButtonIds = !Ui.config().showButtonIds;
		}
		while (EDIT_HUD_KEY.consumeClick()) {
			if (client.level != null && client.screen == null) {
				client.setScreen(new HudEditorScreen(null));
			}
		}
		Ui.tick();
		WindowPart.tick(client);
	}

	/** After the whole HUD: dev mode's problem list. */
	public static void afterHud(GuiGraphics context) {
		Overlay.draw(context);
	}

	/** After a screen's init (and every resize). */
	public static void afterScreenInit(Screen screen) {
		SelfTest.screenInit(screen);
		ScreenPorts ports = ScreenPorts.of(screen);
		if (ports != null) {
			ports.afterInit(screen);
			ContainerPart.afterInit(screen);
		}
	}

	/** Before a screen draws. The loading screens (one has no render method of its own) start their frame here. */
	public static void beforeScreenRender(Screen screen, GuiGraphics context, int mouseX, int mouseY) {
		ScreenPorts ports = ScreenPorts.of(screen);
		if (ports == ScreenPorts.LOADING) {
			LoadingPart.beginFrame(screen, mouseX, mouseY);
		}
		if (ports != null && !ports.editable()) {
			ContainerPart.beginFrame(screen, mouseX, mouseY); // a container screen: its renderer's frame, slot places
		}
		if (ports != null && ports.hasEdits()) {
			ports.applyButtons(screen); // the player's edits (the UI editor), live while it is open
		}
	}

	/** After a screen drew (tooltips included). */
	public static void afterScreenRender(Screen screen, GuiGraphics context, int mouseX, int mouseY) {
		HudBounds.endFrame();
		if (ScreenPorts.of(screen) == ScreenPorts.LOADING) {
			ScreenPorts.LOADING.drawElements(screen, context, "front", 1);
			ScreenPorts.drawButtonIds(screen, context);
		}
		ContainerPart.drawIds(screen, context);
		Overlay.draw(context);
		SelfTest.afterScreenRender(screen, context);
	}

	/** A key pressed while a screen is open: the reload and button-id keys work there too. */
	public static void screenKeyPressed(int key, int scancode) {
		Screen screen = client().screen;
		ScreenPorts open = screen == null ? null : ScreenPorts.of(screen);
		if (EDIT_HUD_KEY.matches(key, scancode) && screen != null && !(screen instanceof HudEditorScreen) && open != null && open.editable()) {
			HudEditorScreen.openFor(screen); // edit the screen that is open (main menu, pause menu, inventory, loading screen)
			return;
		}
		if (RELOAD_KEY.matches(key, scancode)) {
			Ui.reload();
		} else if (BUTTON_IDS_KEY.matches(key, scancode)) {
			Ui.config().showButtonIds = !Ui.config().showButtonIds;
		}
	}

	/** A CakeUI button took the last press: the screen must not see its release either (a container would drop the carried item). */
	private static boolean pressTaken;

	/** A mouse click on a screen: true when a CakeUI button took it (then the screen must not see it). */
	public static boolean screenMouseClicked(Screen screen, int button) {
		ScreenPorts ports = ScreenPorts.of(screen);
		boolean taken = ports != null && ports.click(screen, button);
		pressTaken = taken;
		return taken;
	}

	/** Before a screen sees a mouse release: true when it must not (CakeUI's button took the press). */
	public static boolean screenMouseReleaseTaken(Screen screen) {
		if (!pressTaken) {
			return false;
		}
		pressTaken = false;
		screenMouseReleased(screen); // the release event after it won't come
		return true;
	}

	public static void screenMouseReleased(Screen screen) {
		ScreenPorts ports = ScreenPorts.of(screen);
		if (ports != null && ports.renderer() != null) {
			ports.renderer().mouseReleased();
		}
	}

	static Minecraft client() {
		return Minecraft.getInstance();
	}
}
