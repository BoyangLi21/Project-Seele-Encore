package com.projectseele.mixin.client;

import com.mojang.blaze3d.Blaze3D;
import com.projectseele.cinema.CinemaClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lockstep capture only (applied with -Dprojectseele.cinema): GLFW's own clock, which GeckoLib animates items and block
 * entities by, reads the capture clock instead, so those animations keep the film's pace.
 */
@Mixin(Blaze3D.class)
public abstract class CinemaBlaze3DTimeMixin
{
    @Inject(method = "getTime", at = @At("HEAD"), cancellable = true)
    private static void seele$cinemaTime(CallbackInfoReturnable<Double> callback)
    {
        // From the game's start like GLFW's, so a float of it keeps its fractions.
        callback.setReturnValue((CinemaClock.nanos() - CinemaClock.ORIGIN) / 1.0E9D);
    }
}
