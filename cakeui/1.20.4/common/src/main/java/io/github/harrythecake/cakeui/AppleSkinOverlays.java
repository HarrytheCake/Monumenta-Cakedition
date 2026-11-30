package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.platform.Services;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * AppleSkin draws its HUD overlays (saturation outline, exhaustion underlay, food/health previews while holding food)
 * with its own code at vanilla's food and heart places, so hiding or styling the {@code hunger} / {@code health} ports
 * left yellow bits on top of a layout's own bars (author, 2026-12-01: "when we use a non-vanilla hunger bar, disable
 * AppleSkin's drawing"). AppleSkin's public API lets other mods cancel each overlay: {@code HUDOverlayEvent.Saturation},
 * {@code Exhaustion}, {@code HungerRestored} (hunger) and {@code HealthRestored} (health), field {@code isCanceled}.
 * CakeUI listens to them by reflection (no build dependency; AppleSkin is public domain, only its API names are used)
 * and cancels an overlay only while the matching port is hidden or replaced by a style preset this frame; with vanilla's
 * bars (or moved/faded ones) AppleSkin draws as usual. Fabric only (AppleSkin's Fabric events); 1.20.4.
 */
final class AppleSkinOverlays {
	private static final String PKG = "squeek.appleskin.api.event.HUDOverlayEvent$";
	private static Field canceled;
	private static boolean failed;
	static int cancelledCount;

	private AppleSkinOverlays() {
	}

	static void register() {
		if (!Services.PLATFORM.isModLoaded("appleskin")) {
			return;
		}
		try {
			Class<?> handler = Class.forName("squeek.appleskin.api.handler.EventHandler");
			canceled = Class.forName("squeek.appleskin.api.event.HUDOverlayEvent").getField("isCanceled");
			listen(handler, "Saturation", "hunger");
			listen(handler, "Exhaustion", "hunger");
			listen(handler, "HungerRestored", "hunger");
			listen(handler, "HealthRestored", "health");
			CakeUI.LOGGER.info("CakeUI: AppleSkin's HUD overlays follow the hunger/health ports (hidden or styled = not drawn)");
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			CakeUI.LOGGER.info("CakeUI: AppleSkin's HUD events not found ({}); its overlays stay as they are", e.toString());
		}
	}

	private static void listen(Class<?> handler, String event, String port) throws ReflectiveOperationException {
		Object ev = Class.forName(PKG + event).getField("EVENT").get(null);
		Object listener = Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[] {handler}, (proxy, method, args) -> {
			switch (method.getName()) {
				case "interact" -> cancelIfReplaced(args[0], port);
				case "hashCode" -> {
					return System.identityHashCode(proxy);
				}
				case "equals" -> {
					return proxy == args[0];
				}
				case "toString" -> {
					return "CakeUI AppleSkin " + event + " listener";
				}
				default -> {
				}
			}
			return null;
		});
		// Fabric API's public Event class (the object itself is an internal, inaccessible subclass)
		Method register = Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class);
		register.invoke(ev, listener);
	}

	private static void cancelIfReplaced(Object event, String port) {
		if (failed || !replaced(port)) {
			return;
		}
		try {
			canceled.setBoolean(event, true);
			cancelledCount++;
		} catch (ReflectiveOperationException | RuntimeException e) {
			failed = true;
			CakeUI.LOGGER.warn("CakeUI: couldn't cancel an AppleSkin overlay ({}); leaving them alone", e.toString());
		}
	}

	/** The port's vanilla piece isn't drawn this frame: hidden by the layout or the player, or a style preset replaces it. */
	static boolean replaced(String port) {
		HudPart.Port p = HudPart.port(port);
		return p != null && (p.hide || p.styled);
	}
}
