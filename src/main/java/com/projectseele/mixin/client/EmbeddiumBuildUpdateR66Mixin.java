package com.projectseele.mixin.client;

import com.projectseele.client.ChunkBuildBudgetR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Embeddium 0.3.31 hands out a frame's builds and sorts here; EmbeddiumBuildBudgetR66Mixin deepens the first budget it asks for. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
public abstract class EmbeddiumBuildUpdateR66Mixin
{
    @Inject(method = "updateChunks", at = @At("HEAD"), require = 0, remap = false)
    private void projectSeele$buildsFirst(boolean immediately, CallbackInfo info)
    {
        ChunkBuildBudgetR66.update();
    }
}
