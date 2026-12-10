package com.projectseele.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.projectseele.client.render.ContraptionShaderTerrainR66;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Under a shader pack Flywheel has no backend, so Create draws a contraption's blocks itself through the entity
 * buffers, which Oculus shades as one moving block. Where {@link ContraptionShaderTerrainR66} has the contraption's
 * blocks ready as terrain, Create is told the structure is drawn elsewhere; its block entities and actors still draw.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer", remap = false)
public abstract class CreateContraptionShaderTerrainR66Mixin
{
    @Inject(method = "render(Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), require = 0)
    private void projectSeele$capturePose(@Coerce Entity entity, float yaw, float partialTicks, PoseStack pose,
                                          MultiBufferSource buffers, int light, CallbackInfo ci)
    {
        ContraptionShaderTerrainR66.capture(entity, pose);
    }

    @Redirect(method = "render(Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Ldev/engine_room/flywheel/api/visualization/VisualizationManager;supportsVisualization(Lnet/minecraft/world/level/LevelAccessor;)Z"),
            require = 0)
    private boolean projectSeele$structureDrawnAsTerrain(LevelAccessor level)
    {
        return ContraptionShaderTerrainR66.structureDrawnElsewhere(level);
    }
}
