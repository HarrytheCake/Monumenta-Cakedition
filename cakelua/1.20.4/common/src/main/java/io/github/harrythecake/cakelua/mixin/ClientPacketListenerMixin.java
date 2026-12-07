package io.github.harrythecake.cakelua.mixin;

import io.github.harrythecake.cakelua.client.GameEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The player's own death ({@code death} event with the death message). TAIL runs on the game thread only. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
	private void cakelua$death(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && packet.getPlayerId() == mc.player.getId()) GameEvents.death(packet.getMessage());
	}
}
