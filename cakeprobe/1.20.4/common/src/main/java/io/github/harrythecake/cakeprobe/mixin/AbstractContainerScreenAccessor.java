package io.github.harrythecake.cakeprobe.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The slot under the mouse (the capture key), and a setter for the self-test. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("hoveredSlot")
	Slot cakeprobe$hoveredSlot();

	@Accessor("hoveredSlot")
	void cakeprobe$setHoveredSlot(Slot slot);
}
