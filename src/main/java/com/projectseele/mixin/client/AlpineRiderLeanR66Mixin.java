package com.projectseele.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.projectseele.client.AlpineRiderPoseR66;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Rider pictures around LivingEntityRenderer.setupRotations. Superb Warfare replaces setupRotations for its riders, so the
 * Alpine's recline goes in right after that call; the ward bed's lift goes in just before it, while the frame is still level.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class AlpineRiderLeanR66Mixin
{
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V"))
    private void projectSeele$alpineRecline(LivingEntity entity, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback)
    {
        AlpineRiderPoseR66.lean(entity, pose);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V"))
    private void projectSeele$wardLift(LivingEntity entity, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback)
    {
        com.projectseele.client.ClinicalRestView.lift(entity, pose);
    }
}
