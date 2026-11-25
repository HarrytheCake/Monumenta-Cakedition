package io.github.harrythecake.cakemonu.fabric.mixin;

import io.github.harrythecake.cakemonu.fabric.ClientAdvancementsReader;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the server sent advancements or progress: the quest statuses are worked out again (on the next tick). */
@Mixin(ClientAdvancements.class)
public abstract class ClientAdvancementsMixin {
	@Inject(method = "update", at = @At("TAIL"))
	private void cakemonu$updated(ClientboundUpdateAdvancementsPacket packet, CallbackInfo ci) {
		ClientAdvancementsReader.changed();
	}
}
