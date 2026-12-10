package com.projectseele.mixin.client;

import com.projectseele.client.render.MtrShadowBoxR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** MTR 4.0.5 draws each car from this consumer; trains clear of the shadow map are left out of the shadow pass. */
@Pseudo
@Mixin(targets = "org.mtr.mod.render.RenderVehicles", remap = false)
public abstract class MtrShadowBoxR66Mixin
{
    // After the car's occlusion task is queued, so MTR's worker is handed the same list in both passes.
    @Inject(method = "lambda$render$15", at = @At(value = "INVOKE",
            target = "Lorg/mtr/libraries/it/unimi/dsi/fastutil/objects/ObjectArrayList;add(Ljava/lang/Object;)Z",
            shift = At.Shift.AFTER), cancellable = true, require = 0, remap = false)
    private static void projectSeele$clearOfShadowMap(@Coerce Object tasks, @Coerce Object vehicle,
            @Coerce Object eye, @Coerce Object offset, Double riding, @Coerce Object ridingPose,
            @Coerce Object playerOffset, @Coerce Object player, int ridingCar, boolean firstPerson,
            @Coerce Object first, @Coerce Object second, @Coerce Object minecraft, @Coerce Object level, long millis,
            @Coerce Object gangway, int index, @Coerce Object car, CallbackInfo ci)
    {
        if (MtrShadowBoxR66.skip(vehicle, index, car)) ci.cancel();
    }
}
