package io.github.harrythecake.cakelua.mixin;

import io.github.harrythecake.cakelua.client.CakeLuaCommand;
import io.github.harrythecake.cakelua.client.GameEvents;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The player's own death ({@code death} event with the death message), and the server's command names (so
 * {@code /<pack>} never hides a server command). TAIL runs on the game thread only.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
	private void cakelua$death(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && packet.getPlayerId() == mc.player.getId()) GameEvents.death(packet.getMessage());
	}

	@Inject(method = "handleCommands", at = @At("TAIL"))
	private void cakelua$serverCommands(ClientboundCommandsPacket packet, CallbackInfo ci) {
		ClientPacketListener self = (ClientPacketListener) (Object) this;
		java.util.Set<String> names = new java.util.HashSet<>();
		packet.getRoot(CommandBuildContext.simple(self.registryAccess(), self.enabledFeatures())).getChildren().forEach(n -> names.add(n.getName()));
		CakeLuaCommand.serverCommands(names);
	}
}
