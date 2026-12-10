package com.projectseele.mixin.client;

import com.projectseele.entity.ClinicalRestEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class ClinicalRestCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Unique private ClinicalRestEntity projectseele$rest;
    @Unique private float projectseele$entryYaw, projectseele$entryPitch;
    /** Test rig only: "yaw,pitch" to look with on lying down, for a side view of the patient in third person. */
    @Unique private static final String projectseele$RIG_LOOK = System.getProperty("projectseele.wardRigLook");

    @Inject(method = "setup", at = @At("TAIL"))
    private void projectseele$pillowView(BlockGetter level, Entity subject, boolean detached, boolean mirrored,
            float partialTick, CallbackInfo callback) {
        if (!(subject instanceof LocalPlayer patient)) return;
        if (!(patient.getVehicle() instanceof ClinicalRestEntity bed)) {
            if (projectseele$rest != null) {
                projectseele$rest = null;
                patient.setYRot(projectseele$entryYaw);
                patient.setXRot(projectseele$entryPitch);
            }
            return;
        }
        if (projectseele$rest != bed) {
            projectseele$rest = bed;
            projectseele$entryYaw = patient.getYRot();
            projectseele$entryPitch = patient.getXRot();
            patient.setYRot(bed.headward().getOpposite().toYRot());
            patient.setXRot(-67.5F);
            if (projectseele$RIG_LOOK != null) {
                String[] look = projectseele$RIG_LOOK.split(",");
                patient.setYRot(Float.parseFloat(look[0]));
                patient.setXRot(Float.parseFloat(look[1]));
            }
            patient.yRotO = patient.getYRot();
            patient.xRotO = patient.getXRot();
        }
        if (!detached) {
            setPosition(bed.getX(), bed.getY() + 0.245, bed.getZ());
            setRotation(patient.getViewYRot(partialTick), patient.getViewXRot(partialTick));
        }
    }
}
