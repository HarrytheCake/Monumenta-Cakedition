package io.github.harrythecake.cakewiki;

import io.github.harrythecake.cakewiki.mixin.InventoryPosAccessor;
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
 * The CakeWiki button in the Cake column left of the player's inventory ({@link CakeInventoryColumn}, under
 * CakeBook's book): opens the reader where the player left off, and the inventory comes back when it closes. Its
 * tooltip tells about the open key over an item.
 */
public final class InventoryButton {
	private InventoryButton() {
	}

	/** After a screen's init: adds the button to the player's inventory (null: nothing to run before each frame). */
	public static @Nullable Runnable afterInit(Screen screen, Consumer<AbstractWidget> add) {
		if (!(screen instanceof InventoryScreen inventory)) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		var button = new CakeInventoryColumn.ItemButton(new ItemStack(Items.KNOWLEDGE_BOOK), CakeInventoryColumn.CAKEWIKI,
				Component.translatable("cakewiki.button.name"),
				Component.translatable("cakewiki.button.hover", CakeWiki.openKey.getTranslatedKeyMessage()),
				b -> CakeWiki.open(null, () -> mc.setScreen(new InventoryScreen(mc.player))));
		add.accept(button);
		InventoryPosAccessor pos = (InventoryPosAccessor) inventory;
		Runnable place = () -> CakeInventoryColumn.place(inventory, pos.cakewiki$left(), pos.cakewiki$top(), button);
		button.setPlacer(place);
		place.run();
		return null; // it places itself as it's drawn (CakeInventoryColumn.ItemButton#setPlacer)
	}
}
