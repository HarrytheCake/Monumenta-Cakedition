package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.mixin.ContainerScreenAccessor;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * The "Edit HUD" button in the Cake column left of the player's inventory ({@link CakeInventoryColumn}, under
 * CakeBook's and CakeWiki's): opens the HUD editor, and the inventory comes back when it closes.
 */
public final class InventoryButton {
	private InventoryButton() {
	}

	/** After a screen's init: adds the button to the player's inventory (null: nothing to run before each frame). */
	public static @Nullable Runnable afterInit(Screen screen, Consumer<AbstractWidget> add) {
		if (!(screen instanceof InventoryScreen inventory)) {
			return null;
		}
		var button = new CakeInventoryColumn.ItemButton(new ItemStack(Items.ITEM_FRAME), CakeInventoryColumn.CAKEUI,
				Component.translatable("cakeui.button.name"), Component.translatable("cakeui.button.hover"),
				b -> HudEditorScreen.open(inventory));
		add.accept(button);
		ContainerScreenAccessor pos = (ContainerScreenAccessor) inventory;
		Runnable place = () -> CakeInventoryColumn.place(inventory, pos.cakeui$left(), pos.cakeui$top(), button);
		button.setPlacer(place);
		place.run();
		return null; // it places itself as it's drawn (CakeInventoryColumn.ItemButton#setPlacer)
	}
}
