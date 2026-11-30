package io.github.harrythecake.cakeui.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The tab list's header and footer as the server last sent them (null until it sends one), for the tablist element. */
@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
	@Accessor("header")
	Component cakeui$header();

	@Accessor("footer")
	Component cakeui$footer();
}
