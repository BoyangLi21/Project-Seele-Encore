package com.projectseele.mixin.client;

import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Distant Horizons 2.3.4 loads at most nine sections at a time. Closing a section that still waits in the queue takes its
 * task out without finishing its future, and the place it held is never given back: every long trip can lose a few, and at
 * nine the far view stops loading until the world is left.
 */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.LodRenderSection", remap = false)
public abstract class DhSectionCloseR66Mixin
{
    @Shadow private CompletableFuture<Void> getAndBuildRenderDataFuture;

    @Inject(method = "close", require = 0, at = @At("RETURN"))
    private void projectSeele$giveBackLoadingPlace(CallbackInfo callback)
    {
        var building = getAndBuildRenderDataFuture;
        // A task that already runs finishes it a second time, which does nothing.
        if (building != null) building.complete(null);
    }
}
