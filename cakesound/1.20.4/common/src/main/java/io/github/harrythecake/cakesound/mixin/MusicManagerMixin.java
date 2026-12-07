package io.github.harrythecake.cakesound.mixin;

import io.github.harrythecake.cakesound.CakeSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft's own music is held while CakeSound plays (and, unless the player wants it, between tracks): design Q4/Q16. */
@Mixin(MusicManager.class)
abstract class MusicManagerMixin {
	@Shadow
	private SoundInstance currentMusic;

	@Shadow
	public abstract void stopPlaying();

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void cakesound$hold(CallbackInfo ci) {
		if (CakeSound.holdVanillaMusic()) {
			if (currentMusic != null) {
				stopPlaying();
			}
			ci.cancel();
		}
	}
}
