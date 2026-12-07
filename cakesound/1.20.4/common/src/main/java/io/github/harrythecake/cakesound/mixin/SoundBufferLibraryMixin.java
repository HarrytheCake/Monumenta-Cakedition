package io.github.harrythecake.cakesound.mixin;

import com.mojang.blaze3d.audio.OggAudioStream;
import io.github.harrythecake.cakesound.CakeSound;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player's own tracks (cakesound:sounds/local/*.ogg) stream from {@code <game>/cakesound/music/}, not from a pack. */
@Mixin(SoundBufferLibrary.class)
abstract class SoundBufferLibraryMixin {
	@Inject(method = "getStream", at = @At("HEAD"), cancellable = true)
	private void cakesound$ownTrack(ResourceLocation location, boolean looping, CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
		Path file = CakeSound.ownTrackFile(location);
		if (file == null) {
			return;
		}
		cir.setReturnValue(CompletableFuture.supplyAsync(() -> {
			try {
				InputStream in = Files.newInputStream(file);
				return looping ? new LoopingAudioStream(OggAudioStream::new, in) : new OggAudioStream(in);
			} catch (IOException e) {
				throw new CompletionException(e);
			}
		}, Util.backgroundExecutor()));
	}
}
