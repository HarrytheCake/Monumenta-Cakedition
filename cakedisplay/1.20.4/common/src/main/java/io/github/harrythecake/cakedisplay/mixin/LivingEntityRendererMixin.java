package io.github.harrythecake.cakedisplay.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.harrythecake.cakedisplay.HealthBars;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After a living entity is drawn (players and armor stands included), its health bar. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	@Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("TAIL"))
	private void cakedisplay$healthBar(LivingEntity entity, float yaw, float partialTicks, PoseStack pose,
			MultiBufferSource buffers, int light, CallbackInfo ci) {
		HealthBars.render(entity, pose, buffers);
	}
}
