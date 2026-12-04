package com.projectseele.mixin.client;

import com.projectseele.client.ChunkBuildBudgetR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Embeddium 0.3.31 asks this for the sections it may still hand to its build threads: for builds first, then for sorts. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder", remap = false)
public abstract class EmbeddiumBuildBudgetR66Mixin
{
    @Inject(method = "getSchedulingBudget", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void projectSeele$deeperQueue(CallbackInfoReturnable<Integer> info)
    {
        int stock = info.getReturnValue(), budget = ChunkBuildBudgetR66.budget(this, stock);
        if (budget != stock) info.setReturnValue(budget);
    }
}
