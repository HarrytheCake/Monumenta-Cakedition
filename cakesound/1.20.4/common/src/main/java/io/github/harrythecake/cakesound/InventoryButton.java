package io.github.harrythecake.cakesound;

import io.github.harrythecake.cakesound.mixin.InventoryPosAccessor;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * The CakeSound button in the Cake column left of the player's inventory ({@link CakeInventoryColumn}, the last
 * one): opens CakeSound's screen, and the inventory comes back when it closes.
 */
public final class InventoryButton {
	private InventoryButton() {
	}

	/** After a screen's init: adds the button to the player's inventory (null: nothing to run before each frame). */
	public static @Nullable Runnable afterInit(Screen screen, Consumer<AbstractWidget> add) {
		if (!(screen instanceof InventoryScreen inventory)) {
			return null;
		}
		var button = new CakeInventoryColumn.ItemButton(new ItemStack(Items.JUKEBOX), CakeInventoryColumn.CAKESOUND,
				Component.translatable("cakesound.button.name"), Component.translatable("cakesound.button.hover"),
				b -> Minecraft.getInstance().setScreen(new CakeSoundScreen(inventory)));
		add.accept(button);
		InventoryPosAccessor pos = (InventoryPosAccessor) inventory;
		Runnable place = () -> CakeInventoryColumn.place(inventory, pos.cakesound$left(), pos.cakesound$top(), button);
		button.setPlacer(place);
		place.run();
		return null; // it places itself as it's drawn (CakeInventoryColumn.ItemButton#setPlacer)
	}
}
