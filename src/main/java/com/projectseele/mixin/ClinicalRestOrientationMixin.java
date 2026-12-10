package com.projectseele.mixin;

import com.projectseele.entity.ClinicalRestEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class ClinicalRestOrientationMixin {
    @Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
    private void projectseele$alignPatientWithPillow(CallbackInfoReturnable<Direction> callback) {
        if (((LivingEntity) (Object) this).getVehicle() instanceof ClinicalRestEntity bed)
            callback.setReturnValue(bed.headward());
    }
}
