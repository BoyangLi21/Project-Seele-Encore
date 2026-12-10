package com.projectseele.client.render;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaUnit01Entity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import software.bernie.geckolib.cache.object.BakedGeoModel;

/**
 * Phase-B single commit point for every post-Gecko EVA bone write.
 *
 * <p>Gecko's base/arms/strike controller stack remains one explicitly named
 * upstream composite. MotionEngine preview/live owners and the two
 * renderer-era aim adapters are applied only here, in contract order.</p>
 */
public final class EvaPoseGraph
{
    private static final ResourceLocation RIG = new ResourceLocation(
            ProjectSeele.MODID, "eva/eva_rig_schema.json");
    private static final ResourceLocation AUTHORITY = new ResourceLocation(
            ProjectSeele.MODID, "eva/eva_pose_authority_contract.json");
    private static final ResourceLocation ACTIONS = new ResourceLocation(
            ProjectSeele.MODID, "eva/eva_approved_actions.json");
    private static volatile Contract contract = Contract.empty();
    private static final Map<Integer, Snapshot> LAST_COMMITS = new HashMap<>();
    private static long commitSerial;
    private static boolean firstCommitLogged;

    private EvaPoseGraph() {}

    public static void reload(ResourceManager resources)
    {
        EvaPoseTransition.clear();
        LAST_COMMITS.clear();
        commitSerial = 0L;
        firstCommitLogged = false;
        try
        {
            String rigText = read(resources, RIG);
            String authorityText = read(resources, AUTHORITY);
            String actionsText = read(resources, ACTIONS);
            JsonObject rig = JsonParser.parseString(rigText).getAsJsonObject();
            JsonObject authority = JsonParser.parseString(
                    authorityText).getAsJsonObject();
            JsonObject actions = JsonParser.parseString(
                    actionsText).getAsJsonObject();
            if (rig.get("schema").getAsInt() != 1
                    || authority.get("schema").getAsInt() != 1
                    || actions.get("schema").getAsInt() != 1)
            {
                throw new IllegalArgumentException(
                        "unsupported EVA pose-authority contract schema");
            }
            String rigVersion = rig.get("rigVersion").getAsString();
            String poseGraphVersion = authority.get(
                    "poseGraphVersion").getAsString();
            if (!rigVersion.equals(authority.get("rigVersion").getAsString())
                    || !rigVersion.equals(actions.get(
                    "rigVersion").getAsString())
                    || !poseGraphVersion.equals(actions.get(
                    "poseGraphVersion").getAsString())
                    || !"ENFORCE_POST_GECKO_SINGLE_COMMIT".equals(
                    authority.get("mode").getAsString()))
            {
                throw new IllegalArgumentException(
                        "EVA Phase-B contract versions disagree");
            }

            List<String> boneOrder = new ArrayList<>();
            Map<String, String> defaultOwners = new LinkedHashMap<>();
            for (JsonElement element : rig.getAsJsonArray("bones"))
            {
                JsonObject bone = element.getAsJsonObject();
                String name = bone.get("name").getAsString();
                if (defaultOwners.put(name,
                        bone.get("defaultOwner").getAsString()) != null)
                {
                    throw new IllegalArgumentException(
                            "duplicate canonical EVA bone " + name);
                }
                boneOrder.add(name);
            }
            if (boneOrder.size() != rig.get("boneCount").getAsInt())
            {
                throw new IllegalArgumentException(
                        "canonical EVA bone count mismatch");
            }

            Map<String, Set<String>> masks = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : authority
                    .getAsJsonObject("boneMasks").entrySet())
            {
                masks.put(entry.getKey(), stringSet(
                        entry.getValue().getAsJsonArray()));
            }
            List<String> priority = stringList(authority.getAsJsonArray(
                    "ownerPriority"));
            Map<String, String> actionStatuses = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : actions
                    .getAsJsonObject("actions").entrySet())
            {
                actionStatuses.put(entry.getKey(), entry.getValue()
                        .getAsJsonObject().get("status").getAsString());
            }
            String mode = authority.get("mode").getAsString();
            contract = new Contract(true, rigVersion, poseGraphVersion, mode,
                    sha256(rigText), sha256(authorityText),
                    sha256(actionsText), List.copyOf(boneOrder),
                    Map.copyOf(defaultOwners), immutableMasks(masks),
                    List.copyOf(priority), Map.copyOf(actionStatuses));
            ProjectSeele.LOGGER.info(
                    "EVA PoseGraph authority loaded: rig={} graph={} mode={} bones={} actionLocks={}",
                    rigVersion, poseGraphVersion, mode, boneOrder.size(),
                    actionStatuses.size());
        }
        catch (Exception exception)
        {
            contract = Contract.empty();
            ProjectSeele.LOGGER.error(
                    "EVA PoseGraph authority contracts rejected", exception);
        }
    }

    public static boolean ready()
    {
        return contract.ready();
    }

    public static Contract contract()
    {
        return contract;
    }

    /** Development (-Dprojectseele.poseDiag=true): the stages that turned the traced bones in the last commit. */
    public static String traceWriters(EvaUnit01Entity entity)
    {
        return EvaPoseContinuity.writers(entity);
    }

    public static Snapshot observe(EvaUnit01Entity entity, float partialTick)
    {
        return snapshot(entity, partialTick,
                EvaMotionEngineV2.BoneWrites.empty(),
                EvaMotionEngineV2.BoneWrites.empty(), EvaMotionEngineV2.BoneWrites.empty(), false);
    }

    /** Applies every post-Gecko writer once and records the exact final owner. */
    public static Snapshot commit(EvaUnit01Entity entity,
                                  BakedGeoModel model, float partialTick)
    {
        return commit(entity,model,partialTick,null);
    }
    public static Snapshot commit(EvaUnit01Entity entity,BakedGeoModel model,float partialTick,org.joml.Matrix4f modelToWorld)
    {
        EvaPoseTransition.beginFrameR45(entity);
        EvaPoseContinuity.traceBegin(entity,model);
        EvaMechanicalResetR30.apply(entity);
        if (!contract.ready())
        {
            return Snapshot.empty();
        }
        EvaCervicalPivotR25.apply(entity,model,partialTick);
        EvaPoseTransition.rememberGecko(model);
        // R64 (M1): the planted model steps its feet before any clip is sampled, so the clips are on its steps.
        boolean planted=EvaPlantedGaitR64.begin(entity,partialTick);
        if(entity.isFirstBattleActive())
        {
            // The paired performance owns the complete skeleton. In the old
            // path, the late gameplay hand writer replaced its finger bases.
            var scene=FirstBattlePoseRenderer.apply(entity,model,partialTick);
            return finish(entity,model,partialTick,modelToWorld,scene,EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        }
        if(com.projectseele.physics.CombatBodyDynamics.active(entity))
        {
            var physical=PhysicalBodyRenderer.apply(entity,model,partialTick);
            return finish(entity,model,partialTick,modelToWorld,physical,EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        }
        if(com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(entity))
            return finish(entity,model,partialTick,modelToWorld,EvaMechanicalServicePoseR52.apply(entity,model,partialTick),EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        if(EvaLockedCagePoseR44.applies(entity))
        {
            var cage=EvaLockedCagePoseR44.apply(entity,model);
            return finish(entity,model,partialTick,modelToWorld,cage,EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        }
        if(com.projectseele.entity.EvaShutdownR30.displaysCapturedPoseR45(entity))
        {
            // A just-frozen draw/stow action can remain synchronized for one
            // more frame. Its active flag must not bypass the shutdown owner.
            var held=EvaShutdownPoseR30.apply(entity,model,partialTick);
            return finish(entity,model,partialTick,modelToWorld,held,EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        }
        if(com.projectseele.anim.EvaAnimator.owns(entity,partialTick))
        {
            // The motion pack owns the complete body; the legacy layer stack
            // is not evaluated, so its histories must not go stale.
            EvaMotionEngineV2.resetEntityR30(entity);
            var animated=EvaAnimatorGecko.apply(entity,model,partialTick);
            return finish(entity,model,partialTick,modelToWorld,animated,EvaMotionEngineV2.BoneWrites.empty(),EvaMotionEngineV2.BoneWrites.empty());
        }
        if(EvaFixedCannonBodyR55.applies(entity))
        {
            EvaMotionEngineV2.resetEntityR30(entity);
            var body=EvaFixedCannonBodyR55.apply(entity,model,partialTick);
            var hands=EvaHandPoseR28.apply(entity,model,partialTick);
            EvaPoseContinuity.trace(entity,model,"shared.hands");
            return finish(entity,model,partialTick,modelToWorld,body,EvaMotionEngineV2.BoneWrites.empty(),hands);
        }
        if(com.projectseele.entity.EvaCombatSupportR33.ready(entity)
                &&com.projectseele.entity.EvaGameplayMotionR32.sharedBody(entity,partialTick)
                &&(com.projectseele.entity.EvaGameplayMotionR32.sharedWeapon(entity)
                    ||com.projectseele.entity.EvaGameplayMotionR32.sharedJumpActive(entity,partialTick)))
        {
            // The old engine is not evaluated here; do not keep its stale crouch/stance history.
            EvaMotionEngineV2.resetEntityR30(entity);
            // This owner produces the complete body. Do not evaluate the old
            // locomotion/impact/transition/foot-placement stack and overwrite it
            // afterwards: that also leaves those controllers' histories stale.
            var body=EvaCombatPoseR31.apply(entity,model,partialTick,modelToWorld);
            EvaPoseContinuity.trace(entity,model,"combat.body");
            var hands=EvaHandPoseR28.apply(entity,model,partialTick);
            EvaPoseContinuity.trace(entity,model,"combat.hands");
            // R64 (M1): this owner walks a bare-handed Unit where its combat data is installed; the planted
            // model takes the pelvis and the legs from it here as it does from the old stack below.
            if(planted)EvaPlantedGaitR64.apply(entity,model,partialTick,modelToWorld);
            EvaPoseContinuity.trace(entity,model,"planted.gait");
            // R65: a punch's fist is thrust at its mark, over the trunk and the hips as they now are.
            EvaPunchPathR65.apply(entity,model,partialTick,modelToWorld);
            EvaPoseContinuity.trace(entity,model,"punch.path");
            var exit=EvaMotionEngineV2.BoneWrites.empty();
            return finish(entity,model,partialTick,modelToWorld,body,exit,hands);
        }
        if(entity.isNervLogisticsLocked())
        {
            // The dormant clip only keys the upper body. Explicitly release
            // residual lower-body animation when the airframe enters its rack.
            for(String name:new String[]{"root","torso_lower","leg_l","leg_r","shin_l","shin_r","foot_l","foot_r","toe_l","toe_r","aim_pitch"})
                model.getBone(name).ifPresent(b->{b.setRotX(0);b.setRotY(0);b.setRotZ(0);b.setPosX(0);b.setPosY(0);b.setPosZ(0);});
        }
        EvaMotionEngineV2.BoneWrites motionWrites = EvaMotionEngineV2.apply(
                entity, model, partialTick);
        EvaPoseContinuity.trace(entity,model,"motion.engine");
        var locomotion=EvaLocomotionRig.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"locomotion");
        if(!locomotion.rotationBones().isEmpty())motionWrites=locomotion;

        if (!motionWrites.rotationBones().contains("aim_pitch"))
        {
            model.getBone("aim_pitch").ifPresent(aimPitch ->
            {
                float pitch = entity.getWeapon()
                        == EvaUnit01Entity.WEAPON_CANNON
                        || entity.getWeapon() == EvaUnit01Entity.WEAPON_RIFLE
                        ? (float)Math.toRadians(entity.getCannonAimPitch())
                        : 0.0F;
                // Minecraft positive X looks down; the Bedrock parent uses
                // the opposite sign.
                aimPitch.setRotX(-pitch);
                aimPitch.setRotY(aimPitch.getRotY());
                aimPitch.setRotZ(aimPitch.getRotZ());
            });
        }
        if (entity.getPilotEntity() != null && !entity.isNervLogisticsLocked()
                && !motionWrites.rotationBones().contains("head"))
        {
            model.getBone("head").ifPresent(head ->
            {
                head.setRotY((float)Math.toRadians(
                        -entity.pilotHeadYawForRender(partialTick)));
                head.setRotX((float)Math.toRadians(
                        -entity.pilotHeadPitchForRender(partialTick)));
                head.setRotZ(head.getRotZ());
            });
        }
        var impact=EvaImpactPose.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"impact");
        if(!impact.rotationBones().isEmpty())
        {Set<String> r=new LinkedHashSet<>(motionWrites.rotationBones());r.addAll(impact.rotationBones());motionWrites=new EvaMotionEngineV2.BoneWrites(Set.copyOf(r),motionWrites.positionBones(),"MOTION_ENGINE_LIVE_ACTION");}
        EvaMotionEngineV2.BoneWrites transitions = EvaPoseTransition.apply(
                entity, model, partialTick);
        EvaPoseContinuity.trace(entity,model,"transition");
        var jointWrites=entity.getMotionLabPhysicsPreview()==0&&!entity.isFirstBattleActive()&&!entity.isNervLogisticsLocked()?EvaArmArticulation.apply(model):EvaMotionEngineV2.BoneWrites.empty();
        EvaPoseContinuity.trace(entity,model,"arm.articulation");
        var flight=UNFlightPoseR29.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"flight");
        var firearm=EvaRifleContactRig.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"rifle.contact");
        var terrain=planted?EvaPlantedGaitR64.apply(entity,model,partialTick,modelToWorld):EvaMotionEngineV2.BoneWrites.empty();
        // A rig the planted model cannot walk (no ankles) falls back to the old layer.
        if(!EvaPlantedGaitR64.applied(entity))terrain=EvaFootPlacement.apply(entity,model,partialTick,modelToWorld);
        else EvaPoseContinuity.trace(entity,model,"planted.gait");
        EvaPoseContinuity.trace(entity,model,"foot.placement");
        var optics=EvaUNLaserPose.apply(entity,model,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"optics");
        var dorsal=EvaDorsalPose.apply(entity,model);
        EvaPoseContinuity.trace(entity,model,"dorsal");
        var shoulders=EvaShoulderClearanceR25.apply(entity,model,modelToWorld,partialTick);
        EvaPoseContinuity.trace(entity,model,"shoulders");
        var fingers=EvaHandPoseR28.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"finger.pose");
        Set<String> jointR=new LinkedHashSet<>(jointWrites.rotationBones());jointR.addAll(firearm.rotationBones());
        jointR.addAll(flight.rotationBones());
        Set<String> jointP=new LinkedHashSet<>(jointWrites.positionBones());jointP.addAll(firearm.positionBones());
        jointP.addAll(flight.positionBones());
        jointR.addAll(terrain.rotationBones());jointP.addAll(terrain.positionBones());
        jointR.addAll(optics.rotationBones());jointR.addAll(dorsal.rotationBones());
        jointR.addAll(shoulders.rotationBones());
        jointR.addAll(fingers.rotationBones());jointP.addAll(fingers.positionBones());
        firearm=new EvaMotionEngineV2.BoneWrites(Set.copyOf(jointR),Set.copyOf(jointP),"MOTION_ENGINE_LIVE_ACTION");
        if(!firearm.rotationBones().isEmpty())
        {
            Set<String> r=new LinkedHashSet<>(motionWrites.rotationBones());r.addAll(firearm.rotationBones());
            Set<String> p=new LinkedHashSet<>(motionWrites.positionBones());p.addAll(firearm.positionBones());
            motionWrites=new EvaMotionEngineV2.BoneWrites(Set.copyOf(r),Set.copyOf(p),"MOTION_ENGINE_LIVE_ACTION");
        }
        var combat=EvaCombatPoseR31.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"combat.pose");
        if(!combat.rotationBones().isEmpty())motionWrites=combat;
        var shutdown=EvaShutdownPoseR30.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"shutdown");
        if(!shutdown.rotationBones().isEmpty())motionWrites=shutdown;
        var airTransport=EvaAirTransportPoseR31.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"air.transport");
        if(!airTransport.rotationBones().isEmpty())motionWrites=airTransport;
        if(com.projectseele.entity.EvaBayRepairR33.active(entity)
                &&com.projectseele.entity.EvaDorsalMechanism.bow(entity)<=.001F
                &&com.projectseele.entity.EvaDorsalMechanism.open(entity)<=.001F)
        {
            float phase=com.projectseele.entity.EvaBayRepairR33.progress(entity,partialTick);
            float held=com.projectseele.entity.EvaDorsalMechanism.smooth(Math.min(phase/.05F,(1-phase)/.05F));
            model.getBone("head").ifPresent(b->{b.setRotX(b.getRotX()*(1-held));b.setRotY(b.getRotY()*(1-held));b.setRotZ(b.getRotZ()*(1-held));});
            Set<String> heldBones=new LinkedHashSet<>(motionWrites.rotationBones());heldBones.add("head");
            motionWrites=new EvaMotionEngineV2.BoneWrites(Set.copyOf(heldBones),motionWrites.positionBones(),"MOTION_ENGINE_LIVE_ACTION");
        }
        return finish(entity,model,partialTick,modelToWorld,motionWrites,transitions,firearm);
    }

    /**
     * The finishing layers a body goes without while the simulation owns it (knocked down, lying, getting up).
     * The server has held that pose to the body's ranges and set it on the ground by its own hulls; the layers
     * below are made for a body standing on its feet. Held back to the hips' standing range, the thighs of a body
     * getting up came round and its feet and shins stood 11 to 21 blocks in the ground for 8 to 18 ticks.
     * -Dprojectseele.physicalFinishR63=none runs every layer on it, as before.
     */
    private static final Set<String> PHYSICAL_SKIPS_R63=Set.of(System.getProperty("projectseele.physicalFinishR63","feet,stance,turn,limits,weight,arms").split(","));
    private static boolean runsR63(boolean physical,String layer){return !physical||!PHYSICAL_SKIPS_R63.contains(layer);}

    private static Snapshot finish(EvaUnit01Entity entity,BakedGeoModel model,float partialTick,org.joml.Matrix4f modelToWorld,
                                   EvaMotionEngineV2.BoneWrites motionWrites,EvaMotionEngineV2.BoneWrites transitions,EvaMotionEngineV2.BoneWrites firearm)
    {
        boolean physical=com.projectseele.physics.CombatBodyDynamics.active(entity);
        EvaDorsalPose.applyVisibility(entity, model);
        EvaCannonContactRigR45.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"cannon.contact");
        if(!entity.isFirstBattleActive()||!com.projectseele.entity.FirstBattleClip.ownsAnatomicalHandsR52(entity.getUnitVariant()))
            EvaAnatomicalHandPoseR45.apply(entity,model,partialTick);
            EvaPoseContinuity.trace(entity,model,"anatomical.hands");
        var mouth=EvaMouthR37.apply(entity,model,partialTick);
        if(!mouth.rotationBones().isEmpty())
        {var names=new java.util.HashSet<>(motionWrites.rotationBones());names.addAll(mouth.rotationBones());var positions=new java.util.HashSet<>(motionWrites.positionBones());positions.addAll(mouth.positionBones());motionWrites=new EvaMotionEngineV2.BoneWrites(Set.copyOf(names),Set.copyOf(positions),"MOTION_ENGINE_LIVE_ACTION");}
        if(!com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(entity)&&!entity.isFirstBattleActive()&&!com.projectseele.physics.CombatBodyDynamics.active(entity)
                &&com.projectseele.entity.EvaCombatSupportR33.ready(entity)
                &&com.projectseele.entity.EvaGameplayMotionR32.sharedBody(entity,partialTick)
                &&(com.projectseele.entity.EvaGameplayMotionR32.sharedWeapon(entity)
                    ||com.projectseele.entity.EvaGameplayMotionR32.sharedJumpActive(entity,partialTick)))
            transitions=EvaPoseTransition.applySharedExitR45(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"shared.exit");
        // R64 (M1): where the planted model posed the legs and the pelvis, the layers that put a clip's feet right
        // afterwards have nothing to do, and would move what stands exactly where it should.
        boolean planted=EvaPlantedGaitR64.applied(entity);
        if(!planted&&runsR63(physical,"feet"))EvaFootPlacement.ensure(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"foot.placement.finish");
        if(!planted&&runsR63(physical,"stance"))EvaStanceFinishR56.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"stance.finish");
        if(!planted&&runsR63(physical,"turn"))EvaTurnStepR59.apply(entity,model,partialTick,modelToWorld);
        // The body is set on the ground as it will be drawn: with its joints already held to their
        // ranges and its forearms and shins seated on their elbows and knees. Both used to come
        // after. Kneeling down and lying, the hips are turned out past their 45 degrees; held back
        // to it afterwards, the thighs came round and the whole body, set down a moment before,
        // stood 0.7 to 0.9 blocks in the ground (shins, upper arms and belly) for as long as it lay.
        if(runsR63(physical,"limits")){EvaJointLimitsR57.apply(model);EvaKneeHingeR63.apply(entity,model,modelToWorld,partialTick);}
        EvaPoseContinuity.trace(entity,model,"joint.limits");
        seatHinges(model);
        if(!planted)EvaGroundContactR56.apply(entity,model,partialTick,modelToWorld);
        EvaPoseContinuity.trace(entity,model,"ground.contact");
        if(!planted&&runsR63(physical,"weight"))EvaBodyWeightR59.apply(entity,model,partialTick);
        EvaFollowThroughR56.apply(entity,model,partialTick);
        EvaPoseContinuity.trace(entity,model,"follow.through");
        if(runsR63(physical,"arms"))EvaArmClearanceR63.apply(entity,model,modelToWorld,partialTick);
        EvaPoseContinuity.trace(entity,model,"arm.clearance");
        // Follow-through leans the spine and the head: back within their ranges once more.
        if(runsR63(physical,"limits"))EvaJointLimitsR57.apply(model);
        EvaPoseContinuity.trace(entity,model,"joint.limits.after");
        String continuityOwner=motionWrites.owner();
        EvaPoseContinuity.settle(entity,model,planted?EvaPlantedGaitR64.OWNER:EvaAnimatorGecko.OWNER.equals(continuityOwner)||EvaFixedCannonBodyR55.OWNER.equals(continuityOwner)?continuityOwner:"LEGACY",String.valueOf(continuityOwner),partialTick);
        // The blend from the pose before may have moved the pelvis and turned the legs: the feet go back where they stand.
        if(planted)EvaPlantedGaitR64.finishLegs(entity,model,modelToWorld);
        // R64 (M3): and its arms keep out of walls.
        // R66: which of the layers from here on had the pose this frame (EvaPoseContinuity.settleLate).
        int late=0;
        if(planted){EvaArmWallR64.apply(entity,model,modelToWorld,partialTick);EvaPoseContinuity.trace(entity,model,"arm.wall");late|=1;}
        // Follow-through, the joint limits and the settle each turn a shin: seated again before the soles are checked.
        seatHinges(model);
        if(!planted)EvaGroundContactR56.keepSolesUp(entity,model,modelToWorld);
        EvaRackReleaseR63.apply(entity,model,modelToWorld);
        if(EvaRackReleaseR63.active(entity)){EvaGroundContactR56.keepSolesUp(entity,model,modelToWorld);late|=2;}
        EvaPoseContinuity.trace(entity,model,"rack.release");
        // Last word on the joints: every layer above may have turned a forearm or shin (lag, limits,
        // continuity residuals decayed apart from rotation); seat each back on its real elbow/knee centre.
        seatHinges(model);
        if(physical&&com.projectseele.physics.CombatBodyDynamics.phase(entity)==2)
            EvaGroundContactR56.keepRecoveryHandsUp(entity,model,modelToWorld,partialTick);
        // The hands carry the body here. Floor placement and a retained service
        // snapshot cannot replace the final wall contacts seen by the pilot.
        if(entity.isGrippingDogmaWall())
        {
            var climbing=com.projectseele.entity.EvaBodyPose.sample(entity,partialTick);
            motionWrites=EvaMechanicalServicePoseR52.write(climbing,model,"DOGMA_WALL_GRIP");
            late|=8;
        }
        // The same for the lance being drawn out of Lilith. From the tick the hand closes on it the lance is the
        // selected weapon, and the old arms controller would take the trunk, the arms and the lance bone itself.
        else if(com.projectseele.entity.EvaLanceDrawR66.active(entity))
        {
            motionWrites=EvaLanceRigR66.draw(entity,model,partialTick);
            late|=16;
        }
        // And holding it afterwards, in the old lance stance: the left hand is brought onto the shaft.
        else if(entity.getWeapon()==EvaUnit01Entity.WEAPON_LANCE&&!entity.isPilotProne()&&armsControllerActive(entity))
        {
            EvaLanceRigR66.held(entity,model,partialTick);
            late|=32;
        }
        // R66: in every other pose whose arms are the body's own, they and the weapon in hand keep out of walls,
        // and a blow stops where it meets one (EvaArmWallR64). After the lance's hold, which sets the other hand on it.
        if(!planted&&EvaArmWallR64.runs(entity)){EvaArmWallR64.apply(entity,model,modelToWorld,partialTick);EvaPoseContinuity.trace(entity,model,"arm.wall.r66");late|=1;}
        // R66: on a climb the hands are kept within what a wrist does (EvaClimbHandsR66). Last of all: the layers
        // above solve the arms again by the elbow alone, and the shaft wall's pose is written whole.
        if(com.projectseele.entity.EvaClimbHandsR66.climbing(entity))for(String side:new String[]{"l","r"})
        {
            var lower=model.getBone("forearm_"+side).orElse(null);var hand=model.getBone("hand_"+side).orElse(null);
            if(lower!=null&&hand!=null)EvaRigTransforms.limitWrist(lower,hand,EvaRigTransforms.elbow(lower,side),
                    com.projectseele.entity.EvaClimbHandsR66.TWIST_MOST,com.projectseele.entity.EvaClimbHandsR66.FOREARM_SHARE,
                    com.projectseele.entity.EvaClimbHandsR66.BEND_MOST,new org.joml.Matrix4f(),side);
        }
        if(com.projectseele.entity.EvaClimbHandsR66.climbing(entity))late|=128;
        // R66: these layers come after the blend between poses, and what one of them did to the arms was gone in
        // the frame it stopped (see settleLate). Eased, and the forearms seated on their elbows once more.
        if(EvaPoseContinuity.settleLate(entity,model,late))seatHinges(model);
        EvaGroundContactR56.witnessLowestR63(entity,model,modelToWorld);
        EvaPowerAttachmentR25.capture(entity,model,modelToWorld,partialTick);
        EvaPoseTransition.recordFinal(entity,model);
        EvaShutdownPoseR30.rememberFinalLiveR45(entity,model);
        // R66: the wrists, last of all (EvaWristsR66). After the pose is recorded for the blends and for the poses
        // held later: a pose taken from those records comes through here once more, and must not be turned twice.
        EvaPoseContinuity.trace(entity,model,"late.settle");
        EvaWristsR66.apply(entity,model,partialTick,physical,late);
        EvaPoseContinuity.trace(entity,model,"wrists.r66");
        Snapshot committed = snapshot(
                entity, partialTick, motionWrites, transitions, firearm, true);
        if (LAST_COMMITS.size() > 48)
        {
            LAST_COMMITS.clear();
        }
        LAST_COMMITS.put(entity.getId(), committed);
        if (!firstCommitLogged)
        {
            firstCommitLogged = true;
            ProjectSeele.LOGGER.info(
                    "EVA PoseGraph first enforced commit: entity={} serial={} "
                            + "motionRotationBones={} motionPositionBones={} pilotAim={}",
                    entity.getId(), committed.commitSerial(),
                    motionWrites.rotationBones().size(),
                    motionWrites.positionBones().size(),
                    entity.getPilotEntity() != null);
        }
        return committed;
    }


    private static void seatHinges(BakedGeoModel model)
    {
        for(String side:new String[]{"l","r"})
        {
            model.getBone("forearm_"+side).ifPresent(b->EvaRigTransforms.hinge(b,EvaRigTransforms.elbow(b,side)));
            model.getBone("shin_"+side).ifPresent(b->EvaRigTransforms.hinge(b,EvaRigTransforms.knee(b)));
        }
    }

    private static Snapshot snapshot(EvaUnit01Entity entity,
                                     float partialTick,
                                     EvaMotionEngineV2.BoneWrites motionWrites,
                                     EvaMotionEngineV2.BoneWrites transitions,
                                     EvaMotionEngineV2.BoneWrites firearm,
                                     boolean committed)
    {
        Contract current = contract;
        if (!current.ready())
        {
            return Snapshot.empty();
        }
        String actionToken = actionToken(entity, partialTick);
        float phase = phase(entity, partialTick);
        String motionOwner = motionWrites.owner();
        boolean weaponAimActive = !motionWrites.rotationBones()
                .contains("aim_pitch");
        boolean pilotAimActive = entity.getPilotEntity() != null
                && !motionWrites.rotationBones().contains("head");
        LinkedHashSet<String> activeLayers = new LinkedHashSet<>();
        activeLayers.add("GECKO_COMPOSITE");
        if (!motionWrites.isEmpty())
        {
            activeLayers.add(motionOwner);
        }
        if (weaponAimActive)
        {
            activeLayers.add("POSE_GRAPH_WEAPON_AIM");
        }
        if (pilotAimActive)
        {
            activeLayers.add("POSE_GRAPH_PILOT_AIM");
        }

        Map<String, String> rotationOwners = new LinkedHashMap<>();
        Map<String, String> positionOwners = new LinkedHashMap<>();
        Map<String, String> scaleOwners = new LinkedHashMap<>();
        for (String bone : current.boneOrder())
        {
            rotationOwners.put(bone, "GECKO_COMPOSITE");
            positionOwners.put(bone, "GECKO_COMPOSITE");
            scaleOwners.put(bone, "GECKO_COMPOSITE");
        }
        for (String bone : motionWrites.rotationBones())
        {
            if (rotationOwners.containsKey(bone))
            {
                rotationOwners.put(bone, motionOwner);
            }
        }
        for (String bone : motionWrites.positionBones())
        {
            if (positionOwners.containsKey(bone))
            {
                positionOwners.put(bone, motionOwner);
            }
        }
        if (weaponAimActive && rotationOwners.containsKey("aim_pitch"))
        {
            rotationOwners.put("aim_pitch", "POSE_GRAPH_WEAPON_AIM");
        }
        if (pilotAimActive
                && rotationOwners.containsKey("head"))
        {
            rotationOwners.put("head", "POSE_GRAPH_PILOT_AIM");
        }
        if (!transitions.isEmpty())
        {
            activeLayers.add(EvaPoseTransition.OWNER);
            transitions.rotationBones().forEach(bone ->
                    rotationOwners.put(bone, EvaPoseTransition.OWNER));
            transitions.positionBones().forEach(bone ->
                    positionOwners.put(bone, EvaPoseTransition.OWNER));
            transitions.rotationBones().forEach(bone ->
                    scaleOwners.put(bone, EvaPoseTransition.OWNER));
        }

        // Firearm contact is solved after transition blending, including weapon scale.
        if (!firearm.isEmpty())
        {
            for (String bone : firearm.rotationBones())
                rotationOwners.put(bone, motionOwner);
            for (String bone : firearm.positionBones())
            {
                positionOwners.put(bone, motionOwner);
                scaleOwners.put(bone, motionOwner);
            }
        }

        if(com.projectseele.entity.EvaAnatomicalHandsR45.enabled(entity)&&EvaHandSurfaceR45.applies(entity))
        {
            String owner=entity.isFirstBattleActive()&&com.projectseele.entity.FirstBattleClip.ownsAnatomicalHandsR52(entity.getUnitVariant())
                    ?motionOwner:com.projectseele.entity.EvaAnatomicalHandsR45.OWNER;
            if(!activeLayers.contains(owner))activeLayers.add(owner);
            for(var joint:com.projectseele.entity.EvaAnatomicalHandsR45.forEntityR53(entity).joints())
            {rotationOwners.put(joint.name(),owner);positionOwners.put(joint.name(),owner);scaleOwners.put(joint.name(),owner);}
        }
        List<String> upstreamSources = upstreamSources(entity, partialTick);
        Map<String, List<String>> upstreamOverlaps = upstreamOverlaps(
                entity, partialTick, current);
        int preview = entity.getMotionLabPhysicsPreview();
        boolean eligible = preview == 0
                && entity.getVisualPose() == EvaUnit01Entity.VISUAL_NORMAL;
        long serial = committed ? ++commitSerial : 0L;
        return new Snapshot(actionToken, phase,
                List.copyOf(activeLayers), List.copyOf(upstreamSources),
                Map.copyOf(rotationOwners), Map.copyOf(positionOwners),
                Map.copyOf(scaleOwners), Map.of(),
                Map.copyOf(upstreamOverlaps),
                eligible, actionStatus(actionToken,
                current.actionStatuses()), committed, serial);
    }

    private static List<String> upstreamSources(EvaUnit01Entity entity,
                                                float partialTick)
    {
        List<String> result = new ArrayList<>();
        result.add("GECKO_CONTROLLER_BASE");
        if (armsControllerActive(entity))
        {
            result.add("GECKO_CONTROLLER_ARMS");
        }
        if (strikeActive(entity, partialTick))
        {
            result.add("GECKO_CONTROLLER_STRIKE");
        }
        return result;
    }

    private static Map<String, List<String>> upstreamOverlaps(
            EvaUnit01Entity entity, float partialTick, Contract current)
    {
        Map<String, LinkedHashSet<String>> candidates = new LinkedHashMap<>();
        for (String bone : current.boneOrder())
        {
            candidates.put(bone, new LinkedHashSet<>(Set.of(
                    "GECKO_CONTROLLER_BASE")));
        }
        if (armsControllerActive(entity))
        {
            addCandidate(candidates, current.masks(), "UPPER_BODY",
                    "GECKO_CONTROLLER_ARMS");
            addCandidate(candidates, current.masks(), "GRIP",
                    "GECKO_CONTROLLER_ARMS");
            addCandidate(candidates, current.masks(), "WEAPON_SOCKET",
                    "GECKO_CONTROLLER_ARMS");
        }
        if (strikeActive(entity, partialTick))
        {
            addCandidate(candidates, current.masks(), "LOWER_BODY",
                    "GECKO_CONTROLLER_STRIKE");
            addCandidate(candidates, current.masks(), "UPPER_BODY",
                    "GECKO_CONTROLLER_STRIKE");
            addCandidate(candidates, current.masks(), "GRIP",
                    "GECKO_CONTROLLER_STRIKE");
            addCandidate(candidates, current.masks(), "WEAPON_SOCKET",
                    "GECKO_CONTROLLER_STRIKE");
        }
        Map<String, List<String>> overlaps = new LinkedHashMap<>();
        candidates.forEach((bone, values) ->
        {
            if (values.size() > 1)
            {
                overlaps.put(bone, List.copyOf(values));
            }
        });
        return overlaps;
    }

    private static boolean strikeActive(EvaUnit01Entity entity,
                                        float partialTick)
    {
        return !entity.isHeavyMotionActive() && (entity.getCockpitAttackAnim(partialTick) > 0.0F
                || entity.getCockpitSmashAnim(partialTick) > 0.0F);
    }

    private static boolean armsControllerActive(EvaUnit01Entity entity)
    {
        if (entity.isCrucified() || entity.isBerserk()
                || entity.isNervLogisticsLocked() || !entity.isPoweredOn())
        {
            return false;
        }
        int weapon = entity.getWeapon();
        int visual = entity.getVisualPose();
        if (entity.isShieldBraced()) return true;
        if (weapon == EvaUnit01Entity.WEAPON_N2)
            return !entity.isPilotProne()
                    && visual == EvaUnit01Entity.VISUAL_NORMAL;
        if (weapon == EvaUnit01Entity.WEAPON_KNIFE
                || weapon == EvaUnit01Entity.WEAPON_LANCE)
            return visual == EvaUnit01Entity.VISUAL_NORMAL;
        if (weapon == EvaUnit01Entity.WEAPON_CANNON
                || weapon == EvaUnit01Entity.WEAPON_RIFLE)
            return entity.isPilotProne()
                    || visual == EvaUnit01Entity.VISUAL_PRONE_CANNON
                    || visual == EvaUnit01Entity.VISUAL_NORMAL;
        return false;
    }

    private static String actionToken(EvaUnit01Entity entity,
                                      float partialTick)
    {
        if (entity.getMotionLabPhysicsPreview() > 0)
        {
            return "motion_engine_preview_"
                    + entity.getMotionLabPhysicsPreview();
        }
        if (entity.isCrucified()) return "crucified";
        if (entity.isBerserk()) return "berserk";
        if (entity.getActivationTicks() > 0) return "activation";
        if (entity.getOrdinaryAttackStage() >= 0)
            return "unarmed_attack";
        if (entity.isKickMotionActive(partialTick))
            return "kick_attack";
        int knife = entity.getKnifeMotionType(partialTick);
        if (knife >= 0)
            return knife == 1 ? "knife_attack_reverse"
                    : "knife_attack_forward";
        if (entity.getCockpitSmashAnim(partialTick) > 0.0F)
            return entity.getWeapon() == EvaUnit01Entity.WEAPON_KNIFE
                    ? "progressive_knife" : "unarmed_smash";
        if (entity.getCockpitAttackAnim(partialTick) > 0.0F)
            return entity.getWeapon() == EvaUnit01Entity.WEAPON_KNIFE
                    ? "progressive_knife" : "unarmed_attack";
        if (entity.isPilotProne()) return "prone_crawl";
        if (entity.isPilotCrouching()) return "crouch";
        if (entity.isVisuallyAirborneForRender()) return "jump_landing";
        if (entity.isVisuallyMovingForRender())
            return entity.isPilotSprinting() ? "run" : "walk";
        return "idle";
    }

    private static float phase(EvaUnit01Entity entity, float partialTick)
    {
        if (entity.getOrdinaryAttackStage() >= 0)
        {
            return entity.getOrdinaryAttackProgress(partialTick);
        }
        if (entity.isKickMotionActive(partialTick))
        {
            return entity.getKickAttackProgress(partialTick);
        }
        int knife = entity.getKnifeMotionType(partialTick);
        if (knife >= 0)
        {
            return entity.getKnifeMotionProgress(knife, partialTick);
        }
        return Math.max(entity.getCockpitAttackAnim(partialTick),
                entity.getCockpitSmashAnim(partialTick));
    }

    private static String actionStatus(String action,
                                       Map<String, String> statuses)
    {
        return statuses.getOrDefault(action, "UNLOCKED_RUNTIME_STATE");
    }

    private static void addCandidate(
            Map<String, LinkedHashSet<String>> candidates,
            Map<String, Set<String>> masks, String mask, String owner)
    {
        for (String bone : masks.getOrDefault(mask, Set.of()))
        {
            addOwnerCandidate(candidates, bone, owner);
        }
    }

    private static void addOwnerCandidate(
            Map<String, LinkedHashSet<String>> candidates,
            String bone, String owner)
    {
        LinkedHashSet<String> boneCandidates = candidates.get(bone);
        if (boneCandidates != null)
        {
            boneCandidates.add(owner);
        }
    }

    private static String read(ResourceManager resources,
                               ResourceLocation location) throws Exception
    {
        try (InputStream stream = resources.getResource(location)
                .orElseThrow(() -> new IllegalStateException(
                        "missing EVA pose-authority contract " + location)).open())
        {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String sha256(String text) throws Exception
    {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(
                text.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> stringList(JsonArray array)
    {
        List<String> result = new ArrayList<>();
        array.forEach(value -> result.add(value.getAsString()));
        return result;
    }

    private static Set<String> stringSet(JsonArray array)
    {
        return Set.copyOf(stringList(array));
    }

    private static Map<String, Set<String>> immutableMasks(
            Map<String, Set<String>> source)
    {
        Map<String, Set<String>> result = new HashMap<>();
        source.forEach((name, mask) -> result.put(name, Set.copyOf(mask)));
        return Collections.unmodifiableMap(result);
    }

    public record Contract(boolean ready, String rigVersion,
                           String poseGraphVersion, String mode,
                           String rigSha256,
                           String authoritySha256, String actionsSha256,
                           List<String> boneOrder,
                           Map<String, String> defaultOwners,
                           Map<String, Set<String>> masks,
                           List<String> priority,
                           Map<String, String> actionStatuses)
    {
        private static Contract empty()
        {
            return new Contract(false, "missing", "missing", "missing",
                    "missing", "missing", "missing", List.of(), Map.of(),
                    Map.of(), List.of(), Map.of());
        }
    }

    public record Snapshot(String actionToken, float phaseProgress,
                           List<String> activeLayers,
                           List<String> upstreamSources,
                           Map<String, String> owners,
                           Map<String, String> positionOwners,
                           Map<String, String> scaleOwners,
                           Map<String, List<String>> conflicts,
                           Map<String, List<String>> upstreamOverlaps,
                           boolean eligibleForHumanReview,
                           String actionLockStatus,
                           boolean committed, long commitSerial)
    {
        private static Snapshot empty()
        {
            return new Snapshot("pose_graph_unavailable", 0.0F, List.of(),
                    List.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                    Map.of(), false, "CONTRACT_REJECTED", false, 0L);
        }
    }
}
