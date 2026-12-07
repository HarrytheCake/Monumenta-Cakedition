package io.github.harrythecake.cakelua.mixin;

import io.github.harrythecake.cakelua.client.GameEvents;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Titles and subtitles as script events ({@code title}, permission {@code chat.read}); scripts' own titles are skipped. */
@Mixin(Gui.class)
public abstract class GuiMixin {
	@Inject(method = "setTitle", at = @At("TAIL"))
	private void cakelua$title(Component title, CallbackInfo ci) {
		GameEvents.title("title", title);
	}

	@Inject(method = "setSubtitle", at = @At("TAIL"))
	private void cakelua$subtitle(Component subtitle, CallbackInfo ci) {
		GameEvents.title("subtitle", subtitle);
	}
}
