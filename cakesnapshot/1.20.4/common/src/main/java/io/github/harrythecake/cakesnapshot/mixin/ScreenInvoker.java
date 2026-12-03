package io.github.harrythecake.cakesnapshot.mixin;

import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Adds the search box as a child of the screen (not a renderable: the group view draws it on top of its bar), so
 * typed characters reach it while it has focus. Fabric's screen API has no event for typed characters.
 */
@Mixin(Screen.class)
public interface ScreenInvoker {
	@Invoker("addWidget")
	GuiEventListener cakesnapshot$addWidget(GuiEventListener widget);
}
