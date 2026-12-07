package io.github.harrythecake.cakesound.mixin;

import io.github.harrythecake.cakesound.CakeSound;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server's sounds, on the render thread (right after the thread check): a music sound becomes a cue and never
 * reaches the sound engine (design Q1/Q2); a stop for music reaches the director first, then vanilla stops its sounds.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	private static final String ENSURE = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V";

	@Inject(method = "handleSoundEvent", at = @At(value = "INVOKE", target = ENSURE, shift = At.Shift.AFTER), cancellable = true)
	private void cakesound$cue(ClientboundSoundPacket packet, CallbackInfo ci) {
		if (CakeSound.onServerSound(packet.getSound().value().getLocation())) {
			ci.cancel();
		}
	}

	@Inject(method = "handleSoundEntityEvent", at = @At(value = "INVOKE", target = ENSURE, shift = At.Shift.AFTER), cancellable = true)
	private void cakesound$cueEntity(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
		if (CakeSound.onServerSound(packet.getSound().value().getLocation())) {
			ci.cancel();
		}
	}

	@Inject(method = "handleStopSoundEvent", at = @At(value = "INVOKE", target = ENSURE, shift = At.Shift.AFTER))
	private void cakesound$stop(ClientboundStopSoundPacket packet, CallbackInfo ci) {
		CakeSound.onServerStop(packet.getName(), packet.getSource());
	}
}
