package com.projectseele.mixin.client;

import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.world.EvaPilotResolver;
import com.projectseele.client.cockpit.PilotMountView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Third-person camera cannot frame a 60-block war machine at the vanilla
 * 4-block orbit. Scale the requested zoom distance while piloting; the
 * method's own raycast still clamps it against walls.
 */
@Mixin(Camera.class)
public abstract class CameraMixin
{
    @Shadow
    protected abstract void setPosition(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw,float pitch);
    @Shadow private double getMaxZoom(double desired){throw new AssertionError();}
    @org.spongepowered.asm.mixin.Unique private int projectseele$carrierCameraId=-1;
    @org.spongepowered.asm.mixin.Unique private double projectseele$carrierZoom;
    @org.spongepowered.asm.mixin.Unique private double projectseele$carrierPivotHeight;
    @org.spongepowered.asm.mixin.Unique private long projectseele$carrierFrame;
    @org.spongepowered.asm.mixin.Unique private boolean projectseele$loosePlugCamera;
    @org.spongepowered.asm.mixin.Unique private Vec3 projectseele$plugOrbitOffset=Vec3.ZERO;
    @org.spongepowered.asm.mixin.Unique private int projectseele$diagTickR64=-1;

    @org.spongepowered.asm.mixin.Unique
    private static boolean projectseele$outsideCapsule(EntryPlugCarrierEntity plug,float partial,Vec3 point)
    {
        Vec3 p=plug.getInterpolatedCanonicalTransform(partial).inverse().transformPoint(point)
                .subtract(com.projectseele.world.EntryPlugKinematics.BODY_OBB_CENTRE_P);
        Vec3 half=com.projectseele.world.EntryPlugKinematics.BODY_OBB_HALF_EXTENTS;
        return Math.abs(p.x)>half.x+.35||Math.abs(p.y)>half.y+.35||Math.abs(p.z)>half.z+.35;
    }

    @org.spongepowered.asm.mixin.Unique
    private double projectseele$looseOrbitZoom(Vec3 pivot)
    {
        this.setPosition(pivot.x,pivot.y,pivot.z);
        return this.getMaxZoom(4);
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean projectseele$cameraPointClear(BlockGetter level,Entity subject,Vec3 point)
    {
        var volume=new net.minecraft.world.phys.AABB(point.x-.2,point.y-.2,point.z-.2,point.x+.2,point.y+.2,point.z+.2);
        for(var pos:net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(volume.minX,volume.minY,volume.minZ),
                net.minecraft.core.BlockPos.containing(volume.maxX,volume.maxY,volume.maxZ)))
            for(var box:level.getBlockState(pos).getVisualShape(level,pos,net.minecraft.world.phys.shapes.CollisionContext.of(subject)).toAabbs())
                if(box.move(pos).intersects(volume))return false;
        return true;
    }

    /** Declared before the camera overrides below so a broadcast or capture camera still wins. */
    @Inject(method = "setup", at = @At("TAIL"))
    private void projectseele$alpineDriverEye(BlockGetter level, Entity subject, boolean detached, boolean mirrored,
            float partialTick, CallbackInfo callback)
    {
        if (detached || !com.projectseele.client.AlpineRiderPoseR66.riding(subject)) return;
        Vec3 eye = ((Camera) (Object) this).getPosition();
        this.setPosition(eye.x, eye.y - com.projectseele.client.AlpineRiderPoseR66.EYE_DROP, eye.z);
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void projectseele$smoothEntryPlugCamera(BlockGetter level,
            Entity subject, boolean detached, boolean mirrored,
            float partialTick, CallbackInfo callback)
    {
        // R66: the command room's news camera stands where the server's shot puts it, untouched by any pilot view.
        var broadcast=com.projectseele.client.BattleMapClientR66.broadcastPose(partialTick);
        if(broadcast!=null)
        {
            this.setPosition(broadcast.x(),broadcast.y(),broadcast.z());
            this.setRotation(broadcast.yaw(),broadcast.pitch());
            return;
        }
        // Lockstep capture: the shot's camera, in the frame's own pass only (not a feed pass inside it).
        if(com.projectseele.cinema.CinemaClock.ACTIVE&&com.projectseele.client.EvaCommandFeedClient.captureTargetOverride()==null)
        {
            var shot=com.projectseele.client.cinema.CinemaDirector.cameraPose();
            if(shot!=null)
            {
                this.setPosition(shot.x(),shot.y(),shot.z());
                this.setRotation(shot.yaw(),shot.pitch());
                PilotMountView.leave();
                return;
            }
        }
        var directed=com.projectseele.client.FirstBattleClient.camera((Camera)(Object)this,partialTick);
        // R66: the Sachiel UN prologue directs the camera when the first battle does not.
        if(directed==null)directed=com.projectseele.client.SachielPrologueClientR66.camera((Camera)(Object)this,partialTick);
        boolean inPlug = !detached && subject.getVehicle() instanceof EntryPlugCarrierEntity;
        if (!inPlug || directed != null) PilotMountView.leave();
        if(directed!=null)
        {
            Vec3 p=directed.position(),d=directed.target().subtract(p);this.setPosition(p.x,p.y,p.z);
            this.setRotation((float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));return;
        }
        EvaUnit01Entity controlled=EvaPilotResolver.controlTarget(subject);
        if(detached&&subject.getVehicle() instanceof EntryPlugCarrierEntity loose&&!loose.isLockedToEva())
        {
            long now=net.minecraft.Util.getNanos();double dt=Math.min(.1,Math.max(0,(now-projectseele$carrierFrame)/1e9));
            Vec3 eye=loose.getInterpolatedPilotEyePosition(partialTick);
            var frame=loose.getInterpolatedCanonicalTransform(partialTick);
            Camera camera=(Camera)(Object)this;
            Vec3 back=Vec3.directionFromRotation(camera.getXRot(),camera.getYRot()).scale(-1);
            int key=-loose.getId()-2;
            if(projectseele$carrierCameraId!=key)projectseele$plugOrbitOffset=Vec3.ZERO;
            Vec3 offset=Vec3.ZERO,pivot=eye;
            // The modelled pressure leaves project beyond their thin block
            // interlock. Keep the orbit off the visible leaf as well.
            double rawZoom=projectseele$looseOrbitZoom(pivot);
            double available=Math.max(.25,rawZoom-2.0);
            boolean primaryClear=projectseele$outsideCapsule(loose,partialTick,pivot.add(back.scale(available)))
                    &&projectseele$cameraPointClear(level,subject,pivot.add(back.scale(available)));
            // A world-only dolly can be clamped inside the capsule by a rail
            // beside the boarding hatch. Resolve actor penetration separately
            // by moving the orbit pivot above/aside the capsule in its shared
            // canonical frame. All alternate pivots retain the world rays.
            Vec3 retained=primaryClear?projectseele$plugOrbitOffset.scale(Math.exp(-4*dt)):projectseele$plugOrbitOffset;
            if(retained.lengthSqr()<.0001)retained=Vec3.ZERO;
            boolean resolved=primaryClear&&retained==Vec3.ZERO;
            if(!resolved)
            {
                Vec3[] offsets={retained,new Vec3(0,.75,0),new Vec3(0,1.5,0),new Vec3(0,2.25,0),
                        new Vec3(0,3,0),new Vec3(0,4,0),new Vec3(2,1.5,0),new Vec3(-2,1.5,0),
                        new Vec3(4,2.25,0),new Vec3(-4,2.25,0)};
                for(Vec3 candidate:offsets)
                {
                    if(candidate==Vec3.ZERO)continue;
                    Vec3 trial=eye.add(frame.transformVector(candidate));
                    double clipped=projectseele$looseOrbitZoom(trial),distance=Math.max(.25,clipped-2);
                    if(!projectseele$outsideCapsule(loose,partialTick,trial.add(back.scale(distance)))
                            ||!projectseele$cameraPointClear(level,subject,trial.add(back.scale(distance))))continue;
                    offset=candidate;pivot=trial;rawZoom=clipped;available=distance;resolved=true;break;
                }
            }
            projectseele$plugOrbitOffset=offset;
            if(projectseele$carrierCameraId!=key)projectseele$carrierZoom=available;
            else projectseele$carrierZoom=Math.min(available,projectseele$carrierZoom+net.minecraft.util.Mth.clamp(available-projectseele$carrierZoom,-16*dt,12*dt));
            // Collision correction is immediate; easing may only operate
            // between positions that remain outside the pressure shell.
            if(resolved&&(!projectseele$outsideCapsule(loose,partialTick,pivot.add(back.scale(projectseele$carrierZoom)))
                    ||!projectseele$cameraPointClear(level,subject,pivot.add(back.scale(projectseele$carrierZoom)))))
                projectseele$carrierZoom=available;
            projectseele$carrierCameraId=key;projectseele$carrierFrame=now;projectseele$loosePlugCamera=true;
            Vec3 p=pivot.add(back.scale(projectseele$carrierZoom));
            this.setPosition(p.x,p.y,p.z);
            if(offset.lengthSqr()>.0001)
            {
                Vec3 aim=eye.subtract(p);
                this.setRotation((float)Math.toDegrees(Math.atan2(-aim.x,aim.z)),(float)-Math.toDegrees(Math.atan2(aim.y,aim.horizontalDistance())));
            }
            return;
        }
        boolean lockedCapsule=!(subject.getVehicle() instanceof EntryPlugCarrierEntity capsule)||capsule.isLockedToEva();
        if (detached && controlled != null && lockedCapsule)
        {
            // Both collision rays and orbit originate at the analytic optical
            // frame. Translating an already-clipped rider camera still shook
            // when the rider and EVA crossed a packet boundary separately.
            long now=net.minecraft.Util.getNanos();
            double dt=Math.min(.1,Math.max(0,(now-projectseele$carrierFrame)/1e9));
            boolean mechanical=com.projectseele.entity.EvaMechanicalFrameR52.active(controlled);
            Vec3 base=mechanical?com.projectseele.entity.EvaMechanicalFrameR52.frame(controlled,partialTick).translation()
                    :controlled.hasActiveCarrierMotion()?controlled.carrierRenderPosition(partialTick)
                    :controlled.getPosition(partialTick).add(0,com.projectseele.client.EvaStepSmoothingR57.offset(controlled,partialTick),0);
            if(!mechanical&&!controlled.hasActiveCarrierMotion()&&!com.projectseele.entity.EvaAirTransportR31.active(controlled)
                    &&com.projectseele.client.EvaChaseCameraR64.owns(controlled))
            {
                // R64 (M3): a Unit of the planted model, on its own feet, has the chase camera of that model.
                Camera chase=(Camera)(Object)this;
                double wanted=4*(net.minecraft.client.Minecraft.getInstance().options.getCameraType().isMirrored()?22.0D:11.6D);
                Vec3 place=com.projectseele.client.EvaChaseCameraR64.place(controlled,subject,partialTick,chase.getXRot(),chase.getYRot(),wanted);
                this.setPosition(place.x,place.y,place.z);
                projectseele$carrierZoom=com.projectseele.client.EvaChaseCameraR64.zoom();
                projectseele$carrierCameraId=controlled.getId();projectseele$carrierFrame=now;projectseele$loosePlugCamera=false;
                if(com.projectseele.client.EvaStepSmoothingR57.CAMERA_DIAG_R64&&controlled.tickCount!=projectseele$diagTickR64)
                {
                    projectseele$diagTickR64=controlled.tickCount;
                    Vec3 turns=place.add(Vec3.directionFromRotation(chase.getXRot(),chase.getYRot()).scale(projectseele$carrierZoom));
                    com.projectseele.ProjectSeele.LOGGER.info("R64CAM tick {} zoom {} free {} step {} pivot clear {} camera clear {} pivot y {} entity y {} in unit {} lift {}",controlled.tickCount,
                            String.format(java.util.Locale.ROOT,"%.1f",projectseele$carrierZoom),String.format(java.util.Locale.ROOT,"%.1f",com.projectseele.client.EvaChaseCameraR64.open()),
                            String.format(java.util.Locale.ROOT,"%.2f",com.projectseele.client.EvaChaseCameraR64.lag(controlled,partialTick)),
                            projectseele$cameraPointClear(controlled.level(),subject,turns),projectseele$cameraPointClear(controlled.level(),subject,place),
                            String.format(java.util.Locale.ROOT,"%.1f",turns.y),String.format(java.util.Locale.ROOT,"%.1f",controlled.getPosition(partialTick).y),
                            com.projectseele.client.EvaChaseCameraR64.inUnit(controlled,partialTick,place),
                            String.format(java.util.Locale.ROOT,"%.1f",com.projectseele.client.EvaChaseCameraR64.lift()));
                }
                return;
            }
            // A 60-metre EVA needs a chest-height orbit even when the silo
            // wall contracts its zoom. Never inherit the low rider seat or
            // ease back toward the old 30-metre waist pivot.
            projectseele$carrierPivotHeight=48;
            Vec3 pivot=mechanical?com.projectseele.entity.EvaMechanicalFrameR52.frame(controlled,partialTick).transformPoint(new Vec3(0,40,0))
                    :com.projectseele.entity.EvaAirTransportR31.active(controlled)
                    ?com.projectseele.entity.EvaAirTransportR31.point(controlled,new Vec3(0,40,0),partialTick):base.add(0,projectseele$carrierPivotHeight,0);
            this.setPosition(pivot.x,pivot.y,pivot.z);
            double available=Math.max(.25,this.getMaxZoom(4)-2.0);
            double anticipated=available;
            if(!mechanical&&controlled.hasActiveCarrierMotion()&&!com.projectseele.entity.EvaAirTransportR31.active(controlled))
            {
                // Read the already synchronized mechanical path ahead. A
                // descending camera contracts before reaching the surface
                // slab instead of jumping thirty metres on its first hit.
                for(float ahead:new float[]{8,20,36})
                {
                    Vec3 future=controlled.sampleCarrierMotion(partialTick-1+ahead).add(0,projectseele$carrierPivotHeight,0);
                    this.setPosition(future.x,future.y,future.z);anticipated=Math.min(anticipated,Math.max(.25,this.getMaxZoom(4)-2.0));
                }
                this.setPosition(pivot.x,pivot.y,pivot.z);
            }
            if(projectseele$carrierCameraId!=controlled.getId()&&!projectseele$loosePlugCamera)projectseele$carrierZoom=available;
            else
            {
                double difference=anticipated-projectseele$carrierZoom;
                projectseele$carrierZoom+=net.minecraft.util.Mth.clamp(difference,-24*dt,12*dt);
                projectseele$carrierZoom=Math.min(projectseele$carrierZoom,available);
            }
            projectseele$carrierCameraId=controlled.getId();projectseele$carrierFrame=now;projectseele$loosePlugCamera=false;
            Camera camera=(Camera)(Object)this;
            Vec3 position=pivot.add(Vec3.directionFromRotation(camera.getXRot(),camera.getYRot()).scale(-projectseele$carrierZoom));
            this.setPosition(position.x, position.y, position.z);
            if(com.projectseele.client.EvaStepSmoothingR57.CAMERA_DIAG_R64&&controlled.tickCount!=projectseele$diagTickR64)
            {
                // Review only: where the camera is against its unit and the ground, once a tick.
                projectseele$diagTickR64=controlled.tickCount;
                com.projectseele.ProjectSeele.LOGGER.info("R64CAM tick {} zoom {} free {} step {} pivot clear {} camera clear {} pivot y {} entity y {} in unit {} lift 0.0",controlled.tickCount,
                        String.format(java.util.Locale.ROOT,"%.1f",projectseele$carrierZoom),String.format(java.util.Locale.ROOT,"%.1f",available),
                        String.format(java.util.Locale.ROOT,"%.2f",com.projectseele.client.EvaStepSmoothingR57.offset(controlled,partialTick)),
                        projectseele$cameraPointClear(controlled.level(),subject,pivot),projectseele$cameraPointClear(controlled.level(),subject,position),
                        String.format(java.util.Locale.ROOT,"%.1f",pivot.y),String.format(java.util.Locale.ROOT,"%.1f",controlled.getPosition(partialTick).y),
                        com.projectseele.client.EvaChaseCameraR64.inUnit(controlled,partialTick,position));
            }
            return;
        }
        projectseele$carrierCameraId=-1;projectseele$loosePlugCamera=false;projectseele$plugOrbitOffset=Vec3.ZERO;
        boolean capsuleView = inPlug && subject.getVehicle() instanceof EntryPlugCarrierEntity physical
                && (!physical.isLockedToEva() || controlled == null || !controlled.isPoweredOn() || controlled.isActivationCinematicActive());
        if (!capsuleView) PilotMountView.leave();
        if(!detached&&!capsuleView&&controlled!=null&&com.projectseele.entity.EvaAirTransportR31.active(controlled))
        {
            Vec3 optical=controlled.getPilotCameraSeatPosition(subject,partialTick).add(0,subject.getEyeHeight(),0);
            // The facility's route holds the unit in this branch until the tick it is let go, and the eye
            // of the held pose stands 2.9 blocks above the eye of the stance: the release has to know it.
            optical=com.projectseele.client.render.EvaRackReleaseR63.seat(controlled,partialTick,optical);
            optical=com.projectseele.client.PilotOpticsContinuity.apply(controlled,partialTick,optical);
            Camera camera=(Camera)(Object)this;
            float bodyYaw=com.projectseele.entity.EvaAirTransportR31.frameYaw(controlled,partialTick);
            float localYaw=PilotMountView.yaw(camera.getYRot(),bodyYaw)-bodyYaw+180;
            Vec3 local=Vec3.directionFromRotation(PilotMountView.pitch(camera.getXRot()),localYaw);
            var body=com.projectseele.entity.EvaBodyPose.sample(controlled,partialTick);
            var frame=com.projectseele.entity.EvaRifleKinematics.world(controlled,partialTick).mul(body.matrix("head"));
            Vec3 direction=new Vec3(frame.transformDirection(local.toVector3f()).normalize());
            float yaw=direction.horizontalDistanceSqr()<1e-6?camera.getYRot():(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
            this.setPosition(optical.x,optical.y,optical.z);
            this.setRotation(yaw,(float)-Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance())));return;
        }
        if(!detached&&!capsuleView&&controlled!=null&&controlled.isPoweredOn()&&!controlled.isActivationCinematicActive())
        {
            Vec3 optical=controlled.getPilotCameraSeatPosition(subject,partialTick).add(0,subject.getEyeHeight()+com.projectseele.client.EvaStepSmoothingR57.offset(controlled,partialTick),0);
            optical=com.projectseele.client.render.EvaRackReleaseR63.seat(controlled,partialTick,optical);
            optical=com.projectseele.client.PilotOpticsContinuity.apply(controlled,partialTick,optical);
            // R64: the pilot sits in the plug, not in the head; the eye takes a share of the head's bob and sway.
            optical=com.projectseele.client.cockpit.PilotViewSteadyR64.apply(controlled,partialTick,optical);
            if (PilotMountView.fixed(controlled)) {
                Camera camera=(Camera)(Object)this;
                float bodyYaw=com.projectseele.entity.EvaAirTransportR31.frameYaw(controlled,partialTick);
                this.setRotation(PilotMountView.yaw(camera.getYRot(),bodyYaw),PilotMountView.pitch(camera.getXRot()));
            }
            this.setPosition(optical.x,optical.y,optical.z);return;
        }
        if (!detached && !inPlug && controlled != null && PilotMountView.fixed(controlled)) {
            Camera camera = (Camera)(Object)this;
            float bodyYaw = com.projectseele.entity.EvaAirTransportR31.frameYaw(controlled,partialTick);
            this.setRotation(PilotMountView.yaw(camera.getYRot(),bodyYaw),PilotMountView.pitch(camera.getXRot()));
        }
        if(controlled==null)com.projectseele.client.PilotOpticsContinuity.clear();
        if (detached
                || !(subject.getVehicle() instanceof EntryPlugCarrierEntity plug))
        {
            return;
        }
        Vec3 eye = plug.getInterpolatedPilotEyePosition(partialTick);
        EvaUnit01Entity eva = plug.getLinkedEva();
        float opticalBlend = 0;
        if (plug.isLockedToEva() && eva != null
                && eva.isActivationCinematicActive())
        {
            // R64: the seat is drawn down the plug as it locks; the glide starts from there.
            eye = eye.add(com.projectseele.client.cockpit.PilotCockpitR64.seatSlide(plug, eva, partialTick));
            // Continue from the physical capsule eye into the EVA optical
            // socket during the final 30% of synchronization.  Both endpoints
            // are world-space positions, so no camera frame can escape the
            // cabin or jump to the exterior at the nested-ride transition.
            float raw = (eva.getActivationProgress(partialTick) - 0.70F)
                    / 0.30F;
            float t = Math.max(0.0F, Math.min(1.0F, raw));
            float blend = t * t * (3.0F - 2.0F * t);
            Vec3 evaEye = eva.getPilotCameraSeatPosition(subject,partialTick)
                    .add(0.0D, subject.getEyeHeight(), 0.0D);
            eye = eye.lerp(evaEye, blend);
            opticalBlend = blend;
        }
        if (plug.hasCanonicalPose()) {
            float bodyYaw = eva == null ? subject.getYRot() : com.projectseele.entity.EvaAirTransportR31.frameYaw(eva,partialTick);
            var view = PilotMountView.plug(plug,subject,partialTick,opticalBlend,bodyYaw);
            this.setRotation(view.yaw(),view.pitch());
        }
        this.setPosition(eye.x, eye.y, eye.z);
    }

    @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true)
    private double projectseele$extendPlugZoom(double desired)
    {
        Entity subject = ((Camera) (Object) this).getEntity();
        if (subject != null
                && subject.getVehicle() instanceof EntryPlugCarrierEntity plug
                && !plug.isLockedToEva())
        {
            // F5 during black standby/insertion must frame the suspended
            // capsule and crane instead of remaining at vanilla arm's length.
            return desired * 8.0D;
        }
        EvaUnit01Entity eva = subject == null
                ? null : EvaPilotResolver.controlTarget(subject);
        if (eva != null)
        {
            if (eva.isPilotProne())
            {
                return desired * 24.0D;
            }
            // The forward-facing orbit sits in front of the cannon muzzle and
            // needs much more clearance. Keep the normal rear chase camera
            // close enough that the Unit still fills the frame.
            return desired * (Minecraft.getInstance().options.getCameraType().isMirrored()
                    ? 22.0D : 11.6D);
        }
        return desired;
    }
}
