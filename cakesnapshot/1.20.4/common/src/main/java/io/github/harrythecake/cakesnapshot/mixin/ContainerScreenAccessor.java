package io.github.harrythecake.cakesnapshot.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The live screen's panel box (snapshots go around it) and the slot under the mouse (pick mode). */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int cakesnapshot$left();

	@Accessor("topPos")
	int cakesnapshot$top();

	@Accessor("imageWidth")
	int cakesnapshot$width();

	@Accessor("imageHeight")
	int cakesnapshot$height();

	@Accessor("hoveredSlot")
	Slot cakesnapshot$hovered();
}
