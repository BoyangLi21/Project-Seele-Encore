package com.projectseele.mixin.client;

import net.minecraft.client.Timer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The frame's partial tick from the nanosecond clock instead of whole
 * milliseconds. At sixty frames a second the millisecond clock alternates 16
 * and 17 ms frames, so every interpolated position moved about 6% too far or
 * too short every third frame; a giant crossing 20 to 110 blocks a second
 * with the camera behind it made the near ground shimmer by up to a tenth of
 * a block.
 */
@Mixin(Timer.class)
public abstract class TimerPrecisionMixin
{
    @Shadow public float partialTick;
    @Shadow public float tickDelta;
    @Shadow private long lastMs;
    @Shadow @Final private float msPerTick;
    @Unique private long projectseele$lastNanos = Long.MIN_VALUE;
    @Unique private long projectseele$cinemaRemainder = -1;

    @Inject(method = "advanceTime", at = @At("HEAD"), cancellable = true)
    private void projectseele$advancePrecisely(long millis, CallbackInfoReturnable<Integer> callback)
    {
        // Util's clock: the system clock, or the frame-stepped clock of a lockstep capture (CinemaClock).
        long now = net.minecraft.Util.getNanos();
        long last = this.projectseele$lastNanos;
        this.projectseele$lastNanos = now;
        // The first frame, and any frame after a clock reset, keeps vanilla's step.
        if (last == Long.MIN_VALUE || now < last || millis - this.lastMs > 1000L)
        {
            this.projectseele$cinemaRemainder = -1;
            return;
        }
        if (com.projectseele.cinema.CinemaClock.ACTIVE)
        {
            // A capture counts the partial tick in whole nanoseconds: a float sum of thirds can come to 0.99999994
            // and hold a tick back one frame, a visible hitch in a film.
            long remainder = this.projectseele$cinemaRemainder;
            // First use, or the game set the partial tick itself (a pause): start from its value.
            if (remainder < 0 || Math.abs(remainder / 5.0E7F - this.partialTick) > 1.0E-4F) remainder = (long) (this.partialTick * 50_000_000L);
            remainder += now - last;
            int ticks = (int) (remainder / 50_000_000L);
            remainder -= ticks * 50_000_000L;
            this.projectseele$cinemaRemainder = remainder;
            this.tickDelta = (now - last) / 5.0E7F;
            this.lastMs = millis;
            this.partialTick = remainder / 5.0E7F;
            callback.setReturnValue(ticks);
            return;
        }
        this.tickDelta = (float)((now - last) / 1.0E6D / this.msPerTick);
        this.lastMs = millis;
        this.partialTick += this.tickDelta;
        int ticks = (int)this.partialTick;
        this.partialTick -= (float)ticks;
        callback.setReturnValue(ticks);
    }
}
