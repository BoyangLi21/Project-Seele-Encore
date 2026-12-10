package com.projectseele.mixin.client;

import com.projectseele.client.SurfaceDayNightClientR66;
import com.projectseele.client.TvYashimaNightClientR54;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The preview dimension retains fixed noon in the cavern. On the surface the client draws the real clock (R66,
 * SurfaceDayNightClientR66, which also holds the Yashima night's midnight); with that switched off, only the
 * surface mission view is night, as before. The server's calls (another thread) always get the fixed noon.
 */
@Mixin(DimensionType.class)
public abstract class GeoFrontMissionSunR54Mixin
{
    @Inject(method="timeOfDay", at=@At("HEAD"), cancellable=true)
    private void seele$missionSun(long daytime, CallbackInfoReturnable<Float> result)
    {
        DimensionType type = (DimensionType)(Object)this;
        if (SurfaceDayNightClientR66.handles(type))
        {
            float angle = SurfaceDayNightClientR66.timeOfDay(daytime);
            if (!Float.isNaN(angle)) result.setReturnValue(angle);
            return;
        }
        if (TvYashimaNightClientR54.surfaceNight(type)) result.setReturnValue(.5F);
    }
}
