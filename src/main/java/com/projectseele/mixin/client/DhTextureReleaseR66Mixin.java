package com.projectseele.mixin.client;

import com.projectseele.client.DhTextureReleaseR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** R66: DH 2.3.4 leaves its old depth and colour textures allocated at every change of frame size (DhTextureReleaseR66). */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.renderer.LodRenderer", remap = false)
public abstract class DhTextureReleaseR66Mixin
{
    @Inject(method = "createColorAndDepthTextures", require = 0, at = @At("HEAD"))
    private void seele$freeOldTextures(CallbackInfo callback)
    {
        DhTextureReleaseR66.release(this);
    }
}
