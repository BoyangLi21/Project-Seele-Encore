package com.projectseele.mixin.client;

import com.projectseele.client.DhFarBlockR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Distant Horizons leaves out blocks without collision; {@link DhFarBlockR66} says which thin ones go with them. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.transformers.FullDataToRenderDataTransformer", remap = false)
public abstract class DhFarColumnR66Mixin
{
    @Redirect(method = "setRenderColumnView", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;isSolid()Z"))
    private static boolean projectSeele$solid(@Coerce Object block)
    {
        return !(block instanceof DhFarBlockR66 far) || far.projectSeele$solidFromAfar();
    }

    @Redirect(method = "setRenderColumnView", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;getOpacity()I"))
    private static int projectSeele$opacity(@Coerce Object block)
    {
        return block instanceof DhFarBlockR66 far ? far.projectSeele$opacityFromAfar() : 16;
    }
}
