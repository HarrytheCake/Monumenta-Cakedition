package io.github.harrythecake.cakesound.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container screen's panel is, for the inventory button ({@code InventoryButton}). */
@Mixin(AbstractContainerScreen.class)
public interface InventoryPosAccessor {
	@Accessor("leftPos")
	int cakesound$left();

	@Accessor("topPos")
	int cakesound$top();
}
