package com.projectseele.mixin.client;

import com.projectseele.client.BroadcastShadowSkipR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** R66 switch broadcastShadows: the command room's broadcast frames may leave out the shader pack's shadow pass. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public abstract class OculusBroadcastShadowR66Mixin
{
    @Inject(method = "renderShadows", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void seele$skipInBroadcast(CallbackInfo ci)
    {
        if (BroadcastShadowSkipR66.skip(this)) ci.cancel();
    }
}
