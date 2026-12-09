package io.github.harrythecake.cakeprobe.mixin;

import io.github.harrythecake.cakeprobe.Recorder;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Recording hooks (design Q6, Q20): only when item data arrives, never per frame. Each handler first hands itself to
 * the client thread by throwing on the network thread, so RETURN runs only on the client thread, after vanilla has
 * applied the packet.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handleContainerContent", at = @At("RETURN"))
	private void cakeprobe$content(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
		Recorder.onContainerContent(packet.getContainerId(), packet.getItems());
	}

	@Inject(method = "handleContainerSetSlot", at = @At("RETURN"))
	private void cakeprobe$slot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
		Recorder.onContainerSlot(packet.getContainerId(), packet.getSlot(), packet.getItem());
	}

	@Inject(method = "handleSetEntityData", at = @At("RETURN"))
	private void cakeprobe$entityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
		Recorder.onEntityData(packet.id(), packet.packedItems());
	}

	@Inject(method = "handleSetEquipment", at = @At("RETURN"))
	private void cakeprobe$equipment(ClientboundSetEquipmentPacket packet, CallbackInfo ci) {
		Recorder.onEquipment(packet.getEntity(), packet.getSlots());
	}
}
