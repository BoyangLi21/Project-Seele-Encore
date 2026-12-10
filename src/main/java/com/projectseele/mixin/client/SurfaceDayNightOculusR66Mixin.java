package com.projectseele.mixin.client;

import com.projectseele.client.SurfaceDayNightClientR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * R66, the surface's day and night under a shader pack. Oculus 1.8.0 takes the sun's angle from the level (which
 * already follows the surface's clock), but hands the pack a dimension's fixed time as its worldTime: here that is
 * the real clock on the surface instead, faded like the sun (SurfaceDayNightClientR66.shaderDayTime). The cavern
 * and the Yashima night keep what Oculus gave them.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.WorldTimeUniforms", remap = false)
public abstract class SurfaceDayNightOculusR66Mixin
{
    @Inject(method = "getWorldDayTime()I", at = @At("RETURN"), cancellable = true, require = 0)
    private static void seele$surfaceClock(CallbackInfoReturnable<Integer> result)
    {
        int original = result.getReturnValueI(), time = SurfaceDayNightClientR66.shaderDayTime(original);
        if (time != original) result.setReturnValue(time);
    }
}
