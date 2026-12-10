package com.projectseele.mixin;

import com.projectseele.cinema.CinemaClock;
import com.projectseele.cinema.CinemaServerSync;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lockstep capture only (SeeleCompatibilityPlugin applies it with -Dprojectseele.cinema): the integrated server's half
 * of CinemaClock. While the clock is locked a tick is due exactly when the locked time reaches it; vanilla would let
 * pending chunk work push the next tick up to 50 ms past its time, which lands it a frame late now and then.
 */
@Mixin(MinecraftServer.class)
public abstract class CinemaServerLockstepMixin
{
    @Shadow private long nextTickTime;

    @Inject(method = "haveTime", at = @At("HEAD"), cancellable = true)
    private void seele$lockedTickTime(CallbackInfoReturnable<Boolean> callback)
    {
        if (CinemaClock.locked()) callback.setReturnValue(Util.getMillis() < this.nextTickTime);
    }

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void seele$cinemaWork(BooleanSupplier hasTimeLeft, CallbackInfo callback)
    {
        CinemaServerSync.beforeTick((MinecraftServer) (Object) this, this.nextTickTime - 50L);
    }

    @Inject(method = "runServer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;waitUntilNextTick()V"))
    private void seele$cinemaFence(CallbackInfo callback)
    {
        CinemaServerSync.afterTick((MinecraftServer) (Object) this, this.nextTickTime);
    }
}
