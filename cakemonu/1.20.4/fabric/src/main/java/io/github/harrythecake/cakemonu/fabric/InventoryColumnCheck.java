package io.github.harrythecake.cakemonu.fabric;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;

/**
 * Self-test only: the Cake series' button column left of the player's inventory (CakeBook's book, then CakeWiki,
 * CakeUI's Edit HUD, CakeSound; each mod's {@code CakeInventoryColumn}). Found the way those mods find each other:
 * CakeBook's button by class name, the rest by their public {@code int cakeColumnOrder()}.
 */
final class InventoryColumnCheck {
	/** A column button to press, and the package its screen should come from. */
	record Pressable(int order, String label, String expected) {
	}

	private InventoryColumnCheck() {
	}

	static List<Pressable> check(Minecraft mc, BiConsumer<Boolean, String> check) {
		List<AbstractWidget> found = new ArrayList<>();
		List<Integer> orders = new ArrayList<>();
		for (GuiEventListener child : mc.screen.children()) {
			int order = order(child);
			if (order >= 0 && child instanceof AbstractWidget w) {
				found.add(w);
				orders.add(order);
			}
		}
		StringBuilder where = new StringBuilder();
		for (int i = 0; i < found.size(); i++) {
			AbstractWidget w = found.get(i);
			where.append(' ').append(orders.get(i)).append('@').append(w.getX()).append(',').append(w.getY());
		}
		check.accept(found.size() == 4, "four Cake buttons by the inventory (" + found.size() + ":" + where + ")");
		boolean column = !found.isEmpty();
		for (int i = 0; i < found.size() && column; i++) {
			int rank = 0;
			for (int o : orders) {
				if (o < orders.get(i)) {
					rank++;
				}
			}
			column = found.get(i).getX() == found.get(0).getX()
					&& found.get(i).getY() - minY(found) == rank * 22;
		}
		check.accept(column, "one column, in CakeBook-CakeWiki-CakeUI-CakeSound order, 22 px apart");
		List<Pressable> press = new ArrayList<>();
		for (int i = 0; i < found.size(); i++) {
			switch (orders.get(i)) {
				case 10 -> press.add(new Pressable(10, "CakeWiki", "io.github.harrythecake.cakewiki."));
				case 20 -> press.add(new Pressable(20, "Edit HUD", "io.github.harrythecake.cakeui."));
				case 30 -> press.add(new Pressable(30, "CakeSound", "io.github.harrythecake.cakesound."));
				default -> {
				}
			}
		}
		return press;
	}

	/** Presses the button of that order in the screen open now (a new inventory screen has new buttons). */
	static boolean press(Minecraft mc, Pressable p) {
		for (GuiEventListener child : mc.screen.children()) {
			if (order(child) == p.order() && child instanceof Button b) {
				b.onPress();
				return true;
			}
		}
		return false;
	}

	private static int minY(List<AbstractWidget> found) {
		int y = Integer.MAX_VALUE;
		for (AbstractWidget w : found) {
			y = Math.min(y, w.getY());
		}
		return y;
	}

	private static int order(Object widget) {
		if (widget.getClass().getName().equals("io.github.harrythecake.cakebook.MenuButtons$BookButton")) {
			return 0;
		}
		try {
			Method m = widget.getClass().getMethod("cakeColumnOrder");
			return m.getReturnType() == int.class ? (int) m.invoke(widget) : -1;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}
}
