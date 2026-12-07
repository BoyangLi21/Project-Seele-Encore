package com.projectseele.entity;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import com.projectseele.ProjectSeele;
import com.projectseele.capability.EvaPilotCapability;
import com.projectseele.capability.EvaPilotData;
import com.projectseele.config.SeeleConfig;
import com.projectseele.combat.AtFieldRules;
import com.projectseele.fx.AtFieldFX;
import com.projectseele.fx.StrategicExplosionDirector;
import com.projectseele.network.ClientboundCannonBeamPacket;
import com.projectseele.network.ClientboundEvaArrivalSyncPacket;
import com.projectseele.network.ClientboundNukeFxPacket;
import com.projectseele.network.ClientboundRifleTracerPacket;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.registry.ModSounds;
import com.projectseele.registry.ModEntities;
import com.projectseele.world.IntegratedNervMapBuilder;
import com.projectseele.world.EvaHangarBuilder;
import com.projectseele.world.EvaLogisticsDirector;
import com.projectseele.world.EntryPlugDirector;
import com.projectseele.world.EntryPlugKinematics;
import com.projectseele.world.FacilityV2EvaRuntime;
import com.projectseele.world.NervCarrierVisuals;
import com.projectseele.world.RigidTransform;
import com.projectseele.world.UmbilicalPylonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * EVA Unit-01: rideable 60-block war machine and the pilot's body in every
 * Angel fight. Carries contact weapons, a positron cannon, automatic pallet
 * SMG and N2 self-destruct, plus an A.T. Field shield pool. All pilot input
 * arrives via {@code ServerboundEvaControlPacket}.
 */
public class EvaUnit01Entity extends PathfinderMob implements GeoEntity, FirstBattleSignals.Actor, com.projectseele.world.TvEncounterEquipmentControlR45.CannonAccess
{
    private static final boolean DORSAL_SIGNALS_READY=EvaDorsalMechanism.bootstrap() && EvaTerrainSupport.bootstrap() && EvaShutdownR30.bootstrap() && EvaAirTransportR31.bootstrap() && EvaMechanicalFrameR52.bootstrap() && EvaCombatR31.bootstrap() && EvaGameplayMotionR32.bootstrap() && EvaCombatSupportR33.bootstrap() && EvaBayRepairR33.bootstrap() && EvaBerserkMotionR34.bootstrap() && EvaCapturedLocomotionR44.bootstrap() && EvaWeaponHandlingR45.bootstrap() && EvaSprintR50.bootstrap() && EvaMotionModelR64.bootstrap() && EvaCombatModelR64.bootstrap() && EvaRowClockR64.bootstrap();
    private static final EntityDataAccessor<Integer> MECHANICAL_REVISION_R30=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.INT);
    private static final FirstBattleSignals.SignalSet FIRST_BATTLE=new FirstBattleSignals.SignalSet(EvaUnit01Entity.class);
    @Override public FirstBattleSignals.SignalSet firstBattleSignals(){return FIRST_BATTLE;}
    @Override public boolean isFirstBattleEva(){return true;}
    public boolean isFirstBattleActive(){return FIRST_BATTLE.active(this);}
    public void beginFirstBattle(FirstBattleSignals.Spec spec,int partner)
    {
        int oldWeapon=this.getWeapon();this.cancelLiveActionsForStanceChange();this.chargingHeld=false;this.selectWeapon(WEAPON_FISTS);
        FIRST_BATTLE.begin(this,spec,partner,oldWeapon);
        // The scene may start after this tick's aiStep. Send its real power
        // state with the first scene packet instead of one frame later.
        this.syncPowerVisualsR53();
    }
    public void endFirstBattle()
    {
        if(!isFirstBattleActive())return;int weapon=FIRST_BATTLE.end(this);this.cancelLiveActionsForStanceChange();
        if(EvaEquipmentPolicyR45.allowed(weapon,this.getUnitVariant(),this.isExperimentalUnit()))this.selectWeapon(weapon);
        this.wasAirborne=false;this.explicitJumpInProgress=false;this.explicitJumpObservedAirborne=false;this.clientExplicitJumpInProgress=false;this.clientJumpImpulsePending=false;this.fallDistance=0;
        this.syncPassengerAssembly();
    }
    public void completeFirstBattle()
    {
        boolean wasBerserk=this.isBerserk();
        var finalPose=FirstBattleClip.finalEvaPose(this);
        this.endFirstBattle();this.entityData.set(DATA_BERSERK,false);this.entityData.set(DATA_BERSERK_TICKS,0);this.berserkRecoveryTicks=0;this.entityData.set(RECOVERY_END,0L);
        EvaBerserkMotionR34.clear(this);
        if(wasBerserk)EvaDorsalMechanism.afterBerserk(this);
        if(wasBerserk||this.isPowerDepleted())EvaShutdownR30.restAfterFirstBattle(this,finalPose);
    }
    public static final int WEAPON_FISTS = 0;
    public static final int WEAPON_KNIFE = 1;
    public static final int WEAPON_CANNON = 2;
    public static final int WEAPON_LANCE = 3;
    public static final int WEAPON_RIFLE = 4;
    public static final int WEAPON_N2 = 5;
    public static final int WEAPON_SWORD_R45 = 6;
    public static final int WEAPON_SHIELD_R45 = 7;
    private static final int LAST_WEAPON_R45 = WEAPON_SHIELD_R45;
    private static final String LONGINUS_FROM_LILITH_R66 = "R66LonginusFromLilith";
    public static final int ARMAMENT_MASK_FISTS = 1 << WEAPON_FISTS;
    public static final int ARMAMENT_MASK_KNIFE = 1 << WEAPON_KNIFE;
    public static final int ARMAMENT_MASK_RIFLE = 1 << WEAPON_RIFLE;
    public static final int ARMAMENT_MASK_N2 = 1 << WEAPON_N2;
    public static final int ARMAMENT_MASK_SWORD_R45 = 1 << WEAPON_SWORD_R45;
    public static final int ARMAMENT_MASK_SHIELD_R45 = 1 << WEAPON_SHIELD_R45;
    /** The Lance of Longinus, once a Unit has drawn it out of Lilith (R66). */
    public static final int UNIT_00 = 0;
    public static final int UNIT_01 = 1;
    public static final int UNIT_02 = 2;

    public boolean isExperimentalUnit()
    {
        return false;
    }
    public String experimentalAssetName() { return "eva_prototype"; }
    public static final int VISUAL_NORMAL = 0;
    public static final int VISUAL_IDLE = 1;
    public static final int VISUAL_WALK_CONTACT = 2;
    public static final int VISUAL_KNIFE_WINDUP = 3;
    public static final int VISUAL_KNIFE_CONTACT = 4;
    public static final int VISUAL_KNIFE_RECOVERY = 5;
    public static final int VISUAL_CROUCH = 6;
    public static final int VISUAL_PRONE = 7;
    public static final int VISUAL_LANCE_WINDUP = 8;
    public static final int VISUAL_LANCE_CONTACT = 9;
    public static final int VISUAL_LANCE_RECOVERY = 10;
    public static final int VISUAL_CANNON = 11;
    public static final int VISUAL_PRONE_CANNON = 12;
    public static final int VISUAL_RUN_CONTACT = 13;
    public static final int VISUAL_JUMP = 14;
    public static final int VISUAL_FALL = 15;
    public static final int VISUAL_CROUCH_WALK = 16;
    public static final int VISUAL_CRAWL = 17;
    public static final int VISUAL_KNIFE_READY = 18;
    public static final int VISUAL_LANCE_READY = 19;
    public static final int VISUAL_RIFLE = 20;
    public static final int VISUAL_CROUCH_KNIFE_CONTACT = 21;
    public static final int VISUAL_PRONE_KNIFE_CONTACT = 22;
    public static final int VISUAL_CROUCH_LANCE_CONTACT = 23;
    public static final int VISUAL_PRONE_LANCE_CONTACT = 24;
    public static final int VISUAL_N2_READY = 25;
    public static final int VISUAL_RIFLE_WALK_CONTACT = 26;
    public static final int VISUAL_CROUCH_RIFLE_CONTACT = 27;
    public static final int VISUAL_PRONE_RIFLE = 28;
    public static final int VISUAL_LIVE_MELEE = 29;
    public static final int VISUAL_LIVE_KNIFE = 30;
    public static final int VISUAL_LIVE_LANCE = 31;
    public static final int VISUAL_LIVE_RIFLE = 32;
    public static final int VISUAL_LIVE_KNIFE_HEAVY = 33;
    public static final int VISUAL_LIVE_JUMP = 34;
    public static final int LAUNCH_IDLE = 0;
    public static final int LAUNCH_LOCKED = 1;
    public static final int LAUNCH_ASCENT = 2;
    public static final int LAUNCH_CLEAR = 3;
    public static final float SILO_BAY_YAW = 180.0F;

    private static final float MELEE_FIST_DAMAGE = 20.0F;
    private static final float MELEE_KNIFE_DAMAGE = 60.0F;
    private static final float MELEE_LANCE_DAMAGE = 120.0F;
    private static final int MELEE_COOLDOWN_TICKS = 12;
    private static final int MELEE_INPUT_BUFFER_TICKS = 16;
    private static final float ORDINARY_ATTACK_SOURCE_FPS = 60.0F;
    private static final float ORDINARY_ATTACK_PLAYBACK_SPEED = 1.5F;
    // Inclusive live clip ranges are 0..44, 45..107 and 108..140.
    // Store intervals rather than sample counts so phase 1.0 reaches the
    // exact final authored sample at the requested 1.5x playback speed.
    private static final int[] ORDINARY_ATTACK_FRAME_INTERVALS =
            {44, 62, 32};
    private static final int[] ORDINARY_ATTACK_CONTACT_FRAMES =
            {29, 48, 17};
    // Reach geometry follows the shared 60-block frame.
    private static final double MELEE_REACH = EvaScale.fromLegacy(10.0D);
    private static final double MELEE_RADIUS = EvaScale.fromLegacy(7.5D);
    // Smash: crouch + attack. Slow, heavy, area knockdown.
    private static final float SMASH_FIST_DAMAGE = 35.0F;
    private static final float SMASH_KNIFE_DAMAGE = 80.0F;
    private static final float SMASH_LANCE_DAMAGE = 160.0F;
    private static final int SMASH_COOLDOWN_TICKS = 60;
    private static final double SMASH_RADIUS = EvaScale.fromLegacy(11.0D);
    private static final float STOMP_DAMAGE = 50.0F;
    private static final int STOMP_COOLDOWN_TICKS = 50;
    private static final double STOMP_RADIUS = EvaScale.fromLegacy(9.4D);
    private static final double KICK_RADIUS_R60 = 4;
    /** Share of the kick before and after its authored contact in which the swinging leg can land. */
    private static final float KICK_WINDOW_LEAD_R60 = .21F, KICK_WINDOW_TAIL_R60 = .2F;
    private static final float KICK_SOURCE_FPS = 60.0F;
    private static final float KICK_PLAYBACK_SPEED = 1.5F;
    private static final int KICK_FRAME_INTERVALS = 83;
    private static final int KICK_CONTACT_FRAME = 48;
    private static final float KNIFE_SOURCE_FPS = 60.0F;
    private static final int KNIFE_FORWARD_FRAME_INTERVALS = 172;
    private static final int KNIFE_REVERSE_FRAME_INTERVALS = 125;
    private static final int CROSS_ACTION_BUFFER_TICKS = 30;
    // First arrested thrust, before the held twist/retraction, in the 60 Hz clips.
    private static final int KNIFE_FORWARD_CONTACT_FRAME = 44;
    private static final int KNIFE_REVERSE_CONTACT_FRAME = 24;
    private static final float AT_FIELD_MAX = 200.0F;
    private static final float AT_FIELD_REGEN = 0.4F;
    private static final int AT_FIELD_REGEN_DELAY = 100;
    private static final float AT_FIELD_MIN_TO_RAISE = 20.0F;
    private static final float NORMAL_WIDTH = EvaScale.NORMAL_WIDTH;
    private static final float NORMAL_HEIGHT = EvaScale.NORMAL_HEIGHT;
    private static final float CROUCH_HEIGHT = EvaScale.CROUCH_HEIGHT;
    // Z is a true belly-down crawl: wide and very low, distinct from the
    // Shift kneel / Unit-00 shield brace.
    private static final float PRONE_WIDTH = EvaScale.PRONE_WIDTH;
    private static final float PRONE_HEIGHT = EvaScale.PRONE_HEIGHT;
    private static final float WALK_SPEED = 0.42F;
    private static final float CROUCH_SPEED = 0.18F;
    private static final float PRONE_SPEED = 0.10F;
    private static final float SPRINT_SPEED = 0.78F;
    private static final double JUMP_VELOCITY = 4.05D;
    private static final float MELEE_RATE_R43 = 1.15F;
    private static final double AIRFRAME_GRAVITY = 0.42D;
    /** The airframe climbs slowly and comes down hard: the same height as a uniform pull, half as long again going up. */
    private static final double AIR_RISE_GRAVITY = 0.20D, AIR_FALL_GRAVITY = 0.36D;
    private static final double JUMP_SUPPORT_PROBE = 0.75D;
    private static final int JUMP_COOLDOWN_TICKS = 10;
    private static final int JUMP_BUFFER_TICKS = 20;
    private static final int JUMP_COYOTE_TICKS = 5;
    private static final int PASSIVE_FALL_CONFIRM_TICKS = 6;
    private static final int PASSIVE_FALL_SPEED_CONFIRM_TICKS = 10;
    private static final double PASSIVE_FALL_MIN_SPEED = -1.50D;
    private static final double PASSIVE_FALL_MIN_DROP =
            EvaScale.fromLegacy(1.60D);
    private static final float PILOT_HEAD_YAW_LIMIT = 62.0F;
    private static final float PILOT_BODY_IDLE_DEAD_ZONE = 24.0F;
    private static final float PILOT_BODY_MOVING_DEAD_ZONE = 6.0F;
    private static final float PILOT_BODY_IDLE_TURN_PER_TICK = 2.5F;
    private static final float PILOT_BODY_MOVING_TURN_PER_TICK = 6.0F;
    private static final int LAUNCH_ASCENT_TICKS = 34;
    private static final int LAUNCH_CLEAR_TICKS = 18;
    private static final double LAUNCH_TARGET_ABOVE_BED =
            EvaScale.fromLegacy(32.0D);
    private static final double CONTINUOUS_ASCENT_BLOCKS_PER_TICK = 3.0D;
    private static final int CONTINUOUS_EXIT_HEADROOM = 82;
    private static final int LAUNCH_CARRIER_HALF =
            EvaHangarBuilder.CARRIER_HALF_EXTENT;
    // The pilot is nested EVA -> entry plug -> player.  A locally controlled
    // vehicle ignores the ordinary teleport correction at a shaft exit, so a
    // single packet was vulnerable to the following client ride tick putting
    // the camera back underground.  Three authoritative ticks are short
    // enough to avoid a visible carrier pause while making the complete ride
    // chain converge before control is returned.
    /*
     * Keep the authoritative sortie position alive for one full second.  A
     * locally controlled nested pilot ignores ordinary vehicle teleport
     * packets during a frame hitch; three ticks was too short and left the
     * first-person camera trapped at the bottom of the launch shaft.
     */
    private static final int CONTINUOUS_SURFACE_SYNC_TICKS = 20;
    private static final double SILO_ENTRY_MIN_HEIGHT =
            EvaScale.fromLegacy(24.0D);
    private static final double SILO_ENTRY_MAX_HEIGHT =
            EvaScale.fromLegacy(29.5D);
    private static final double SILO_ENTRY_MIN_REAR_DOT = 0.62D;
    private static final double SILO_ENTRY_MIN_DISTANCE =
            EvaScale.fromLegacy(0.75D);
    private static final double SILO_ENTRY_MAX_DISTANCE =
            EvaScale.fromLegacy(9.5D);
    private static final double ENTRY_PLUG_USE_REACH =
            EvaScale.fromLegacy(8.25D);
    private static final double ENTRY_PLUG_AIM_RADIUS =
            EvaScale.fromLegacy(2.0D);
    private static final int LAUNCH_PASSENGER_RESTORE_GRACE_TICKS = 40;
    private static final int NO_LAUNCH_CARRIER = Integer.MIN_VALUE;
    /** Mechanical elevation envelope of the shared cannon/body aim rig. */
    public static final float MIN_CANNON_AIM_PITCH = -55.0F;
    public static final float MAX_CANNON_AIM_PITCH = 55.0F;
    // Far-cap coordinates measured from the installed Kantrophe positron
    // cannon after the final two-hand pose. The old 12.5-block approximation
    // began the beam inside the receiver, visibly behind the barrel.
    private static final double CANNON_STANDING_PIVOT_HEIGHT =
            EvaScale.fromLegacy(24.2201D);
    private static final double CANNON_STANDING_PIVOT_FORWARD =
            EvaScale.fromLegacy(0.0D);
    private static final double CANNON_STANDING_MUZZLE_FORWARD =
            EvaScale.fromLegacy(22.4417D);
    private static final double CANNON_STANDING_MUZZLE_UP =
            EvaScale.fromLegacy(0.5960D);
    private static final double CANNON_STANDING_MUZZLE_RIGHT =
            EvaScale.fromLegacy(1.2263D);
    private static final double CANNON_PRONE_PIVOT_HEIGHT =
            EvaScale.fromLegacy(3.9523D);
    private static final double CANNON_PRONE_PIVOT_FORWARD =
            EvaScale.fromLegacy(9.9317D);
    private static final double CANNON_PRONE_MUZZLE_FORWARD =
            EvaScale.fromLegacy(23.9289D);
    private static final double CANNON_PRONE_MUZZLE_UP =
            EvaScale.fromLegacy(-0.3676D);
    private static final double CANNON_PRONE_MUZZLE_RIGHT =
            EvaScale.fromLegacy(0.6284D);
    /** Starts the visible tracer just beyond the barrel cap instead of inside it. */
    private static final double MUZZLE_SURFACE_CLEARANCE = 0.25D;
    // Full-cycle travel measured from the real animated foot contacts after
    // the 2.5x model scale. Gecko's default 1x playback made the limbs cycle
    // several times faster than the chassis actually crossed the ground.
    private static final double WALK_STRIDE_BLOCKS = 22.5901D;
    private static final double RUN_STRIDE_BLOCKS = 40.4589D;
    private static final double CROUCH_STRIDE_BLOCKS = 9.2990D;
    private static final double CRAWL_STRIDE_BLOCKS = 5.0046D;
    private static final double WALK_CYCLE_SECONDS = 1.01667D;
    private static final double RUN_CYCLE_SECONDS = 0.80000D;
    // Strides and periods are measured from the ACCAD R32 actions.
    // Cadence gains keep a sixty-block EVA responsive at gameplay
    // speed without changing the human joint curves or their phase.
    private static final double WALK_CADENCE_GAIN = 1.75D;
    private static final double RUN_CADENCE_GAIN = 3.50D;
    /**
     * R64 (C12): the owner's gait keys. A standing foot slides because the body covers 25 blocks to a gait cycle of
     * the walk and 31 of the run while the legs stride 60 and 84. The keys scale speed and cadence (steps a second)
     * each on its own; what a cycle covers follows from both: the built-in distance times speed scale over cadence
     * scale. All at 1, nothing changes.
     */
    /**
     * Review only: -Dprojectseele.gait.<key>=<value> stands in for a key of [eva_gait] (walkSpeedScale and the
     * others), so a capture can try a set of values without the client's config file being rewritten.
     */
    private static final java.util.Map<String,Double> GAIT_REVIEW_R64=new java.util.HashMap<>();
    static
    {
        for(String name:new String[]{"walkSpeedScale","walkCadenceScale","runSpeedScale","runCadenceScale","sprintCadenceScale"})
        {
            String value=System.getProperty("projectseele.gait."+name);
            if(value!=null)try{GAIT_REVIEW_R64.put(name,Double.parseDouble(value));}catch(NumberFormatException ignored){}
        }
    }
    /** A key of the common config, or its default where no config is loaded (the checks run without one). */
    private static double gaitKeyR64(net.minecraftforge.common.ForgeConfigSpec.DoubleValue key)
    {
        if(!GAIT_REVIEW_R64.isEmpty())
        {
            var path=key.getPath();Double value=GAIT_REVIEW_R64.get(path.get(path.size()-1));
            if(value!=null)return value;
        }
        return SeeleConfig.COMMON_SPEC.isLoaded()?key.get():key.getDefault();
    }
    private static double gaitDistanceScaleR64(float run)
    {
        return Mth.lerp(run,gaitKeyR64(SeeleConfig.EVA_WALK_SPEED_SCALE)/gaitKeyR64(SeeleConfig.EVA_WALK_CADENCE_SCALE),
                gaitKeyR64(SeeleConfig.EVA_RUN_SPEED_SCALE)/gaitKeyR64(SeeleConfig.EVA_RUN_CADENCE_SCALE));
    }
    /** The fast run covers this to a cycle: its speed is a multiple of the run's, its cadence has a key of its own. */
    private static double sprintStrideR64()
    {
        return EvaSprintR50.STRIDE_BLOCKS*gaitKeyR64(SeeleConfig.EVA_RUN_SPEED_SCALE)/gaitKeyR64(SeeleConfig.EVA_SPRINT_CADENCE_SCALE);
    }
    private static final double CROUCH_CYCLE_SECONDS = 1.0D;
    private static final double CRAWL_CYCLE_SECONDS = 1.4D;

    private static final EntityDataAccessor<Integer> DATA_WEAPON =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ARMAMENT_MASK =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_AT_ON =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_AT_ENERGY =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_MISSION_SHIELD_R45 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CANNON_CHARGE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CANNON_COOLDOWN =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_CANNON_AIM_PITCH =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_CROUCH=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_PRONE=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_READY=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_SIGHT_R45=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private final EvaPoseSignalClock rifleSightClockR45=new EvaPoseSignalClock();
    private boolean rifleSightHeldR45;
    private java.util.UUID rifleSightPilotR45;
    private long rifleSightRequestedAtR45;
    private static final EntityDataAccessor<Float> DATA_RIFLE_RECOIL=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_GAIT=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_MOVE=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_RUN=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RIFLE_STANCE=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private float rifleCrouchPrevious,riflePronePrevious,rifleReadyPrevious,rifleRecoilPrevious;
    private final float[] rifleSignalPrevious=new float[8],rifleSignalCurrent=new float[8];
    private final int[] rifleSignalTicks=new int[8];
    private final EvaPoseSignalClock[] poseSignalClocks={new EvaPoseSignalClock(),new EvaPoseSignalClock(),new EvaPoseSignalClock(),new EvaPoseSignalClock(),new EvaPoseSignalClock().extrapolating(),new EvaPoseSignalClock(),new EvaPoseSignalClock(),new EvaPoseSignalClock()};
    private final EvaPoseSignalClock actionSignalClock=new EvaPoseSignalClock().extrapolating();
    /**
     * R64 (M4): the frames core. It exists for every Unit and takes presses only where EvaCombatModelR64.frames says
     * so. Made on first use: the checks build a Unit without running its initialisers.
     */
    private EvaCombatMachineR64 combatMachineR64;
    EvaCombatMachineR64 combatR64()
    {
        if(this.combatMachineR64==null)this.combatMachineR64=new EvaCombatMachineR64(this);
        return this.combatMachineR64;
    }
    private float rifleStanceVelocity;
    private boolean rifleStanceInitialized;
    private double riflePreviousX=Double.NaN,riflePreviousZ;
    private int rifleZeroTravelTicksR45;
    /** The walking blend has been falling since it last rose. */
    private boolean rifleMoveFallingR63;
    /** Ticks since a strike or other live action ended, and for how many of them its remaining travel is not walking. */
    private int sinceLiveActionR63=100;
    private static final int AFTER_ACTION_R63=12;
    /** Ticks without travel through which the walking blend is held: a pilot's client down to seven frames a second. */
    private static final int TRAVEL_GAP_R63=3;
    /** Unasked travel slower than this (blocks a tick, a quarter of a walk) is a body coming to rest, not walking. */
    private static final double COAST_PACE_R63=.25;
    private static final EntityDataAccessor<Integer> DATA_N2_ARM_TICKS =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_CROUCHING =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SPRINTING =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PRONE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_FIXED_CANNON_R52=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FIXED_CANNON_OPERATING_R52=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_FIXED_CANNON_RANGE_R52=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<java.util.Optional<java.util.UUID>> DATA_FIXED_CANNON_UUID_R52=SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.OPTIONAL_UUID);
    // Nailed to Tiferet by the SEELE scenario: pose locked, gravity off.
    private static final EntityDataAccessor<Boolean> DATA_CRUCIFIED =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_MELEE_LEFT =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_MELEE_SEQUENCE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ORDINARY_ATTACK_STAGE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SMASH_SEQUENCE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_KICK_SEQUENCE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_KICK_ACTIVE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_HEAVY_ACTIVE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_KNIFE_TYPE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_LIVE_ACTION_PHASE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_JUMP_SEQUENCE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTIVATION_TICKS =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ENTRY_PLUG_INSERTED =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_NERV_LOGISTICS_LOCKED =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_NERV_LOGISTICS_YAW =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_VISUAL_POSE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LAUNCH_PHASE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LAUNCH_TICKS =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RECOVERY_RACK_R39 = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CARRIER_FRAME_R39 = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CARRIER_MOTION_ACTIVE =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CARRIER_MOTION_START =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CARRIER_MOTION_DURATION =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_TV_PERSONNEL_CLOCK_HELD_R44 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DATA_TV_PERSONNEL_FROZEN_R44 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_TV_PERSONNEL_ELAPSED_R44 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_TV_PERSONNEL_SESSION_R44 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_CARRIER_FROM_X =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CARRIER_FROM_Y =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CARRIER_FROM_Z =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CARRIER_TO_X =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CARRIER_TO_Y =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CARRIER_TO_Z =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_POWER_TICKS =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_POWERED_VISUAL_R46 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    // R66 umbilical (EvaUmbilicalR66): five fields in place of the five before them, so helpers' ids stay put.
    static final EntityDataAccessor<Byte> DATA_UMBILICAL_STATE_R66 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<java.util.Optional<BlockPos>> DATA_UMBILICAL_SOCKET_R66 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    static final EntityDataAccessor<java.util.Optional<BlockPos>> DATA_UMBILICAL_HINT_R66 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    /** Cable paid out, in thousandths of its length. */
    static final EntityDataAccessor<Integer> DATA_CABLE_USED_R66 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    /** Energy spent over the last {@link UmbilicalRulesR66#DRAIN_WINDOW} ticks. */
    static final EntityDataAccessor<Integer> DATA_POWER_DRAIN_R66 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_PILOT_SYNCHRONIZATION =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_BERSERK =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_BERSERK_TICKS =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MOTION_LAB_PHYSICS_PREVIEW =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_MOTION_LAB_ACTIVE =
            SynchedEntityData.defineId(EvaUnit01Entity.class,
                    EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_MOTION_LAB_RUNNING =
            SynchedEntityData.defineId(EvaUnit01Entity.class,
                    EntityDataSerializers.BOOLEAN);

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.eva_unit01.idle");
    private static final RawAnimation ANIM_DORMANT = RawAnimation.begin().thenLoop("animation.eva_unit01.dormant");
    private static final RawAnimation ANIM_WALK = RawAnimation.begin().thenLoop("animation.eva_unit01.walk");
    private static final RawAnimation ANIM_JOG = RawAnimation.begin().thenLoop("animation.eva_unit01.jog");
    private static final RawAnimation ANIM_RUN = RawAnimation.begin().thenLoop("animation.eva_unit01.run");
    private static final RawAnimation ANIM_CROUCH = RawAnimation.begin().thenLoop("animation.eva_unit01.crouch");
    private static final RawAnimation ANIM_CROUCH_WALK = RawAnimation.begin().thenLoop("animation.eva_unit01.crouch_walk");
    private static final RawAnimation ANIM_TAKEOFF = RawAnimation.begin().thenPlay("animation.eva_unit01.takeoff");
    private static final RawAnimation ANIM_JUMP = RawAnimation.begin().thenLoop("animation.eva_unit01.jump");
    // One shared airborne instance prevents an animation restart at the
    // velocity apex. The compatibility `fall` JSON remains for visual tools.
    private static final RawAnimation ANIM_FALL = ANIM_JUMP;
    private static final RawAnimation ANIM_PRONE = RawAnimation.begin().thenLoop("animation.eva_unit01.prone");
    private static final RawAnimation ANIM_CRUCIFIED = RawAnimation.begin().thenLoop("animation.eva_unit01.crucified");
    private static final RawAnimation ANIM_CRAWL = RawAnimation.begin().thenLoop("animation.eva_unit01.crawl");
    private static final RawAnimation ANIM_AIM = RawAnimation.begin().thenLoop("animation.eva_unit01.aim");
    private static final RawAnimation ANIM_RIFLE_AIM = RawAnimation.begin().thenLoop("animation.eva_unit01.rifle_aim");
    private static final RawAnimation ANIM_PRONE_AIM = RawAnimation.begin().thenLoop("animation.eva_unit01.prone_aim");
    private static final RawAnimation ANIM_PRONE_RIFLE_AIM = RawAnimation.begin().thenLoop("animation.eva_unit01.prone_rifle_aim");
    private static final RawAnimation ANIM_N2_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.n2_ready");
    private static final RawAnimation ANIM_LANCE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.lance_ready");
    private static final RawAnimation ANIM_LANCE_CARRY = RawAnimation.begin().thenLoop("animation.eva_unit01.lance_carry");
    private static final RawAnimation ANIM_SHIELD_BRACE = RawAnimation.begin().thenLoop("animation.eva_unit01.shield_brace");
    private static final RawAnimation ANIM_MELEE = RawAnimation.begin().thenPlay("animation.eva_unit01.melee");
    private static final RawAnimation ANIM_MELEE_LEFT = RawAnimation.begin().thenPlay("animation.eva_unit01.melee_left");
    private static final RawAnimation ANIM_KNIFE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.knife_ready");
    private static final RawAnimation ANIM_KNIFE = RawAnimation.begin().thenPlay("animation.eva_unit01.knife");
    private static final RawAnimation ANIM_KNIFE_LEFT = RawAnimation.begin().thenPlay("animation.eva_unit01.knife_left");
    private static final RawAnimation ANIM_KNIFE_HEAVY = RawAnimation.begin().thenPlay("animation.eva_unit01.knife_heavy");
    private static final RawAnimation ANIM_LANCE_THRUST = RawAnimation.begin().thenPlay("animation.eva_unit01.lance_thrust");
    private static final RawAnimation ANIM_PRONE_MELEE = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_melee");
    private static final RawAnimation ANIM_PRONE_MELEE_LEFT = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_melee_left");
    private static final RawAnimation ANIM_PRONE_KNIFE = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_knife");
    private static final RawAnimation ANIM_PRONE_KNIFE_HEAVY = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_knife_heavy");
    private static final RawAnimation ANIM_PRONE_LANCE_THRUST = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_lance_thrust");
    private static final RawAnimation ANIM_PRONE_SMASH = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_smash");
    private static final RawAnimation ANIM_CROUCH_MELEE = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_melee");
    private static final RawAnimation ANIM_CROUCH_MELEE_LEFT = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_melee_left");
    private static final RawAnimation ANIM_CROUCH_KNIFE = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_knife");
    private static final RawAnimation ANIM_CROUCH_KNIFE_HEAVY = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_knife_heavy");
    private static final RawAnimation ANIM_CROUCH_LANCE_THRUST = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_lance_thrust");
    private static final RawAnimation ANIM_CROUCH_SMASH = RawAnimation.begin().thenPlay("animation.eva_unit01.crouch_smash");
    private static final RawAnimation ANIM_PRONE_KNIFE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.prone_knife_ready");
    private static final RawAnimation ANIM_PRONE_LANCE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.prone_lance_ready");
    private static final RawAnimation ANIM_SMASH = RawAnimation.begin().thenPlay("animation.eva_unit01.smash");
    private static final RawAnimation ANIM_CANNON_FIRE = RawAnimation.begin().thenPlay("animation.eva_unit01.cannon_fire");
    private static final RawAnimation ANIM_PRONE_CANNON_FIRE = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_cannon_fire");
    private static final RawAnimation ANIM_RIFLE_FIRE = RawAnimation.begin().thenPlay("animation.eva_unit01.rifle_fire");
    private static final RawAnimation ANIM_PRONE_RIFLE_FIRE = RawAnimation.begin().thenPlay("animation.eva_unit01.prone_rifle_fire");
    private static final RawAnimation ANIM_LAND = RawAnimation.begin().thenPlay("animation.eva_unit01.land");
    private static final RawAnimation ANIM_STOMP = RawAnimation.begin().thenPlay("animation.eva_unit01.stomp");
    private static final RawAnimation ANIM_ACTIVATION = RawAnimation.begin().thenPlay("animation.eva_unit01.activation");
    private static final RawAnimation ANIM_VISUAL_IDLE = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_idle");
    private static final RawAnimation ANIM_VISUAL_WALK = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_walk_contact");
    private static final RawAnimation ANIM_VISUAL_RUN = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_run_contact");
    private static final RawAnimation ANIM_VISUAL_JUMP = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_jump");
    private static final RawAnimation ANIM_VISUAL_FALL = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_fall");
    private static final RawAnimation ANIM_VISUAL_CROUCH_WALK = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_crouch_walk");
    private static final RawAnimation ANIM_VISUAL_CRAWL = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_crawl");
    private static final RawAnimation ANIM_VISUAL_KNIFE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_knife_ready");
    private static final RawAnimation ANIM_VISUAL_LANCE_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_lance_ready");
    private static final RawAnimation ANIM_VISUAL_KNIFE_WINDUP = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_knife_windup");
    private static final RawAnimation ANIM_VISUAL_KNIFE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_knife_contact");
    private static final RawAnimation ANIM_VISUAL_KNIFE_RECOVERY = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_knife_recovery");
    private static final RawAnimation ANIM_VISUAL_KNIFE_HEAVY_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_knife_heavy_contact");
    private static final RawAnimation ANIM_VISUAL_LANCE_WINDUP = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_lance_windup");
    private static final RawAnimation ANIM_VISUAL_LANCE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_lance_contact");
    private static final RawAnimation ANIM_VISUAL_LANCE_RECOVERY = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_lance_recovery");
    private static final RawAnimation ANIM_VISUAL_CANNON = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_cannon");
    private static final RawAnimation ANIM_VISUAL_RIFLE = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_rifle");
    private static final RawAnimation ANIM_VISUAL_CROUCH_KNIFE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_crouch_knife_contact");
    private static final RawAnimation ANIM_VISUAL_PRONE_KNIFE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_prone_knife_contact");
    private static final RawAnimation ANIM_VISUAL_CROUCH_LANCE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_crouch_lance_contact");
    private static final RawAnimation ANIM_VISUAL_PRONE_LANCE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_prone_lance_contact");
    private static final RawAnimation ANIM_VISUAL_N2_READY = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_n2_ready");
    private static final RawAnimation ANIM_VISUAL_RIFLE_WALK_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_rifle_walk_contact");
    private static final RawAnimation ANIM_VISUAL_CROUCH_RIFLE_CONTACT = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_crouch_rifle_contact");
    private static final RawAnimation ANIM_VISUAL_PRONE_RIFLE = RawAnimation.begin().thenLoop("animation.eva_unit01.visual_prone_rifle");
    private static final RawAnimation ANIM_BERSERK_ROAR = RawAnimation.begin().thenPlay("animation.eva_unit01.berserk_roar");
    private static final RawAnimation ANIM_BERSERK_RUN = RawAnimation.begin().thenLoop("animation.eva_unit01.berserk_run");
    private static final RawAnimation ANIM_BERSERK_CLAW_R = RawAnimation.begin().thenPlay("animation.eva_unit01.berserk_claw_r");
    private static final RawAnimation ANIM_BERSERK_CLAW_L = RawAnimation.begin().thenPlay("animation.eva_unit01.berserk_claw_l");
    private static final RawAnimation ANIM_BERSERK_POUNCE = RawAnimation.begin().thenPlay("animation.eva_unit01.berserk_pounce");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    private boolean chargingHeld;
    private boolean berserkTargetRestorePendingR53;
    private UUID berserkRestoreTargetR53;
    private BlockPos berserkRestoreTargetBlockR53;
    private long berserkRestoreGenerationR53 = -1;
    private int meleeCooldown;
    private int meleeInputBufferTicks;
    private int ordinaryAttackVisualTicks;
    private int ordinaryAttackComboStage = -1;
    private boolean gameplayOrdinaryContactR32;
    private final com.projectseele.combat.EvaContactHitsR45 ordinaryAcceptedTargetsR45=new com.projectseele.combat.EvaContactHitsR45();
    private int ordinaryAttackComboGraceTicks;
    private int ordinaryAttackElapsedTicks;
    private float ordinaryAttackDurationAtStart;
    private int ordinaryAttackRootStage;
    private int pendingOrdinaryContactTicks;
    private int pendingOrdinaryContactStage = -1;
    private int smashCooldown;
    private int heavyTicks, heavyDuration, heavyElapsed;
    private boolean heavyContact, queuedHeavy, queuedMeleeAfterHeavy, queuedKickAfterHeavy;
    static final int RECOVERY_INPUT_BUFFER_TICKS_R51=8;
    private UUID queuedHeavyPilotR51;
    private int queuedHeavyWeaponR51;
    private int queuedHeavyStanceR51;
    private long queuedHeavyUntilR51,queuedHeavyWallUntilR51;
    private RecoveryInputStampR51 queuedHeavyStampR51;
    private enum LegacyRecoveryQueueR51 { MELEE, HEAVY_MELEE, HEAVY_KICK, KNIFE, KICK_MELEE, MELEE_KICK }
    private record RecoveryStrikeInputR51(UUID pilot,int weapon,int stance,RecoveryInputStampR51 stamp,long until,long wallUntil) {}
    private final java.util.EnumMap<LegacyRecoveryQueueR51,RecoveryStrikeInputR51> legacyRecoveryInputsR51=
            new java.util.EnumMap<>(LegacyRecoveryQueueR51.class);
    private int stompCooldown;
    private int kickVisualTicks;
    private int kickElapsedTicks;
    private float kickDurationAtStart;
    private Vec3 liveCombatRootPrevious = Vec3.ZERO;
    private int pendingKickContactTicks;
    private boolean kickContactR60;
    private Vec3 kickPreviousFootR60;
    private boolean strikeAngelsOnlyR60;
    private int ordinaryAfterKickBufferTicks;
    private int kickAfterOrdinaryBufferTicks;
    private int knifeVisualTicks;
    private int pendingKnifeContactTicks;
    private int queuedKnifeInput = -1;
    private int knifeElapsedTicks;
    private float knifeDurationAtStart;
    private boolean knifeReverseMotion;
    /** R64: which knife blow is in hand (EvaGameplayMotionR32.knifeClip). */
    private int knifeKindR64;
    private int rifleCooldown;
    private boolean leftSwing;
    private int atRegenDelay;
    private int jumpCooldown;
    /** R64 (EvaLeapR64): on the side that moves the body, the fastest it has fallen since it left the ground (blocks a tick) and the ticks its keys are still unheard after a hard landing; on the server, the ticks it may not strike or jump again. */
    private double leapFallR64;
    private int leapStunR64,leapLockR64,leapAirTicksR64;
    /** R64 (EvaLeapR64), on the side that moves the body: where it was a tick ago, whether it is off the ground, and the speed over the ground it left with (blocks a tick). */
    private double leapAtXR64,leapAtZR64,leapCarryR64,leapLandedAtR64;
    private boolean leapFlyingR64;
    private int jumpBufferTicks;
    private int groundedGraceTicks;
    private int lastJumpRequestId = Integer.MIN_VALUE;
    private boolean crouchingDimensions;
    private boolean proneDimensions;
    private boolean wasAirborne;
    private int serverAirborneTicks;
    private boolean explicitJumpInProgress;
    private boolean explicitJumpObservedAirborne;
    private int explicitJumpAuthorizationTicks;
    private boolean pilotMovementRequested;
    public boolean pilotLocomotionRequestedR45(){return pilotMovementRequested;}
    private int clientMeleeSequence;
    private int clientMeleeStartTick = -1000;
    private int clientMeleeWeapon = -1;
    private boolean clientMeleeLeft;
    private int clientOrdinaryAttackStage = -1;
    private int clientSmashSequence;
    private int clientSmashStartTick = -1000;
    private int clientSmashWeapon = -1;
    private int clientKickSequence;
    private int clientKickStartTick = -1000;
    private float clientActionPhasePrevious;
    private float clientActionPhase;
    private int clientActionPhaseTick;
    private int clientRootFamily = -1;
    private int clientRootSequence = -1;
    private Vec3 clientRootPrevious = Vec3.ZERO;
    private int clientJumpSequence;
    private boolean clientJumpImpulsePending;
    private boolean clientExplicitJumpInProgress;
    private boolean clientExplicitJumpObservedAirborne;
    private int clientExplicitJumpAuthorizationTicks;
    private double clientAirborneStartY;
    /** Client-only filtered locomotion signals; never used for hit detection. */
    private double clientVisualHorizontalSpeed;
    private double clientVisualVerticalSpeed;
    private boolean clientVisualMoving;
    private int dogmaGripRequestR66 = Integer.MIN_VALUE;
    private long dogmaGripHintR66;
    int dogmaDirectionR66;
    /** Ticks the chassis has stood at the end of a shaft climb, still held (0: not there). */
    int dogmaSettleR66;
    /** Server: where the chassis stood, and how it was turned, as it began to draw the lance (null: nowhere on record). */
    Vec3 lanceDrawFromR66;
    float lanceDrawYawR66;
    long dogmaInputUntilR66;
    private boolean clientVisualAirborne;
    private boolean clientVisualAscending;
    private int clientVisualGroundTicks;
    private int clientVisualAirTicks;
    private boolean clientVisualRunning;
    private int clientVisualRunReleaseTicks;
    private int clientBaseAnimationSelection = Integer.MIN_VALUE;
    @Nullable
    private BlockPos launchBedPos;
    private int launchCarrierY = NO_LAUNCH_CARRIER;
    private boolean launchContinuousRoute;
    /** A locked carrier may not move until the operations console releases it. */
    private boolean launchCommandReleased;
    private boolean launchRecoveryPending;
    private int launchPassengerRestoreGraceTicks;
    private float launchLockedYaw;
    @Nullable
    private ResourceKey<Level> sortieDestinationDimension;
    @Nullable
    private BlockPos sortieDestinationBed;
    @Nullable
    private BlockPos sortieParkingBed;
    private int berserkRecoveryTicks;
    private int berserkAttackCooldown;
    private int berserkTargetSearchCooldown;
    private int berserkPounceVisualCooldown;
    private int berserkPatternR37;
    @Nullable
    private UUID lockedEntryPlugUuid;
    private Vec3 autonomousInputR30=Vec3.ZERO;
    private long autonomousInputAtR30=Long.MIN_VALUE;
    private boolean entryPlugLinkFaultLogged;

    public EvaUnit01Entity(EntityType<? extends EvaUnit01Entity> type, Level level)
    {
        super(type, level);
        // One stride onto a ledge up to a sixth of its height, as a person
        // steps onto a stair. The front sole is set on the ledge and the drawn
        // body rises onto it (EvaStepSmoothingR57); taller ledges are climbed
        // with Space.
        this.setMaxUpStep(STEP_UP-1F);
    }

    /**
     * What the body steps up in a stride (blocks): maxUpStep and the step attribute's one. R66 (the owner,
     * 2026-12-03): 21 until then, and a Unit walking at a building of five storeys went up onto its roof; a wood
     * does not need it (its trees are walked through, EvaObstacleCollision.tree). EvaFieldActionsR45 climbs
     * from here up.
     */
    public static final float STEP_UP=10F;

    public static AttributeSupplier.Builder createAttributes()
    {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 300.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.42D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.ATTACK_DAMAGE, 12.0D)
                .add(ForgeMod.STEP_HEIGHT_ADDITION.get(), 1.0D)
                .add(ForgeMod.ENTITY_GRAVITY.get(), AIRFRAME_GRAVITY);
    }

    @Override
    protected void defineSynchedData()
    {
        super.defineSynchedData();
        EvaDogmaClimbR66.define(this.entityData);
        EvaLanceDrawR66.define(this.entityData);
        FIRST_BATTLE.define(this.entityData);
        EvaDorsalMechanism.define(this.entityData);
        EvaTerrainSupport.define(this.entityData);
        EvaShutdownR30.define(this.entityData);
        EvaAirTransportR31.define(this.entityData);
        EvaMechanicalFrameR52.define(this.entityData);
        EvaGameplayMotionR32.define(this.entityData);
        EvaSprintR50.define(this.entityData);
        EvaMotionModelR64.define(this.entityData);
        EvaCombatModelR64.define(this.entityData);
        EvaRowClockR64.define(this.entityData);
        EvaWeaponHandlingR45.define(this.entityData);
        EvaCombatSupportR33.define(this.entityData);
        EvaBerserkMotionR34.define(this.entityData);
        EvaBayRepairR33.define(this.entityData);
        EvaCombatR31.define(this.entityData);
        EvaCapturedLocomotionR44.define(this.entityData);
        this.entityData.define(MECHANICAL_REVISION_R30,0);
        this.entityData.define(DATA_WEAPON, WEAPON_KNIFE);
        this.entityData.define(DATA_ARMAMENT_MASK, this.intrinsicArmamentMask());
        this.entityData.define(DATA_AT_ON, false);
        this.entityData.define(DATA_AT_ENERGY, AT_FIELD_MAX);
        this.entityData.define(DATA_MISSION_SHIELD_R45, false);
        this.entityData.define(DATA_CANNON_CHARGE, 0);
        this.entityData.define(DATA_CANNON_COOLDOWN, 0);
        this.entityData.define(DATA_CANNON_AIM_PITCH, 0.0F);
        this.entityData.define(DATA_RIFLE_CROUCH,0F);this.entityData.define(DATA_RIFLE_PRONE,0F);
        this.entityData.define(DATA_RIFLE_READY,0F);this.entityData.define(DATA_RIFLE_RECOIL,0F);
        this.entityData.define(DATA_RIFLE_SIGHT_R45,0F);
        this.entityData.define(DATA_RIFLE_GAIT,0F);this.entityData.define(DATA_RIFLE_MOVE,0F);this.entityData.define(DATA_RIFLE_RUN,0F);
        this.entityData.define(DATA_RIFLE_STANCE,0F);
        this.entityData.define(DATA_N2_ARM_TICKS, 0);
        this.entityData.define(DATA_CROUCHING, false);
        this.entityData.define(DATA_SPRINTING, false);
        this.entityData.define(DATA_PRONE, false);
        this.entityData.define(DATA_FIXED_CANNON_R52,-1);this.entityData.define(DATA_FIXED_CANNON_OPERATING_R52,false);this.entityData.define(DATA_FIXED_CANNON_RANGE_R52,0F);this.entityData.define(DATA_FIXED_CANNON_UUID_R52,java.util.Optional.empty());
        this.entityData.define(DATA_CRUCIFIED, false);
        this.entityData.define(DATA_MELEE_LEFT, false);
        this.entityData.define(DATA_MELEE_SEQUENCE, 0);
        this.entityData.define(DATA_ORDINARY_ATTACK_STAGE, -1);
        this.entityData.define(DATA_SMASH_SEQUENCE, 0);
        this.entityData.define(DATA_KICK_SEQUENCE, 0);
        this.entityData.define(DATA_KICK_ACTIVE, false);
        this.entityData.define(DATA_HEAVY_ACTIVE, false);
        this.entityData.define(DATA_KNIFE_TYPE, -1);
        this.entityData.define(DATA_LIVE_ACTION_PHASE, 0.0F);
        this.entityData.define(DATA_JUMP_SEQUENCE, 0);
        this.entityData.define(DATA_ACTIVATION_TICKS, 0);
        this.entityData.define(DATA_ENTRY_PLUG_INSERTED, false);
        this.entityData.define(DATA_NERV_LOGISTICS_LOCKED, false);
        this.entityData.define(DATA_NERV_LOGISTICS_YAW, SILO_BAY_YAW);
        this.entityData.define(DATA_CARRIER_RISE_R26,0F);
        this.entityData.define(DATA_VISUAL_POSE, VISUAL_NORMAL);
        this.entityData.define(DATA_LAUNCH_PHASE, LAUNCH_IDLE);
        this.entityData.define(DATA_LAUNCH_TICKS, 0);
        this.entityData.define(DATA_RECOVERY_RACK_R39, false);
        this.entityData.define(DATA_CARRIER_FRAME_R39, false);
        this.entityData.define(DATA_CARRIER_MOTION_ACTIVE, false);
        this.entityData.define(DATA_CARRIER_MOTION_START, 0);
        this.entityData.define(DATA_CARRIER_MOTION_DURATION, 1);
        this.entityData.define(DATA_TV_PERSONNEL_CLOCK_HELD_R44, false);
        this.entityData.define(DATA_TV_PERSONNEL_FROZEN_R44, "0,0,0");
        this.entityData.define(DATA_TV_PERSONNEL_ELAPSED_R44,0);
        this.entityData.define(DATA_TV_PERSONNEL_SESSION_R44,"0");
        this.entityData.define(DATA_CARRIER_FROM_X, 0.0F);
        this.entityData.define(DATA_CARRIER_FROM_Y, 0.0F);
        this.entityData.define(DATA_CARRIER_FROM_Z, 0.0F);
        this.entityData.define(DATA_CARRIER_TO_X, 0.0F);
        this.entityData.define(DATA_CARRIER_TO_Y, 0.0F);
        this.entityData.define(DATA_CARRIER_TO_Z, 0.0F);
        this.entityData.define(DATA_POWER_TICKS, 0);
        this.entityData.define(DATA_POWERED_VISUAL_R46, false);
        this.entityData.define(DATA_CARRIER_POWER_CONNECTED_R53, false);
        this.entityData.define(DATA_UMBILICAL_STATE_R66, UmbilicalRulesR66.NONE);
        this.entityData.define(DATA_UMBILICAL_SOCKET_R66, java.util.Optional.empty());
        this.entityData.define(DATA_UMBILICAL_HINT_R66, java.util.Optional.empty());
        this.entityData.define(DATA_CABLE_USED_R66, 0);
        this.entityData.define(DATA_POWER_DRAIN_R66, UmbilicalRulesR66.DRAIN_WINDOW);
        this.entityData.define(DATA_PILOT_SYNCHRONIZATION, 40.0F);
        this.entityData.define(STORY_BASE, 41.3F);
        this.entityData.define(BERSERK_ENTRY_RATIO, 41.3F);
        this.entityData.define(BERSERK_TRANSITION, 0L);
        this.entityData.define(RECOVERY_END, 0L);
        this.entityData.define(SHOCK_END, 0L);
        this.entityData.define(DATA_BERSERK, false);
        this.entityData.define(DATA_BERSERK_TICKS, 0);
        this.entityData.define(DATA_MOTION_LAB_PHYSICS_PREVIEW, 0);
        this.entityData.define(DATA_MOTION_LAB_ACTIVE, false);
        this.entityData.define(DATA_MOTION_LAB_RUNNING, false);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        MobSpawnType reason, @Nullable SpawnGroupData spawnData,
                                        @Nullable CompoundTag dataTag)
    {
        if (SeeleConfig.COMMON_SPEC.isLoaded())
        {
            this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(SeeleConfig.EVA_MAX_HEALTH.get());
            this.setHealth(this.getMaxHealth());
        }
        this.entityData.set(DATA_AT_ENERGY, this.getAtFieldCapacity());
        this.entityData.set(DATA_POWER_TICKS, 0);
        return super.finalizeSpawn(level, difficulty, reason, spawnData, dataTag);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        FIRST_BATTLE.save(this,tag);
        EvaShutdownR30.save(this,tag);
        EvaAirTransportR31.save(this,tag);
        EvaMechanicalFrameR52.save(this,tag);
        EvaDorsalMechanism.save(this,tag);
        tag.putInt("SeeleWeapon", this.getWeapon());
        tag.putInt("SeeleArmamentMask", this.getArmamentMask());
        tag.putInt("SeeleWeaponCustodyVersion", 47);
        tag.putBoolean("SeeleCrucified", this.isCrucified());
        tag.putBoolean("SeeleEntryPlugInserted", this.isEntryPlugInserted());
        if (this.lockedEntryPlugUuid != null)
        {
            tag.putUUID("SeeleLockedEntryPlug", this.lockedEntryPlugUuid);
        }
        tag.putBoolean("SeeleNervLogisticsLocked", this.isNervLogisticsLocked());
        var stance = new CompoundTag();
        stance.putBoolean("Crouching", this.isPilotCrouching());
        stance.putBoolean("Prone", this.isPilotProne());
        stance.putFloat("CrouchBlend", this.entityData.get(DATA_RIFLE_CROUCH));
        stance.putFloat("ProneBlend", this.entityData.get(DATA_RIFLE_PRONE));
        stance.putFloat("Level", this.entityData.get(DATA_RIFLE_STANCE));
        stance.putFloat("Velocity", this.rifleStanceVelocity);
        tag.put("SeeleOrdinaryStanceR53", stance);
        tag.putFloat("SeeleNervLogisticsYaw", this.entityData.get(DATA_NERV_LOGISTICS_YAW));
        tag.putInt("SeelePowerTicks", this.getPowerTicks());
        tag.putBoolean("SeeleBatterySession",this.batterySessionArmed);
        tag.putFloat("SeeleCarrierRise",this.entityData.get(DATA_CARRIER_RISE_R26));
        this.umbilicalR66.save(tag);
        tag.putFloat("SeelePilotSynchronization", this.getPilotSynchronization());
        tag.putBoolean("SeeleBerserk", this.isBerserk());
        EvaBerserkMotionR34.save(this,tag);
        tag.putInt("SeeleBerserkTicks", this.getBerserkTicks());
        tag.putInt("SeeleBerserkRecoveryTicks", this.berserkRecoveryTicks);
        if (isBerserk() || berserkRecoveryTicks > 0) {
            tag.putLong("BerserkPhaseAge", (long) berserkPhaseAge(0));
            tag.putFloat("BerserkEntryRatio", entityData.get(BERSERK_ENTRY_RATIO));
        }
        tag.putInt("SyncShockLeft", (int) Math.max(0, entityData.get(SHOCK_END) - level().getGameTime()));
        if(this.isBerserk())
        {
            UUID targetId=this.berserkRestoreTargetR53;
            BlockPos targetBlock=this.berserkRestoreTargetBlockR53;
            long generation=this.berserkRestoreGenerationR53;
            if(this.getTarget() instanceof Angel&&this.getTarget().isAlive())
            {
                targetId=this.getTarget().getUUID();targetBlock=this.getTarget().blockPosition();generation=-1;
                if(this.level() instanceof ServerLevel server)
                {
                    var campaign=com.projectseele.world.TvCampaignSavedData.get(server);
                    if(this.originalBerserkEncounterR53(campaign)&&targetId.equals(campaign.angel))generation=campaign.generationR43;
                }
            }
            if(targetId!=null)
            {
                tag.putUUID("SeeleBerserkTargetR53",targetId);
                if(targetBlock!=null)tag.putLong("SeeleBerserkTargetBlockR53",targetBlock.asLong());
                tag.putLong("SeeleBerserkTargetGenerationR53",generation);
            }
        }
        if (this.sortieDestinationDimension != null && this.sortieDestinationBed != null)
        {
            tag.putString("SeeleSortieDimension",
                    this.sortieDestinationDimension.location().toString());
            tag.putLong("SeeleSortieBed", this.sortieDestinationBed.asLong());
            if (this.sortieParkingBed != null)
            {
                tag.putLong("SeeleSortieParkingBed", this.sortieParkingBed.asLong());
            }
        }
        if (this.isLaunchSequenceActive() && this.launchBedPos != null)
        {
            tag.putInt("SeeleLaunchPhase", this.getLaunchPhase());
            tag.putInt("SeeleLaunchTicks", this.getLaunchTicks());
            tag.putInt("SeeleActivationTicks", this.getActivationTicks());
            tag.putLong("SeeleLaunchBed", this.launchBedPos.asLong());
            tag.putFloat("SeeleLaunchYaw", this.launchLockedYaw);
            tag.putBoolean("SeeleLaunchContinuous", this.launchContinuousRoute);
            tag.putBoolean("SeeleLaunchCommandReleased", this.launchCommandReleased);
            if (this.launchCarrierY != NO_LAUNCH_CARRIER)
            {
                tag.putInt("SeeleLaunchCarrierY", this.launchCarrierY);
            }
        }
        this.saveTvPersonnelClockR44(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        EvaDorsalMechanism.load(this,tag);
        var gravity=this.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if(gravity!=null&&(Math.abs(gravity.getBaseValue()-.08D)<.000001D||Math.abs(gravity.getBaseValue()-.18D)<.000001D||Math.abs(gravity.getBaseValue()-.32D)<.000001D))
            gravity.setBaseValue(AIRFRAME_GRAVITY);
        int intrinsicMask = this.intrinsicArmamentMask();
        int savedWeapon = tag.contains("SeeleWeapon")
                ? EvaEquipmentPolicyR45.normalized(tag.getInt("SeeleWeapon"),this.getUnitVariant(),this.isExperimentalUnit())
                : WEAPON_KNIFE;
        int savedMask = tag.contains("SeeleArmamentMask")
                ? tag.getInt("SeeleArmamentMask") : intrinsicMask;
        // Phase-one armament buildings issue only the TV Pallet Rifle.  Keep
        // built-in equipment unconditionally and preserve that one external
        // entitlement across a legitimate world/server reload.
        // The lance drawn out of Lilith stays with the Unit that drew it.
        int restoredMask = intrinsicMask | (savedMask & ARMAMENT_MASK_RIFLE);
        if(tag.getInt("SeeleWeaponCustodyVersion")>=47&&!this.isExperimentalUnit())
        {
            if(this.getUnitVariant()==UNIT_02)restoredMask|=savedMask&ARMAMENT_MASK_SWORD_R45;
            if(this.getUnitVariant()==UNIT_00)restoredMask|=savedMask&ARMAMENT_MASK_SHIELD_R45;
        }
        restoredMask = com.projectseele.world.TvMissionEquipmentR45.restoreCannonMask(this,restoredMask);
        // Only a lance drawn from Lilith survives a reload; older all-weapon lab masks never restore one.
        if(this.getPersistentData().getBoolean(LONGINUS_FROM_LILITH_R66))restoredMask|=1<<WEAPON_LANCE;
        if ((restoredMask & (1 << savedWeapon)) == 0
                || !EvaEquipmentResourcesR45.ready(this,savedWeapon))
        {
            savedWeapon = WEAPON_KNIFE;
        }
        this.entityData.set(DATA_MISSION_SHIELD_R45,com.projectseele.world.TvMissionEquipmentR45.shieldAuthorized(this));
        this.getPersistentData().putBoolean("TvMissionCannonAppliedR45",com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this));
        this.entityData.set(DATA_ARMAMENT_MASK, restoredMask);
        this.entityData.set(DATA_WEAPON, savedWeapon);
        boolean crucified = tag.getBoolean("SeeleCrucified");
        this.entityData.set(DATA_CRUCIFIED, crucified);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED,
                tag.getBoolean("SeeleEntryPlugInserted"));
        this.lockedEntryPlugUuid = tag.hasUUID("SeeleLockedEntryPlug")
                ? tag.getUUID("SeeleLockedEntryPlug") : null;
        this.entryPlugLinkFaultLogged = false;
        this.entityData.set(DATA_NERV_LOGISTICS_LOCKED,
                tag.getBoolean("SeeleNervLogisticsLocked"));
        this.entityData.set(DATA_NERV_LOGISTICS_YAW,
                tag.contains("SeeleNervLogisticsYaw") ? tag.getFloat("SeeleNervLogisticsYaw") : this.getYRot());
        this.entityData.set(DATA_POWER_TICKS, tag.contains("SeelePowerTicks")
                ? Mth.clamp(tag.getInt("SeelePowerTicks"), 0, this.getPowerCapacityTicks())
                : 0);
        this.entityData.set(DATA_PILOT_SYNCHRONIZATION,
                tag.contains("SeelePilotSynchronization")
                        ? Mth.clamp(tag.getFloat("SeelePilotSynchronization"), 0.0F,
                                EvaPilotData.maxSynchronization())
                        : EvaPilotData.initialSynchronization());
        boolean savedBerserk = tag.getBoolean("SeeleBerserk")
                && this.getUnitVariant() == UNIT_01;
        this.entityData.set(DATA_BERSERK, savedBerserk);
        this.berserkTargetRestorePendingR53=savedBerserk;
        this.berserkRestoreTargetR53=savedBerserk&&tag.hasUUID("SeeleBerserkTargetR53")?tag.getUUID("SeeleBerserkTargetR53"):null;
        this.berserkRestoreTargetBlockR53=savedBerserk&&tag.contains("SeeleBerserkTargetBlockR53")?BlockPos.of(tag.getLong("SeeleBerserkTargetBlockR53")):null;
        this.berserkRestoreGenerationR53=tag.contains("SeeleBerserkTargetGenerationR53")?tag.getLong("SeeleBerserkTargetGenerationR53"):-1;
        EvaBerserkMotionR34.load(this,tag);
        this.entityData.set(DATA_BERSERK_TICKS, savedBerserk
                ? Math.max(1, tag.getInt("SeeleBerserkTicks")) : 0);
        this.berserkRecoveryTicks = Math.max(0,
                tag.getInt("SeeleBerserkRecoveryTicks"));
        long now = level().getGameTime();
        long phaseAge = tag.contains("BerserkPhaseAge") ? tag.getLong("BerserkPhaseAge") : 80L;
        entityData.set(BERSERK_TRANSITION, now - Math.max(0, phaseAge));
        entityData.set(RECOVERY_END, now + berserkRecoveryTicks);
        entityData.set(SHOCK_END, now + Mth.clamp(tag.getInt("SyncShockLeft"), 0, 100));
        if (tag.contains("BerserkEntryRatio")) entityData.set(BERSERK_ENTRY_RATIO, tag.getFloat("BerserkEntryRatio"));
        if (level() instanceof ServerLevel server) updateStoryBase(server);
        // R66: the flag now means "the battery was set by a cage, a rack or the first boarding". Before R66 it fell
        // with every exit, so an older save's charged battery counts as set and is not refilled on boarding.
        this.batterySessionArmed=tag.getBoolean("SeeleBatterySession")
                ||!tag.contains(UmbilicalRulesR66.TAG)&&this.getPowerTicks()>0;
        this.entityData.set(DATA_CARRIER_RISE_R26,tag.getFloat("SeeleCarrierRise"));
        this.umbilicalR66.load(tag);
        ResourceLocation sortieLocation = tag.contains("SeeleSortieDimension")
                ? ResourceLocation.tryParse(tag.getString("SeeleSortieDimension")) : null;
        this.sortieDestinationDimension = sortieLocation == null ? null
                : ResourceKey.create(Registries.DIMENSION, sortieLocation);
        this.sortieDestinationBed = this.sortieDestinationDimension != null
                && tag.contains("SeeleSortieBed")
                ? BlockPos.of(tag.getLong("SeeleSortieBed")) : null;
        this.sortieParkingBed = this.sortieDestinationDimension != null
                && tag.contains("SeeleSortieParkingBed")
                ? BlockPos.of(tag.getLong("SeeleSortieParkingBed")) : null;
        int phase = tag.getInt("SeeleLaunchPhase");
        if (phase >= LAUNCH_LOCKED && phase <= LAUNCH_CLEAR && tag.contains("SeeleLaunchBed"))
        {
            this.launchBedPos = BlockPos.of(tag.getLong("SeeleLaunchBed"));
            this.entityData.set(DATA_LAUNCH_PHASE, phase);
            this.entityData.set(DATA_LAUNCH_TICKS, Math.max(0, tag.getInt("SeeleLaunchTicks")));
            this.entityData.set(DATA_ACTIVATION_TICKS, Math.max(0, tag.getInt("SeeleActivationTicks")));
            this.launchCarrierY = tag.contains("SeeleLaunchCarrierY")
                    ? tag.getInt("SeeleLaunchCarrierY")
                    : Mth.floor(this.getY()) - 1;
            this.launchRecoveryPending = phase == LAUNCH_ASCENT;
            this.launchPassengerRestoreGraceTicks = LAUNCH_PASSENGER_RESTORE_GRACE_TICKS;
            this.launchLockedYaw = tag.contains("SeeleLaunchYaw")
                    ? tag.getFloat("SeeleLaunchYaw") : this.getYRot();
            this.launchContinuousRoute = tag.getBoolean("SeeleLaunchContinuous");
            // Legacy saves already moving through a shaft may resume, but a
            // unit restored on the launch bed must still wait for command.
            this.launchCommandReleased = tag.contains("SeeleLaunchCommandReleased")
                    ? tag.getBoolean("SeeleLaunchCommandReleased")
                    : phase != LAUNCH_LOCKED;
            this.setNoGravity(true);
        }
        else
        {
            // No launch tag is the normal case. Do not call reset here: that
            // would erase a deliberate vanilla NoGravity flag on every EVA
            // simply because the world was reloaded.
            this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_IDLE);
            this.entityData.set(DATA_LAUNCH_TICKS, 0);
            this.launchBedPos = null;
            this.launchCarrierY = NO_LAUNCH_CARRIER;
            this.launchContinuousRoute = false;
            this.launchCommandReleased = false;
            this.launchRecoveryPending = false;
            this.launchPassengerRestoreGraceTicks = 0;
            this.launchLockedYaw = this.getYRot();
            if (crucified)
            {
                this.setNoGravity(true);
            }
        }
        // Ordinary low postures used to reload as standing. This changed both
        // the visible body and its collision hull underneath low structures.
        // Mechanical custody keeps its separate captured-pose authority.
        if(tag.contains("SeeleOrdinaryStanceR53", net.minecraft.nbt.Tag.TAG_COMPOUND))
        {
            var stance = tag.getCompound("SeeleOrdinaryStanceR53");
            boolean prone = stance.getBoolean("Prone");
            boolean crouch = !prone && stance.getBoolean("Crouching");
            float target = prone ? 3F : crouch ? 1F : 0F;
            float level = stance.getFloat("Level");
            float cb = stance.getFloat("CrouchBlend"), pb = stance.getFloat("ProneBlend");
            float velocity = stance.getFloat("Velocity");
            this.entityData.set(DATA_PRONE, prone);
            this.entityData.set(DATA_CROUCHING, crouch);
            this.entityData.set(DATA_RIFLE_STANCE, Float.isFinite(level) ? Mth.clamp(level,0,3) : target);
            this.entityData.set(DATA_RIFLE_CROUCH, Float.isFinite(cb) ? Mth.clamp(cb,0,1) : crouch ? 1F : 0F);
            this.entityData.set(DATA_RIFLE_PRONE, Float.isFinite(pb) ? Mth.clamp(pb,0,1) : prone ? 1F : 0F);
            this.rifleCrouchPrevious = this.entityData.get(DATA_RIFLE_CROUCH);
            this.riflePronePrevious = this.entityData.get(DATA_RIFLE_PRONE);
            this.rifleStanceVelocity = Float.isFinite(velocity) ? Mth.clamp(velocity,-.08F,.08F) : 0;
            this.rifleStanceInitialized = true;
            this.updatePoseDimensions();
        }
        FIRST_BATTLE.restore(this,tag);
        EvaShutdownR30.load(this,tag);
        EvaAirTransportR31.load(this,tag);
        EvaMechanicalFrameR52.load(this,tag);
        EvaCombatR31.clear(this);
        this.loadTvPersonnelClockR44(tag);
    }

    // ----- state accessors -----

    public int getWeapon()
    {
        return this.entityData.get(DATA_WEAPON);
    }
    public boolean hasFixedCannonR52(){return this.entityData.get(DATA_FIXED_CANNON_R52)>=0;}
    public boolean fixedCannonOperatingR52(){return this.entityData.get(DATA_FIXED_CANNON_OPERATING_R52);}
    public void fixedCannonRangeR52(float range){if(!this.level().isClientSide&&Float.isFinite(range)&&range>=64&&range<=4096)this.entityData.set(DATA_FIXED_CANNON_RANGE_R52,range);}
    public void bindFixedCannonR52(int actor,boolean operating)
    {if(!this.level().isClientSide){var gun=this.level().getEntity(actor);this.entityData.set(DATA_FIXED_CANNON_R52,actor);this.entityData.set(DATA_FIXED_CANNON_UUID_R52,gun instanceof YashimaCannonEntityR52?java.util.Optional.of(gun.getUUID()):java.util.Optional.empty());this.entityData.set(DATA_FIXED_CANNON_OPERATING_R52,actor>=0&&operating);}}
    public YashimaCannonEntityR52 fixedCannonBodyR52()
    {return this.level().getEntity(this.entityData.get(DATA_FIXED_CANNON_R52)) instanceof YashimaCannonEntityR52 gun&&this.entityData.get(DATA_FIXED_CANNON_UUID_R52).filter(gun.getUUID()::equals).isPresent()?gun:null;}
    public void suspendFixedCannonR52(){if(!this.level().isClientSide){this.chargingHeld=false;this.entityData.set(DATA_CANNON_CHARGE,0);if(this.getWeapon()==WEAPON_CANNON)this.selectWeapon(WEAPON_FISTS);}}
    public Vec3 fixedCannonAimTargetR52(LivingEntity pilot)
    {var gun=this.fixedCannonBodyR52();return pilot==this.getPilotEntity()&&gun!=null&&gun.muzzleR52()!=null?com.projectseele.world.TvYashimaStationR52.aimTargetR52(this,pilot,this.pilotAimDirection(pilot),this.effectiveCannonRangeR45()):null;}
    /** Actual seated original pilot adopts the existing full prone-cannon transition, without moving the airframe. */
    public boolean fixedCannonProneR52(LivingEntity pilot,boolean prone)
    {
        if(this.level().isClientSide||pilot==null||pilot!=this.getPilotEntity()||!this.hasFixedCannonR52()||this.isNervLogisticsLocked()
                ||this.isLaunchSequenceActive()||EvaAirTransportR31.active(this)||this.isFirstBattleActive()||EvaShutdownR30.disabled(this))return false;
        if(!prone&&(!this.fixedCannonOperatingR52()||com.projectseele.world.NervTraversalPolicyR53.strict((ServerLevel)this.level()))
                &&!this.hasStandingRoom())return false;
        if(prone&&!com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this))return false;
        if(this.getWeapon()!=WEAPON_CANNON)this.selectWeapon(WEAPON_CANNON);
        if(EvaWeaponHandlingR45.active(this)||this.hasLiveActionForRender(0))return false;
        if(this.isPilotProne()!=prone){this.cancelLiveActionsForStanceChange();this.entityData.set(DATA_PRONE,prone);this.updatePoseDimensions();}
        this.entityData.set(DATA_CROUCHING,false);this.entityData.set(DATA_SPRINTING,false);this.pilotMovementRequested=false;
        this.xxa=this.zza=0;this.autonomousInputR30=Vec3.ZERO;this.setDeltaMovement(0,this.getDeltaMovement().y,0);return true;
    }

    public int getArmamentMask()
    {
        return this.entityData.get(DATA_ARMAMENT_MASK);
    }

    /** Weapons physically built into the airframe rather than rack cargo. */
    private int intrinsicArmamentMask()
    {
        int mask = ARMAMENT_MASK_FISTS | ARMAMENT_MASK_KNIFE;
        if (this.getUnitVariant() == UNIT_00)
        {
            mask |= ARMAMENT_MASK_N2;
        }
        return mask;
    }

    private boolean armamentAvailable(int weapon)
    {
        if(weapon==WEAPON_CANNON&&this.hasFixedCannonR52()&&!this.fixedCannonOperatingR52())return false;
        int mask = this.getArmamentMask();
        return EvaEquipmentPolicyR45.allowed(weapon,this.getUnitVariant(),this.isExperimentalUnit())
                && (mask & (1 << weapon)) != 0
                && EvaEquipmentResourcesR45.ready(this,weapon);
    }

    private void selectWeapon(int weapon)
    {
        EvaSwordActionsR45.clear(this);
        this.cancelHeavyMotion();
        int safeWeapon = EvaEquipmentPolicyR45.normalized(weapon,this.getUnitVariant(),this.isExperimentalUnit());
        if(!EvaEquipmentResourcesR45.ready(this,safeWeapon))safeWeapon=WEAPON_KNIFE;
        this.entityData.set(DATA_WEAPON, safeWeapon);
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        if (safeWeapon != WEAPON_CANNON && safeWeapon != WEAPON_RIFLE)
        {
            this.entityData.set(DATA_CANNON_AIM_PITCH, 0.0F);
        }
        this.chargingHeld = false;
        this.meleeInputBufferTicks = 0;
        if (safeWeapon != WEAPON_FISTS)
        {
            this.cancelOrdinaryGroupCAttack();
            this.cancelSideKick();
        }
        if (safeWeapon != WEAPON_KNIFE)
        {
            this.cancelKnifeMotion();
        }
    }

    void commitHandledWeaponR45(int weapon){this.selectWeapon(weapon);}

    public int getPowerTicks()
    {
        return this.entityData.get(DATA_POWER_TICKS);
    }

    public float getPilotSynchronization()
    {
        return this.entityData.get(DATA_PILOT_SYNCHRONIZATION);
    }

    public boolean isBerserk()
    {
        return this.entityData.get(DATA_BERSERK);
    }

    public int getBerserkTicks()
    {
        return this.entityData.get(DATA_BERSERK_TICKS);
    }

    public int getBerserkRecoveryTicks()
    {
        return level().isClientSide ? (int) Math.max(0, entityData.get(RECOVERY_END) - level().getGameTime()) : berserkRecoveryTicks;
    }

    private static final EntityDataAccessor<Float> DATA_CARRIER_RISE_R26 = SynchedEntityData.defineId(EvaUnit01Entity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_CARRIER_POWER_CONNECTED_R53 =
            SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> STORY_BASE = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BERSERK_ENTRY_RATIO = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> BERSERK_TRANSITION = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> RECOVERY_END = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> SHOCK_END = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.LONG);
    static final EntityDataAccessor<Boolean> DOGMA_GRIP_R66 = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.BOOLEAN);
    /** The game time (as an int) at which the Unit began to draw the lance out of Lilith, and that Lilith's entity id. */
    static final EntityDataAccessor<Integer> LANCE_DRAW_START_R66 = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> LANCE_DRAW_LILITH_R66 = SynchedEntityData.defineId(EvaUnit01Entity.class, EntityDataSerializers.INT);
    private static final float LEGACY_SYNC = -2F;
    private float oldCarrierRiseR26;
    public void setRecoveryRackR39(boolean active){this.entityData.set(DATA_RECOVERY_RACK_R39,active);}
    public boolean recoveryRackR39(){return this.entityData.get(DATA_RECOVERY_RACK_R39);}
    public void setCarrierRiseProgress(float progress) { this.entityData.set(DATA_CARRIER_RISE_R26,Mth.clamp(progress,0,1)); }
    public float carrierRiseProgress(float partial) { var actor=EvaMechanicalFrameR52.originalCarrierControllerR52(this);if(actor!=null)return com.projectseele.world.NervOriginalCarrierR52.progress(actor,partial);if(EvaMechanicalFrameR52.hasOriginalCarrierControllerR52(this)&&!this.level().isClientSide)return Float.NaN;return Mth.lerp(partial,this.oldCarrierRiseR26,this.entityData.get(DATA_CARRIER_RISE_R26)); }

    public int getPowerCapacityTicks()
    {
        return SeeleConfig.COMMON_SPEC.isLoaded()
                ? SeeleConfig.EVA_POWER_CAPACITY_TICKS.get() : 6000;
    }

    public boolean isUmbilicalConnected()
    {
        if (this.isExperimentalUnit()) return false;
        return this.umbilicalStateR66() == UmbilicalRulesR66.CONNECTED || this.isCarrierPowerConnected();
    }

    private final EvaUmbilicalR66 umbilicalR66 = new EvaUmbilicalR66(this);

    /** R66: the Unit's umbilical cable (plug, jettison, cuts, length, drain). */
    public EvaUmbilicalR66 umbilicalR66() { return this.umbilicalR66; }

    /** R66: none, connected, purged or cut ({@link UmbilicalRulesR66}); the rack's own lead is not counted. */
    public byte umbilicalStateR66() { return this.entityData.get(DATA_UMBILICAL_STATE_R66); }

    /** R66: seconds the battery lasts at the last three seconds' drain (at most the economy time). */
    public float powerSecondsLeft()
    {
        return UmbilicalRulesR66.secondsLeft(this.getPowerTicks(),
                this.entityData.get(DATA_POWER_DRAIN_R66) / (float) UmbilicalRulesR66.DRAIN_WINDOW);
    }

    public boolean isCarrierPowerConnected()
    {
        // The EVA, rack and passenger packets arrive independently. Comparing
        // their client positions disconnects a powered gun during fast transfer.
        if (this.level().isClientSide)
        {
            return this.entityData.get(DATA_CARRIER_POWER_CONNECTED_R53);
        }
        boolean groundCustody=EvaMechanicalFrameR52.active(this)&&!EvaMechanicalFrameR52.flightCustody(this)&&!EvaMechanicalFrameR52.ballisticCustodyR52(this);
        if(com.projectseele.world.NervR50CarrierModeR53.enabled()&&(!EvaAirTransportR31.active(this)||groundCustody)&&!this.isBerserk()&&!this.isExperimentalUnit()&&this.isNervLogisticsLocked())
        {
            var rack=EvaMechanicalFrameR52.originalCarrierControllerR52(this);
            if(rack!=null&&this.carrierRiseProgress(1)>=.999F
                    &&com.projectseele.world.NervOriginalCarrierR52.actualRoot(rack,1).translation().distanceToSqr(this.position())<.25
                    &&(groundCustody||this.getY()<80||this.getLaunchPhase()==LAUNCH_ASCENT))return true;
        }
        return !EvaAirTransportR31.active(this) && !this.isBerserk() && !this.isExperimentalUnit() && this.isEntryPlugInserted()
                && this.getPilotEntity()!=null && this.isNervLogisticsLocked()
                && this.carrierRiseProgress(1)>=.999F
                && !(this.getY()>=80 && this.getLaunchPhase()!=LAUNCH_ASCENT);
    }

    private void syncPowerVisualsR53()
    {
        if (!this.level().isClientSide)
        {
            this.entityData.set(DATA_CARRIER_POWER_CONNECTED_R53, this.isCarrierPowerConnected());
            this.entityData.set(DATA_POWERED_VISUAL_R46, this.isPoweredOn());
        }
    }

    /** R66: the cable was cut. No longer lasting: any free socket takes it again. */
    public boolean isUmbilicalSevered()
    {
        return this.umbilicalStateR66() == UmbilicalRulesR66.CUT;
    }

    /**
     * Authoritative visual/mechanical power state. A charged battery alone
     * cannot animate an empty airframe: a seated entry plug is part of the
     * control circuit.
     */
    public boolean isPoweredOn()
    {
        // Passenger packets and entity metadata are delivered independently.
        // Observers must not infer the control circuit from a temporarily
        // missing nested pilot, especially outside that passenger's tracking range.
        if(this.level().isClientSide)return this.entityData.get(DATA_POWERED_VISUAL_R46);
        // Ground transfer and catapult motion reuse the cradle frame. Only
        // actual airlift custody suspends the powered control circuit.
        if(EvaAirTransportR31.active(this)
                &&(!EvaMechanicalFrameR52.active(this)||EvaMechanicalFrameR52.flightCustody(this)))return false;
        if(EvaBerserkMotionR34.silent(this))return false;
        if(EvaShutdownR30.wreck(this)||EvaBayRepairR33.active(this))return false;
        if(this.isBerserk())return true;
        if(EvaShutdownR30.disabled(this))return false;
        return this.entityData.get(DATA_MOTION_LAB_ACTIVE)
                || (this.isEntryPlugInserted()
                    && this.getPilotEntity() != null
                    && (this.isUmbilicalConnected()
                        || this.getPowerTicks() > 0));
    }

    public boolean isPowerDepleted()
    {
        // Autonomous activity has no battery supply, but it is not a depleted
        // drive. All consumers (HUD, recovery and missions) share this meaning.
        return !this.isBerserk() && !this.isUmbilicalConnected() && this.getPowerTicks() <= 0;
    }

    /**
     * Restores the canonical cold-cage contract after recovery or world load.
     * It intentionally does nothing while a pilot remains seated.
     */
    public void enterHangarStandby()
    {
        if (this.level().isClientSide || this.getPilotEntity() != null)
        {
            return;
        }
        EvaShutdownR30.stored(this);
        com.projectseele.world.EquipmentVaultsR47.returnStoredR47(this);
        this.umbilicalR66.release(UmbilicalRulesR66.NONE);
        this.entityData.set(DATA_POWER_TICKS, 0);
        this.batterySessionArmed = false;
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
        this.entityData.set(DATA_AT_ON, false);
        this.entityData.set(DATA_SPRINTING, false);
        // A recovered airframe is stored unarmed. Leaving the previous sortie
        // weapon selected made the dormant arm controller stop while the mesh
        // attachment remained visibly suspended in an open hand.
        this.selectWeapon(WEAPON_FISTS);
        this.entityData.set(DATA_ARMAMENT_MASK,this.getArmamentMask()
                &~(ARMAMENT_MASK_RIFLE|ARMAMENT_MASK_SWORD_R45|ARMAMENT_MASK_SHIELD_R45));
        this.getPersistentData().remove("R47PhysicalShieldIssued");
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        this.chargingHeld = false;
        this.clearPilotMotion();
        this.setDeltaMovement(Vec3.ZERO);
    }

    /** The socket the cable is in, or null (the rack's own lead has none). */
    @Nullable
    public BlockPos getUmbilicalAnchor()
    {
        return this.umbilicalStateR66() == UmbilicalRulesR66.CONNECTED
                ? this.entityData.get(DATA_UMBILICAL_SOCKET_R66).orElse(null) : null;
    }

    public int getUnitVariant()
    {
        if (this.getType() == ModEntities.EVA_UNIT00.get())
        {
            return UNIT_00;
        }
        if (this.getType() == ModEntities.EVA_UNIT02.get())
        {
            return UNIT_02;
        }
        return UNIT_01;
    }

    public boolean isAtFieldOn()
    {
        return this.entityData.get(DATA_AT_ON);
    }

    public float getAtFieldEnergy()
    {
        return this.entityData.get(DATA_AT_ENERGY);
    }

    public float getAtFieldCapacity()
    {
        return switch (this.getUnitVariant())
        {
            case UNIT_00 -> 300.0F;
            case UNIT_02 -> 160.0F;
            default -> AT_FIELD_MAX;
        };
    }

    /** The retired kneeling shield clip is not used by the upright physical plate. */
    public boolean isShieldBraced()
    {
        return false;
    }

    public int getCannonCharge()
    {
        return this.entityData.get(DATA_CANNON_CHARGE);
    }

    public int getCannonCooldown()
    {
        return this.entityData.get(DATA_CANNON_COOLDOWN);
    }

    public int getN2ArmTicks()
    {
        return this.entityData.get(DATA_N2_ARM_TICKS);
    }

    public float n2ArmProgress()
    {
        return Mth.clamp(this.getN2ArmTicks() / (float) SeeleConfig.N2_ARM_TICKS.get(), 0.0F, 1.0F);
    }

    /**
     * Physical barrel elevation shared by the visible Gecko rig and the shot
     * ray. Positive pitch points down, matching {@link Player#getXRot()}.
     */
    public float getCannonAimPitch()
    {
        return this.clampPilotWeaponPitch(this.entityData.get(DATA_CANNON_AIM_PITCH),1);
    }
    private boolean batterySessionArmed;

    /** Supported prone fire has a neck/receiver arc, continuous through stance changes. */
    public float clampPilotWeaponPitch(float pitch,float partial)
    {
        float prone=this.rifleProneBlend(partial);
        return Mth.clamp(pitch,Mth.lerp(prone,MIN_CANNON_AIM_PITCH,-10F),
                Mth.lerp(prone,MAX_CANNON_AIM_PITCH,16F));
    }
    public float clampPilotViewPitch(float pitch,float partial)
    {
        if(this.isPilotControlLocked())return pitch;
        float prone=this.rifleProneBlend(partial);
        return Mth.clamp(pitch,Mth.lerp(prone,-90F,-10F),Mth.lerp(prone,90F,16F));
    }
    public float clampPilotWeaponYaw(float yaw,float partial)
    {
        float body=Mth.rotLerp(partial,this.yBodyRotO,this.yBodyRot);
        // A shouldered weapon cannot aim through the pilot's own back while
        // the chassis is still turning. Use the same anatomical yaw envelope
        // as the head; experimental UN controls retain their existing policy.
        float standing=this.isExperimentalUnit()?180F:PILOT_HEAD_YAW_LIMIT;
        float difference=Mth.wrapDegrees(yaw-body),limit=Mth.lerp(this.rifleProneBlend(partial),standing,24F);
        return yaw+Mth.clamp(difference,-limit,limit)-difference;
    }
    public float clampPilotViewYaw(float yaw,float partial)
    {
        if(this.isPilotControlLocked())return yaw;
        // Observing behind the EVA is not permission to twist its held gun
        // through the spine. Preserve standing camera freedom independently.
        float body=Mth.rotLerp(partial,this.yBodyRotO,this.yBodyRot);
        float difference=Mth.wrapDegrees(yaw-body),limit=Mth.lerp(this.rifleProneBlend(partial),180F,24F);
        return yaw+Mth.clamp(difference,-limit,limit)-difference;
    }
    private float rifleSignal(int i,EntityDataAccessor<Float> key,float p)
    {
        if(!this.level().isClientSide)return this.entityData.get(key);
        // R64 (M1): while the planted model walks the body, the clips above the legs follow its steps.
        if(i==4&&FirstBattleSignals.clientFrameTime()-plantedClipFrameR64<250_000_000L)return plantedClipPhaseR64;
        float value=poseSignalClocks[i].sample(FirstBattleSignals.clientFrameTime());
        value=i>=4&&i<=6?EvaCombatSupportR33.renderLocomotionSignalR44(this,p,i,value):value;
        long frame=FirstBattleSignals.clientFrameTime();
        return i==4?gaitClockR57.sample(this,p,value,frame):i==5||i==6?blendEaseR57[i-5].sample(value,frame):value;
    }
    private final EvaGaitClockR57 gaitClockR57=new EvaGaitClockR57();
    private float plantedClipPhaseR64;
    private long plantedClipFrameR64=Long.MIN_VALUE/2;
    /** Client: the phase of the walking clips (0 to 1) that goes with the planted model's steps this frame. */
    public void plantedClipPhaseR64(float phase)
    {
        plantedClipPhaseR64=phase-Mth.floor(phase);plantedClipFrameR64=FirstBattleSignals.clientFrameTime();
    }
    /** Client: the planted model has let go of the body. */
    public void plantedClipReleaseR64(){plantedClipFrameR64=Long.MIN_VALUE/2;}
    private final EvaSignalEaseR57[] blendEaseR57={new EvaSignalEaseR57(),new EvaSignalEaseR57()};
    public float rifleCrouchBlend(float p){return rifleSignal(0,DATA_RIFLE_CROUCH,p);}
    public float rifleProneBlend(float p){return rifleSignal(1,DATA_RIFLE_PRONE,p);}
    public float rifleReadyBlend(float p){return rifleSignal(2,DATA_RIFLE_READY,p);}
    /** The counters of light and of heavy attacks asked for, as every client has them (EvaLanceHoldR66 times its strikes by them). */
    public int meleeSequenceR66(){return this.entityData.get(DATA_MELEE_SEQUENCE);}
    public int smashSequenceR66(){return this.entityData.get(DATA_SMASH_SEQUENCE);}
    public float rifleRecoilBlend(float p){return rifleSignal(3,DATA_RIFLE_RECOIL,p);}
    public static final float RIFLE_READY_FOR_FIRE_R45=.9F;
    public float rifleHeldPoseReadinessR45(float partial)
    {return Mth.clamp(rifleReadyBlend(partial)/RIFLE_READY_FOR_FIRE_R45,0,1);}
    public float rifleGaitPhase(float p){return rifleSignal(4,DATA_RIFLE_GAIT,p);}
    public float rifleMoveBlend(float p){return rifleSignal(5,DATA_RIFLE_MOVE,p);}
    public float rifleRunBlend(float p){return rifleSignal(6,DATA_RIFLE_RUN,p);}
    public float rifleStanceLevel(float p){return rifleSignal(7,DATA_RIFLE_STANCE,p);}
    public float rifleSightBlendR45(float partial)
    {
        return this.level().isClientSide?rifleSightClockR45.sample(FirstBattleSignals.clientFrameTime()):this.entityData.get(DATA_RIFLE_SIGHT_R45);
    }
    public void setRifleSightHeldR45(LivingEntity pilot,boolean held)
    {
        if(this.level().isClientSide||pilot==null||this.getPilotEntity()!=pilot||this.isExperimentalUnit())return;
        if(held&&(this.getWeapon()!=WEAPON_RIFLE||!this.isPoweredOn()||this.isPilotControlLocked()))return;
        this.rifleSightHeldR45=held;this.rifleSightPilotR45=held?pilot.getUUID():null;
        this.rifleSightRequestedAtR45=this.level().getGameTime();
    }
    private void updateRiflePoseSignals()
    {
        EvaStrideHeadingR59.tick(this);
        rifleCrouchPrevious=this.entityData.get(DATA_RIFLE_CROUCH);riflePronePrevious=this.entityData.get(DATA_RIFLE_PRONE);
        rifleReadyPrevious=this.entityData.get(DATA_RIFLE_READY);rifleRecoilPrevious=this.entityData.get(DATA_RIFLE_RECOIL);
        if(!this.level().isClientSide)
        {
            float wanted=this.isPilotProne()?3F:this.isPilotCrouching()?1F:0F;
            float stance=this.entityData.get(DATA_RIFLE_STANCE);
            float priorStance=stance;
            if(!rifleStanceInitialized){stance=wanted;rifleStanceInitialized=true;}
            // R64: a Unit of the planted model is down, and up again, in 35 ticks where it took 64.
            var step=EvaMotionModelR64.ground(this)
                    ?EvaStanceTimingR53.advance(stance,wanted,rifleStanceVelocity,EvaMotionModelR64.DOWN_GATHER,EvaMotionModelR64.DOWN_RATE)
                    :EvaStanceTimingR53.advance(stance,wanted,rifleStanceVelocity);
            stance=step.phase();rifleStanceVelocity=step.velocity();
            this.entityData.set(DATA_RIFLE_STANCE,stance);
            EvaStanceFoleyR41.tick(this,priorStance,stance);
            double dx=this.getX()-riflePreviousX,dz=this.getZ()-riflePreviousZ;
            double distance=Double.isFinite(dx)?Math.hypot(dx,dz):0;riflePreviousX=this.getX();riflePreviousZ=this.getZ();
            boolean actionDisplacement=!(this instanceof EvaPrototypeEntity)&&!this.isBerserk()
                    &&this.hasLiveActionForRender(0)&&this.isMeleeWeapon();
            // A mounted body's position can arrive two ticks at a time; at a full
            // dash that is over 11 blocks, which must not read as standing still.
            boolean moving=distance>.006&&distance<32&&this.groundGaitTravelR64(distance*20)&&!this.isPilotControlLocked()
                    &&(!actionDisplacement||this.pilotMovementRequested);
            rifleZeroTravelTicksR45=moving?0:Math.min(TRAVEL_GAP_R63+1,rifleZeroTravelTicksR45+1);
            float oldMove=this.entityData.get(DATA_RIFLE_MOVE),oldRun=this.entityData.get(DATA_RIFLE_RUN);
            // Contact spacing/hit pause can stop translation for a few ticks
            // while forward input remains held. Hold the supporting gait pose
            // and its phase; blending toward idle then back produced a knee snap.
            boolean holdSupport=!moving&&actionDisplacement&&this.pilotMovementRequested
                    &&this.onGround()&&!this.isPilotControlLocked()&&distance<.006&&oldMove>.05F;
            // A mounted body's position reaches the server in bursts, several ticks' travel at once and
            // none in between, whenever its pilot's client draws fewer than twenty frames a second or a
            // packet is late. A tick without travel read as standing still. The gap was held for two
            // ticks, with the input held and the body on the ground: a body going up a terraced slope
            // is off the ground every few ticks, and one coming to rest has no input. There the blend
            // fell and rose again several times a second, and the body went between its walking and its
            // standing height, four blocks apart on a hillside, each time. Travel within the last three
            // ticks holds the blend wherever the body is, and carries it on while the input is held.
            // Keep phase distance-driven; never invent forward movement.
            boolean holdTravelGap=!this.isExperimentalUnit()&&!moving&&!actionDisplacement
                    &&!this.isPilotControlLocked()&&distance<.006&&oldMove>.05F&&rifleZeroTravelTicksR45<=TRAVEL_GAP_R63;
            // The last of a piloted body's travel as it comes to rest, a few hundredths of a block a
            // tick with the input let go, keeps a blend that is already falling where it is and does
            // not raise it again. A body at rest that is pushed walks with the push, as it always did.
            // The same for what is left of a strike's own travel in the half second after it. With the
            // blend at nought that travel raised it: a unit that had kicked an Angel stood up out of
            // its guard onto walking legs, a block's drift in four ticks, and sank back half a second
            // later (pelvis 23.2, 27.9 for six ticks, 23.7).
            sinceLiveActionR63=this.hasLiveActionForRender(0)?0:Math.min(AFTER_ACTION_R63+1,sinceLiveActionR63+1);
            boolean coasting=moving&&(rifleMoveFallingR63||sinceLiveActionR63<=AFTER_ACTION_R63)
                    &&!this.pilotMovementRequested&&this.getPilotEntity()!=null&&distance<COAST_PACE_R63;
            boolean holdGait=holdSupport||holdTravelGap||coasting;
            float move=Mth.approach(oldMove,moving&&!coasting||holdTravelGap&&this.pilotMovementRequested?1F:holdGait?oldMove:0F,.16F);
            rifleMoveFallingR63=move<oldMove||rifleMoveFallingR63&&move==oldMove&&move>0F;
            float run=Mth.approach(oldRun,holdGait?oldRun:moving&&this.isPilotSprinting()&&!this.isPilotCrouching()?1F:0F,.14F);
            this.entityData.set(DATA_RIFLE_MOVE,move);this.entityData.set(DATA_RIFLE_RUN,run);
            boolean packGait=com.projectseele.anim.EvaAnimator.handlesGait(this);
            double capturedCycle=packGait?0:EvaCapturedLocomotionR44.serverCycle(this,run,moving?dx:0,moving?dz:0);
            if(moving&&packGait)
            {
                // Distance-driven phase over the pack's measured stride keeps
                // planted feet fixed to the ground at every speed.
                double stride=com.projectseele.anim.EvaAnimator.strideWorld(this,run,EvaSprintR50.blend(this,1))*gaitDistanceScaleR64(run);
                double sign=EvaStrideHeadingR59.backward(this,dx,dz)?-1:1;
                float phase=this.entityData.get(DATA_RIFLE_GAIT)+(float)(sign*distance/stride);phase-=Mth.floor(phase);this.entityData.set(DATA_RIFLE_GAIT,phase);
            }
            else if(moving)
            {
                if(capturedCycle>0)
                {
                    // A cycle timed by the capture: the cadence keys shorten or lengthen its time.
                    float phase=this.entityData.get(DATA_RIFLE_GAIT)+(float)(Mth.lerp(run,gaitKeyR64(SeeleConfig.EVA_WALK_CADENCE_SCALE),gaitKeyR64(SeeleConfig.EVA_RUN_CADENCE_SCALE))/(20D*capturedCycle));
                    phase-=Mth.floor(phase);this.entityData.set(DATA_RIFLE_GAIT,phase);
                }
                else
                {
                double standingStride=Mth.lerp(run,
                        EvaBodyPose.locomotionRuntimeStrideR44(this,"walk",EvaBodyPose.locomotionStrideR43(this,"walk",25.8334D*WALK_CADENCE_GAIN)/WALK_CADENCE_GAIN),
                        EvaBodyPose.locomotionRuntimeStrideR44(this,"run",EvaBodyPose.locomotionStrideR43(this,"run",31.3944D*RUN_CADENCE_GAIN)/RUN_CADENCE_GAIN))
                        *gaitDistanceScaleR64(run);
                standingStride=Mth.lerp(EvaSprintR50.blend(this,1),standingStride,
                        EvaBodyPose.rigKey(this)<=2?sprintStrideR64():EvaBodyPose.locomotionRuntimeStrideR44(this,"dash_run",standingStride));
                double stride=stance<=1?Mth.lerp(stance,standingStride,15D):Mth.lerp((stance-1)/2,15D,12D);
                stride=EvaCombatSupportR33.stride(this,dx,dz,(float)stride);
                double sign=EvaCombatSupportR33.gaitWeight(this,1)>.5F?1:EvaStrideHeadingR59.backward(this,dx,dz)?-1:1;
                float phase=this.entityData.get(DATA_RIFLE_GAIT)+(float)(sign*distance/stride);phase-=Mth.floor(phase);this.entityData.set(DATA_RIFLE_GAIT,phase);
                }
            }
            EvaMovementSounds.tick(this,moving);
            this.entityData.set(DATA_RIFLE_CROUCH,Mth.approach(rifleCrouchPrevious,this.isPilotCrouching()?1F:0F,.12F));
            this.entityData.set(DATA_RIFLE_PRONE,Mth.approach(riflePronePrevious,this.isPilotProne()?1F:0F,1F/6F));
            float readyTarget=this.getWeapon()==WEAPON_RIFLE?(Math.abs(rifleStanceVelocity)>.001F?.35F:1F):0F;
            this.entityData.set(DATA_RIFLE_READY,Mth.approach(rifleReadyPrevious,readyTarget,.12F));
            var sightPilot=this.getPilotEntity();
            if(sightPilot==null||!sightPilot.getUUID().equals(this.rifleSightPilotR45)
                    ||this.getWeapon()!=WEAPON_RIFLE||!this.isPoweredOn()||this.isPilotControlLocked()
                    ||!(sightPilot instanceof ServerPlayer)&&this.level().getGameTime()-this.rifleSightRequestedAtR45>10)
            {this.rifleSightHeldR45=false;this.rifleSightPilotR45=null;}
            float sightTarget=this.rifleSightHeldR45&&Math.abs(rifleStanceVelocity)<.001F&&!this.isPilotSprinting()?1:0;
            this.entityData.set(DATA_RIFLE_SIGHT_R45,Mth.approach(this.entityData.get(DATA_RIFLE_SIGHT_R45),sightTarget,.16F));
            this.entityData.set(DATA_RIFLE_RECOIL,rifleRecoilPrevious<.005F?0F:rifleRecoilPrevious*.52F);
        }
    }

    /** Read-only Phase-A export of the same aim used by weapon gameplay. */
    public Vec3 getAimDirectionForPoseCapture()
    {return this.getAimDirectionForPoseCapture(1);}

    public Vec3 getAimDirectionForPoseCapture(float partial)
    {
        LivingEntity pilot = this.getPilotEntity();
        float yaw = pilot == null ? this.getYRot() : this.level().isClientSide
                ? Mth.rotLerp(partial,pilot.yRotO,pilot.getYRot()) : pilot.getYRot();
        float pitch = (this.getWeapon() == WEAPON_CANNON
                || this.getWeapon() == WEAPON_RIFLE)
                ? pilot!=null&&this.level().isClientSide
                    ? this.clampPilotWeaponPitch(Mth.lerp(partial,pilot.xRotO,pilot.getXRot()),partial)
                    : this.getCannonAimPitch() : 0.0F;
        return Vec3.directionFromRotation(pitch, this.clampPilotWeaponYaw(yaw,partial)).normalize();
    }

    /** Final gameplay muzzle socket; null for non-firearm loadouts. */
    @Nullable
    public Vec3 getMuzzlePositionForPoseCapture(Vec3 aimDirection)
    {
        return switch (this.getWeapon())
        {
            case WEAPON_CANNON -> this.cannonMuzzlePosition(aimDirection);
            case WEAPON_RIFLE -> this.rifleMuzzlePosition(aimDirection);
            default -> null;
        };
    }

    /** Render-space neck yaw: the pilot looks first while the chassis follows. */
    public float pilotHeadYawForRender(float partialTick)
    {
        LivingEntity pilot = this.getPilotEntity();
        if (pilot == null || this.isPilotControlLocked())
        {
            return 0.0F;
        }
        float pilotYaw = Mth.rotLerp(partialTick, pilot.yRotO,
                pilot.getYRot());
        float bodyYaw = Mth.rotLerp(partialTick, this.yRotO,
                this.getYRot());
        return Mth.clamp(Mth.wrapDegrees(pilotYaw - bodyYaw),
                -Mth.lerp(this.rifleProneBlend(partialTick), PILOT_HEAD_YAW_LIMIT, 24.0F),
                Mth.lerp(this.rifleProneBlend(partialTick), PILOT_HEAD_YAW_LIMIT, 24.0F));
    }

    public float pilotHeadPitchForRender(float partialTick)
    {
        LivingEntity pilot = this.getPilotEntity();
        if (pilot == null || this.isPilotControlLocked())
        {
            return 0.0F;
        }
        float low = this.rifleProneBlend(partialTick);
        return Mth.clamp(Mth.lerp(partialTick, pilot.xRotO,
                pilot.getXRot()), Mth.lerp(low, -24.0F, 0.0F),
                Mth.lerp(low, 42.0F, 16.0F));
    }

    /** Contact weapons alone are allowed to neutralize an Angel A.T. Field. */
    public boolean isMeleeWeapon()
    {
        return this.getWeapon() == WEAPON_FISTS || this.getWeapon() == WEAPON_KNIFE
                || this.getWeapon() == WEAPON_LANCE || this.getWeapon()==WEAPON_SWORD_R45;
    }

    public boolean isPilotCrouching()
    {
        if(EvaShutdownR30.displayed(this)&&EvaShutdownR30.mode(this)==EvaShutdownR30.EMPTY)return true;
        return this.entityData.get(DATA_CROUCHING);
    }

    public boolean isPilotSprinting()
    {
        return this.entityData.get(DATA_SPRINTING);
    }

    private boolean hasVisualRunIntent()
    {
        return this.isBerserk() || this.isPilotSprinting()
                || this.entityData.get(DATA_MOTION_LAB_RUNNING);
    }

    private boolean isVisualRunRequested()
    {
        return this.level().isClientSide
                ? this.clientVisualRunning : this.hasVisualRunIntent();
    }

    public boolean isPilotProne()
    {
        if(EvaShutdownR30.displayed(this)&&EvaShutdownR30.wreck(this))return true;
        return this.entityData.get(DATA_PRONE);
    }

    public boolean isCrucified()
    {
        return this.entityData.get(DATA_CRUCIFIED);
    }

    public int getActivationTicks()
    {
        return this.entityData.get(DATA_ACTIVATION_TICKS);
    }

    /** Finite mission cargo, separate from motion-lab and generic rifle masks. */
    public void refreshTvMissionEquipmentR45()
    {
        if(this.level().isClientSide||this.isExperimentalUnit()||this.entityData.get(DATA_MOTION_LAB_ACTIVE))return;
        com.projectseele.world.TvMissionEquipmentR45.reconcile(this);
        boolean allowed=com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this);
        boolean applied=this.getPersistentData().getBoolean("TvMissionCannonAppliedR45");
        int mask=this.getArmamentMask();
        if(allowed){this.entityData.set(DATA_ARMAMENT_MASK,mask|(1<<WEAPON_CANNON));this.getPersistentData().putBoolean("TvMissionCannonAppliedR45",true);}
        else if(applied)
        {
            this.entityData.set(DATA_ARMAMENT_MASK,mask&~(1<<WEAPON_CANNON));this.getPersistentData().remove("TvMissionCannonAppliedR45");
            if(this.getWeapon()==WEAPON_CANNON)this.selectWeapon(WEAPON_KNIFE);
        }
        this.entityData.set(DATA_MISSION_SHIELD_R45,com.projectseele.world.TvMissionEquipmentR45.shieldAuthorized(this));
    }
    /** Only a successful physical rack handoff selects the cannon once. */
    public void acceptIssuedTvMissionEquipmentR45()
    {
        this.refreshTvMissionEquipmentR45();
        boolean shield=com.projectseele.world.TvMissionEquipmentR45.shieldAuthorized(this);
        if(shield)this.entityData.set(DATA_ARMAMENT_MASK,this.getArmamentMask()|ARMAMENT_MASK_SHIELD_R45);
        if(this.isNervLogisticsLocked()){this.stowBayEquipmentR53();return;}
        if(com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this))this.selectWeapon(WEAPON_CANNON);
        else if(shield)this.selectWeapon(WEAPON_SHIELD_R45);
    }
    /** Stored cargo remains in custody; the launch cradle carries an unarmed stance. */
    public void stowBayEquipmentR53()
    {
        if(!this.level().isClientSide&&this.isNervLogisticsLocked()&&this.getWeapon()!=WEAPON_FISTS)
            this.selectWeapon(WEAPON_FISTS);
    }
    public boolean hasEquippedYashimaShieldR45(){return this.entityData.get(DATA_MISSION_SHIELD_R45);}
    /** Only the verified physical ground-crew transfer removes a returned mission plate. */
    public void returnedTvMissionCargoR50(int unit)
    {
        if(this.level().isClientSide)return;
        this.refreshTvMissionEquipmentR45();
        if(unit==0&&!com.projectseele.world.TvMissionEquipmentR45.shieldLoanAuthorizedR48(this)
                &&!com.projectseele.world.EquipmentVaultsR47.physicalShieldLoanAuthorizedR48(this))
        {
            this.entityData.set(DATA_ARMAMENT_MASK,this.getArmamentMask()&~ARMAMENT_MASK_SHIELD_R45);
            if(this.getWeapon()==WEAPON_SHIELD_R45)this.selectWeapon(WEAPON_FISTS);
        }
    }
    public boolean autonomousShieldBraceR47(TrainingPilotEntity pilot,boolean brace)
    {
        if(this.level().isClientSide||this.getPilotEntity()!=pilot||pilot.getAssignedVariant()!=UNIT_00
                ||!this.isPoweredOn()||!com.projectseele.entity.EvaShieldRigR47.equipped(this)||this.isNervLogisticsLocked()
                ||this.isFirstBattleActive()||EvaShutdownR30.disabled(this))return false;
        // The tall rear-handled plate is carried upright. The old NPC crouch
        // lowered its chest behind a different, no-longer-selected shield rig.
        this.entityData.set(DATA_CROUCHING,false);this.entityData.set(DATA_PRONE,false);
        this.updatePoseDimensions();return true;
    }

    /** A scripted move owns the chassis: the shaft's wall, or the lance being drawn out of Lilith. */
    private boolean heldByMoveR66()
    {
        return EvaDogmaClimbR66.active(this) || EvaLanceDrawR66.active(this);
    }

    /** Installs one server-authorized external weapon from a physical rack. */
    public boolean installExternalArmament(int weapon)
    {
        if (this.level().isClientSide || (weapon!=WEAPON_RIFLE&&weapon!=WEAPON_SWORD_R45&&weapon!=WEAPON_SHIELD_R45)
                ||!EvaEquipmentResourcesR45.ready(this,weapon))
        {
            return false;
        }
        int bit = 1 << weapon;
        int mask = this.getArmamentMask();
        if ((mask & bit) != 0)
        {
            return false;
        }
        this.entityData.set(DATA_ARMAMENT_MASK, mask | bit);
        if(weapon==WEAPON_SHIELD_R45)this.getPersistentData().putBoolean("R47PhysicalShieldIssued",true);
        this.selectWeapon(weapon);
        return true;
    }

    /** The Lance of Longinus drawn from Lilith. The unit keeps it through reloads and hangar storage. */
    public boolean installLonginusFromLilithR66()
    {
        int bit = 1 << WEAPON_LANCE;
        if (this.level().isClientSide || (this.getArmamentMask() & bit) != 0
                || !EvaEquipmentResourcesR45.ready(this, WEAPON_LANCE))
        {
            return false;
        }
        this.entityData.set(DATA_ARMAMENT_MASK, this.getArmamentMask() | bit);
        this.getPersistentData().putBoolean(LONGINUS_FROM_LILITH_R66, true);
        this.selectWeapon(WEAPON_LANCE);
        return true;
    }

    /** Isolated motion-lab loadout; never called by campaign logistics. */
    public void prepareForMotionLab()
    {
        if (this.level().isClientSide)
        {
            return;
        }
        int allWeapons = 0;
        for (int weapon = WEAPON_FISTS; weapon <= WEAPON_N2; weapon++)
        {
            allWeapons |= 1 << weapon;
        }
        this.entityData.set(DATA_ARMAMENT_MASK, allWeapons);
        this.entityData.set(DATA_POWER_TICKS, 72_000);
        this.umbilicalR66.release(UmbilicalRulesR66.NONE);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        this.entityData.set(DATA_ACTIVATION_TICKS, 0);
        this.entityData.set(DATA_PILOT_SYNCHRONIZATION,
                EvaPilotData.maxSynchronization());
        this.entityData.set(DATA_MOTION_LAB_PHYSICS_PREVIEW, 0);
        this.entityData.set(DATA_MOTION_LAB_ACTIVE, true);
        this.entityData.set(DATA_MOTION_LAB_RUNNING, false);
        this.setNervLogisticsLocked(false);
        this.selectWeapon(WEAPON_FISTS);
        this.setHealth(this.getMaxHealth());
        this.setPersistenceRequired();
    }

    public boolean selectMotionLabWeapon(int weapon)
    {
        if (this.level().isClientSide
                || !EvaEquipmentPolicyR45.allowed(weapon,this.getUnitVariant(),this.isExperimentalUnit())
                || !EvaEquipmentResourcesR45.ready(this,weapon))
        {
            return false;
        }
        this.entityData.set(DATA_ARMAMENT_MASK,
                this.getArmamentMask() | 1 << weapon);
        this.selectWeapon(weapon);
        return true;
    }

    /**
     * Disposable lab-only preview: 0=off, 1=physics replay, 2=recovery,
     * 3=live policy, 4=grounded walk, 5=grounded run. The integer is
     * synchronized so the renderer never relies on scoreboard tags.
     */
    public void setMotionLabPhysicsPreview(int mode)
    {
        if (this.level().isClientSide
                || !this.getTags().contains("seele_motion_lab"))
        {
            return;
        }
        this.entityData.set(DATA_MOTION_LAB_ACTIVE, true);
        this.entityData.set(DATA_MOTION_LAB_PHYSICS_PREVIEW,
                Mth.clamp(mode, 0, 5));
        if (mode > 0)
        {
            this.entityData.set(DATA_MOTION_LAB_RUNNING, false);
        }
    }

    public int getMotionLabPhysicsPreview()
    {
        return this.entityData.get(DATA_MOTION_LAB_PHYSICS_PREVIEW);
    }

    /** Server-only gait flag for the disposable autonomous motion demo. */
    public void setMotionLabDemoGait(boolean sprinting)
    {
        if (this.level().isClientSide
                || !this.getTags().contains("seele_motion_lab")
                || this.getControllingPassenger() != null)
        {
            return;
        }
        this.entityData.set(DATA_MOTION_LAB_ACTIVE, true);
        // Autonomous lab motion is not pilot input. Sharing DATA_SPRINTING
        // made no-passenger cleanup fight the director every server tick.
        this.entityData.set(DATA_MOTION_LAB_RUNNING, sprinting);
        this.entityData.set(DATA_SPRINTING, false);
    }

    /** Runs the accepted takeoff/airborne/landing chain for the lab dummy. */
    public void triggerMotionLabDemoJump(double verticalVelocity)
    {
        if (this.level().isClientSide
                || !this.getTags().contains("seele_motion_lab")
                || !this.onGround())
        {
            return;
        }
        this.entityData.set(DATA_MOTION_LAB_ACTIVE, true);
        if (!EvaGameplayMotionR32.sharedJump(this)) this.triggerAnim("strike", "takeoff");
        this.entityData.set(DATA_JUMP_SEQUENCE,
                this.entityData.get(DATA_JUMP_SEQUENCE) + 1);
        if(EvaGameplayMotionR32.serverMovement(this))
        {
            Vec3 motion=this.getDeltaMovement();this.setDeltaMovement(motion.x,this.jumpSpeedR64(),motion.z);
            this.setOnGround(false);this.hasImpulse=true;
        }
        this.explicitJumpInProgress = true;
        this.explicitJumpObservedAirborne = false;
        this.explicitJumpAuthorizationTicks = JUMP_BUFFER_TICKS;
        this.setDeltaMovement(0.0D, verticalVelocity, 0.0D);
        this.hasImpulse = true;
    }

    /**
     * The optical-link cinematic belongs only to initial plug activation.
     * Launch interlocks deliberately pin the same countdown above twenty ticks,
     * so HUD/audio code must not infer an active cinematic from the counter
     * alone once the carrier has entered its launch state machine.
     */
    public boolean isActivationCinematicActive()
    {
        return this.getLaunchPhase() == LAUNCH_IDLE
                && this.getActivationTicks() > 0;
    }

    /** Client acknowledgement for one accepted, authoritative jump impulse. */
    public int getJumpSequence()
    {
        return this.entityData.get(DATA_JUMP_SEQUENCE);
    }

    /** The physical plug remains seated after its insertion animation ends. */
    public boolean isEntryPlugInserted()
    {
        return this.entityData.get(DATA_ENTRY_PLUG_INSERTED);
    }

    @Nullable
    public EntryPlugCarrierEntity getLockedEntryPlug()
    {
        if (this.getFirstPassenger() instanceof EntryPlugCarrierEntity plug
                && plug.isLockedToEva())
        {
            return plug;
        }
        if (!this.level().isClientSide && this.lockedEntryPlugUuid != null
                && this.level() instanceof ServerLevel server)
        {
            Entity linked = server.getEntity(this.lockedEntryPlugUuid);
            if (linked instanceof EntryPlugCarrierEntity plug
                    && plug.isLockedToEva())
            {
                return plug;
            }
        }
        return null;
    }

    @Nullable
    public LivingEntity getPilotEntity()
    {
        Entity direct = this.getFirstPassenger();
        if (direct instanceof Player player)
        {
            return player;
        }
        if (direct instanceof TrainingPilotEntity trainingPilot)
        {
            return trainingPilot;
        }
        EntryPlugCarrierEntity plug = direct instanceof EntryPlugCarrierEntity carrier
                ? carrier : this.getLockedEntryPlug();
        Entity seated = plug == null ? null : plug.getFirstPassenger();
        return seated instanceof LivingEntity living ? living : null;
    }

    /**
     * Completes insertion without transferring or recreating the pilot's
     * capsule. The entity chain becomes EVA -> same plug -> same pilot.
     */
    public boolean bindEntryPlug(EntryPlugCarrierEntity plug,
                                 int completedPercent)
    {
        if(EvaShutdownR30.wreck(this)||EvaBayRepairR33.active(this))return false;
        if (this.level().isClientSide || plug.getVehicle() != this
                || !plug.isLockedToEva()
                || !(plug.getFirstPassenger() instanceof Player
                    || plug.getFirstPassenger() instanceof TrainingPilotEntity
                    || this instanceof EvaPrototypeEntity un && com.projectseele.world.UNAirLiftR29.emptyLoading(un)))
        {
            return false;
        }
        if(EvaShutdownR30.mode(this)==EvaShutdownR30.EMPTY)EvaShutdownR30.clear(this);
        int safeProgress = Mth.clamp(completedPercent, 0, 100);
        int remainingTicks = Mth.clamp(
                Mth.ceil(120.0F * (100 - safeProgress) / 100.0F), 1, 120);
        this.lockedEntryPlugUuid = plug.getUUID();
        this.entryPlugLinkFaultLogged = false;
        this.entityData.set(DATA_ACTIVATION_TICKS, remainingTicks);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        return true;
    }

    public void markEntryPlugLinkFault(EntryPlugCarrierEntity plug)
    {
        if (this.level().isClientSide
                || this.lockedEntryPlugUuid == null
                || !this.lockedEntryPlugUuid.equals(plug.getUUID()))
        {
            return;
        }
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
        if (!this.entryPlugLinkFaultLogged)
        {
            this.entryPlugLinkFaultLogged = true;
            ProjectSeele.LOGGER.error(
                    "NERV entry-plug link fault: eva={} plug={} stage={}",
                    this.getStringUUID(), plug.getStringUUID(),
                    plug.getInsertionStage());
        }
    }

    public void clearEntryPlugLink(EntryPlugCarrierEntity plug)
    {
        if(this.level().isClientSide)
        {
            return;
        }
        if (this.lockedEntryPlugUuid == null
                || this.lockedEntryPlugUuid.equals(plug.getUUID()))
        {
            this.lockedEntryPlugUuid = null;
            this.entryPlugLinkFaultLogged = false;
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
        }
    }

    public boolean isNervLogisticsLocked()
    {
        return this.entityData.get(DATA_NERV_LOGISTICS_LOCKED);
    }

    public void setNervLogisticsLocked(boolean locked)
    {
        if (!this.level().isClientSide)
        {
            if (locked && !this.isNervLogisticsLocked())
            {
                this.entityData.set(DATA_NERV_LOGISTICS_YAW, this.getYRot());
            }
            this.entityData.set(DATA_NERV_LOGISTICS_LOCKED, locked);
            if (locked)
            {
                this.umbilicalR66.release(UmbilicalRulesR66.NONE);
                /*
                 * The logistics flag is also the pre-launch pose contract.
                 * A recovered pilot can leave crouch/prone/aim values in the
                 * synchronized entity data; merely stopping Gecko controllers
                 * then keeps the wrong hitbox and lets the next controller
                 * transition visibly snap the airframe.  Every locked phase
                 * reasserts one upright, input-free cold chassis instead.
                 */
                this.entityData.set(DATA_CROUCHING, false);
                this.entityData.set(DATA_SPRINTING, false);
                this.entityData.set(DATA_PRONE, false);
                this.entityData.set(DATA_VISUAL_POSE, VISUAL_NORMAL);
                this.entityData.set(DATA_CANNON_AIM_PITCH, 0.0F);
                this.entityData.set(DATA_CANNON_CHARGE, 0);
                this.entityData.set(DATA_N2_ARM_TICKS, 0);
                this.chargingHeld = false;
                this.clearJumpRequestState();
                this.updatePoseDimensions();
            }
        }
    }
    /**
     * Full world-space frame of this variant's reviewed dorsal socket.
     */
    public RigidTransform getEntryPlugSocketTransform()
    {
        return EntryPlugKinematics.socketTransform(this);
    }

    /**
     * Compatibility projection for interaction and older visual diagnostics.
     * Geometry authority is {@link #getEntryPlugSocketTransform()}.
     */
    public Vec3 getEntryPlugSocketPosition()
    {
        return this.getEntryPlugSocketTransform().translation();
    }

    /** Measured rear armour depth differs between the three NERV and two UN bodies. */
    public double powerMountRearOffset()
    {
        return this.isExperimentalUnit()?(this.experimentalAssetName().equals("eva_un01")?3.87D:4.13D):switch(this.getUnitVariant()){case UNIT_00->4.22587D;case UNIT_02->4.22709D;default->5.72651D;};
    }
    public double powerSocketRearOffset(){return this.powerMountRearOffset()+2.2D;}

    /** World-space tail of the upper-back power plug, shared by cable and sever FX. */
    public Vec3 getUmbilicalSocketPosition()
    {
        var fitted=EvaPowerPortsR48.of(this);
        if(fitted!=null)return this.posedPowerMarkerR48(fitted.cableTailPixels());
        return this.posedPowerMarker(EvaScale.UMBILICAL_SOCKET_HEIGHT,this.powerSocketRearOffset());
    }

    /** Armour-side receptacle for the rigid upper-back umbilical plug. */
    public Vec3 getUmbilicalMountPosition()
    {
        var fitted=EvaPowerPortsR48.of(this);
        if(fitted!=null)return this.posedPowerMarkerR48(fitted.mountPixels());
        return this.posedPowerMarker(EvaScale.UMBILICAL_MOUNT_HEIGHT,this.powerMountRearOffset());
    }

    private Vec3 posedPowerMarkerR48(Vec3 nativeModelPixels)
    {
        var body=EvaBodyPose.sample(this,1);
        var matrix=EvaRifleKinematics.world(this,1).mul(body.matrix("torso_upper"));
        return new Vec3(matrix.transformPosition(nativeModelPixels.scale(1D/16).toVector3f()));
    }

    private Vec3 posedPowerMarker(double height,double rear)
    {
        var body=EvaBodyPose.sample(this,1);
        var matrix=EvaRifleKinematics.world(this,1).mul(body.matrix("torso_upper"));
        var point=matrix.transformPosition(new org.joml.Vector3f(0,(float)(height/EvaScale.RENDER_SCALE),(float)(rear/EvaScale.RENDER_SCALE)));
        return new Vec3(point.x,point.y,point.z);
    }

    /** Horizontal rear vector shared by dorsal hardware and its renderer. */
    public Vec3 getRearDirection()
    {
        Vec3 rear = this.getForward().multiply(-1.0D, 0.0D, -1.0D);
        return rear.lengthSqr() < 1.0E-6D
                ? new Vec3(0.0D, 0.0D, 1.0D) : rear.normalize();
    }

    /** Client/server-identical narrow ray test for the dorsal plug hardware. */
    public boolean isEntryPlugTargeted(Player player)
    {
        Vec3 eye = player.getEyePosition();
        Vec3 toSocket = this.getEntryPlugSocketPosition().subtract(eye);
        double distanceSqr = toSocket.lengthSqr();
        if (distanceSqr > ENTRY_PLUG_USE_REACH * ENTRY_PLUG_USE_REACH || distanceSqr < 1.0E-6D)
        {
            return false;
        }
        Vec3 look = player.getViewVector(1.0F).normalize();
        double alongRay = toSocket.dot(look);
        if (alongRay <= 0.0D)
        {
            return false;
        }
        double missDistanceSqr = Math.max(0.0D, distanceSqr - alongRay * alongRay);
        return missDistanceSqr <= ENTRY_PLUG_AIM_RADIUS * ENTRY_PLUG_AIM_RADIUS;
    }

    public int getLaunchPhase()
    {
        return this.entityData.get(DATA_LAUNCH_PHASE);
    }

    public int getLaunchTicks()
    {
        return this.entityData.get(DATA_LAUNCH_TICKS);
    }

    /** Current mag-lev carrier layer, or {@link Integer#MIN_VALUE} while parked. */
    public int getLaunchCarrierY()
    {
        return this.launchCarrierY;
    }

    /**
     * Releases an occupied, launch-locked EVA from the remote NERV console.
     * All normal passenger, bed and physical-shaft checks still run inside the
     * launch state machine on the following server tick.
     */
    public boolean releaseLaunchFromCommand()
    {
        Entity occupant = this.getPilotEntity();
        boolean human = occupant instanceof ServerPlayer;
        boolean training = occupant instanceof TrainingPilotEntity;
        if (this.level().isClientSide
                || this.getLaunchPhase() != LAUNCH_LOCKED
                || this.launchCommandReleased
                || (!human && !training)
                || this.launchBedPos == null)
        {
            return false;
        }
        // Preflight starts with 20 activation ticks remaining. The TV surface
        // shutter needs 18 stagger ticks + 30 motion ticks, then reconciliation.
        int releaseTicks = this.level() instanceof ServerLevel launchLevel
                &&com.projectseele.world.TvLaunchFacility.enabled(launchLevel)?80:40;
        this.launchCommandReleased = true;
        this.entityData.set(DATA_ACTIVATION_TICKS, releaseTicks);
        this.entityData.set(DATA_LAUNCH_TICKS, releaseTicks);
        com.projectseele.world.FacilityAudioR21.authorizedLaunchChargeR48(this,releaseTicks);
        if (this.level() instanceof ServerLevel serverLevel
                && this.sortieDestinationBed != null)
        {
            NervSiloDoorEntity.reconcile(serverLevel,
                    this.getUnitVariant(), this.sortieDestinationBed, 1.0F);
        }
        this.enforceLaunchLock();
        if (occupant instanceof ServerPlayer pilot)
        {
            pilot.displayClientMessage(Component.translatable("message.projectseele.launch.released"), true);
        }
        ProjectSeele.LOGGER.info(
                "NERV remote launch release: eva={} pilot={} bed={}",
                this.getStringUUID(), training ? "NERV-DUMMY"
                        : ((ServerPlayer) occupant).getGameProfile().getName(),
                this.launchBedPos.toShortString());
        return true;
    }

    public boolean isLaunchCommandReleased()
    {
        return this.launchCommandReleased;
    }

    /**
     * Test-stage pilot release. This deliberately shares the authoritative
     * command-release gate instead of bypassing PREPARE, insertion, transport,
     * occupancy, launch-bed or shaft validation.
     */
    public void releaseLaunchFromPilot(ServerPlayer pilot)
    {
        if (this.getPilotEntity() != pilot)
        {
            pilot.displayClientMessage(Component.translatable(
                    "message.projectseele.self_launch_denied")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!this.releaseLaunchFromCommand())
        {
            pilot.displayClientMessage(Component.translatable(
                    "message.projectseele.self_launch_denied")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        pilot.displayClientMessage(Component.translatable(
                "message.projectseele.self_launch_accepted")
                .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
        ProjectSeele.LOGGER.info(
                "NERV test self-launch release: eva={} pilot={} bed={}",
                this.getStringUUID(), pilot.getGameProfile().getName(),
                this.launchBedPos == null ? "missing"
                        : this.launchBedPos.toShortString());
    }

    private boolean hasLaunchPassenger()
    {
        return this.getPilotEntity() instanceof Player
                || this.getPilotEntity() instanceof TrainingPilotEntity;
    }

    /**
     * Pilot-initiated launch abort from inside the airframe (the CANCEL_LAUNCH
     * key). Delegates to the logistics state machine, which validates that the
     * unit is silo-locked and not yet released before recalling it to the wet
     * cage; the pilot is messaged either way.
     */
    public void contextualPilotCR45(ServerPlayer pilot,int directions)
    {
        if(this.level().isClientSide||pilot==null||this.getPilotEntity()!=pilot)return;
        if(directions<0||!Unit03SourceRigR53.sharesGroundActions(this)||this.isNervLogisticsLocked()||this.isLaunchSequenceActive())
        {this.cancelLaunchFromPilot(pilot);return;}
        if(this.chargingHeld||this.rifleSightHeldR45)return;
        EvaFieldActionsR45.request(this,pilot,directions,this.isPilotSprinting());
    }

    public void cancelLaunchFromPilot(ServerPlayer pilot)
    {
        if(this.isExperimentalUnit())
        {
            pilot.displayClientMessage(Component.translatable("message.projectseele.un.surface_controls"),true);
            return;
        }
        if (!(this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel))
        {
            return;
        }
        EvaLogisticsDirector.ActionResult result =
                com.projectseele.world.NervRouteRuntimeR52.claimed(serverLevel)
                        ? com.projectseele.world.NervRouteRuntimeR52.pilotAbortR55(serverLevel,
                                this.getUnitVariant(), pilot.getUUID())
                        : EvaLogisticsDirector.requestCancel(serverLevel, this.getUnitVariant());
        pilot.displayClientMessage(com.projectseele.world.OperationText.read(result.message()).copy()
                .withStyle(result.accepted()
                        ? ChatFormatting.GREEN : ChatFormatting.RED), true);
    }

    /**
     * Cancels a sortie that is locked at the silo but not yet released, so the
     * airframe can be slid back into its wet cage. Refused once command has
     * authorized the catapult or the ascent has already begun. The seated pilot
     * and inserted plug are kept — {@link #resetLaunchSequence()} only clears
     * them when the plug was abandoned empty.
     */
    public boolean cancelPreparedLaunch()
    {
        if (this.level().isClientSide
                || this.getLaunchPhase() != LAUNCH_LOCKED
                || this.launchCommandReleased)
        {
            return false;
        }
        this.resetLaunchSequence();
        this.setNoGravity(true);
        ProjectSeele.LOGGER.info("NERV launch cancelled at silo: eva={}",
                this.getStringUUID());
        return true;
    }

    /** Arms a pilot who entered while the EVA was still inside its wet cage. */
    public boolean armPreparedLaunch(BlockPos bed)
    {
        if (this.isExperimentalUnit() || this.level().isClientSide || this.isLaunchSequenceActive()
                || !this.hasLaunchPassenger()
                || !(this.level() instanceof ServerLevel serverLevel)
                || !EvaLogisticsDirector.isAssignedLowerLaunchBed(
                        serverLevel, this.getUnitVariant(), bed)
                || !this.level().getBlockState(bed).is(Blocks.LODESTONE))
        {
            return false;
        }
        this.alignForSiloBoarding(bed);
        // Only an airframe that reached the silo WITHOUT the wet-cage insertion
        // still needs the activation clip here. One that was already seated in
        // its cage is inserted, and replaying the 120-tick capsule animation at
        // the silo is the second insertion the pilot sees. Leave its activation
        // where the cage clip left it; the launch lock below keeps it caged.
        if (!this.isEntryPlugInserted())
        {
            this.entityData.set(DATA_ACTIVATION_TICKS, 120);
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        }
        this.armLaunchBed(bed);
        return true;
    }

    /** Server-authoritative movement shared by horizontal and recovery carriers. */
    public float mechanicalYawR52()
    {
        return this.entityData.get(DATA_NERV_LOGISTICS_YAW);
    }
    /** Preserve the actually observed stopped heading through a new lock. */
    void adoptStoppedHullYawR52(float observedYaw)
    {
        if(this.level().isClientSide||!EvaShutdownR30.disabled(this)||!this.getPassengers().isEmpty()||!Float.isFinite(observedYaw)||this.yBodyRot!=observedYaw)
            throw new IllegalStateException("Actual stopped hull heading absent");
        this.entityData.set(DATA_NERV_LOGISTICS_YAW,observedYaw);
    }
    /** The occupied proof observes this same body heading before plant lock.
     * This stores the observed carrier basis; it changes neither pose nor yaw. */
    void adoptOccupiedMechanicalYawR52(float observedYaw)
    {
        if(this.level().isClientSide||!Float.isFinite(observedYaw)||this.yBodyRot!=observedYaw||!this.isNervLogisticsLocked()||this.getLockedEntryPlug()==null)
            throw new IllegalStateException("Actual occupied mechanical heading/custody absent");
        this.entityData.set(DATA_NERV_LOGISTICS_YAW,observedYaw);
    }
    CompoundTag captureMechanicalStanceR52()
    {
        var state=new CompoundTag();state.putBoolean("Crouching",entityData.get(DATA_CROUCHING));state.putBoolean("Prone",entityData.get(DATA_PRONE));state.putInt("VisualPose",entityData.get(DATA_VISUAL_POSE));
        state.putFloat("CrouchBlend",entityData.get(DATA_RIFLE_CROUCH));state.putFloat("ProneBlend",entityData.get(DATA_RIFLE_PRONE));state.putFloat("StanceLevel",entityData.get(DATA_RIFLE_STANCE));return state;
    }
    void restoreMechanicalStanceR52(CompoundTag state)
    {
        if(level().isClientSide||!EvaMechanicalFrameR52.active(this)||!state.contains("Crouching")||!state.contains("Prone")||!state.contains("VisualPose")||!state.contains("CrouchBlend")||!state.contains("ProneBlend")||!state.contains("StanceLevel"))throw new IllegalStateException("Captured actual occupied stance required");
        int visual=state.getInt("VisualPose");float crouch=state.getFloat("CrouchBlend"),prone=state.getFloat("ProneBlend"),stance=state.getFloat("StanceLevel");if(visual<VISUAL_NORMAL||visual>VISUAL_LIVE_JUMP||!Float.isFinite(crouch+prone+stance)||crouch<0||crouch>1||prone<0||prone>1||stance<0||stance>3)throw new IllegalStateException("Captured actual stance channels invalid");
        entityData.set(DATA_CROUCHING,state.getBoolean("Crouching"));entityData.set(DATA_PRONE,state.getBoolean("Prone"));entityData.set(DATA_VISUAL_POSE,visual);entityData.set(DATA_RIFLE_CROUCH,crouch);entityData.set(DATA_RIFLE_PRONE,prone);entityData.set(DATA_RIFLE_STANCE,stance);
    }
    /** The body is already on the checked upright rigid frame. Publish that
     * same heading when normal rendering resumes; position is unchanged. */
    void adoptVerifiedMechanicalReleaseYawR52(float observedYaw)
    {
        if(this.level().isClientSide||!Float.isFinite(observedYaw)||!EvaMechanicalFrameR52.active(this)||!this.isNervLogisticsLocked())
            throw new IllegalStateException("Actual checked mechanical release required");
        this.entityData.set(DATA_NERV_LOGISTICS_YAW,observedYaw);this.setYRot(observedYaw);this.yRotO=observedYaw;this.yBodyRot=this.yBodyRotO=observedYaw;this.yHeadRot=this.yHeadRotO=observedYaw;
    }

    public void moveOnNervCarrier(double x, double y, double z, float yaw)
    {
        this.moveOnNervCarrier(x,y,z,yaw,true);
    }

    private void moveOnNervCarrier(double x,double y,double z,float yaw,boolean sync)
    {
        if (this.level().isClientSide)
        {
            return;
        }
        this.getNavigation().stop();
        this.setTarget(null);
        this.setPos(x, y, z);
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(yaw, 0.0F);
        this.entityData.set(DATA_NERV_LOGISTICS_YAW, yaw);
        this.yRotO = this.yBodyRot = this.yHeadRot = yaw;
        this.yBodyRotO = this.yHeadRotO = yaw;
        this.xRotO = 0.0F;
        this.fallDistance = 0.0F;
        this.setNoGravity(true);
        this.hasImpulse = true;
        if(sync)this.syncPassengerAssembly();
    }

    /** The route owns the full checked assembly; sync the pilot exactly once. */
    void moveOnRigidNervCarrierR52(Vec3 root,float yaw,EntryPlugCarrierEntity plug,com.projectseele.world.RigidTransform plugWorld)
    {
        if(this.level().isClientSide||!EvaMechanicalFrameR52.active(this)||plug.getVehicle()!=this)
            throw new IllegalStateException("Original rigid mechanical owner absent");
        this.moveOnNervCarrier(root.x,root.y,root.z,yaw,false);
        plug.setCanonicalTransform(plugWorld);
        this.syncPassengerAssembly();
    }

    void moveHullOnRigidNervCarrierR52(Vec3 root,float yaw)
    {
        if(this.level().isClientSide||!EvaMechanicalFrameR52.active(this)
                ||EvaMechanicalFrameR52.kind(this)!=com.projectseele.world.TransportMembershipR52.Kind.HULL_ONLY_RECOVERY
                ||!this.getPassengers().isEmpty())throw new IllegalStateException("Actual unoccupied original hull required");
        this.moveOnNervCarrier(root.x,root.y,root.z,yaw,false);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot,
                       int lerpSteps, boolean teleport)
    {
        /*
         * Logistics and launch publish a fractional authoritative transform
         * every server tick.  Always accept those packets and interpolate
         * them locally; the retired shared-clock render override ignored the
         * packet stream and made the giant mesh visibly snap at phase points.
         */
        // Drawing the lance out of Lilith, every client places the chassis itself (EvaLanceDrawR66.face).
        if (EvaLanceDrawR66.active(this)) return;
        int steps = this.isNervLogisticsLocked() || this.isLaunchSequenceActive()
                ? 2 : lerpSteps;
        // R64 (flow, "step"): through a kick's step in the body is carried by the row's clock (stepRootR64); the
        // server's packet gives its height and its turn. (A packet that sets the body down at once is not obeyed
        // either: the server has the body a tick or two behind in the stride, and the stride's ticks to come are
        // added to wherever it stands. Whatever it is off by is made up when the stride is over.)
        if (this.stepRootActiveR64)
        {
            this.stepRootServerXR64 = x; this.stepRootServerZR64 = z;
            super.lerpTo(this.getX(), y, this.getZ(), yRot, xRot, steps, false);
            return;
        }
        if (this.level().isClientSide && this.packetPlaybackR66())
            this.packetPlaybackR66.accept(x, y, z, yRot, this.getX(), this.getY(), this.getZ(), this.getYRot(), net.minecraft.Util.getNanos());
        else this.packetPlaybackR66.reset();
        super.lerpTo(x, y, z, yRot, xRot, steps, teleport);
    }

    /** R66: the server's ground movement played back tick for tick (EvaPacketPlaybackR66); every other case keeps vanilla's. */
    private final EvaPacketPlaybackR66 packetPlaybackR66 = new EvaPacketPlaybackR66();
    private final double[] packetPointR66 = new double[4];
    private boolean packetPlaybackR66()
    {
        return EvaPacketPlaybackR66.ENABLED && EvaGameplayMotionR32.serverMovement(this) && !this.isControlledByLocalInstance()
                && !this.stepRootActiveR64 && !this.isNervLogisticsLocked() && !this.isLaunchSequenceActive()
                && !this.hasActiveCarrierMotion() && !this.isFirstBattleActive() && !EvaMechanicalFrameR52.active(this)
                && !EvaLanceDrawR66.active(this) && !EvaDogmaClimbR66.active(this) && !this.heldByMoveR66()
                && !com.projectseele.physics.CombatBodyDynamics.active(this);
    }

    private void beginCarrierMotion(Vec3 from, Vec3 to, int duration)
    {
        this.clearTvPersonnelHeldFrameR44();
        this.tvPersonnelClockSessionR44++;
        this.entityData.set(DATA_TV_PERSONNEL_SESSION_R44,Long.toString(this.tvPersonnelClockSessionR44));
        this.entityData.set(DATA_CARRIER_FRAME_R39, false);
        this.entityData.set(DATA_CARRIER_FROM_X, (float) from.x);
        this.entityData.set(DATA_CARRIER_FROM_Y, (float) from.y);
        this.entityData.set(DATA_CARRIER_FROM_Z, (float) from.z);
        this.entityData.set(DATA_CARRIER_TO_X, (float) to.x);
        this.entityData.set(DATA_CARRIER_TO_Y, (float) to.y);
        this.entityData.set(DATA_CARRIER_TO_Z, (float) to.z);
        this.entityData.set(DATA_CARRIER_MOTION_DURATION,
                Math.max(1, duration));
        this.entityData.set(DATA_CARRIER_MOTION_START,
                (int) this.level().getGameTime());
        this.entityData.set(DATA_CARRIER_MOTION_ACTIVE, true);
    }

    /** Publishes one deterministic motion clock for the wet-cage rail. */
    public void beginNervCarrierMotion(Vec3 from, Vec3 to, int duration)
    {
        if (!this.level().isClientSide)
        {
            this.beginCarrierMotion(from, to, duration);
        }
    }

    /** Streaming flights publish the actual pair of positions, never a speculative full leg. */
    public void publishAirCarrierFrameR39(Vec3 previous, Vec3 current)
    {
        if(this.level().isClientSide)return;
        beginCarrierMotion(previous,current,1);
        this.entityData.set(DATA_CARRIER_FRAME_R39,true);
        this.entityData.set(DATA_CARRIER_MOTION_START,(int)this.level().getGameTime()-1);
    }

    public Vec3 sampleCarrierMotion(float partialTick)
    {
        if(this.tvPersonnelClockHeldR44())return this.tvPersonnelFrozenPositionR44();
        int duration = Math.max(1,
                this.entityData.get(DATA_CARRIER_MOTION_DURATION));
        /*
         * Subtract the integral clock before introducing a fractional frame.
         * R28 is already beyond 2.4 million game ticks; converting that
         * absolute value to float first leaves only 0.25-tick precision.  At
         * catapult speed that quantized each supposedly smooth frame into an
         * approximately one-block jump.  Moving Elevators keeps its last and
         * current coordinates as doubles; this curve now preserves the same
         * precision contract.
         */
        long elapsedTicks = this.level().getGameTime()
                - (long) this.entityData.get(DATA_CARRIER_MOTION_START);
        double progress = Mth.clamp(
                (elapsedTicks + (double) partialTick) / duration,
                0.0D, 1.0D);
        // Quintic smoothstep matches EvaLogisticsDirector exactly: both the
        // server collision body and every render frame sample one curve.
        double eased = progress * progress * progress
                * (progress * (progress * 6.0D - 15.0D) + 10.0D);
        if (this.getLaunchPhase() == LAUNCH_ASCENT
                && this.entityData.get(DATA_CARRIER_FROM_Y) < -200
                && this.entityData.get(DATA_CARRIER_TO_Y) >= 80)
            eased = com.projectseele.world.LaunchMotionR29.progress(progress);
        if(this.entityData.get(DATA_CARRIER_FRAME_R39))eased=progress;
        return new Vec3(
                Mth.lerp(eased,
                        this.entityData.get(DATA_CARRIER_FROM_X),
                        this.entityData.get(DATA_CARRIER_TO_X)),
                com.projectseele.world.CarrierGuidePath.height(
                        new Vec3(this.entityData.get(DATA_CARRIER_FROM_X),this.entityData.get(DATA_CARRIER_FROM_Y),this.entityData.get(DATA_CARRIER_FROM_Z)),
                        new Vec3(this.entityData.get(DATA_CARRIER_TO_X),this.entityData.get(DATA_CARRIER_TO_Y),this.entityData.get(DATA_CARRIER_TO_Z)),eased),
                Mth.lerp(eased,
                        this.entityData.get(DATA_CARRIER_FROM_Z),
                        this.entityData.get(DATA_CARRIER_TO_Z)));
    }

    public boolean hasActiveCarrierMotion()
    {
        return this.entityData.get(DATA_CARRIER_MOTION_ACTIVE)||this.tvPersonnelClockHeldR44()
                ||this.level().isClientSide&&this.clientCarrierFramePendingR35&&this.clientCarrierObservedLiveR50;
    }
    private boolean clientCarrierFramePendingR35;
    private boolean clientCarrierObservedLiveR50;
    /** Can run outside chunk-gated AI ticks: the server already owns this path. */
    public void syncClientCarrierFrameR35()
    {
        if(!this.level().isClientSide)return;
        if(this.entityData.get(DATA_CARRIER_MOTION_ACTIVE)||this.tvPersonnelClockHeldR44())
        {
            this.clientCarrierObservedLiveR50=true;
            Vec3 previous=this.sampleCarrierMotion(-1),current=this.sampleCarrierMotion(0);
            this.setPos(current.x,current.y,current.z);
            this.xOld=this.xo=previous.x;this.yOld=this.yo=previous.y;this.zOld=this.zo=previous.z;
        }
        else if(this.clientCarrierFramePendingR35&&this.clientCarrierObservedLiveR50
                &&this.entityData.get(DATA_CARRIER_MOTION_START)!=0)
        {
            double x=this.entityData.get(DATA_CARRIER_TO_X),y=this.entityData.get(DATA_CARRIER_TO_Y),z=this.entityData.get(DATA_CARRIER_TO_Z);
            super.lerpTo(x,y,z,this.getYRot(),this.getXRot(),1,true);this.setPos(x,y,z);
            this.xOld=this.xo=x;this.yOld=this.yo=y;this.zOld=this.zo=z;
            this.clientCarrierObservedLiveR50=false;
        }
        else
        {
            // Initial entity metadata may contain the endpoint of a transfer
            // completed before tracking began. Vanilla's current entity
            // position owns that case; it is not a newly completed motion.
            this.clientCarrierFramePendingR35=false;
            this.clientCarrierObservedLiveR50=false;
            return;
        }
        this.clientCarrierFramePendingR35=false;this.setDeltaMovement(Vec3.ZERO);this.syncPassengerAssembly();
    }

    /** One render-time frame, matching vanilla's previous/current tick convention. */
    public Vec3 carrierRenderPosition(float partialTick)
    {
        if(this.tvPersonnelClockHeldR44())return this.tvPersonnelFrozenPositionR44();
        return this.hasActiveCarrierMotion()
                ? this.sampleCarrierMotion(partialTick - 1.0F)
                : this.getPosition(partialTick);
    }

    private void endCarrierMotion()
    {
        this.clearTvPersonnelHeldFrameR44();
        this.tvPersonnelOwnedKindR44=0;
        if(!this.level().isClientSide&&this.entityData.get(DATA_CARRIER_MOTION_ACTIVE))
        {
            // Commit the actual stop, including an interrupted transfer. The
            // final frame must not fall back to an old ridden-entity position.
            this.entityData.set(DATA_CARRIER_FROM_X,(float)this.getX());this.entityData.set(DATA_CARRIER_TO_X,(float)this.getX());
            this.entityData.set(DATA_CARRIER_FROM_Y,(float)this.getY());this.entityData.set(DATA_CARRIER_TO_Y,(float)this.getY());
            this.entityData.set(DATA_CARRIER_FROM_Z,(float)this.getZ());this.entityData.set(DATA_CARRIER_TO_Z,(float)this.getZ());
        }
        this.entityData.set(DATA_CARRIER_MOTION_ACTIVE, false);
    }

    private CompoundTag tvPersonnelClockTagR44=new CompoundTag();
    private net.minecraft.nbt.Tag tvPersonnelOpaqueClockPayloadR44;
    private boolean tvPersonnelClockPersistenceInvalidR44;
    private boolean tvPersonnelClockReloadPendingR44;
    private int tvPersonnelOwnedKindR44,tvPersonnelHeldElapsedR44;
    private long tvPersonnelClockSessionR44;
    private String tvPersonnelClockFaultR44="";
    public boolean isStreamingAirCarrierFrameR44(){return this.entityData.get(DATA_CARRIER_FRAME_R39);}
    public boolean hasTimedCarrierMotionR44(){return this.entityData.get(DATA_CARRIER_MOTION_ACTIVE)&&!this.isStreamingAirCarrierFrameR44();}
    public Vec3 carrierMotionFromR44(){return new Vec3(this.entityData.get(DATA_CARRIER_FROM_X),this.entityData.get(DATA_CARRIER_FROM_Y),this.entityData.get(DATA_CARRIER_FROM_Z));}
    public Vec3 carrierMotionToR44(){return new Vec3(this.entityData.get(DATA_CARRIER_TO_X),this.entityData.get(DATA_CARRIER_TO_Y),this.entityData.get(DATA_CARRIER_TO_Z));}
    public int carrierMotionDurationR44(){return Math.max(1,this.entityData.get(DATA_CARRIER_MOTION_DURATION));}
    public int tvPersonnelCarrierElapsedR44()
    {
        if(this.tvPersonnelClockHeldR44())return this.entityData.get(DATA_TV_PERSONNEL_ELAPSED_R44);
        return (int)Math.max(0,Math.min(this.carrierMotionDurationR44(),this.level().getGameTime()-(long)this.entityData.get(DATA_CARRIER_MOTION_START)));
    }
    public boolean tvPersonnelClockHeldR44(){return this.entityData.get(DATA_TV_PERSONNEL_CLOCK_HELD_R44);}
    public long tvPersonnelClockSessionR44(){try{return Long.parseLong(this.entityData.get(DATA_TV_PERSONNEL_SESSION_R44));}catch(NumberFormatException ignored){return 0;}}
    public boolean tvPersonnelClockPersistenceInvalidR44(){return this.tvPersonnelClockPersistenceInvalidR44;}
    public String tvPersonnelClockFaultR44(){return this.tvPersonnelClockFaultR44;}
    public int tvPersonnelSavedKindR44(){return this.tvPersonnelClockTagR44.getInt("Kind");}
    public boolean hasSavedTvPersonnelOwnershipR44()
    {
        return this.tvPersonnelClockTagR44.hasUUID("Owner")&&this.tvPersonnelClockTagR44.getUUID("Owner").equals(this.getUUID())
                &&this.tvPersonnelClockTagR44.getString("Dimension").equals("projectseele:geofront");
    }
    public boolean hasSavedTvPersonnelActiveClockR44(){return this.hasSavedTvPersonnelOwnershipR44()&&this.tvPersonnelClockTagR44.getBoolean("Active");}
    private static String tvPersonnelPositionKeyR44(Vec3 p){return p.x+","+p.y+","+p.z;}
    private Vec3 tvPersonnelFrozenPositionR44()
    {
        try
        {
            String[] q=this.entityData.get(DATA_TV_PERSONNEL_FROZEN_R44).split(",");
            if(q.length==3){double x=Double.parseDouble(q[0]),y=Double.parseDouble(q[1]),z=Double.parseDouble(q[2]);
                if(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z))return new Vec3(x,y,z);}
        }
        catch(NumberFormatException ignored){ }
        return this.position();
    }
    private void clearTvPersonnelHeldFrameR44()
    {
        if(this.tvPersonnelClockHeldR44()&&!this.level().isClientSide&&this.entityData.get(DATA_CARRIER_MOTION_ACTIVE))
            this.entityData.set(DATA_CARRIER_MOTION_START,(int)(this.level().getGameTime()-this.tvPersonnelHeldElapsedR44));
        this.entityData.set(DATA_TV_PERSONNEL_CLOCK_HELD_R44,false);
        this.tvPersonnelClockReloadPendingR44=false;this.tvPersonnelClockFaultR44="";
    }
    /** Shared by AI and the Director: only the owned motion clocks are stopped. */
    public boolean refreshTvPersonnelClockHoldR44()
    {
        if(this.level().isClientSide)return this.tvPersonnelClockHeldR44();
        var decision=com.projectseele.world.TvPersonnelOwnedMotionR44.unit(this);
        if(!decision.owned())
        {
            this.clearTvPersonnelHeldFrameR44();return false;
        }
        if(this.tvPersonnelOwnedKindR44!=decision.kind())
        {this.tvPersonnelOwnedKindR44=decision.kind();this.tvPersonnelClockSessionR44++;this.entityData.set(DATA_TV_PERSONNEL_SESSION_R44,Long.toString(this.tvPersonnelClockSessionR44));}
        String fault=this.tvPersonnelClockPersistenceInvalidR44?"保存的本机时钟版本或数据未知，保留原NBT并停止。":decision.fault().orElse("");
        if(!fault.isEmpty())
        {
            if(!this.tvPersonnelClockHeldR44())
            {
                this.tvPersonnelHeldElapsedR44=this.entityData.get(DATA_CARRIER_MOTION_ACTIVE)?this.tvPersonnelCarrierElapsedR44():0;
                this.entityData.set(DATA_TV_PERSONNEL_ELAPSED_R44,this.tvPersonnelHeldElapsedR44);
                this.entityData.set(DATA_TV_PERSONNEL_FROZEN_R44,tvPersonnelPositionKeyR44(this.position()));
                this.entityData.set(DATA_TV_PERSONNEL_CLOCK_HELD_R44,true);
            }
            this.tvPersonnelClockFaultR44=fault;this.setDeltaMovement(Vec3.ZERO);
            Vec3 frozen=this.tvPersonnelFrozenPositionR44();
            if(this.position().distanceToSqr(frozen)>1e-12)this.setPos(frozen.x,frozen.y,frozen.z);
            com.projectseele.world.TvPersonnelOwnedMotionR44.keepWetMachines((ServerLevel)this.level(),this.getUnitVariant());
            return true;
        }
        this.clearTvPersonnelHeldFrameR44();return false;
    }
    private void saveTvPersonnelClockR44(CompoundTag tag)
    {
        if(this.tvPersonnelClockPersistenceInvalidR44)
        {if(this.tvPersonnelOpaqueClockPayloadR44!=null)tag.put("SeeleTvPersonnelClockR44",this.tvPersonnelOpaqueClockPayloadR44.copy());
            else if(!this.tvPersonnelClockTagR44.isEmpty())tag.put("SeeleTvPersonnelClockR44",this.tvPersonnelClockTagR44.copy());return;}
        var decision=com.projectseele.world.TvPersonnelOwnedMotionR44.unit(this);
        if(!decision.owned()&&this.tvPersonnelClockTagR44.isEmpty())return;
        CompoundTag saved=this.tvPersonnelClockTagR44.copy();
        saved.putInt("Version",1);saved.putUUID("Owner",this.getUUID());saved.putString("Dimension","projectseele:geofront");
        saved.putInt("Kind",decision.owned()?decision.kind():0);saved.putLong("Session",this.tvPersonnelClockSessionR44);
        saved.putBoolean("Active",decision.owned()&&this.hasTimedCarrierMotionR44());saved.putBoolean("Held",decision.owned()&&this.tvPersonnelClockHeldR44());
        saved.putInt("Duration",this.carrierMotionDurationR44());saved.putInt("Elapsed",this.hasTimedCarrierMotionR44()?this.tvPersonnelCarrierElapsedR44():0);
        Vec3 from=this.carrierMotionFromR44(),to=this.carrierMotionToR44(),frozen=this.tvPersonnelClockHeldR44()?this.tvPersonnelFrozenPositionR44():this.position();
        for(String name:new String[]{"From","To","Frozen"})
        {
            Vec3 p=name.equals("From")?from:name.equals("To")?to:frozen;
            saved.putDouble(name+"X",p.x);saved.putDouble(name+"Y",p.y);saved.putDouble(name+"Z",p.z);
        }
        saved.putInt("LaunchPhase",this.getLaunchPhase());saved.putInt("LaunchTicks",this.getLaunchTicks());saved.putInt("ActivationTicks",this.getActivationTicks());
        tag.put("SeeleTvPersonnelClockR44",saved);this.tvPersonnelClockTagR44=saved.copy();
    }
    private void loadTvPersonnelClockR44(CompoundTag tag)
    {
        if(!tag.contains("SeeleTvPersonnelClockR44"))return;
        if(!(tag.get("SeeleTvPersonnelClockR44") instanceof CompoundTag))
        {
            this.tvPersonnelOpaqueClockPayloadR44=tag.get("SeeleTvPersonnelClockR44").copy();
            this.tvPersonnelClockPersistenceInvalidR44=true;
            this.entityData.set(DATA_TV_PERSONNEL_FROZEN_R44,tvPersonnelPositionKeyR44(this.position()));
            if(com.projectseele.world.TvPersonnelOwnedMotionR44.unit(this).owned())this.entityData.set(DATA_TV_PERSONNEL_CLOCK_HELD_R44,true);
            return;
        }
        this.tvPersonnelClockTagR44=tag.getCompound("SeeleTvPersonnelClockR44").copy();
        CompoundTag saved=this.tvPersonnelClockTagR44;this.tvPersonnelClockReloadPendingR44=true;
        boolean valid=saved.getInt("Version")==1&&this.hasSavedTvPersonnelOwnershipR44();
        int duration=saved.getInt("Duration"),elapsed=saved.getInt("Elapsed"),kind=saved.getInt("Kind");
        valid&=duration>=1&&duration<=100000&&elapsed>=0&&elapsed<=duration&&kind>=0&&kind<=3&&saved.getLong("Session")>=0;
        for(String name:new String[]{"From","To","Frozen"})for(String axis:new String[]{"X","Y","Z"})
            valid&=saved.contains(name+axis)&&Double.isFinite(saved.getDouble(name+axis));
        this.tvPersonnelClockPersistenceInvalidR44=!valid;
        Vec3 frozen=valid?new Vec3(saved.getDouble("FrozenX"),saved.getDouble("FrozenY"),saved.getDouble("FrozenZ")):this.position();
        this.entityData.set(DATA_TV_PERSONNEL_FROZEN_R44,tvPersonnelPositionKeyR44(frozen));
        if(valid)
        {
            this.tvPersonnelOwnedKindR44=kind;this.tvPersonnelClockSessionR44=saved.getLong("Session");this.tvPersonnelHeldElapsedR44=elapsed;
            this.entityData.set(DATA_TV_PERSONNEL_SESSION_R44,Long.toString(this.tvPersonnelClockSessionR44));
            this.entityData.set(DATA_TV_PERSONNEL_ELAPSED_R44,elapsed);
            if(kind==0&&!saved.getBoolean("Active")&&!saved.getBoolean("Held")
                    &&!com.projectseele.world.TvPersonnelOwnedMotionR44.unit(this).owned())
            {
                // A deployed EVA can have walked away from its last launch
                // pad. Never publish that retired endpoint as a fresh frame.
                Vec3 current=this.position();
                this.entityData.set(DATA_CARRIER_FROM_X,(float)current.x);this.entityData.set(DATA_CARRIER_TO_X,(float)current.x);
                this.entityData.set(DATA_CARRIER_FROM_Y,(float)current.y);this.entityData.set(DATA_CARRIER_TO_Y,(float)current.y);
                this.entityData.set(DATA_CARRIER_FROM_Z,(float)current.z);this.entityData.set(DATA_CARRIER_TO_Z,(float)current.z);
                this.entityData.set(DATA_CARRIER_MOTION_DURATION,1);this.entityData.set(DATA_CARRIER_MOTION_START,0);
                this.entityData.set(DATA_CARRIER_MOTION_ACTIVE,false);this.entityData.set(DATA_CARRIER_FRAME_R39,false);
                this.entityData.set(DATA_TV_PERSONNEL_FROZEN_R44,tvPersonnelPositionKeyR44(current));
                this.entityData.set(DATA_TV_PERSONNEL_ELAPSED_R44,0);this.tvPersonnelHeldElapsedR44=0;
                return;
            }
            this.entityData.set(DATA_CARRIER_FROM_X,(float)saved.getDouble("FromX"));this.entityData.set(DATA_CARRIER_FROM_Y,(float)saved.getDouble("FromY"));this.entityData.set(DATA_CARRIER_FROM_Z,(float)saved.getDouble("FromZ"));
            this.entityData.set(DATA_CARRIER_TO_X,(float)saved.getDouble("ToX"));this.entityData.set(DATA_CARRIER_TO_Y,(float)saved.getDouble("ToY"));this.entityData.set(DATA_CARRIER_TO_Z,(float)saved.getDouble("ToZ"));
            this.entityData.set(DATA_CARRIER_MOTION_DURATION,duration);this.entityData.set(DATA_CARRIER_MOTION_START,(int)(this.level().getGameTime()-elapsed));
            this.entityData.set(DATA_CARRIER_MOTION_ACTIVE,saved.getBoolean("Active"));this.entityData.set(DATA_CARRIER_FRAME_R39,false);
        }
        // The packet's first held frame is available before any client clock
        // samples. Only an attached, loaded, checked plant may clear this.
        if(com.projectseele.world.TvPersonnelOwnedMotionR44.unit(this).owned())this.entityData.set(DATA_TV_PERSONNEL_CLOCK_HELD_R44,true);
    }

    public void endNervCarrierMotion()
    {
        if (!this.level().isClientSide)
        {
            this.endCarrierMotion();
        }
    }

    public int mechanicalRevisionR30(){return this.entityData.get(MECHANICAL_REVISION_R30);}

    /** A mechanical handoff must discard the previous action and stance, not just its velocity. */
    public void normalizeAfterTransportR30(boolean stored)
    {
        if(level().isClientSide)return;
        boolean preserveProne=!stored&&EvaAirTransportR31.pickupProne(this);
        boolean preserveCrouch=!stored&&EvaAirTransportR31.pickupCrouch(this);
        EvaAirTransportR31.clear(this);EvaCombatR31.clear(this);CombatFeelR31.clear(this);
        this.entityData.set(DATA_CARRIER_RISE_R26,0F);this.oldCarrierRiseR26=0;
        endNervCarrierMotion();cancelLiveActionsForStanceChange();cancelHeavyMotion();clearJumpRequestState();
        if(isLaunchSequenceActive())resetLaunchSequence();
        if(stored)clearSortieDestination();
        this.entityData.set(DATA_CROUCHING,preserveCrouch);this.entityData.set(DATA_PRONE,preserveProne);this.entityData.set(DATA_SPRINTING,false);
        this.entityData.set(DATA_VISUAL_POSE,VISUAL_NORMAL);this.entityData.set(DATA_ACTIVATION_TICKS,0);
        this.entityData.set(DATA_CANNON_CHARGE,0);this.entityData.set(DATA_CANNON_AIM_PITCH,0F);this.entityData.set(DATA_N2_ARM_TICKS,0);
        for(var key:java.util.List.of(DATA_RIFLE_CROUCH,DATA_RIFLE_PRONE,DATA_RIFLE_READY,DATA_RIFLE_RECOIL,DATA_RIFLE_GAIT,DATA_RIFLE_MOVE,DATA_RIFLE_RUN,DATA_RIFLE_STANCE))this.entityData.set(key,0F);
        this.rifleSightHeldR45=false;this.rifleSightPilotR45=null;this.entityData.set(DATA_RIFLE_SIGHT_R45,0F);
        this.entityData.set(DATA_RIFLE_STANCE,preserveProne?3F:preserveCrouch?1F:0F);
        this.entityData.set(DATA_RIFLE_PRONE,preserveProne?1F:0F);
        this.entityData.set(DATA_RIFLE_CROUCH,preserveCrouch?1F:0F);this.rifleStanceVelocity=0;
        this.chargingHeld=false;this.rifleStanceInitialized=true;this.setTarget(null);this.getNavigation().stop();
        this.getPersistentData().putBoolean("UNTransportAutoload",false);
        this.getPersistentData().remove("R30AwaitingIntake");this.getPersistentData().remove("R30AwaitingNervRecovery");
        this.getPersistentData().remove("R31GroundHold");this.getPersistentData().remove("R31GroundHoldAt");
        EvaShutdownR30.waitingR31(this,false);
        EvaDorsalMechanism.set(this,0,0);setDeltaMovement(Vec3.ZERO);setNervLogisticsLocked(stored);setNoGravity(stored);updatePoseDimensions();
        this.entityData.set(MECHANICAL_REVISION_R30,mechanicalRevisionR30()+1);
        if(!stored)EvaShutdownR30.ensureUnpilotedR31(this);
    }

    /** Local action clocks are not part of SynchedEntityData and need their own invalidation. */
    public void resetClientMechanicalClocksR30()
    {
        if(!level().isClientSide)return;
        clearJumpRequestState();clientRootFamily=-1;clientRootSequence=-1;clientRootPrevious=Vec3.ZERO;
        clientMeleeStartTick=clientSmashStartTick=clientKickStartTick=-1000;
        clientActionPhasePrevious=clientActionPhase=this.entityData.get(DATA_LIVE_ACTION_PHASE);clientActionPhaseTick=tickCount;
        var keys=java.util.List.of(DATA_RIFLE_CROUCH,DATA_RIFLE_PRONE,DATA_RIFLE_READY,DATA_RIFLE_RECOIL,DATA_RIFLE_GAIT,DATA_RIFLE_MOVE,DATA_RIFLE_RUN,DATA_RIFLE_STANCE);
        // A newly tracked actor may already have a nonzero mechanical epoch
        // and a valid stationary prone/rifle pose. Seed from this complete
        // metadata packet; forcing zero can outlive it indefinitely because
        // unchanged server values do not generate another data update.
        for(int i=0;i<rifleSignalCurrent.length;i++){float value=this.entityData.get(keys.get(i));rifleSignalCurrent[i]=rifleSignalPrevious[i]=value;rifleSignalTicks[i]=tickCount;poseSignalClocks[i].snap(value);}
        actionSignalClock.snap(clientActionPhase);EvaDorsalMechanism.clearViewR30(this);refreshDimensions();
    }

    public void stowHandsForShutdownR30()
    {
        if(level().isClientSide)return;cancelLiveActionsForStanceChange();cancelHeavyMotion();chargingHeld=false;
        entityData.set(DATA_AT_ON,false);entityData.set(DATA_CANNON_CHARGE,0);entityData.set(DATA_N2_ARM_TICKS,0);selectWeapon(WEAPON_FISTS);
    }

    /** Keeps EVA -> entry plug -> pilot together after authoritative motion. */
    private void syncPassengerAssembly()
    {
        for (Entity passenger : this.getPassengers())
        {
            this.positionRider(passenger, Entity::setPos);
            if (passenger instanceof EntryPlugCarrierEntity plug)
            {
                plug.syncPilotPositionNow();
            }
        }
    }

    /** Clears combat/launch motion before the surface carrier descends. */
    public void prepareForNervRecovery()
    {
        this.stowHandsForShutdownR30();
        if (this.isLaunchSequenceActive())
        {
            this.resetLaunchSequence();
        }
        this.clearSortieDestination();
        this.entityData.set(DATA_CROUCHING, false);
        this.entityData.set(DATA_PRONE, false);
        this.entityData.set(DATA_SPRINTING, false);
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        this.chargingHeld = false;
        this.clearPilotMotion();
        this.updatePoseDimensions();
        this.setNoGravity(true);
    }
    /** The armed carrier bed remains known while the EVA is rising above scan range. */
    @Nullable
    public BlockPos getLaunchBedPosition()
    {
        return this.launchBedPos;
    }

    public boolean isLaunchSequenceActive()
    {
        return this.getLaunchPhase() != LAUNCH_IDLE;
    }

    public boolean hasSortieDestination()
    {
        return this.sortieDestinationDimension != null && this.sortieDestinationBed != null;
    }

    @Nullable
    public ResourceKey<Level> getSortieDestinationDimension()
    {
        return this.sortieDestinationDimension;
    }

    @Nullable
    public BlockPos getSortieDestinationBed()
    {
        return this.sortieDestinationBed;
    }

    /** Arms one exact surface shaft for the next completed launch. */
    public void setSortieDestination(ResourceKey<Level> dimension, BlockPos bed)
    {
        this.sortieDestinationDimension = dimension;
        this.sortieDestinationBed = bed.immutable();
    }

    /** Keeps an unpiloted linked EVA frozen on its assigned underground carrier. */
    public void setSortieParkingBed(BlockPos bed)
    {
        this.sortieParkingBed = bed.immutable();
    }

    public void clearSortieDestination()
    {
        this.sortieDestinationDimension = null;
        this.sortieDestinationBed = null;
        this.sortieParkingBed = null;
    }

    /** Moves an unoccupied parked EVA between audited launch facilities. */
    @Nullable
    public EvaUnit01Entity transferUnpilotedTo(ServerLevel destination, Vec3 position,
                                                float yaw)
    {
        if (this.isVehicle() || this.isPassenger() || this.isLaunchSequenceActive()
                || this.level() == destination)
        {
            return null;
        }
        Entity moved = this.changeDimension(destination,
                directTeleporter(position, Vec3.ZERO, yaw, 0.0F));
        if (!(moved instanceof EvaUnit01Entity relocated))
        {
            return null;
        }
        relocated.setRot(yaw, 0.0F);
        relocated.yRotO = relocated.yBodyRot = relocated.yHeadRot = yaw;
        relocated.setYBodyRot(yaw);
        relocated.setYHeadRot(yaw);
        relocated.setDeltaMovement(Vec3.ZERO);
        relocated.setNoGravity(false);
        return relocated;
    }

    /** A NERV launch bed is identified by the lodestone directly under the carrier. */
    @Nullable
    public BlockPos findLaunchBed()
    {
        if(this.isExperimentalUnit())return null;
        var installedTrayBed = com.projectseele.world.CarrierBayTrayR53.launchBed(this);
        if (installedTrayBed != null) return installedTrayBed;
        BlockPos base = BlockPos.containing(this.getX(), this.getY() - 0.2D, this.getZ());
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int depth = 0; depth <= 2; depth++)
        {
            for (int x = -LAUNCH_CARRIER_HALF;
                 x <= LAUNCH_CARRIER_HALF; x++)
            {
                for (int z = -LAUNCH_CARRIER_HALF;
                     z <= LAUNCH_CARRIER_HALF; z++)
                {
                    BlockPos candidate = base.offset(x, -depth, z);
                    if (!this.level().getBlockState(candidate).is(Blocks.LODESTONE))
                    {
                        continue;
                    }
                    if (this.level() instanceof ServerLevel server
                            && FacilityV2EvaRuntime.ready(
                            server, this.getUnitVariant()))
                    {
                        if (!EvaLogisticsDirector.isAssignedLowerLaunchBed(
                                server, this.getUnitVariant(), candidate))
                        {
                            continue;
                        }
                    }
                    else if (this.level() instanceof ServerLevel server
                            ? EvaHangarBuilder.isHangarBed(server, candidate)
                            : EvaHangarBuilder.isHangarBed(candidate))
                    {
                        continue;
                    }
                    double distance = this.distanceToSqr(candidate.getX() + 0.5D,
                            this.getY(), candidate.getZ() + 0.5D);
                    if (distance < nearestDistance)
                    {
                        nearest = candidate.immutable();
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    private boolean launchBedClaimedByAnother(BlockPos bed)
    {
        if (!(this.level() instanceof ServerLevel serverLevel))
        {
            return false;
        }
        AABB area = new AABB(bed).inflate(16.0D, 64.0D, 16.0D);
        return !serverLevel.getEntitiesOfClass(EvaUnit01Entity.class, area,
                unit -> unit != this && unit.isAlive() && unit.isLaunchSequenceActive()
                        && bed.equals(unit.getLaunchBedPosition())).isEmpty();
    }

    public float getActivationProgress(float partialTick)
    {
        return Mth.clamp((120.0F - this.getActivationTicks() + partialTick) / 120.0F, 0.0F, 1.0F);
    }

    public int getVisualPose()
    {
        return this.entityData.get(DATA_VISUAL_POSE);
    }

    /** Development-only fixed pose used by the screenshot Visual Lab. */
    public void setVisualPose(int pose)
    {
        int safePose = Mth.clamp(pose, VISUAL_NORMAL, VISUAL_LIVE_JUMP);
        this.entityData.set(DATA_VISUAL_POSE, safePose);
        if (safePose == VISUAL_KNIFE_WINDUP || safePose == VISUAL_KNIFE_CONTACT
                || safePose == VISUAL_KNIFE_RECOVERY || safePose == VISUAL_KNIFE_READY
                || safePose == VISUAL_CROUCH_KNIFE_CONTACT
                || safePose == VISUAL_PRONE_KNIFE_CONTACT
                || safePose == VISUAL_LIVE_KNIFE
                || safePose == VISUAL_LIVE_KNIFE_HEAVY)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_KNIFE);
        }
        else if (safePose == VISUAL_CANNON || safePose == VISUAL_PRONE_CANNON)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_CANNON);
        }
        else if (safePose == VISUAL_RIFLE || safePose == VISUAL_RIFLE_WALK_CONTACT
                || safePose == VISUAL_CROUCH_RIFLE_CONTACT
                || safePose == VISUAL_PRONE_RIFLE
                || safePose == VISUAL_LIVE_RIFLE)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_RIFLE);
        }
        else if (safePose == VISUAL_LANCE_WINDUP || safePose == VISUAL_LANCE_CONTACT
                || safePose == VISUAL_LANCE_RECOVERY || safePose == VISUAL_LANCE_READY
                || safePose == VISUAL_CROUCH_LANCE_CONTACT
                || safePose == VISUAL_PRONE_LANCE_CONTACT
                || safePose == VISUAL_LIVE_LANCE)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_LANCE);
        }
        else if (safePose == VISUAL_N2_READY)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_N2);
        }
        else if (safePose != VISUAL_NORMAL)
        {
            this.entityData.set(DATA_WEAPON, WEAPON_FISTS);
        }
        if (safePose != VISUAL_NORMAL)
        {
            this.setDeltaMovement(Vec3.ZERO);
        }
    }

    private void updateStoryBase(ServerLevel server)
    {
        if (SeeleConfig.COMMON_SPEC.isLoaded() && !SeeleConfig.EVA_STORY_DISPLAY.get()) {
            entityData.set(STORY_BASE, LEGACY_SYNC);
            return;
        }
        var campaign = com.projectseele.world.TvCampaignSavedData.peek(server);
        if (campaign == null) {
            var geofront = server.getServer().getLevel(com.projectseele.visual.GeoFrontCommands.GEOFRONT);
            if (geofront != null && geofront != server) campaign = com.projectseele.world.TvCampaignSavedData.peek(geofront);
        }
        entityData.set(STORY_BASE, StorySynchronizationR64.baseline(
                campaign == null ? "sachiel" : campaign.synchronizationChapter(), getUnitVariant()));
    }

    public float berserkPhaseAge(float partialTick)
    {
        return Math.max(0, level().getGameTime() - entityData.get(BERSERK_TRANSITION)) + partialTick;
    }

    public Component synchronizationText(float partialTick)
    {
        if (synchronizationUnavailable(partialTick))
            return Component.translatable(isBerserk() ? "hud.projectseele.sync.range" : "hud.projectseele.sync.absent");
        return Component.translatable("hud.projectseele.cockpit.synchro", String.format(java.util.Locale.ROOT, "%.1f", getSynchronizationRatio(partialTick)));
    }

    public boolean synchronizationUnavailable(float partialTick)
    {
        if (entityData.get(STORY_BASE) == LEGACY_SYNC) return false;
        return isBerserk() ? berserkPhaseAge(partialTick) >= 75
                : getBerserkRecoveryTicks() == 0 && entityData.get(STORY_BASE) == StorySynchronizationR64.UNAVAILABLE;
    }

    /** Cockpit and command room use this display value. Pilot skills keep their own progression. */
    public float getSynchronizationRatio(float partialTick)
    {
        float base = entityData.get(STORY_BASE);
        boolean story = base != LEGACY_SYNC;
        if (story && isBerserk())
            return Mth.lerp(Mth.clamp(berserkPhaseAge(partialTick) / 60F, 0, 1), entityData.get(BERSERK_ENTRY_RATIO), 400F);
        if (story && (base <= 0 || getBerserkRecoveryTicks() > 0)) return 0;
        float pilotValue = story ? base : getPilotSynchronization();
        if (this.getActivationTicks() > 0)
        {
            return pilotValue * getActivationProgress(partialTick);
        }
        float hullPenalty = (1.0F - this.getHealth() / this.getMaxHealth()) * 11.0F;
        float fieldGain = this.isAtFieldOn() ? 1.6F : 0.0F;
        float motion = this.getDeltaMovement().horizontalDistanceSqr() > 0.002D
                ? Mth.sin((this.tickCount + partialTick) * 0.38F) * (story ? 1.2F : 1.25F)
                : Mth.sin((this.tickCount + partialTick) * 0.08F) * (story ? .5F : .45F);
        float cannonLoad = this.getCannonCharge() > 0 ? -1.8F * this.chargeProgress() : 0.0F;
        float shock = story ? 6F * Mth.clamp((entityData.get(SHOCK_END) - level().getGameTime() - partialTick) / 100F, 0, 1) : 0;
        return Mth.clamp(pilotValue - hullPenalty + fieldGain + motion + cannonLoad - shock,
                0.0F, story ? 100F : EvaPilotData.maxSynchronization());
    }

    /** Nail to / release from the Tree. Gravity and pose follow the flag. */
    public void setCrucified(boolean crucified)
    {
        this.entityData.set(DATA_CRUCIFIED, crucified);
        this.setNoGravity(crucified);
        if (crucified)
        {
            this.setDeltaMovement(Vec3.ZERO);
            // The cross silhouette is authoritative: held weapons and Visual
            // Lab poses must not layer an aim animation over the outstretched
            // arms during the Third-Impact ritual.
            this.entityData.set(DATA_WEAPON, WEAPON_FISTS);
            this.entityData.set(DATA_VISUAL_POSE, VISUAL_NORMAL);
            this.entityData.set(DATA_CANNON_CHARGE, 0);
            this.entityData.set(DATA_CANNON_AIM_PITCH, 0.0F);
            this.entityData.set(DATA_N2_ARM_TICKS, 0);
            this.entityData.set(DATA_CROUCHING, false);
            this.entityData.set(DATA_PRONE, false);
            this.entityData.set(DATA_SPRINTING, false);
        }
    }

    public boolean isSwingingLeftArm()
    {
        return this.swingingArm == InteractionHand.OFF_HAND;
    }

    /** Camera-rig attack state, driven by the same server command as GeckoLib. */
    public float getCockpitAttackAnim(float partialTick)
    {
        float elapsed = this.tickCount - this.clientMeleeStartTick + partialTick;
        return elapsed >= 0.0F && elapsed < 10.0F ? elapsed / 10.0F : 0.0F;
    }

    public boolean isCockpitSwingingLeft()
    {
        return this.clientMeleeLeft;
    }

    public int getOrdinaryAttackStage()
    {
        return this.level().isClientSide
                ? this.clientOrdinaryAttackStage
                : this.entityData.get(DATA_ORDINARY_ATTACK_STAGE);
    }

    public float getOrdinaryAttackProgress(float partialTick)
    {
        int stage = this.getOrdinaryAttackStage();
        if (stage < 0)
        {
            return 0.0F;
        }
        return this.liveActionProgress(partialTick);
    }

    /** Never let a client clock outrun the authoritative contact/root timeline. */
    /** Review only: the action phase as the server last sent it, and as this frame draws it. */
    public float liveActionPhaseSentR63(){return this.entityData.get(DATA_LIVE_ACTION_PHASE);}
    public float liveActionPhaseDrawnR63(float partialTick){return this.liveActionProgress(partialTick);}

    /** R64 (flow), client: the row in hand as this client plays it. Created when first asked for (a check builds a Unit bare). */
    private EvaRowClockR64.View rowViewR64;
    /** R64 (flow, "step"), either side: the row in hand takes a stride over the ground (its clock says where from). */
    public boolean rowStridesR64(){return EvaCombatModelR64.flowStep(this)&&EvaRowClockR64.stepFrom(this)!=null;}
    /** R64 (flow, "step"): the share of its stride the kick in hand takes over the ground, or the last one took (EvaRowClockR64.step). */
    float rowStepShareR64;
    private float rowPhaseDrawnR64()
    {
        if(!EvaCombatModelR64.flowClock(this))return -1;
        if(this.rowViewR64==null)this.rowViewR64=new EvaRowClockR64.View();
        return this.rowViewR64.frame(this,FirstBattleSignals.clientFrameTime()/5.0e7D);
    }
    /** Client: this Unit's blow is drawn by the row's own clock, which a hit slows down and does not freeze. */
    public boolean rowDrawnByClockR64()
    {return this.level().isClientSide&&this.rowViewR64!=null&&EvaCombatModelR64.flowClock(this)&&this.rowViewR64.playing();}
    /** Client: the blow in hand is taking another's place in the pose, or null. */
    public EvaRowClockR64.Fade rowFadeR64()
    {
        return !this.level().isClientSide||this.rowViewR64==null||!EvaCombatModelR64.flowFade(this)||!this.rowViewR64.playing()?null
                :this.rowViewR64.fade(FirstBattleSignals.clientFrameTime()/5.0e7D);
    }
    private net.minecraft.nbt.CompoundTag rowToldTagR64;
    private EvaRowClockR64.Clock rowToldR64;
    /**
     * Either side, STAND: the clock of the row in hand where this clip is the row's and the row has a share of the
     * pose (it comes out of the stand and goes back into it), or null.
     */
    public EvaRowClockR64.Clock rowStandR64(String clip)
    {
        if(!EvaCombatModelR64.flowStand(this)||!EvaCombatModelR64.flowClock(this))return null;
        var tag=EvaRowClockR64.tag(this);
        if(tag!=this.rowToldTagR64){this.rowToldTagR64=tag;this.rowToldR64=EvaRowClockR64.read(tag);}
        return this.rowToldR64!=null&&this.rowToldR64.clip().equals(clip)?this.rowToldR64:null;
    }
    /** Either side: the clock of the row in hand as the server told it, or null (R65: a punch's fist goes by the row's own ticks, EvaPunchPathR65). */
    public EvaRowClockR64.Clock rowClockR65()
    {
        if(!EvaCombatModelR64.flowClock(this))return null;
        var tag=EvaRowClockR64.tag(this);
        if(tag!=this.rowToldTagR64){this.rowToldTagR64=tag;this.rowToldR64=EvaRowClockR64.read(tag);}
        return this.rowToldR64;
    }
    /** Client, STAND: a row that was left before it had played out is giving its place to what follows it, or null. */
    public EvaRowClockR64.Fade rowLeaveR64()
    {
        if(!this.level().isClientSide||this.rowViewR64==null||!EvaCombatModelR64.flowStand(this)||!EvaCombatModelR64.flowClock(this))return null;
        double time=FirstBattleSignals.clientFrameTime()/5.0e7D;
        this.rowViewR64.frame(this,time);
        return this.rowViewR64.leave(time);
    }
    /** Client: the blow in hand began out of another (it is brought in by the fade, not from the pose the server captured). */
    public boolean rowBeganOutOfBlowR64()
    {return this.level().isClientSide&&this.rowViewR64!=null&&EvaCombatModelR64.flowFade(this)&&this.rowViewR64.playing()&&this.rowViewR64.outOfAnother();}

    private float liveActionProgress(float partialTick)
    {
        if(this.level().isClientSide)
        {
            float drawn=this.rowPhaseDrawnR64();
            if(drawn>=0)return drawn;
        }
        if(CombatFeelR31.hitPaused(this))return CombatFeelR31.frozenPhase(this);
        if (!this.level().isClientSide) return this.entityData.get(DATA_LIVE_ACTION_PHASE);
        return actionSignalClock.sample(FirstBattleSignals.clientFrameTime());
    }

    private float ordinaryAttackDurationTicks(int stage)
    {
        return this.ordinaryAttackBaseDurationTicks(stage) / MELEE_RATE_R43;
    }

    private float ordinaryAttackBaseDurationTicks(int stage)
    {
        float authored=EvaGameplayMotionR32.authoredOrdinaryTicksR45(this,stage);
        if(authored>0)return authored/Math.min(1.08F,EvaPilotCapability.attackSpeedMultiplier(this.getPilotSynchronization()));
        if(EvaGameplayMotionR32.directed(this))return (stage==1?25F:stage==2?27F:23F)/Math.min(1.08F,EvaPilotCapability.attackSpeedMultiplier(this.getPilotSynchronization()));
        if(EvaCombatSupportR33.ready(this))return (stage==1?27F:stage==2?29F:24F)/Math.min(1.08F,EvaPilotCapability.attackSpeedMultiplier(this.getPilotSynchronization()));
        if(EvaGameplayMotionR32.ready(this))return (stage==1?18F:stage==2?17F:16F)/EvaPilotCapability.attackSpeedMultiplier(this.getPilotSynchronization());
        int logicalStage = stage == 3 ? 0 : stage;
        int safeStage = Mth.clamp(logicalStage, 0,
                ORDINARY_ATTACK_FRAME_INTERVALS.length - 1);
        float authoredTicks = ORDINARY_ATTACK_FRAME_INTERVALS[safeStage]
                * 20.0F / ORDINARY_ATTACK_SOURCE_FPS
                / ORDINARY_ATTACK_PLAYBACK_SPEED;
        return authoredTicks / EvaPilotCapability.attackSpeedMultiplier(
                this.getPilotSynchronization());
    }

    private int ordinaryAttackVisualTicks(int stage)
    {
        return Math.max(1, Mth.ceil(this.ordinaryAttackDurationTicks(stage)));
    }

    private int ordinaryAttackContactTicks(int stage)
    {
        if(EvaGameplayMotionR32.ready(this))return Math.max(1,Math.round(ordinaryAttackDurationTicks(stage)
                *EvaGameplayMotionR32.contactPhase(this,EvaGameplayMotionR32.ordinary(stage))));
        int logicalStage = stage == 3 ? 0 : stage;
        int safeStage = Mth.clamp(logicalStage, 0,
                ORDINARY_ATTACK_CONTACT_FRAMES.length - 1);
        float authoredTicks = ORDINARY_ATTACK_CONTACT_FRAMES[safeStage]
                * 20.0F / ORDINARY_ATTACK_SOURCE_FPS
                / ORDINARY_ATTACK_PLAYBACK_SPEED;
        float synchronizedTicks = authoredTicks
                / EvaPilotCapability.attackSpeedMultiplier(
                        this.getPilotSynchronization());
        return Math.max(1, Math.round(synchronizedTicks / MELEE_RATE_R43));
    }

    public float getCockpitSmashAnim(float partialTick)
    {
        if (this.isHeavyMotionActive()) return Math.max(.0001F, this.liveActionProgress(partialTick));
        float elapsed = this.tickCount - this.clientSmashStartTick + partialTick;
        return elapsed >= 0.0F && elapsed < 18.0F ? elapsed / 18.0F : 0.0F;
    }

    /** -1 none, 0 approved forward-grip LMB, 1 approved reverse-grip RMB. */
    public int getKnifeMotionType(float partialTick)
    {
        if (this.getWeapon() != WEAPON_KNIFE || ((this.isPilotProne()
                || this.isPilotCrouching()) && !EvaGameplayMotionR32.lowAttackReadyR44(this)) || this.entityData.get(DATA_KNIFE_TYPE) < 0)
        {
            return -1;
        }
        return this.entityData.get(DATA_KNIFE_TYPE);
    }

    public float getKnifeMotionProgress(int type, float partialTick)
    {
        return this.liveActionProgress(partialTick);
    }

    public boolean hasLiveActionForRender(float partialTick)
    {
        return EvaSwordActionsR45.active(this) || EvaFieldActionsR45.active(this) || this.isHeavyMotionActive() || this.getOrdinaryAttackStage() >= 0
                || this.isKickMotionActive(partialTick)
                || this.getKnifeMotionType(partialTick) >= 0;
    }
    public boolean hasLegacyStrikeForRender()
    {
        if(!this.level().isClientSide||this.hasLiveActionForRender(0)||!this.isPoweredOn())return false;
        // A legacy takeoff/landing trigger must not veto the physics-timed
        // whole-body jump. Otherwise updated jump assets are never rendered.
        if(EvaGameplayMotionR32.sharedJumpActive(this,0))return false;
        var controller=this.geoCache.getManagerForId(this.getId()).getAnimationControllers().get("strike");
        return controller!=null&&controller.isPlayingTriggeredAnimation();
    }

    public String poseTransitionKey(float partialTick)
    {
        // The directed clip owns its own airborne/landing/contact changes.
        // Blend once at its entry and exit, not again at each gait-key change.
        if(this.isFirstBattleActive())return "firstbattle";
        String pose;
        if (this.getOrdinaryAttackStage() >= 0)
            pose = "ordinary:" + this.entityData.get(DATA_MELEE_SEQUENCE);
        else if (this.isKickMotionActive(partialTick))
            pose = "kick:" + this.entityData.get(DATA_KICK_SEQUENCE);
        else if (this.getKnifeMotionType(partialTick) >= 0)
            pose = "knife:" + this.getKnifeMotionType(partialTick) + ":"
                    + (this.getKnifeMotionType(partialTick) == 1
                    ? this.entityData.get(DATA_SMASH_SEQUENCE) : this.entityData.get(DATA_MELEE_SEQUENCE));
        else if (this.getCockpitSmashAnim(partialTick) > 0.0F)
            pose = "smash:" + this.entityData.get(DATA_SMASH_SEQUENCE);
        else if (this.getCockpitAttackAnim(partialTick) > 0.0F)
            pose = "melee:" + this.entityData.get(DATA_MELEE_SEQUENCE);
        else if (this.isPilotProne())
            pose = "prone:" + this.isVisuallyMovingForRender();
        else if (this.isPilotCrouching())
            pose = "crouch:" + this.isVisuallyMovingForRender();
        else if (this.isVisuallyAirborneForRender())
            pose = "airborne";
        else
            pose = this.isVisuallyMovingForRender()
                    ? this.isVisualRunRequested() ? "run" : "walk" : "idle";
        return this.getWeapon() + ":" + pose;
    }

    private float knifeDurationTicks(boolean reverse)
    {
        int intervals = reverse ? KNIFE_REVERSE_FRAME_INTERVALS
                : KNIFE_FORWARD_FRAME_INTERVALS;
        float authoredTicks = intervals * 20.0F / KNIFE_SOURCE_FPS;
        return authoredTicks / EvaPilotCapability.attackSpeedMultiplier(
                this.getPilotSynchronization()) / MELEE_RATE_R43;
    }

    private int knifeVisualTicks(boolean reverse)
    {
        return Math.max(1, Mth.ceil(this.knifeDurationTicks(reverse)));
    }

    // ----- pilot commands (validated by the packet handler) -----

    public void cycleWeapon(ServerPlayer pilot)
    {
        EvaSwordActionsR45.cancelByPilotR45(this,pilot);
        if (this.isPilotControlLocked())
        {
            return;
        }
        int next = this.getWeapon();
        for (int offset = 1; offset <= LAST_WEAPON_R45 + 1; offset++)
        {
            int candidate = Math.floorMod(this.getWeapon() + offset,
                    LAST_WEAPON_R45 + 1);
            if (this.armamentAvailable(candidate))
            {
                next = candidate;
                break;
            }
        }
        if(!EvaWeaponHandlingR45.request(this,next))this.selectWeapon(next);
        pilot.displayClientMessage(Component.translatable(this.getWeaponTranslationKey()), true);
        EvaMovementSounds.play(this,this.getPilotCameraSeatPosition(pilot),ModSounds.EVA_COCKPIT_CONFIRM.get(),.4F,1);
    }

    public String getWeaponTranslationKey()
    {
        return switch (this.getWeapon())
        {
            case WEAPON_KNIFE -> "msg.projectseele.weapon_knife";
            case WEAPON_CANNON -> "msg.projectseele.weapon_cannon";
            case WEAPON_LANCE -> this.getUnitVariant() == UNIT_02
                    ? "msg.projectseele.weapon_unit02_special"
                    : "msg.projectseele.weapon_lance";
            case WEAPON_RIFLE -> "msg.projectseele.weapon_rifle";
            case WEAPON_N2 -> "msg.projectseele.weapon_n2";
            case WEAPON_SWORD_R45 -> "msg.projectseele.weapon_sword";
            case WEAPON_SHIELD_R45 -> "msg.projectseele.weapon_shield";
            default -> "msg.projectseele.weapon_fists";
        };
    }

    public void toggleAtField(ServerPlayer pilot)
    {
        if (this.isPilotControlLocked())
        {
            return;
        }
        if (!this.isAtFieldOn() && this.getAtFieldEnergy() < AT_FIELD_MIN_TO_RAISE)
        {
            pilot.displayClientMessage(Component.translatable("msg.projectseele.at_field_low"), true);
            return;
        }
        boolean on = !this.isAtFieldOn();
        if(on&&!this.raiseAtFieldR54())return;
        if(!on){this.entityData.set(DATA_AT_ON,false);this.getPersistentData().remove("R54YashimaAtRecharge");
            // R66, owner: switching the field off by hand is silent (it played the crystal hit).
            com.projectseele.world.AtFieldAudioR66.switched(this,true,false);}
        pilot.displayClientMessage(Component.translatable(
                on ? "msg.projectseele.at_field_on" : "msg.projectseele.at_field_off"), true);
    }

    public boolean raiseAtFieldR54()
    {
        if(!(this.level() instanceof ServerLevel serverLevel)||this.isAtFieldOn()||this.isPilotControlLocked()
                ||EvaShutdownR30.disabled(this)||!this.isPoweredOn()||this.getAtFieldEnergy()<AT_FIELD_MIN_TO_RAISE)return false;
        this.entityData.set(DATA_AT_ON,true);
        // R66, owner: switching the field on is its deploy cue, once (AtFieldAudioR66; a heavy hit in the same tick wins).
        com.projectseele.world.AtFieldAudioR66.switched(this,false,true);
        {
            Vec3 front = com.projectseele.world.AtFieldAudioR66.fieldPoint(this);
            AtFieldFX.ripple(serverLevel,front,this.getForward(),Math.max(10.5F,this.getBbHeight()*.58F));
        }
        com.projectseele.world.TvYashimaCombatCommsR54.onAtFieldRaised(this);
        return true;
    }

    /** The pilot holds the trigger (server side; MagiServerR66 only looks). */
    public boolean chargingHeldR66()
    {
        return this.chargingHeld;
    }

    public void setChargingHeld(boolean held)
    {
        this.chargingHeld = held && !this.isPilotControlLocked()
                &&(this.fixedCannonOperatingR52()||this.getWeapon()!=WEAPON_CANNON
                    ||com.projectseele.world.TvEncounterRulesR45.cannonPermissionR50(this));
    }

    /** Left-click from the plug: Tiger-reviewed strikes and weapon clips. */
    public void meleeAttack(ServerPlayer pilot)
    { this.combatR64().toldPress(false);meleeAttack((LivingEntity)pilot); }

    private boolean proneMeleeBlocked()
    {
        return this.isPilotProne()&&(this.getWeapon()==WEAPON_FISTS||this.getWeapon()==WEAPON_KNIFE);
    }

    private void meleeAttack(LivingEntity pilot)
    {
        if(this.proneMeleeBlocked())return;
        if(this.getWeapon()==WEAPON_SWORD_R45){EvaSwordActionsR45.request(this,pilot,false);return;}
        if(this.combatR64().press(pilot,EvaCombatMachineR64.LIGHT))return;
        if(CombatFeelR31.restrained(this)){EvaCombatIntentR32.offer(this,pilot,0);return;}
        if(EvaCombatR31.attack(this,false))return;
        if (this.isPilotControlLocked() || !this.isMeleeWeapon())
        {
            return;
        }
        if (this.isHeavyMotionActive())
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.HEAVY_MELEE,pilot))this.queuedMeleeAfterHeavy = true;
            return;
        }
        boolean prone = this.isPilotProne();
        boolean crouching = this.isPilotCrouching();
        boolean liveOrdinaryAttack = this.getWeapon() == WEAPON_FISTS
                && (!crouching || EvaGameplayMotionR32.ready(this));
        if(liveOrdinaryAttack&&!prone&&!crouching&&this.getOrdinaryAttackStage()<0&&pilot instanceof ServerPlayer player&&this.needsClosingStepR32(player))return;
        if (this.getWeapon() == WEAPON_KNIFE && ((!prone && !crouching) || EvaGameplayMotionR32.lowAttackReadyR44(this))
                && this.knifeVisualTicks > 0)
        {
            // Holding LMB cannot overwrite an explicitly buffered RMB.
            if ((this.queuedKnifeInput != 1||!this.legacyRecoveryValidR51(LegacyRecoveryQueueR51.KNIFE,pilot))
                    &&this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.KNIFE,pilot))this.queuedKnifeInput = 0;
            return;
        }
        if (liveOrdinaryAttack && this.kickVisualTicks > 0)
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.KICK_MELEE,pilot))this.ordinaryAfterKickBufferTicks = CROSS_ACTION_BUFFER_TICKS;
            return;
        }
        if (this.meleeCooldown > 0)
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.MELEE,pilot))
                this.meleeInputBufferTicks = Math.max(MELEE_INPUT_BUFFER_TICKS,
                        this.legacyRecoveryWindowTicksR52(LegacyRecoveryQueueR51.MELEE));
            if (this.getTags().contains("seele_motion_lab"))
            {
                ProjectSeele.LOGGER.info(
                        "EVA motion-lab melee buffered: eva={} weapon={} cooldown={}",
                        this.getStringUUID(), this.getWeapon(),
                        this.meleeCooldown);
            }
            return;
        }
        this.meleeInputBufferTicks = 0;
        if (liveOrdinaryAttack)
        {
            this.beginOrdinaryGroupCAttack();
            return;
        }
        this.clearLegacyRecoveryR51();
        boolean lance = this.getWeapon() == WEAPON_LANCE;
        boolean knife = this.getWeapon() == WEAPON_KNIFE;
        boolean liveKnife = knife && ((!prone && !crouching) || EvaGameplayMotionR32.lowAttackReadyR44(this));
        this.meleeCooldown = liveKnife ? this.knifeVisualTicks(false)
                : this.fastMeleeCooldownR43(MELEE_COOLDOWN_TICKS);
        boolean fixedRightHandWeapon = lance || knife;
        this.cancelOrdinaryGroupCAttack();
        this.cancelSideKick();
        this.cancelKnifeMotion();
        this.leftSwing = fixedRightHandWeapon ? false : !this.leftSwing;
        this.entityData.set(DATA_MELEE_LEFT, this.leftSwing);
        this.entityData.set(DATA_MELEE_SEQUENCE,
                (this.entityData.get(DATA_MELEE_SEQUENCE) + 1) & Integer.MAX_VALUE);
        if (liveKnife)
        {
            this.beginKnifeMotion(false);
        }
        this.swing(this.leftSwing ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, true);
        String animation = prone
                ? lance ? "prone_lance_thrust"
                    : knife ? "prone_knife"
                    : (this.leftSwing ? "prone_melee_left" : "prone_melee")
                : crouching
                    ? lance ? "crouch_lance_thrust"
                        : knife ? "crouch_knife"
                        : (this.leftSwing ? "crouch_melee_left" : "crouch_melee")
                : lance ? "lance_thrust"
                    : knife ? "knife"
                    : (this.leftSwing ? "melee_left" : "melee");
        if (!liveKnife) this.triggerAnim("strike", animation);
        if (this.getTags().contains("seele_motion_lab"))
        {
            ProjectSeele.LOGGER.info(
                    "EVA motion-lab melee accepted: eva={} weapon={} animation={}",
                    this.getStringUUID(), this.getWeapon(), animation);
        }
        if (liveKnife) return;
        // R66: the lance's own thrust (EvaLanceHoldR66) lands when its point arrives, some ticks into the clip;
        // the August thrust and every other light attack land as they are asked for.
        if (lance && EvaLanceHoldR66.holds(this))
        {
            this.lanceThrustLandsR66 = EvaLanceHoldR66.contactTicks(EvaLanceHoldR66.THRUST);
            if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA motion-lab lance thrust begun: tick={} lands in {}", this.tickCount, this.lanceThrustLandsR66);
            return;
        }
        this.landLightStrikeR66(pilot, lance, knife, prone);
    }

    /** What a light attack hits: the zone ahead of the Unit, as the attack is asked for (or, the lance's own thrust, as its point arrives). */
    private void landLightStrikeR66(LivingEntity pilot, boolean lance, boolean knife, boolean prone)
    {
        float baseDamage = lance ? MELEE_LANCE_DAMAGE : knife ? MELEE_KNIFE_DAMAGE : MELEE_FIST_DAMAGE;
        float damage = baseDamage * this.getMeleeMultiplier();
        if (lance && !prone && this.strikeAlongLanceR66(pilot, EvaLanceHoldR66.THRUST, LANCE_THRUST_RADIUS_R66, damage, 1.1D)) return;
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D).normalize();
        double strikeHeight = prone ? 3.2D : this.isPilotCrouching() ? 8.0D : 14.0D;
        double verticalRadius = prone ? 3.2D : this.isPilotCrouching() ? 6.0D : 10.0D;
        Vec3 center = this.position().add(forward.scale(MELEE_REACH))
                .add(0.0D, strikeHeight, 0.0D);
        AABB zone = new AABB(center, center).inflate(MELEE_RADIUS, verticalRadius, MELEE_RADIUS);
        this.strikeZone(pilot, zone, damage, 1.1D, center);
    }

    /** R66: ticks until the lance's own thrust, and its own sweep, land; -1 with none on its way. */
    private int lanceThrustLandsR66 = -1, lanceSweepLandsR66 = -1;
    /** Blocks around the shaft a lance strike reaches: the thrust's fork, and the sweep's shaft moving across. */
    private static final double LANCE_THRUST_RADIUS_R66 = 4.0D, LANCE_SWEEP_RADIUS_R66 = 6.0D;

    /**
     * R66 (owner 2026-11-30, "改，沿枪身"): a lance strike by its own clips lands along the shaft as its clip has it at
     * contact, front hand to point (the thrust reaches 57 blocks, where the lance is drawn), instead of the shared
     * melee box 5-35 blocks ahead. False without the clips or held otherwise: the caller then uses the box.
     */
    private boolean strikeAlongLanceR66(LivingEntity pilot, String clip, double radius, float damage, double knockback)
    {
        if (!EvaLanceHoldR66.holds(this)) return false;
        float[] row = EvaLanceHoldR66.contactRow(clip);
        if (row == null) return false;
        Vec3[] shaft = EvaLanceHoldR66.shaft(EvaRifleKinematics.world(this, 1F), row, EvaLanceDrawR66.HELD, EvaLanceDrawR66.GRIP);
        if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA lance {} along the shaft {} -> {}", clip, shaft[0], shaft[1]);
        this.strikeSweepR32(pilot, shaft[0], shaft[1], radius, damage, knockback);
        return true;
    }

    /** Server, once a tick: a strike of the lance by its own clips lands when its clip's point arrives. */
    private void tickLanceStrikesR66()
    {
        if (this.level().isClientSide) return;
        boolean thrust = this.lanceThrustLandsR66 >= 0 && this.lanceThrustLandsR66-- == 0;
        boolean sweep = this.lanceSweepLandsR66 >= 0 && this.lanceSweepLandsR66-- == 0;
        if (!thrust && !sweep) return;
        LivingEntity pilot = this.getPilotEntity();
        if (pilot == null || this.getWeapon() != WEAPON_LANCE || !this.isPoweredOn()) return;
        if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA motion-lab lance {} landed: tick={}", thrust ? "thrust" : "sweep", this.tickCount);
        if (thrust) this.landLightStrikeR66(pilot, true, false, false);
        if (sweep) this.resolveHeavyContact(pilot);
    }

    public boolean isKickMotionActive(float partialTick)
    {
        return this.entityData.get(DATA_KICK_ACTIVE)
                && this.getWeapon() == WEAPON_FISTS
                && !this.isPilotProne() && !this.isPilotCrouching();
    }

    public float getKickAttackProgress(float partialTick)
    {
        return this.liveActionProgress(partialTick);
    }

    private float kickDurationTicks()
    {
        float authoredTicks = KICK_FRAME_INTERVALS * 20.0F
                / KICK_SOURCE_FPS / KICK_PLAYBACK_SPEED;
        return authoredTicks / EvaPilotCapability.attackSpeedMultiplier(
                this.getPilotSynchronization()) / MELEE_RATE_R43;
    }

    private int kickVisualTicks()
    {
        return Math.max(1, Mth.ceil(this.kickDurationTicks()));
    }

    private int kickContactTicks()
    {
        if(EvaGameplayMotionR32.kickReady(this))
            return Math.max(1,Math.round(this.kickDurationTicks()*EvaGameplayMotionR32.contactPhase(this,"kick")));
        float authoredTicks = KICK_CONTACT_FRAME * 20.0F
                / KICK_SOURCE_FPS / KICK_PLAYBACK_SPEED;
        float synchronizedTicks = authoredTicks
                / EvaPilotCapability.attackSpeedMultiplier(
                        this.getPilotSynchronization());
        return Math.max(1, Math.round(synchronizedTicks / MELEE_RATE_R43));
    }

    private void beginOrdinaryGroupCAttack(){this.beginOrdinaryGroupCAttack(-1);}
    /** forcedR64: the frames core names the punch (0 jab, 1 cross, 2 hook); -1: the old string decides. */
    private void beginOrdinaryGroupCAttack(int forcedR64)
    {
        this.clearLegacyRecoveryR51();
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,"punch");
        EvaGameplayMotionR32.beginAction(this);
        this.gameplayOrdinaryContactR32=false;
        if(EvaGameplayMotionR32.ready(this)&&!EvaGameplayMotionR32.directed(this))EvaMovementSounds.swing(this,.8F);
        boolean continuing = this.ordinaryAttackComboGraceTicks > 0;
        boolean selectedThreeStage=EvaGameplayMotionR32.selectedThreeStageR45(this);
        boolean crouched=this.isPilotCrouching();
        int stage = forcedR64>=0 ? forcedR64 : crouched ? (this.leftSwing?1:0) : continuing
                ? Math.floorMod(this.ordinaryAttackComboStage + 1,
                        selectedThreeStage?3:EvaGameplayMotionR32.phrases(this)?2:ORDINARY_ATTACK_FRAME_INTERVALS.length)
                : 0;
        int visualStage = forcedR64<0&&!crouched&&(!EvaGameplayMotionR32.phrases(this)||selectedThreeStage)&&continuing&&stage==0?3:stage;
        int visualTicks = this.ordinaryAttackVisualTicks(visualStage);
        this.ordinaryAttackComboStage = stage;
        this.ordinaryAttackComboGraceTicks = Math.max(
                MELEE_INPUT_BUFFER_TICKS, visualTicks + 14);
        this.ordinaryAttackVisualTicks = visualTicks;
        this.entityData.set(DATA_LIVE_ACTION_PHASE, 0.0F);
        this.ordinaryAttackElapsedTicks = 0;
        this.ordinaryAttackDurationAtStart =
                this.ordinaryAttackDurationTicks(visualStage);
        this.ordinaryAttackRootStage = visualStage;
        this.liveCombatRootPrevious = EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.root(this,EvaGameplayMotionR32.ordinary(visualStage),0):EvaLiveCombatMotion.ordinary(visualStage,0);
        this.pendingOrdinaryContactTicks =
                this.ordinaryAttackContactTicks(visualStage);
        this.pendingOrdinaryContactStage = stage;
        this.ordinaryAfterKickBufferTicks = 0;
        this.meleeCooldown = visualTicks;
        this.leftSwing = EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.side(this,EvaGameplayMotionR32.ordinary(visualStage)).equals("l"):stage==1;
        this.entityData.set(DATA_MELEE_LEFT, this.leftSwing);
        this.entityData.set(DATA_ORDINARY_ATTACK_STAGE, visualStage);
        this.entityData.set(DATA_MELEE_SEQUENCE,
                (this.entityData.get(DATA_MELEE_SEQUENCE) + 1)
                        & Integer.MAX_VALUE);
        this.ordinaryAcceptedTargetsR45.begin(this.entityData.get(DATA_MELEE_SEQUENCE),this.level().getGameTime());
        this.swing(this.leftSwing ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND, true);
        if (this.getTags().contains("seele_motion_lab"))
        {
            ProjectSeele.LOGGER.info(
                    "EVA motion-lab group-C melee accepted: eva={} stage={} "
                            + "visualTicks={} contactTicks={} speed={}x",
                    this.getStringUUID(), stage, visualTicks,
                    this.pendingOrdinaryContactTicks,
                    ORDINARY_ATTACK_PLAYBACK_SPEED);
        }
    }

    private void resolveOrdinaryGroupCContact(LivingEntity pilot, int stage)
    {
        if(EvaGameplayMotionR32.ready(this))
        {
            String clip=EvaGameplayMotionR32.ordinary(Math.max(0,stage));
            Vec3 point=EvaGameplayMotionR32.hand(this,EvaGameplayMotionR32.side(this,clip),1);
            this.strikeSweepR32(pilot,EvaGameplayMotionR32.previousContact(this,point),point,3.2F,MELEE_FIST_DAMAGE*this.getMeleeMultiplier(),1.1D);return;
        }
        float damage = MELEE_FIST_DAMAGE * this.getMeleeMultiplier();
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D)
                .normalize();
        Vec3 hand=EvaLiveCombatMotion.ordinaryContact(Math.max(0,this.getOrdinaryAttackStage()),this.liveActionProgress(1));
        Vec3 lateral=new Vec3(forward.z,0,-forward.x);
        Vec3 center=this.position().add(lateral.scale(hand.x)).add(0,hand.y,0).add(forward.scale(hand.z));
        Vec3 previous=EvaLiveCombatMotion.ordinaryContact(Math.max(0,stage),Math.max(0,this.liveActionProgress(1)-2F/this.ordinaryAttackDurationTicks(stage)));
        Vec3 from=this.position().add(lateral.scale(previous.x)).add(0,previous.y,0).add(forward.scale(previous.z));
        this.strikeSweepR32(pilot,from,center,3.2,damage,1.1D);
        if (this.getTags().contains("seele_motion_lab"))
        {
            ProjectSeele.LOGGER.info(
                    "EVA motion-lab group-C melee contact: eva={} stage={}",
                    this.getStringUUID(), stage);
        }
    }

    private void cancelOrdinaryGroupCAttack()
    {
        this.ordinaryAcceptedTargetsR45.end();
        this.ordinaryAttackVisualTicks = 0;
        this.ordinaryAttackComboStage = -1;
        this.ordinaryAttackComboGraceTicks = 0;
        this.pendingOrdinaryContactTicks = 0;
        this.pendingOrdinaryContactStage = -1;
        this.ordinaryAttackElapsedTicks = 0;
        this.ordinaryAttackDurationAtStart = 0.0F;
        this.entityData.set(DATA_ORDINARY_ATTACK_STAGE, -1);
    }

    /** Crouch + attack: a slow two-handed slam that flattens the area ahead. */
    public void smashAttack(ServerPlayer pilot)
    { this.combatR64().toldPress(true);smashAttack((LivingEntity)pilot); }

    private void smashAttack(LivingEntity pilot)
    {
        if(this.proneMeleeBlocked())return;
        if(this.getWeapon()==WEAPON_SWORD_R45){EvaSwordActionsR45.request(this,pilot,true);return;}
        if(this.combatR64().press(pilot,EvaCombatMachineR64.HEAVY))return;
        if(CombatFeelR31.restrained(this)){EvaCombatIntentR32.offer(this,pilot,1);return;}
        if(EvaCombatR31.attack(this,true))return;
        // Standing bare-handed, the heavy is the side kick (it had its own B
        // key): it chains after the punches and owns its cooldown and contact.
        if(this.getWeapon()==WEAPON_FISTS&&!this.isPilotCrouching()&&!this.isPilotProne()&&this.heavyTicks<=0)
        {this.stompAttack(pilot);return;}
        if(this.heavyTicks>0){this.queueHeavyR51(pilot);return;}
        if (this.getWeapon() == WEAPON_FISTS && ((!this.isPilotProne() && !this.isPilotCrouching()) || EvaGameplayMotionR32.lowAttackReadyR44(this))
                && !this.isPilotControlLocked() && this.smashCooldown == 0
                && (this.ordinaryAttackVisualTicks > 0 || this.kickVisualTicks > 0))
        {
            this.queueHeavyR51(pilot);
            return;
        }
        if(!this.isPilotControlLocked()&&this.getWeapon()==WEAPON_FISTS&&this.smashCooldown>0
                &&this.smashCooldown<=RECOVERY_INPUT_BUFFER_TICKS_R51)
        {this.queueHeavyR51(pilot);return;}
        if (!this.isPilotControlLocked() && this.getWeapon() == WEAPON_KNIFE
                && ((!this.isPilotCrouching() && !this.isPilotProne()) || EvaGameplayMotionR32.lowAttackReadyR44(this))
                && this.knifeVisualTicks > 0)
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.KNIFE,pilot))this.queuedKnifeInput = 1;
            return;
        }
        if (!this.isPilotControlLocked() && this.getWeapon() == WEAPON_KNIFE
                && this.knifeVisualTicks == 0 && this.smashCooldown > 0)
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.KNIFE,pilot))this.queuedKnifeInput = 1;
            return;
        }
        if (this.isPilotControlLocked() || this.smashCooldown > 0
                || !this.isMeleeWeapon() || this.kickVisualTicks > 0)
        {
            return;
        }
        this.clearLegacyRecoveryR51();
        EvaGameplayMotionR32.beginAction(this);
        this.cancelOrdinaryGroupCAttack();
        this.cancelSideKick();
        this.cancelKnifeMotion();
        this.smashCooldown = this.getWeapon()==WEAPON_KNIFE
                ?this.fastMeleeCooldownR43(SMASH_COOLDOWN_TICKS):this.synchronizedCooldown(SMASH_COOLDOWN_TICKS);
        this.entityData.set(DATA_SMASH_SEQUENCE,
                (this.entityData.get(DATA_SMASH_SEQUENCE) + 1) & Integer.MAX_VALUE);
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,this.getWeapon()==WEAPON_KNIFE?"knife":"smash");

        boolean knife = this.getWeapon() == WEAPON_KNIFE;
        boolean lance = this.getWeapon() == WEAPON_LANCE;
        boolean liveKnife = knife && ((!this.isPilotProne() && !this.isPilotCrouching()) || EvaGameplayMotionR32.lowAttackReadyR44(this));
        if (this.getWeapon() == WEAPON_FISTS && ((!this.isPilotProne() && !this.isPilotCrouching()) || EvaGameplayMotionR32.lowAttackReadyR44(this)))
        {
            if(EvaGameplayMotionR32.ready(this)&&!EvaGameplayMotionR32.directed(this))EvaMovementSounds.swing(this,1.1F);
            int authoredHeavy=EvaGameplayMotionR32.authoredHeavyTicksR45(this);
            this.heavyDuration = authoredHeavy>0?this.fastMeleeCooldownR43(authoredHeavy)
                    :this.synchronizedCooldown(EvaCombatSupportR33.ready(this)?34:24);
            this.heavyTicks = this.heavyDuration;
            this.heavyElapsed = 0;
            this.heavyContact = false;
            this.queuedHeavy = false;
            this.liveCombatRootPrevious = EvaGameplayMotionR32.ready(this)
                    ?EvaGameplayMotionR32.root(this,"heavy",0):EvaLiveCombatMotion.heavy(0);
            this.entityData.set(DATA_LIVE_ACTION_PHASE, 0F);
            this.entityData.set(DATA_HEAVY_ACTIVE, true);
            if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA heavy begin tick={} duration={}", this.tickCount, this.heavyDuration);
            return;
        }
        if (liveKnife)
        {
            this.beginKnifeMotion(true);
        }
        String animation = knife
                ? this.isPilotProne() ? "prone_knife_heavy"
                    : this.isPilotCrouching() ? "crouch_knife_heavy" : "knife_heavy"
                : lance
                    ? this.isPilotProne() ? "prone_lance_thrust"
                        : this.isPilotCrouching() ? "crouch_lance_thrust" : "lance_thrust"
                    : this.isPilotProne() ? "prone_smash"
                        : this.isPilotCrouching() ? "crouch_smash" : "smash";
        if (liveKnife) return;
        this.triggerAnim("strike", animation);
        // (R66: the lance's own sweep lands when its point comes across, as its thrust does.)
        if (lance && EvaLanceHoldR66.holds(this))
        {
            this.lanceSweepLandsR66 = EvaLanceHoldR66.contactTicks(EvaLanceHoldR66.SWEEP);
            if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA motion-lab lance sweep begun: tick={} lands in {}", this.tickCount, this.lanceSweepLandsR66);
            return;
        }
        this.resolveHeavyContact(pilot);
    }

    public boolean isHeavyMotionActive() { return this.entityData.get(DATA_HEAVY_ACTIVE); }
    private void queueHeavyR51(LivingEntity pilot)
    {
        if(pilot==null||pilot!=this.getPilotEntity()||this.isPilotControlLocked())return;
        this.queuedHeavy=true;this.queuedHeavyPilotR51=pilot.getUUID();this.queuedHeavyWeaponR51=this.getWeapon();
        this.queuedHeavyStanceR51=this.isPilotProne()?3:this.isPilotCrouching()?1:0;
        this.queuedHeavyUntilR51=this.level().getGameTime()+RECOVERY_INPUT_BUFFER_TICKS_R51;
        this.queuedHeavyWallUntilR51=net.minecraft.Util.getNanos()+400_000_000L;this.queuedHeavyStampR51=this.recoveryInputStampR51();
    }
    private boolean queuedHeavyValidR51(LivingEntity pilot)
    {
        return this.recoveryStrikeValidR51(pilot,this.queuedHeavyPilotR51,this.queuedHeavyWeaponR51,this.queuedHeavyStanceR51,
                this.queuedHeavyStampR51,this.queuedHeavyUntilR51,this.queuedHeavyWallUntilR51);
    }
    private boolean recoveryStrikeValidR51(LivingEntity pilot,UUID owner,int weapon,int stance,
                                           RecoveryInputStampR51 stamp,long until,long wallUntil)
    {
        return this.isAlive()&&this.isPoweredOn()&&pilot!=null&&pilot==this.getPilotEntity()&&pilot.getUUID().equals(owner)
                &&this.getWeapon()==weapon&&this.level().getGameTime()<=until
                &&(this.isPilotProne()?3:this.isPilotCrouching()?1:0)==stance
                &&net.minecraft.Util.getNanos()<=wallUntil&&this.recoveryInputStampR51().equals(stamp)
                &&!this.isPilotControlLocked()&&!CombatFeelR31.restrained(this);
    }
    private boolean queueLegacyRecoveryR51(LegacyRecoveryQueueR51 queue,LivingEntity pilot)
    {
        if(pilot==null||pilot!=this.getPilotEntity()||this.isPilotControlLocked())return false;
        // Existing counters still serve combo/sword compatibility. This
        // request's independent tick and monotonic deadlines bound execution.
        int windowTicks=this.legacyRecoveryWindowTicksR52(queue);
        this.legacyRecoveryInputsR51.put(queue,new RecoveryStrikeInputR51(pilot.getUUID(),this.getWeapon(),
                this.isPilotProne()?3:this.isPilotCrouching()?1:0,this.recoveryInputStampR51(),
                this.level().getGameTime()+windowTicks,net.minecraft.Util.getNanos()+windowTicks*50_000_000L));
        if(windowTicks>RECOVERY_INPUT_BUFFER_TICKS_R51&&this.getTags().contains("seele_ordinary_motion_r52"))
            ProjectSeele.LOGGER.info("EVA knife recovery buffered: eva={} tick={} queue={} meleeCooldown={} smashCooldown={} window={} sequence={}",
                    this.getStringUUID(),this.level().getGameTime(),queue,this.meleeCooldown,this.smashCooldown,windowTicks,this.recoveryInputStampR51());
        return true;
    }
    private int legacyRecoveryWindowTicksR52(LegacyRecoveryQueueR51 queue)
    {
        // Stance cancellation stops the knife clip/contact, but deliberately
        // retains its attack cadence. A new input must survive that remaining
        // cooldown; the ordinary eight-tick tail expires before it can run.
        if(this.getWeapon()==WEAPON_KNIFE&&this.knifeVisualTicks==0)
        {
            int remaining=queue==LegacyRecoveryQueueR51.MELEE?this.meleeCooldown:
                    queue==LegacyRecoveryQueueR51.KNIFE?this.smashCooldown:0;
            if(remaining>0)return remaining+RECOVERY_INPUT_BUFFER_TICKS_R51;
        }
        return RECOVERY_INPUT_BUFFER_TICKS_R51;
    }
    private boolean legacyRecoveryValidR51(LegacyRecoveryQueueR51 queue,LivingEntity pilot)
    {
        var input=this.legacyRecoveryInputsR51.get(queue);
        return input!=null&&this.recoveryStrikeValidR51(pilot,input.pilot(),input.weapon(),input.stance(),input.stamp(),input.until(),input.wallUntil());
    }
    private void expireLegacyRecoveryR51()
    {
        if(this.legacyRecoveryInputsR51.isEmpty())return;
        var pilot=this.getPilotEntity();var entries=this.legacyRecoveryInputsR51.entrySet().iterator();
        while(entries.hasNext())
        {
            var entry=entries.next();if(this.legacyRecoveryValidR51(entry.getKey(),pilot))continue;
            switch(entry.getKey())
            {
                case MELEE->this.meleeInputBufferTicks=0;
                case HEAVY_MELEE->this.queuedMeleeAfterHeavy=false;
                case HEAVY_KICK->this.queuedKickAfterHeavy=false;
                case KNIFE->this.queuedKnifeInput=-1;
                case KICK_MELEE->this.ordinaryAfterKickBufferTicks=0;
                case MELEE_KICK->this.kickAfterOrdinaryBufferTicks=0;
            }
            entries.remove();
        }
    }
    private void clearLegacyRecoveryR51()
    {
        this.legacyRecoveryInputsR51.clear();this.meleeInputBufferTicks=0;this.queuedMeleeAfterHeavy=false;this.queuedKickAfterHeavy=false;
        this.queuedKnifeInput=-1;this.ordinaryAfterKickBufferTicks=0;this.kickAfterOrdinaryBufferTicks=0;
    }
    public float heavyMotionProgress(float partial) { return this.liveActionProgress(partial); }
    private void cancelHeavyMotion()
    {
        this.heavyTicks = 0;
        this.queuedHeavy = false;
        this.queuedMeleeAfterHeavy = false;
        this.queuedKickAfterHeavy = false;
        this.entityData.set(DATA_HEAVY_ACTIVE, false);
    }

    // ---- R66: which blow a contact belongs to, for the A.T. Field's cue (AtFieldCueRulesR66) ----------------------
    /** The blow whose contact is being resolved, by the action that began it, and its instance; null outside one. */
    private com.projectseele.combat.AtFieldCueRulesR66.Blow strikeBlowR66;
    private long strikeBlowIdR66;
    private long knifeBeganAtR66;
    /** The outermost caller names the blow: a frames-core row outranks the old core's knife it plays through. */
    private <T> T strikingR66(com.projectseele.combat.AtFieldCueRulesR66.Blow blow,long id,java.util.function.Supplier<T> contact)
    {
        if(this.strikeBlowR66!=null)return contact.get();
        this.strikeBlowR66=blow;this.strikeBlowIdR66=id;
        try{return contact.get();}
        finally{this.strikeBlowR66=null;this.strikeBlowIdR66=0;}
    }
    private void strikingR66(com.projectseele.combat.AtFieldCueRulesR66.Blow blow,long id,Runnable contact)
    {this.strikingR66(blow,id,()->{contact.run();return null;});}
    /** The heavy attack being resolved, or null for an ordinary blow. */
    private com.projectseele.combat.AtFieldCueRulesR66.Attack strikeAttackR66()
    {
        var heavy=com.projectseele.combat.AtFieldCueRulesR66.heavy(this.strikeBlowR66);
        return heavy==null?null:new com.projectseele.combat.AtFieldCueRulesR66.Attack(this.getUUID(),heavy,this.strikeBlowIdR66);
    }
    boolean rowContactR64(EvaMoveTableR64.Row row,LivingEntity pilot,boolean first)
    {
        return this.strikingR66(com.projectseele.combat.AtFieldCueRulesR66.row(row.kind(),this.combatR64().heavyPress()),
                this.combatR64().serial(),()->this.rowContactBodyR66(row,pilot,first));
    }
    /** The old core's right-click blow: with the knife it is the knife's heavy strike; bare-handed and the lance are not heavy attacks. */
    private void resolveHeavyContact(LivingEntity pilot)
    {
        var blow=this.getWeapon()==WEAPON_KNIFE&&!this.isHeavyMotionActive()?com.projectseele.combat.AtFieldCueRulesR66.Blow.KNIFE_HEAVY
                :this.getWeapon()==WEAPON_LANCE?com.projectseele.combat.AtFieldCueRulesR66.Blow.LANCE:com.projectseele.combat.AtFieldCueRulesR66.Blow.CROUCH_SMASH;
        this.strikingR66(blow,this.entityData.get(DATA_SMASH_SEQUENCE),()->this.resolveHeavyContactBodyR66(pilot));
    }
    private void resolveSideKickContact(LivingEntity pilot)
    {this.strikingR66(com.projectseele.combat.AtFieldCueRulesR66.Blow.KICK,this.entityData.get(DATA_KICK_SEQUENCE),()->this.resolveSideKickContactBodyR66(pilot));}
    private boolean sideKickContactR60(LivingEntity pilot)
    {return this.strikingR66(com.projectseele.combat.AtFieldCueRulesR66.Blow.KICK,this.entityData.get(DATA_KICK_SEQUENCE),()->this.sideKickContactBodyR66(pilot));}
    private void resolveKnifeContact(LivingEntity pilot)
    {this.strikingR66(com.projectseele.combat.AtFieldCueRulesR66.legacyKnife(this.knifeReverseMotion?1:0),this.knifeBeganAtR66,()->this.resolveKnifeContactBodyR66(pilot));}

    private void resolveHeavyContactBodyR66(LivingEntity pilot)
    {
        if(EvaGameplayMotionR32.ready(this)&&this.isHeavyMotionActive())
        {
            Vec3 point=EvaGameplayMotionR32.hand(this,EvaGameplayMotionR32.side(this,"heavy"),1);
            this.strikeSweepR32(pilot,EvaGameplayMotionR32.previousContact(this,point),point,4,SMASH_FIST_DAMAGE*this.getMeleeMultiplier(),2);return;
        }
        boolean knife = this.getWeapon() == WEAPON_KNIFE, lance = this.getWeapon() == WEAPON_LANCE;
        float baseDamage = lance ? SMASH_LANCE_DAMAGE : knife ? SMASH_KNIFE_DAMAGE : SMASH_FIST_DAMAGE;
        float damage = baseDamage * this.getMeleeMultiplier();
        if (lance && this.strikeAlongLanceR66(pilot, EvaLanceHoldR66.SWEEP, LANCE_SWEEP_RADIUS_R66, damage, 2.0D)) return;
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D).normalize();
        Vec3 center = this.position().add(forward.scale(
                MELEE_REACH + EvaScale.fromLegacy(1.0D)))
                .add(0.0D, EvaScale.fromLegacy(4.0D), 0.0D);
        if(this.isHeavyMotionActive())
        {
            Vec3 hand=EvaLiveCombatMotion.heavyContact(this.liveActionProgress(1));
            Vec3 lateral=new Vec3(forward.z,0,-forward.x);
            center=this.position().add(lateral.scale(hand.x)).add(0,hand.y,0).add(forward.scale(hand.z));
            if(this.getTags().contains("seele_motion_lab"))ProjectSeele.LOGGER.info("EVA heavy impact centre={} damage={}",center,damage);
            Vec3 previous=EvaLiveCombatMotion.heavyContact(Math.max(0,this.liveActionProgress(1)-2F/Math.max(1,this.heavyDuration)));
            Vec3 from=this.position().add(lateral.scale(previous.x)).add(0,previous.y,0).add(forward.scale(previous.z));
            this.strikeSweepR32(pilot,from,center,4,damage,2.0D);return;
        }
        AABB zone = new AABB(center, center).inflate(SMASH_RADIUS,
                EvaScale.fromLegacy(8.5D), SMASH_RADIUS);
        this.strikeZone(pilot, zone, damage, 2.0D, center);
    }

    /** B key: selected K1 side kick for standing fists, legacy stomp otherwise. */
    public void stompAttack(ServerPlayer pilot)
    { stompAttack((LivingEntity)pilot); }

    private void stompAttack(LivingEntity pilot)
    {
        if(this.combatR64().press(pilot,EvaCombatMachineR64.HEAVY))return;
        if(CombatFeelR31.restrained(this)||EvaCombatR31.active(this))return;
        if (this.isHeavyMotionActive())
        {
            if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.HEAVY_KICK,pilot))this.queuedKickAfterHeavy = true;
            return;
        }
        if (this.isPilotControlLocked() || this.isPilotProne()
                || !this.isMeleeWeapon())
        {
            return;
        }
        boolean liveSideKick = this.getWeapon() == WEAPON_FISTS
                && !this.isPilotCrouching();
        if (liveSideKick && this.ordinaryAttackVisualTicks > 0)
        {
            if (this.stompCooldown == 0)
            {
                if(this.queueLegacyRecoveryR51(LegacyRecoveryQueueR51.MELEE_KICK,pilot))this.kickAfterOrdinaryBufferTicks =
                        CROSS_ACTION_BUFFER_TICKS;
            }
            return;
        }
        if (this.stompCooldown > 0)
        {
            return;
        }
        if (liveSideKick)
        {
            this.beginSideKick();
            return;
        }
        this.clearLegacyRecoveryR51();
        this.cancelOrdinaryGroupCAttack();
        this.cancelSideKick();
        this.stompCooldown = this.fastMeleeCooldownR43(STOMP_COOLDOWN_TICKS);
        this.triggerAnim("strike", "stomp");

        this.resolveStompContact(pilot);
    }

    private void beginSideKick()
    {
        this.clearLegacyRecoveryR51();
        EvaGameplayMotionR32.beginAction(this);
        this.cancelOrdinaryGroupCAttack();
        this.cancelKnifeMotion();
        this.kickAfterOrdinaryBufferTicks = 0;
        this.meleeInputBufferTicks = 0;
        this.kickVisualTicks = this.kickVisualTicks();
        this.entityData.set(DATA_LIVE_ACTION_PHASE, 0.0F);
        this.entityData.set(DATA_KICK_ACTIVE, true);
        this.kickElapsedTicks = 0;
        this.kickDurationAtStart = this.kickDurationTicks();
        this.liveCombatRootPrevious = EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.root(this,"kick",0):EvaLiveCombatMotion.kick(0.0F);
        this.pendingKickContactTicks = this.kickContactTicks();
        this.kickContactR60=false;
        this.kickPreviousFootR60=null;
        this.stompCooldown = this.fastMeleeCooldownR43(STOMP_COOLDOWN_TICKS);
        this.entityData.set(DATA_KICK_SEQUENCE,
                (this.entityData.get(DATA_KICK_SEQUENCE) + 1)
                        & Integer.MAX_VALUE);
        if (this.getTags().contains("seele_motion_lab"))
        {
            ProjectSeele.LOGGER.info(
                    "EVA motion-lab side kick accepted: eva={} "
                            + "visualTicks={} contactTicks={} speed={}x",
                    this.getStringUUID(), this.kickVisualTicks,
                    this.pendingKickContactTicks, KICK_PLAYBACK_SPEED);
        }
    }

    private void resolveSideKickContactBodyR66(LivingEntity pilot)
    {
        if(EvaGameplayMotionR32.kickReady(this))
        {
            Vec3 point=EvaGameplayMotionR32.contact(this,"kick",1);
            this.strikeSweepR32(pilot,EvaGameplayMotionR32.previousContact(this,point),point,4,
                    STOMP_DAMAGE*this.getMeleeMultiplier(),2.4D);return;
        }
        Vec3 forward=this.getForward().multiply(1,0,1).normalize(),lateral=new Vec3(forward.z,0,-forward.x);
        Vec3 foot=EvaLiveCombatMotion.kickContact(this.liveActionProgress(1));
        Vec3 center=this.position().add(lateral.scale(foot.x)).add(0,foot.y,0).add(forward.scale(foot.z));
        this.strikeZone(pilot,new AABB(center,center).inflate(STOMP_RADIUS,EvaScale.fromLegacy(3.5D),STOMP_RADIUS),
                STOMP_DAMAGE*this.getMeleeMultiplier(),2.4D,center);
        if (this.getTags().contains("seele_motion_lab"))
        {
            ProjectSeele.LOGGER.info(
                    "EVA motion-lab side kick contact: eva={}",
                    this.getStringUUID());
        }
    }

    /**
     * One tick of the side kick's contact window. The whole leg strikes, on every tick of its
     * swing: tested only at the foot on a single tick, the kick passed over anything nearer than
     * its full reach, and whatever the foot's height left out. Empty ticks stay quiet; the whiff
     * belongs to the authored contact below.
     */
    private boolean sideKickContactBodyR66(LivingEntity pilot)
    {
        Vec3[] leg=EvaGameplayMotionR32.kickingLeg(this,EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.side(this,"kick"):"l",1);
        Vec3 hip=leg[0],foot=leg[1],previous=this.kickPreviousFootR60==null?foot:this.kickPreviousFootR60;
        this.kickPreviousFootR60=foot;
        float damage=STOMP_DAMAGE*this.getMeleeMultiplier();
        // The longer reach is for the Angels: it must not catch a friendly unit standing beside the kick.
        this.strikeAngelsOnlyR60=true;
        try
        {
            return this.strikeZoneR32(pilot,new AABB(hip,foot).inflate(KICK_RADIUS_R60),damage,2.4D,foot,hip,KICK_RADIUS_R60,true)
                    ||this.strikeZoneR32(pilot,new AABB(previous,foot).inflate(KICK_RADIUS_R60),damage,2.4D,foot,previous,KICK_RADIUS_R60,true);
        }
        finally{this.strikeAngelsOnlyR60=false;}
    }

    private void resolveStompContact(LivingEntity pilot)
    {
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D).normalize();
        Vec3 center = this.position().add(forward.scale(2.8D)).add(0.0D, 1.0D, 0.0D);
        AABB zone = new AABB(center, center).inflate(STOMP_RADIUS,
                EvaScale.fromLegacy(3.5D), STOMP_RADIUS);
        this.strikeZone(pilot, zone, STOMP_DAMAGE * this.getMeleeMultiplier(), 2.4D, center);
        this.playSound(ModSounds.EVA_LAND.get(),1.5F,1.08F);
    }

    private void cancelSideKick()
    {
        this.entityData.set(DATA_KICK_ACTIVE, false);
        this.kickVisualTicks = 0;
        this.kickElapsedTicks = 0;
        this.kickDurationAtStart = 0.0F;
        this.pendingKickContactTicks = 0;
        this.ordinaryAfterKickBufferTicks = 0;
    }

    private void beginKnifeMotion(boolean reverse){this.beginKnifeMotion(reverse?1:0);}
    /** @param kind 0 the thrust in the forward grip, 1 the reverse grip, 2 the cut, 3 the cut back (R64, the frames core's) */
    private void beginKnifeMotion(int kind)
    {
        boolean reverse=kind==1;String clip=EvaGameplayMotionR32.knifeClip(kind);
        this.clearLegacyRecoveryR51();
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,"knife");
        EvaGameplayMotionR32.beginAction(this);
        this.entityData.set(DATA_KNIFE_TYPE, kind);
        this.knifeKindR64=kind;
        this.knifeBeganAtR66=this.level().getGameTime();
        this.entityData.set(DATA_LIVE_ACTION_PHASE, 0.0F);
        this.queuedKnifeInput = -1;
        this.knifeReverseMotion = reverse;
        this.knifeVisualTicks = this.knifeVisualTicks(reverse);
        this.knifeElapsedTicks = 0;
        this.knifeDurationAtStart = this.knifeDurationTicks(reverse);
        if(this.getTags().contains("seele_ordinary_motion_r52"))
            ProjectSeele.LOGGER.info("EVA native knife committed: eva={} tick={} reverse={} duration={} meleeSequence={} smashSequence={}",
                    this.getStringUUID(),this.level().getGameTime(),reverse,this.knifeDurationAtStart,
                    this.entityData.get(DATA_MELEE_SEQUENCE),this.entityData.get(DATA_SMASH_SEQUENCE));
        this.pendingKnifeContactTicks = Math.max(1, Math.round(
                (reverse ? KNIFE_REVERSE_CONTACT_FRAME : KNIFE_FORWARD_CONTACT_FRAME)
                        * 20.0F / KNIFE_SOURCE_FPS
                        / EvaPilotCapability.attackSpeedMultiplier(this.getPilotSynchronization()) / MELEE_RATE_R43));
        if(EvaGameplayMotionR32.knifeReady(this))
            this.pendingKnifeContactTicks=Math.max(1,Math.round(this.knifeDurationAtStart
                    *EvaGameplayMotionR32.contactPhase(this,clip)));
        this.liveCombatRootPrevious = EvaGameplayMotionR32.knifeReady(this)
                ?EvaGameplayMotionR32.root(this,clip,0):EvaLiveCombatMotion.knife(reverse,0);
    }

    private void cancelKnifeMotion()
    {
        this.entityData.set(DATA_KNIFE_TYPE, -1);
        this.pendingKnifeContactTicks = 0;
        this.queuedKnifeInput = -1;
        this.knifeVisualTicks = 0;
        this.knifeElapsedTicks = 0;
        this.knifeDurationAtStart = 0.0F;
    }

    private void resolveKnifeContactBodyR66(LivingEntity pilot)
    {
        boolean reverse = this.knifeReverseMotion;
        if(EvaGameplayMotionR32.knifeReady(this))
        {
            Vec3 point=EvaGameplayMotionR32.contact(this,reverse?"knife_reverse":"knife_forward",1);
            this.strikeSweepR32(pilot,EvaGameplayMotionR32.previousContact(this,point),point,reverse?4:3.2,
                    (reverse?SMASH_KNIFE_DAMAGE:MELEE_KNIFE_DAMAGE)*this.getMeleeMultiplier(),reverse?2:1.1);
            return;
        }
        // Evaluated blade-tip model coordinates at frames 44 / 24. World X/Z
        // use the same 180-degree facing conversion as the rendered Tiger rig.
        Vec3 point = reverse ? new Vec3(42.8D, 167.2D, -68.5D)
                : new Vec3(6.6D, 149.6D, -57.4D);
        double scale = EvaScale.RENDER_SCALE / 16.0D;
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D).normalize();
        Vec3 right = new Vec3(forward.z, 0.0D, -forward.x);
        Vec3 center = this.position().add(right.scale(-point.x * scale))
                .add(forward.scale(-point.z * scale)).add(0.0D, point.y * scale, 0.0D);
        double radius = reverse ? SMASH_RADIUS : MELEE_RADIUS;
        AABB zone = new AABB(center, center).inflate(radius,
                reverse ? EvaScale.fromLegacy(8.5D) : 10.0D, radius);
        this.strikeZone(pilot, zone,
                (reverse ? SMASH_KNIFE_DAMAGE : MELEE_KNIFE_DAMAGE) * this.getMeleeMultiplier(),
                reverse ? 2.0D : 1.1D, center);
        this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, reverse ? 3.0F : 2.5F,
                reverse ? 0.68F : 0.7F);
        ProjectSeele.LOGGER.debug("EVA knife contact: entity={} reverse={} elapsed={}",
                this.getId(), reverse, this.knifeElapsedTicks);
    }

    private void cancelLiveActionsForStanceChange()
    {
        this.combatR64().clearStanceBuffer();
        this.clearLegacyRecoveryR51();
        this.cancelOrdinaryGroupCAttack();
        this.cancelHeavyMotion();
        this.cancelSideKick();
        this.cancelKnifeMotion();
        this.meleeInputBufferTicks = 0;
        this.kickAfterOrdinaryBufferTicks = 0;
    }

    // ---- R64 (M4): what the frames core asks of the old one -------------------------------------------------

    /**
     * Begins a row: the old core's clip and flags for it, made the row's length. The old contact tests are marked
     * done (the machine tests the row's live ticks itself) and the old queues are emptied.
     */
    void beginRowR64(EvaMoveTableR64.Row row,int ticks)
    {
        EvaGameplayMotionR32.beginAction(this);
        this.cancelOrdinaryGroupCAttack();this.cancelSideKick();this.cancelKnifeMotion();this.cancelHeavyMotion();
        this.clearLegacyRecoveryR51();this.meleeInputBufferTicks=0;this.kickAfterOrdinaryBufferTicks=0;
        switch(row.kind())
        {
            case EvaMoveTableR64.PUNCH ->
            {
                this.beginOrdinaryGroupCAttack(row.stage());
                this.ordinaryAttackVisualTicks=ticks;this.ordinaryAttackDurationAtStart=ticks;this.ordinaryAttackComboGraceTicks=0;
                this.pendingOrdinaryContactTicks=0;this.pendingOrdinaryContactStage=-1;this.gameplayOrdinaryContactR32=true;
            }
            case EvaMoveTableR64.SLAM ->
            {
                this.entityData.set(DATA_SMASH_SEQUENCE,(this.entityData.get(DATA_SMASH_SEQUENCE)+1)&Integer.MAX_VALUE);
                com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,"smash");
                this.heavyDuration=ticks;this.heavyTicks=ticks;this.heavyElapsed=0;this.heavyContact=true;
                this.liveCombatRootPrevious=EvaGameplayMotionR32.root(this,"heavy",0);
                this.entityData.set(DATA_LIVE_ACTION_PHASE,0F);this.entityData.set(DATA_HEAVY_ACTIVE,true);
            }
            case EvaMoveTableR64.KICK ->
            {
                this.beginSideKick();
                this.kickVisualTicks=ticks;this.kickDurationAtStart=ticks;this.pendingKickContactTicks=0;this.kickContactR60=true;
            }
            default ->
            {
                boolean reverse=row.stage()==1;
                if(reverse)this.entityData.set(DATA_SMASH_SEQUENCE,(this.entityData.get(DATA_SMASH_SEQUENCE)+1)&Integer.MAX_VALUE);
                else
                {
                    this.leftSwing=false;this.entityData.set(DATA_MELEE_LEFT,false);
                    this.entityData.set(DATA_MELEE_SEQUENCE,(this.entityData.get(DATA_MELEE_SEQUENCE)+1)&Integer.MAX_VALUE);
                }
                this.beginKnifeMotion(row.stage());
                this.knifeVisualTicks=ticks;this.knifeDurationAtStart=ticks;this.pendingKnifeContactTicks=0;
            }
        }
    }
    /** Seconds of the row's clip as it was captured, or 0 where the bundle has none for it. */
    float rowClipSecondsR64(EvaMoveTableR64.Row row)
    {
        String clip=rowClipR64(row);
        return EvaGameplayMotionR32.ready(this)&&EvaGameplayMotionR32.hasClip(this,clip)?EvaGameplayMotionR32.clipSecondsR64(this,clip):0;
    }
    /**
     * R64 (flow): where a sweep of the row's limb would first meet a body, with nothing struck and nothing told.
     * The bodies are found and met the way the contact test does it; walls are not looked at.
     */
    @Nullable
    Vec3 rowProbeR64(EvaMoveTableR64.Row row,LivingEntity pilot,Vec3 from,Vec3 to)
    {
        if(!(this.level() instanceof ServerLevel level))return null;
        double radius=row.radius(),least=Double.MAX_VALUE;Vec3 first=null;
        for(Entity target:com.projectseele.physics.CombatDamageTargetsR44.candidates(level,new AABB(from,to).inflate(radius),this,pilot))
        {
            if(pilot instanceof TrainingPilotEntity&&(target instanceof EvaUnit01Entity||target instanceof TrainingPilotEntity||target instanceof NervStaffEntity))continue;
            if(row.kind()==EvaMoveTableR64.KICK&&!(target instanceof Angel)&&target instanceof EvaUnit01Entity)continue;
            var met=com.projectseele.physics.CombatDamageTargetsR44.clip(target,from,to,radius);
            if(met.isEmpty())continue;
            double d=met.get().distanceToSqr(from);
            if(d<least){least=d;first=met.get();}
        }
        return first;
    }
    static String rowClipR64(EvaMoveTableR64.Row row)
    {
        return switch(row.kind())
        {
            case EvaMoveTableR64.PUNCH -> EvaGameplayMotionR32.ordinary(row.stage());
            case EvaMoveTableR64.SLAM -> "heavy";
            case EvaMoveTableR64.KICK -> "kick";
            default -> EvaGameplayMotionR32.knifeClip(row.stage());
        };
    }
    /** The row's blow is still the one the old flags are playing. */
    boolean rowLiveR64(EvaMoveTableR64.Row row)
    {
        return switch(row.kind())
        {
            case EvaMoveTableR64.PUNCH -> this.ordinaryAttackVisualTicks>0&&this.getOrdinaryAttackStage()==row.stage();
            case EvaMoveTableR64.SLAM -> this.heavyTicks>0;
            case EvaMoveTableR64.KICK -> this.kickVisualTicks>0;
            default -> this.knifeVisualTicks>0&&this.getWeapon()==WEAPON_KNIFE&&this.entityData.get(DATA_KNIFE_TYPE)==row.stage();
        };
    }
    /** Ticks of the row the old clock has played. */
    int rowElapsedR64(EvaMoveTableR64.Row row)
    {
        return switch(row.kind())
        {
            case EvaMoveTableR64.PUNCH -> this.ordinaryAttackElapsedTicks;
            case EvaMoveTableR64.SLAM -> this.heavyElapsed;
            case EvaMoveTableR64.KICK -> this.kickElapsedTicks;
            default -> this.knifeElapsedTicks;
        };
    }
    /** Where in the row's clip the limb meets its mark. */
    float rowContactPhaseR64(EvaMoveTableR64.Row row)
    {
        if(row.kind()==EvaMoveTableR64.KICK)
            return EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.contactPhase(this,"kick"):KICK_CONTACT_FRAME/(float)KICK_FRAME_INTERVALS;
        if(row.kind()==EvaMoveTableR64.KNIFE&&!EvaGameplayMotionR32.knifeReady(this))
            return row.stage()==1?KNIFE_REVERSE_CONTACT_FRAME/(float)KNIFE_REVERSE_FRAME_INTERVALS:KNIFE_FORWARD_CONTACT_FRAME/(float)KNIFE_FORWARD_FRAME_INTERVALS;
        return EvaGameplayMotionR32.contactPhase(this,rowClipR64(row));
    }
    /** The swing is heard as the blow goes out. */
    void rowSwingR64(EvaMoveTableR64.Row row)
    {
        EvaMovementSounds.swing(this,row.kind()==EvaMoveTableR64.SLAM?2.8F:row.kind()==EvaMoveTableR64.KICK?2.4F:2.1F);
        // R64 (flow, "kick"): where the foot is as the live ticks begin, so that the first of them has a sweep.
        if(row.kind()==EvaMoveTableR64.KICK&&EvaCombatModelR64.flowKickClip(this)&&EvaGameplayMotionR32.kickReady(this))
            this.kickPreviousFootR60=this.kickFootR64();
    }
    /**
     * One live tick of a row: the limb's sweep since the last tick against every body in reach, quietly when it
     * meets none. The kick tests the whole leg against Angels (its longer reach must not catch a friendly Unit
     * standing beside it) and the foot's sweep against anything.
     */
    private boolean rowContactBodyR66(EvaMoveTableR64.Row row,LivingEntity pilot,boolean first)
    {
        float damage=row.damage()*this.getMeleeMultiplier();double radius=row.radius();
        if(row.kind()==EvaMoveTableR64.KICK)
        {
            Vec3[] leg=EvaGameplayMotionR32.kickingLeg(this,EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.side(this,"kick"):"l",1);
            Vec3 hip=leg[0],foot=this.kickFootR64(),previous=this.kickPreviousFootR60==null?foot:this.kickPreviousFootR60;
            this.kickPreviousFootR60=foot;
            // R64 (flow, "kick"): the foot's sweep first. It says where in the tick the sole met the body, and the
            // blow is held there and pushed on from there. The leg's length, tried first, landed at the tick's
            // end: against a body twenty blocks off the leg was out at its full thirty through it, and stood so
            // for the hold (measured: 3.5 ticks all but still at its length, the "踢过去卡一下" again).
            if(EvaCombatModelR64.flowKickClip(this))
            {
                this.combatR64().sweeps(true);
                try{if(this.strikeZoneR32(pilot,new AABB(previous,foot).inflate(radius),damage,row.knock(),foot,previous,radius,true))return true;}
                finally{this.combatR64().sweeps(false);}
            }
            this.strikeAngelsOnlyR60=true;
            try{if(this.strikeZoneR32(pilot,new AABB(hip,foot).inflate(radius),damage,row.knock(),foot,hip,radius,true))return true;}
            finally{this.strikeAngelsOnlyR60=false;}
            if(EvaCombatModelR64.flowKickClip(this))return false;
            this.combatR64().sweeps(true);
            try{return this.strikeZoneR32(pilot,new AABB(previous,foot).inflate(radius),damage,row.knock(),foot,previous,radius,true);}
            finally{this.combatR64().sweeps(false);}
        }
        if(row.kind()==EvaMoveTableR64.KNIFE&&!EvaGameplayMotionR32.knifeReady(this))
        {
            if(first)this.resolveKnifeContact(pilot);
            return first;
        }
        Vec3 point=EvaGameplayMotionR32.contact(this,rowClipR64(row),1),previous=EvaGameplayMotionR32.previousContact(this,point);
        this.combatR64().sweeps(true);
        try{if(this.strikeZoneR32(pilot,new AABB(previous,point).inflate(radius),damage,row.knock(),point,previous,radius,true))return true;}
        finally{this.combatR64().sweeps(false);}
        // R65: the slam is swung round in an arc 25 to 32 blocks out, and the knee before it lands the Unit 20 from
        // an Angel's middle: the fists went round behind the Angel and the blow counted as air (measured: the mark
        // no nearer than 11.8 blocks to a Sachiel's middle through the live ticks, the forearms through its trunk).
        // What strikes a body inside the arc is the arm, as the leg's length strikes for the kick above.
        if(row.name().equals("charge"))return this.chargeMeetsR65(row,pilot,point,damage,radius);
        if(row.kind()!=EvaMoveTableR64.SLAM)return false;
        for(String side:new String[]{"l","r"})
        {
            Vec3[] arm=EvaGameplayMotionR32.forearmR65(this,side,1);
            this.strikeAngelsOnlyR60=true;
            try{if(this.strikeZoneR32(pilot,new AABB(arm[0],arm[1]).inflate(radius),damage,row.knock(),arm[1],arm[0],radius,true))return true;}
            finally{this.strikeAngelsOnlyR60=false;}
        }
        return false;
    }
    /**
     * R65: the charge lands where the two trunks meet. Its mark is the shoulder, the Unit's own front, and two
     * bodies are held apart by their trunks' fronts (CombatSpacingR32: 0.8 blocks between them). At the shoulder's
     * height a Sachiel's trunk is narrower than where its front is: the mark stood 2.6 to 5.1 blocks from it with
     * a reach of 3.2, and met it only where the arm happened to come back past one of its limbs (of nine charges
     * measured two met nothing, four landed in ticks 7 to 9 of 5 to 9, three in ticks 5 and 6; with the body 3
     * blocks lower it was the same). So what the spacing rule calls contact is contact: an Angel ahead whose
     * trunk's front is within 1.5 blocks of where that rule stops this one is struck, at the shoulder's mark.
     */
    private boolean chargeMeetsR65(EvaMoveTableR64.Row row,LivingEntity pilot,Vec3 point,float damage,double radius)
    {
        Vec3 ahead=Vec3.directionFromRotation(0,this.getYRot()).multiply(1,0,1).normalize();
        for(var other:this.level().getEntitiesOfClass(LivingEntity.class,this.getBoundingBox().inflate(36,8,36),e->e!=this&&e.isAlive()&&e instanceof Angel))
        {
            Vec3 delta=other.position().subtract(this.position()).multiply(1,0,1);double apart=delta.length();
            if(apart<1e-4||Math.abs(this.getY()-other.getY())>12)continue;
            Vec3 toward=delta.scale(1/apart);
            if(toward.dot(ahead)<.7)continue;
            double here=com.projectseele.physics.CombatBodyContacts.torsoFrontage(this,toward),there=com.projectseele.physics.CombatBodyContacts.torsoFrontage(other,toward.scale(-1));
            if(!Double.isFinite(here)||!Double.isFinite(there)||apart>Math.max(18,Math.min(34,here+there+.8))+1.5)continue;
            Vec3 chest=new Vec3(other.getX(),point.y,other.getZ());
            this.strikeAngelsOnlyR60=true;
            try{if(this.strikeZoneR32(pilot,new AABB(point,chest).inflate(radius),damage,row.knock(),point,null,radius,true))return true;}
            finally{this.strikeAngelsOnlyR60=false;}
        }
        return false;
    }
    /** The frames core sets the row's place in its clip (the moment of first contact, for the hold). */
    void rowPhaseR64(float phase){this.entityData.set(DATA_LIVE_ACTION_PHASE,Mth.clamp(phase,0,1));}
    /** The frames core turns the body on the tick a row begins. */
    void faceR64(float yaw){this.setYRot(yaw);this.yBodyRot=yaw;this.yHeadRot=yaw;}
    /**
     * Where the kicking foot is. With a kick clip in the motion bundle, the posed foot. Without one the server's
     * pose stands through the kick (the old every-tick test swept the standing leg, and a kick landed when the
     * body's own advance brought that leg against its mark): the foot's measured path is used instead, the one the
     * old single contact read.
     */
    Vec3 kickFootR64()
    {
        if(EvaGameplayMotionR32.kickReady(this))return EvaGameplayMotionR32.kickingLeg(this,EvaGameplayMotionR32.side(this,"kick"),1)[1];
        Vec3 forward=this.getForward().multiply(1,0,1).normalize(),lateral=new Vec3(forward.z,0,-forward.x);
        Vec3 foot=EvaLiveCombatMotion.kickContact(this.liveActionProgress(1));
        return this.position().add(lateral.scale(foot.x)).add(0,foot.y,0).add(forward.scale(foot.z));
    }
    /** Review: where the striking limb's end is drawn now, or null. */
    Vec3 blowLimbR64()
    {
        if(this.entityData.get(DATA_KICK_ACTIVE))return this.kickFootR64();
        String clip=EvaGameplayMotionR32.activeGroundClip(this,0);
        return clip.isEmpty()||!EvaGameplayMotionR32.ready(this)||EvaFieldActionsR45.active(this)||EvaSwordActionsR45.active(this)?null
                :EvaGameplayMotionR32.contact(this,clip,1);
    }
    /** A row whose live ticks ended on nothing: air, told once (the R63 miss: a lighter, higher swing and a thin fan). */
    void rowWhiffR64(EvaMoveTableR64.Row row)
    {
        if(!(this.level() instanceof ServerLevel level))return;
        if(row.kind()==EvaMoveTableR64.KNIFE&&!EvaGameplayMotionR32.knifeReady(this))return;
        Vec3 point=row.kind()==EvaMoveTableR64.KICK
                ?this.kickPreviousFootR60!=null?this.kickPreviousFootR60:this.position().add(0,this.getBbHeight()*.4,0)
                :EvaGameplayMotionR32.contact(this,rowClipR64(row),1);
        Vec3 side=this.getForward().yRot((float)Math.toRadians(90.0D));
        for(int i=-1;i<=1;i++)
        {
            Vec3 p=point.add(side.scale(i*1.6D));
            level.sendParticles(ParticleTypes.CLOUD,p.x,p.y,p.z,1,0,0,0,.02);
        }
        if(this.getWeapon()==WEAPON_KNIFE)level.sendParticles(ParticleTypes.ELECTRIC_SPARK,point.x,point.y,point.z,7,2.0D,1.4D,2.0D,0.35D);
        EvaMovementSounds.play(this,point,ModSounds.EVA_SWING.get(),WHIFF_VOLUME_R63,WHIFF_PITCH_R63);
    }
    /** R64 (M5): a finisher comes down on the ground ahead of the Unit: dust and the landing sound. No block is touched. */
    void rowGroundR64(boolean landed)
    {
        if(!(this.level() instanceof ServerLevel level))return;
        Vec3 forward=this.getForward().multiply(1,0,1);
        if(forward.lengthSqr()<1.0e-8D)return;
        AngelTellsR64.ground(level,this.position().add(forward.normalize().scale(10)),landed?1.25F:.85F);
    }
    /** The row is left for a step: as the old retreat out of a recovery. */
    void leaveRowR64()
    {EvaGameplayMotionR32.releaseToMovement(this);this.cancelLiveActionsForStanceChange();this.cancelHeavyMotion();}
    /** An evade may take the place of the blow in hand now. */
    boolean evadeCutsInR64(){return this.combatR64().busy()?this.combatR64().evadeOpen():this.strikeSpentR63();}
    /** What an Angel reading the Unit takes for a blow it has time to answer. */
    boolean readSlowR64(){return this.combatR64().busy()?this.combatR64().row().slow():this.isHeavyMotionActive()||this.isKickMotionActive(1);}
    /** Review: the blow the flags show, by either core's names, and a stamp that changes with every blow begun. */
    String blowNameR64()
    {
        if(EvaFieldActionsR45.active(this))return "evade";
        if(this.isHeavyMotionActive())return "slam";
        int stage=this.getOrdinaryAttackStage();
        if(stage>=0)return EvaGameplayMotionR32.ordinary(stage);
        if(this.entityData.get(DATA_KICK_ACTIVE))return "kick";
        int knife=this.entityData.get(DATA_KNIFE_TYPE);
        return knife<0?"":EvaGameplayMotionR32.knifeClip(knife);
    }
    int blowStampR64()
    {return this.entityData.get(DATA_MELEE_SEQUENCE)+this.entityData.get(DATA_SMASH_SEQUENCE)*31+this.entityData.get(DATA_KICK_SEQUENCE)*961;}

    public void interruptCombatR31()
    {cancelLiveActionsForStanceChange();cancelHeavyMotion();chargingHeld=false;}
    public void beginPhysicalControlR35(){interruptCombatR31();clearJumpRequestState();pilotMovementRequested=false;}
    public float combatPhaseR31(){return this.entityData.get(DATA_LIVE_ACTION_PHASE);}

    private void applyKnifeRootMotion()
    {
        if (this.knifeDurationAtStart <= 0.0F)
        {
            return;
        }
        this.knifeElapsedTicks++;
        if(!this.combatR64().busy())EvaActionFoleyR61.knifeStroke(this,this.knifeReverseMotion,this.knifeElapsedTicks,this.knifeDurationAtStart);
        float phase=this.combatR64().phase(this.knifeElapsedTicks,Mth.clamp(this.knifeElapsedTicks/this.knifeDurationAtStart,0,1));
        this.entityData.set(DATA_LIVE_ACTION_PHASE, phase);
        Vec3 authored=EvaGameplayMotionR32.knifeReady(this)
                ?EvaGameplayMotionR32.root(this,EvaGameplayMotionR32.knifeClip(this.knifeKindR64),phase)
                :EvaLiveCombatMotion.knife(this.knifeReverseMotion,phase);
        this.applyAuthoredRootDelta(authored,this.knifeElapsedTicks==1);
    }

    private void applyLiveCombatRootMotion(boolean ordinary)
    {
        float duration = ordinary ? this.ordinaryAttackDurationAtStart
                : this.kickDurationAtStart;
        if (duration <= 0.0F)
        {
            return;
        }
        int elapsed;
        Vec3 authored;
        if (ordinary)
        {
            this.ordinaryAttackElapsedTicks++;
            elapsed = this.ordinaryAttackElapsedTicks;
            float swingPhase=EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.swingSoundPhaseR45(this,EvaGameplayMotionR32.ordinary(this.ordinaryAttackRootStage)):.26F;
            if(!this.combatR64().busy()&&EvaGameplayMotionR32.directed(this)&&elapsed>=duration*swingPhase&&elapsed-1<duration*swingPhase)EvaMovementSounds.swing(this,2.1F);
            float at=this.combatR64().phase(elapsed,Mth.clamp(elapsed/duration,0,1));
            authored = EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.root(this,EvaGameplayMotionR32.ordinary(this.ordinaryAttackRootStage),at)
                    :EvaLiveCombatMotion.ordinary(this.ordinaryAttackRootStage,at);
            // R64 (flow, "body"): a blow's stride is as long as its mark is far (EvaCombatMachineR64.start).
            if(EvaCombatModelR64.flowStep(this)&&EvaGameplayMotionR32.ready(this))authored=authored.scale(EvaRowClockR64.stride(this));
        }
        else
        {
            this.kickElapsedTicks++;
            elapsed = this.kickElapsedTicks;
            if(!this.combatR64().busy()&&elapsed==EvaActionFoleyR61.strokeTick(duration,this.kickContactTicks()))EvaMovementSounds.swing(this,2.4F);
            float at=this.combatR64().phase(elapsed,Mth.clamp(elapsed/duration,0,1));
            authored = EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.root(this,"kick",at)
                    :EvaLiveCombatMotion.kick(at);
            // R64 (flow, "step"): the step in is as long as the mark is far (EvaCombatMachineR64.start).
            if(EvaCombatModelR64.flowStep(this)&&EvaGameplayMotionR32.kickReady(this))authored=this.kickStrideR64(authored,at);
        }
        this.entityData.set(DATA_LIVE_ACTION_PHASE, this.combatR64().phase(elapsed,Mth.clamp(elapsed / duration, 0.0F, 1.0F)));
        this.applyAuthoredRootDelta(authored,elapsed==1);
    }

    /** Forward travel the running attack's clip has asked for so far, and what of it the body made (blocks). */
    private double authoredAdvanceAskedR63,authoredAdvanceMadeR63;

    private void applyAuthoredRootDelta(Vec3 authored,boolean first)
    {
        if(first)this.authoredAdvanceAskedR63=this.authoredAdvanceMadeR63=0;
        Vec3 local = authored.subtract(this.liveCombatRootPrevious);
        this.liveCombatRootPrevious = authored;
        // A clip that lunges and then draws back does the second for the first. Stopped at its
        // target's body the lunge is not made, and the draw-back alone carried the attacker away:
        // a kick at a target ten blocks ahead ended 13.6 blocks behind where it began, the last 4.8
        // in its final tick, drawn as a standing body sliding back. The draw-back is cut to the
        // share of the lunge that was made. A step back before any advance, the wind-up, is whole.
        double asked=-local.z*112.0D*EvaScale.RENDER_SCALE/16.0D;
        if(asked<0&&this.authoredAdvanceAskedR63>1)
            local=new Vec3(local.x,local.y,local.z*Mth.clamp(this.authoredAdvanceMadeR63/this.authoredAdvanceAskedR63,0,1));
        Vec3 before=this.position();
        this.moveAuthoredRootDelta(local);
        Vec3 forward=this.getForward().multiply(1.0D,0.0D,1.0D);
        if(asked>0&&forward.lengthSqr()>1.0e-8D)
        {
            this.authoredAdvanceAskedR63+=asked;
            this.authoredAdvanceMadeR63+=Math.max(0,this.position().subtract(before).dot(forward.normalize()));
        }
    }

    /**
     * R66: a Unit its mechanical owner holds (a rack, a rail, an aircraft's pickup) stands on that owner's frame. An attack
     * still playing when the hold began went on moving the body: Unit-00, taken for its recovery flight 0.4 s after the kill
     * while it fought at close quarters, ended 5 mm off its held frame, and the aircraft waited over it for good.
     */
    private boolean heldByMechanicalOwnerR66()
    {
        return EvaMechanicalFrameR52.active(this);
    }

    private void moveAuthoredRootDelta(Vec3 local)
    {
        if(this.heldByMechanicalOwnerR66())return;
        if(this.pilotMovementRequested&&EvaGameplayMotionR32.movementMayComposeR45(this))return;
        double blocksPerMetre = 112.0D * EvaScale.RENDER_SCALE / 16.0D;
        Vec3 forward = this.getForward().multiply(1.0D, 0.0D, 1.0D);
        if (forward.lengthSqr() < 1.0e-8D)
        {
            return;
        }
        forward = forward.normalize();
        Vec3 right = new Vec3(forward.z, 0.0D, -forward.x);
        Vec3 movement = right.scale(local.x * blocksPerMetre)
                .add(forward.scale(-local.z * blocksPerMetre));
        if (Double.isFinite(movement.x) && Double.isFinite(movement.z))
        {
            if(this instanceof EvaPrototypeEntity&&movement.horizontalDistanceSqr()>36)return;
            int steps=Math.max(1,(int)Math.ceil(movement.horizontalDistance()/6));
            if(steps>64)return;
            boolean supported=this.onGround();
            Vec3 step=movement.scale(1D/steps);
            // Large captured steps must pass normal collision in bounded pieces.
            // Discarding an entire >6-block frame left the attack's legs playing
            // while its chassis remained behind, especially with a long sword.
            for(int i=0;i<steps;i++)this.move(MoverType.SELF,CombatSpacingR32.clipAuthoredAdvance(this,step));
            // A horizontal animation displacement is not a takeoff. Retain
            // floor contact only when the moved hull still has real support.
            if(supported)
            {
                AABB b=this.getBoundingBox();
                AABB sole=new AABB(b.minX+.1,b.minY-.10,b.minZ+.1,b.maxX-.1,b.minY+.01,b.maxZ-.1);
                if(this.level().getBlockCollisions(this,sole).iterator().hasNext())this.setOnGround(true);
            }
        }
    }
    void moveCombatRootR34(Vec3 delta){moveAuthoredRootDelta(delta);}
    float swordActionProgressR45(float partial){return this.liveActionProgress(partial);}
    void swordActionPhaseR45(float phase){this.entityData.set(DATA_LIVE_ACTION_PHASE,Mth.clamp(phase,0,1));}
    int swordSourceTicksR45(double seconds){return this.fastMeleeCooldownR43(Math.max(1,Mth.ceil(seconds*20)));}
    int swordInputBufferTicksR45(){return MELEE_INPUT_BUFFER_TICKS;}
    boolean swordHeavyAvailableR45(){return this.smashCooldown==0;}
    void swordBeginHeavyCooldownR45(){this.smashCooldown=this.fastMeleeCooldownR43(SMASH_COOLDOWN_TICKS);}
    float swordDamageR45(boolean heavy){return (heavy?SeeleConfig.EVA_SWORD_HEAVY_DAMAGE.get():SeeleConfig.EVA_SWORD_LIGHT_DAMAGE.get()).floatValue()*this.getMeleeMultiplier();}
    void swordContactSoundR45(Vec3 point){EvaMovementSounds.play(this,point,ModSounds.EVA_KNIFE_CUT.get(),3.8F,1);}
    float fieldActionProgressR45(float partial){return this.liveActionProgress(partial);}
    void fieldActionPhaseR45(float phase){this.entityData.set(DATA_LIVE_ACTION_PHASE,Mth.clamp(phase,0,1));}
    record RecoveryInputStampR51(int melee,int smash,int kick){}
    RecoveryInputStampR51 recoveryInputStampR51()
    {return new RecoveryInputStampR51(this.entityData.get(DATA_MELEE_SEQUENCE),this.entityData.get(DATA_SMASH_SEQUENCE),this.entityData.get(DATA_KICK_SEQUENCE));}
    /** How loud and how high the swing of a blow that meets nothing is (a swing used to be 1.1 and 1). */
    public static final float WHIFF_VOLUME_R63=.8F,WHIFF_PITCH_R63=1.18F;
    /**
     * True once the strike in hand has landed or missed and only its recovery is left. The phases are
     * the ones a retreating step already cancels a punch from (0.72), the end of the kick's sweep
     * (0.78) and, for the knife, whose cuts land in the first quarter of a long clip, 0.45.
     */
    boolean strikeSpentR63()
    {
        if(this.combatR64().busy())return this.combatR64().spent();
        float phase=this.entityData.get(DATA_LIVE_ACTION_PHASE);
        if(this.getKnifeMotionType(0)>=0)return phase>=.45F;
        if(this.isKickMotionActive(0))return phase>=.78F;
        if(this.getOrdinaryAttackStage()>=0||this.isHeavyMotionActive())return phase>=.72F;
        return false;
    }
    boolean recoveryInputTailR51()
    {return this.combatR64().busy()||this.ordinaryAttackVisualTicks>0&&this.ordinaryAttackVisualTicks<=RECOVERY_INPUT_BUFFER_TICKS_R51
            ||this.heavyTicks>0&&this.heavyTicks<=RECOVERY_INPUT_BUFFER_TICKS_R51
            ||this.kickVisualTicks>0&&this.kickVisualTicks<=RECOVERY_INPUT_BUFFER_TICKS_R51
            ||this.knifeVisualTicks>0&&this.knifeVisualTicks<=RECOVERY_INPUT_BUFFER_TICKS_R51;}
    void finishCapturedActionEndpointR45()
    {
        if(this.level().isClientSide||!(this.getPilotEntity() instanceof ServerPlayer pilot))return;
        this.setDeltaMovement(Vec3.ZERO);
        // The ordinary vehicle teleport is ignored once the local pilot regains
        // movement authority. Publish the final source endpoint before clearing
        // the action owner, using the same explicit handoff as a shaft arrival.
        SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->pilot),
                new ClientboundEvaArrivalSyncPacket(this.getId(),this.getX(),this.getY(),this.getZ(),this.getYRot(),this.getXRot()));
    }
    void moveFieldRootR45(Vec3 local)
    {
        if(this.heldByMechanicalOwnerR66())return;
        double scale=112.0D*EvaScale.RENDER_SCALE/16.0D;
        Vec3 forward=this.getForward().multiply(1,0,1);if(forward.lengthSqr()<1e-8)return;
        forward=forward.normalize();Vec3 right=new Vec3(forward.z,0,-forward.x);
        Vec3 delta=right.scale(local.x*scale).add(forward.scale(-local.z*scale));
        if(!Double.isFinite(delta.x)||!Double.isFinite(delta.z))return;
        boolean supported=this.onGround();
        // Deliberate evasion uses the normal move/spacing path, which retains tangential motion.
        int steps=Math.max(1,(int)Math.ceil(delta.horizontalDistance()/6));
        if(steps>64)return;
        Vec3 step=delta.scale(1D/steps);
        for(int i=0;i<steps;i++)this.move(MoverType.SELF,step);
        if(supported)
        {
            var b=this.getBoundingBox();var sole=new AABB(b.minX+.1,b.minY-.10,b.minZ+.1,b.maxX-.1,b.minY+.01,b.maxZ-.1);
            if(this.level().getBlockCollisions(this,sole).iterator().hasNext())this.setOnGround(true);
        }
    }

    /**
     * R66 (the owner, 2026-12-02: standing by a building the legs cross, one up on it). The body steps up to
     * STEP_UP blocks (21 then), and vanilla takes the step wherever the box touches higher ground: a 17-block box
     * brushing a building of five storeys went up onto its roof by a block of its edge, the body hung over the
     * street, one foot on the roof and the other reaching twenty blocks down to the road.
     * The full step is taken only where something higher than a kerb stands under the middle of the body across
     * its way (EDGE_CORE either side of its centre, the box's whole length along it); otherwise a move steps a
     * kerb at most (EDGE_STEP) and the body goes along the building's side. Both sides of the connection ask the
     * same, so the server's replay of the pilot's move takes the same step.
     */
    private static final float EDGE_STEP=2.6F;
    private static final double EDGE_CORE=4.5;
    private boolean edgeStepR66;
    @Override public float getStepHeight()
    {
        float full=super.getStepHeight();
        return this.edgeStepR66?Math.min(full,EDGE_STEP):full;
    }
    private boolean edgeOnlyStepR66(Vec3 motion)
    {
        if(motion.horizontalDistanceSqr()<1e-8||!this.onGround()&&motion.y<=0)return false;
        float full=super.getStepHeight();
        if(full<=EDGE_STEP)return false;
        AABB box=this.getBoundingBox();double cx=(box.minX+box.maxX)/2+motion.x,cz=(box.minZ+box.maxZ)/2+motion.z;
        double y0=box.minY+EDGE_STEP+.01,y1=box.minY+full+.01;
        AABB core=Math.abs(motion.x)>=Math.abs(motion.z)
                ?new AABB(Math.min(box.minX,box.minX+motion.x),y0,cz-EDGE_CORE,Math.max(box.maxX,box.maxX+motion.x),y1,cz+EDGE_CORE)
                :new AABB(cx-EDGE_CORE,y0,Math.min(box.minZ,box.minZ+motion.z),cx+EDGE_CORE,y1,Math.max(box.maxZ,box.maxZ+motion.z));
        return this.level().noCollision(this,core);
    }

    /**
     * R66 (the owner, 2026-12-03: in the city the Unit often ends up stuck on a building). Vanilla stands a box on
     * whatever is under any part of it: a Unit come down from a jump beside a tower with two blocks of its 17-block
     * box over the roof stood on the roof's edge, the body hung over the street, a foot reaching fifty blocks down.
     * A Unit with nothing under the middle of its body (PERCH_CORE either side of its centre) for PERCH_DROP blocks
     * down, and held only by what is under one side of its box, slides off that side (PERCH_SLIDE blocks a tick at
     * most, stepping no more than a kerb) and falls; it lands without harm. A slope, which is under the middle within
     * the drop, and a gap bridged from both sides, hold it as before; so does a move made toward what holds it (a
     * full step up a ledge has only the front of the box on it at first, a jump forward onto a roof comes down on
     * its edge: the Unit goes on onto it). Made on the moving side's own move (SELF), so the pilot's side slides and
     * the server replays where it went.
     */
    private static final double PERCH_CORE=2.5,PERCH_DROP=10,PERCH_SLIDE=1.2,PERCH_TOWARD=.02;
    private void offTheEdgeR66(Vec3 motion)
    {
        if(!this.onGround()||this.isNervLogisticsLocked()||this.isLaunchSequenceActive()||this.isCrucified()||this.isFirstBattleActive()
                ||this.isPilotProne()||this.hasActiveCarrierMotion()||EvaMechanicalFrameR52.serviceSourceHeldR52(this)||EvaMechanicalFrameR52.active(this)
                ||EvaFieldActionsR45.active(this)||EvaDogmaClimbR66.active(this))return;
        AABB box=this.getBoundingBox();double cx=(box.minX+box.maxX)/2,cz=(box.minZ+box.maxZ)/2;
        if(!this.level().noCollision(this,new AABB(cx-PERCH_CORE,box.minY-PERCH_DROP,cz-PERCH_CORE,cx+PERCH_CORE,box.minY+.01,cz+PERCH_CORE)))return;
        double x0=Double.MAX_VALUE,x1=-Double.MAX_VALUE,z0=Double.MAX_VALUE,z1=-Double.MAX_VALUE;
        for(var shape:this.level().getBlockCollisions(this,new AABB(box.minX,box.minY-.1,box.minZ,box.maxX,box.minY+.01,box.maxZ)))
        {
            if(shape.isEmpty())continue;
            AABB b=shape.bounds();
            x0=Math.min(x0,Math.max(b.minX,box.minX));x1=Math.max(x1,Math.min(b.maxX,box.maxX));
            z0=Math.min(z0,Math.max(b.minZ,box.minZ));z1=Math.max(z1,Math.min(b.maxZ,box.maxZ));
        }
        if(x0>x1)return;
        // The shortest way out over one side; none when it is held on both sides of its middle.
        double dx=0,dz=0,best=Double.MAX_VALUE;
        if(x0>cx&&box.maxX-x0<best){best=box.maxX-x0;dx=-best;dz=0;}
        if(x1<cx&&x1-box.minX<best){best=x1-box.minX;dx=best;dz=0;}
        if(z0>cz&&box.maxZ-z0<best){best=box.maxZ-z0;dx=0;dz=-best;}
        if(z1<cz&&z1-box.minZ<best){best=z1-box.minZ;dx=0;dz=best;}
        if(best==Double.MAX_VALUE||(motion.x*dx+motion.z*dz)/best<-PERCH_TOWARD)return;
        double scale=Math.min(best+.02,PERCH_SLIDE)/best;
        this.edgeStepR66=true;
        try{super.move(MoverType.SELF,new Vec3(dx*scale,0,dz*scale));}finally{this.edgeStepR66=false;}
        if(PERCH_LOG&&this.tickCount%10==0)
            ProjectSeele.LOGGER.info("R66PERCH unit {} held by one side at ({}, {}, {}): sliding {} blocks off ({}, {})",this.getUnitVariant(),
                    Math.round(this.getX()*10)/10.0,Math.round(this.getY()*10)/10.0,Math.round(this.getZ()*10)/10.0,Math.round(best*10)/10.0,Math.signum(dx),Math.signum(dz));
    }
    /** -Dprojectseele.perchLogR66=true: a line each half second a Unit slides off a ledge. */
    private static final boolean PERCH_LOG=Boolean.getBoolean("projectseele.perchLogR66");

    @Override public void move(MoverType type,Vec3 motion)
    {
        boolean retainedRoot=EvaMechanicalFrameR52.releasedHullRest(this);Vec3 actualRoot=retainedRoot?this.position():null;AABB before=retainedRoot?this.getBoundingBox():null;
        if(this.tickCount>0&&this.getPilotEntity()!=null&&!this.isNervLogisticsLocked()&&!this.isFirstBattleActive()
                &&!EvaShutdownR30.disabled(this)&&!CombatFeelR31.restrained(this))motion=CombatSpacingR32.clip(this,motion);
        // R64 (M2): the pilot's side moves the body and the server moves it again by what that side reports, to
        // see that it could. A step up a terrace comes to it as a move up and along, and a body is carried up a
        // step only from the ground: after one such move the server holds the body to be in the air (it went up
        // and nothing stopped it going down), so the next step up, a tick later, it does not take, ends short of
        // where its pilot's side is, and sets the body back there ("moved wrongly", 35 times in four seconds of
        // a run up one in one: every other tick's travel undone, the body going up at half its speed and back
        // and forth by 3.3 blocks). The body is on the ground for such a move if it stood on something at the
        // end of the last, which is what its pilot's side went by.
        // (For every Unit since the owner's word of 2026-11-15: the old model was set back the same way, 86 times
        // walking up that slope and 46 running.)
        boolean served=!this.level().isClientSide;
        if(served&&type==MoverType.PLAYER&&motion.y>0&&this.replaySupportedR64)this.setOnGround(true);
        this.edgeStepR66=edgeOnlyStepR66(motion);
        try{super.move(type,motion);}finally{this.edgeStepR66=false;}
        if(type==MoverType.SELF)this.offTheEdgeR66(motion);
        if(served)this.replaySupportedR64=this.onGround()||motion.y>=0&&!this.level().noCollision(this,this.getBoundingBox().move(0,-.05,0));
        if(retainedRoot)
        {
            // Vanilla derives feet from box-centre/minY. The real retained
            // fallen mesh is offset from its authored root, so retain the
            // native collision displacement without replacing that root.
            AABB after=this.getBoundingBox();
            this.setPos(EvaMechanicalFrameR52.rootAfterNativeMove(actualRoot,before,after));this.setBoundingBox(after);
        }
    }

    /**
     * R64 (flow, "step"): the kick's path with its step in. A clip written with its stride beside its path (the
     * hard kick) has the share of the stride added to the path; the kick written as one whole stride is scaled.
     */
    private Vec3 kickStrideR64(Vec3 root,float phase)
    {
        Vec3 stride=EvaGameplayMotionR32.strideR64(this,"kick",phase);
        return stride!=null?root.add(stride.scale(EvaRowClockR64.step(this))):root.scale(EvaRowClockR64.step(this));
    }
    private Vec3 actionRootSample(int family, float phase)
    {
        if(EvaGameplayMotionR32.ready(this)&&(family>=0&&family<4||family==7
                ||family>=EvaMoveTableR64.POUNCE_STAGE&&family<=EvaMoveTableR64.CHARGE_STAGE))
        {
            Vec3 root=EvaGameplayMotionR32.root(this,family==7?"heavy":EvaGameplayMotionR32.ordinary(family),phase);
            return family!=7&&EvaCombatModelR64.flowStep(this)?root.scale(EvaRowClockR64.stride(this)):root;
        }
        if(family==4&&EvaGameplayMotionR32.kickReady(this))
        {
            Vec3 root=EvaGameplayMotionR32.root(this,"kick",phase);
            return EvaCombatModelR64.flowStep(this)?this.kickStrideR64(root,phase):root;
        }
        if((family==5||family==6)&&EvaGameplayMotionR32.knifeReady(this))return EvaGameplayMotionR32.root(this,family==6?"knife_reverse":"knife_forward",phase);
        // R64: the knife's cuts are families 8 and 9 (7 is the slam).
        if(family>=8&&EvaGameplayMotionR32.knifeReady(this))return EvaGameplayMotionR32.root(this,EvaGameplayMotionR32.knifeClip(family-6),phase);
        return family == 7 ? EvaLiveCombatMotion.heavy(phase) : family < 4 ? EvaLiveCombatMotion.ordinary(family, phase)
                : family == 4 ? EvaLiveCombatMotion.kick(phase)
                : EvaLiveCombatMotion.knife(family == 6, phase);
    }

    /**
     * R64 (flow, "step"), any client: the body is carried through a kick's step in by the row's own clock.
     * <p>
     * A blow's travel is the server's (CombatBodyDynamics.ownsGroundAction: no client moves the Unit in a blow),
     * and a client had it from the server's packets, each laid over the ticks after it: the body was drawn two
     * to three and a half ticks behind the pose, which the row's clock plays on time. Measured in a kick with a
     * step in (2026-11-18): the legs had made the whole stride when the body had gone half of it, so both feet
     * were dragged over the ground under a body that had yet to set off. Here the body goes where the row's
     * clock has the pose a tick from now (what a tick moves is drawn between that tick's place and the one
     * before); the server's packets give only its height and its turn until the stride is made and three ticks
     * more, by when the server has made it too. Both come to the same place: the same path, the same share of
     * it, the same stop at the mark's body; what they are still apart by then is made up to the place the
     * server sent last.
     */
    private int stepRootSerialR64=-1,stepRootHoldR64;
    private float stepRootAheadR64;
    /** Where the stride has the body over the ground (x, z), counted on from where the server had it as the row began. */
    private double stepRootTrackXR64,stepRootTrackZR64,stepRootServerXR64=Double.NaN,stepRootServerZR64;
    private boolean stepRootActiveR64;
    /** Where the stride of the row in hand has the body at a phase of its clip (the clip's own frame, metres). */
    private Vec3 stepRootSampleR64(String clip,float phase)
    {
        Vec3 root=EvaGameplayMotionR32.root(this,clip,phase);
        // (the hard kick's stride is written beside its path, and is added to it)
        return clip.equals("kick")?this.kickStrideR64(root,phase):root.scale(EvaRowClockR64.stride(this));
    }
    private void stepRootOverR64()
    {
        if(this.stepRootActiveR64&&!Double.isNaN(this.stepRootServerXR64))
            super.lerpTo(this.stepRootServerXR64,this.lerpY,this.stepRootServerZR64,(float)this.lerpYRot,(float)this.lerpXRot,3,false);
        this.stepRootActiveR64=false;this.stepRootServerXR64=Double.NaN;
    }
    private void stepRootR64()
    {
        if(!EvaCombatModelR64.flowStep(this)||this.isControlledByLocalInstance()){this.stepRootSerialR64=-1;this.stepRootOverR64();return;}
        if(this.rowViewR64==null)this.rowViewR64=new EvaRowClockR64.View();
        this.rowViewR64.frame(this,FirstBattleSignals.clientTickFrame());
        double[] from=EvaRowClockR64.stepFrom(this);
        String clip=this.rowViewR64.clip();
        float ahead=from!=null&&clip!=null&&EvaRowClockR64.stride(this)>0&&EvaGameplayMotionR32.ready(this)&&EvaGameplayMotionR32.hasClip(this,clip)
                ?this.rowViewR64.ahead(FirstBattleSignals.clientTickTime()+1):-1;
        if(ahead<0){this.stepRootSerialR64=-1;this.stepRootOverR64();return;}
        if(this.rowViewR64.serial()!=this.stepRootSerialR64)
        {
            this.stepRootSerialR64=this.rowViewR64.serial();this.clientRootPrevious=this.stepRootSampleR64(clip,0);this.stepRootAheadR64=0;this.stepRootHoldR64=3;
            // The stride is counted on from where the server had the body as the row began: not from where this
            // client has it (a tick or two behind in a kick out of a walk), nor from where the last packet had
            // it (which may have the first of the stride in it already: that was then made twice).
            this.stepRootTrackXR64=from[0];this.stepRootTrackZR64=from[1];
            this.stepRootServerXR64=Double.NaN;
        }
        ahead=this.stepRootAheadR64=Math.max(this.stepRootAheadR64,ahead);
        Vec3 root=this.stepRootSampleR64(clip,ahead),delta=root.subtract(this.clientRootPrevious);
        this.clientRootPrevious=root;
        if(root.distanceToSqr(this.stepRootSampleR64(clip,1))<1.0e-10&&this.stepRootHoldR64--<=0){this.stepRootOverR64();return;}
        // What the body is off the stride's place by is halved each tick; this tick's part of the stride is made whole.
        double offX=this.stepRootTrackXR64-this.getX(),offZ=this.stepRootTrackZR64-this.getZ();
        Vec3 forward=this.getForward().multiply(1.0D,0.0D,1.0D);
        if(forward.lengthSqr()<1.0e-8D)return;
        forward=forward.normalize();
        double blocks=112.0D*EvaScale.RENDER_SCALE/16.0D,stepX=(forward.z*delta.x-forward.x*delta.z)*blocks,stepZ=(-forward.x*delta.x-forward.z*delta.z)*blocks;
        this.stepRootTrackXR64+=stepX;this.stepRootTrackZR64+=stepZ;
        Vec3 movement=new Vec3(stepX+.5*offX,0,stepZ+.5*offZ);
        if(movement.horizontalDistanceSqr()>1.0e-8D&&movement.horizontalDistanceSqr()<32*32)
        {
            // (as moveAuthoredRootDelta: in pieces through the world's collision, stopped at a body in the way;
            // and a move over the ground is not a take-off, or the feet's places are not held for these ticks)
            boolean supported=this.onGround();
            int steps=Math.max(1,(int)Math.ceil(movement.horizontalDistance()/6));Vec3 step=movement.scale(1D/steps);
            for(int i=0;i<steps;i++)this.move(MoverType.SELF,CombatSpacingR32.clipAuthoredAdvance(this,step));
            if(supported)
            {
                AABB b=this.getBoundingBox();
                AABB sole=new AABB(b.minX+.1,b.minY-.10,b.minZ+.1,b.maxX-.1,b.minY+.01,b.maxZ-.1);
                if(this.level().getBlockCollisions(this,sole).iterator().hasNext())this.setOnGround(true);
            }
        }
        this.lerpX=this.getX();this.lerpZ=this.getZ();
        this.stepRootActiveR64=true;
    }
    private void predictAuthoritativeActionRoot()
    {
        int stage = this.getOrdinaryAttackStage();
        int knife = this.getKnifeMotionType(0.0F);
        int family = this.isHeavyMotionActive() ? 7 : stage >= 0 ? stage : this.isKickMotionActive(0.0F) ? 4
                : knife >= 2 ? 6 + knife : knife >= 0 ? 5 + knife : -1;
        int sequence = family == 4 ? this.entityData.get(DATA_KICK_SEQUENCE)
                : family == 6 || family == 7 ? this.entityData.get(DATA_SMASH_SEQUENCE)
                : this.entityData.get(DATA_MELEE_SEQUENCE);
        float phase = this.entityData.get(DATA_LIVE_ACTION_PHASE);
        if (family < 0)
        {
            if (this.clientRootFamily >= 0)
            {
                // Consume the final synchronized sample, including a partial
                // sample when the server cancelled the attack before contact.
                Vec3 finalRoot = actionRootSample(this.clientRootFamily, phase);
                this.moveAuthoredRootDelta(finalRoot.subtract(this.clientRootPrevious));
                this.clientRootFamily = -1;
            }
            return;
        }
        if (family != this.clientRootFamily || sequence != this.clientRootSequence)
        {
            this.clientRootPrevious = actionRootSample(family, 0.0F);
            this.clientRootFamily = family;
            this.clientRootSequence = sequence;
        }
        Vec3 root = actionRootSample(family, phase);
        this.moveAuthoredRootDelta(root.subtract(this.clientRootPrevious));
        this.clientRootPrevious = root;
    }

    void replayCombatIntentR32(LivingEntity pilot,int action)
    {if(action==0)meleeAttack(pilot);else if(action==1)smashAttack(pilot);}

    private boolean needsClosingStepR32(ServerPlayer player)
    {
        if(player.zza<=.15F||this.isPilotProne()||this.isPilotCrouching())return false;
        var forward=this.getForward().multiply(1,0,1).normalize();
        var targets=this.level().getEntitiesOfClass(LivingEntity.class,this.getBoundingBox().inflate(64,32,64),
                e->e instanceof Angel&&e.isAlive()&&Math.abs(e.getY()-this.getY())<32
                    &&e.position().subtract(this.position()).multiply(1,0,1).normalize().dot(forward)>.65);
        var target=targets.stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if(target==null||target.position().subtract(this.position()).horizontalDistance()<=27)return false;
        return this.level().clip(new net.minecraft.world.level.ClipContext(this.position().add(0,35,0),
                target.position().add(0,target.getBbHeight()*.55,0),net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,this)).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private void strikeZone(LivingEntity pilot, AABB zone, float damage, double knockback, Vec3 fxCenter)
    {strikeZoneR32(pilot,zone,damage,knockback,fxCenter,null,0);}

    private boolean strikeSweepR32(LivingEntity pilot,Vec3 from,Vec3 to,double radius,float damage,double knockback)
    {return strikeZoneR32(pilot,new AABB(from,to).inflate(radius),damage,knockback,to,from,radius,false);}
    private boolean gameplayContactR32(LivingEntity pilot,String clip,boolean heavy)
    {
        Vec3 point=EvaGameplayMotionR32.contact(this,clip,1),previous=EvaGameplayMotionR32.previousContact(this,point);
        double radius=heavy?4:3.2;return strikeZoneR32(pilot,new AABB(previous,point).inflate(radius),(heavy?SMASH_FIST_DAMAGE:MELEE_FIST_DAMAGE)*this.getMeleeMultiplier(),heavy?2:1.1,point,previous,radius,true);
    }

    private boolean strikeZoneR32(LivingEntity pilot,AABB zone,float damage,double knockback,Vec3 fxCenter,@Nullable Vec3 from,double radius)
    {return strikeZoneR32(pilot,zone,damage,knockback,fxCenter,from,radius,false);}
    private boolean strikeZoneR32(LivingEntity pilot,AABB zone,float damage,double knockback,Vec3 fxCenter,@Nullable Vec3 from,double radius,boolean quietMiss)
    {
        if (!(this.level() instanceof ServerLevel serverLevel))
        {
            return false;
        }
        boolean knife = this.getWeapon() == WEAPON_KNIFE;
        boolean lance = this.getWeapon() == WEAPON_LANCE;
        boolean anyHit = false;
        // Entity sections are indexed near their feet. A fist at Y+55 must
        // include the section holding a giant's feet, then test its real bounds.
        var actualCandidates=com.projectseele.physics.CombatDamageTargetsR44.candidates(serverLevel,zone,this,pilot);
        for (Entity target : actualCandidates)
        {
            if(pilot instanceof TrainingPilotEntity&&(target instanceof EvaUnit01Entity||target instanceof TrainingPilotEntity||target instanceof NervStaffEntity))continue;
            if(this.strikeAngelsOnlyR60&&!(target instanceof Angel))continue;
            if(from==null&&!com.projectseele.physics.CombatDamageTargetsR44.overlap(target,zone))continue;
            var bodyContact=from==null?java.util.Optional.of(fxCenter):com.projectseele.physics.CombatDamageTargetsR44.clip(target,from,fxCenter,radius);
            if(bodyContact.isEmpty())
            {continue;}
            Vec3 wallOrigin=from==null?this.position().add(0,Math.max(2,fxCenter.y-this.getY()),0):from;
            // The sweep may continue through the victim and end inside a wall.
            // Only an obstruction before its first actual body contact rejects
            // this hit; a wall behind the victim cannot absorb the whole attack.
            if(this.level().clip(new net.minecraft.world.level.ClipContext(wallOrigin,bodyContact.get(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS)
            {continue;}
            if(from!=null&&this.level().clip(new net.minecraft.world.level.ClipContext(this.position().add(0,Math.max(2,from.y-this.getY()),0),from,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS)
            {continue;}
            // Damage sourced directly from the Unit: Angel A.T. Fields
            // treat EVA contact as neutralized and let it through.
            // Ramiel's field has no finite strength to report, but a blow on it while it is sealed lands on it:
            // it was told as a blow that met nothing, with the whiff's sound and dust.
            boolean field=target instanceof Angel angel&&angel.getAtField()>0||target instanceof RamielEntity crystal&&crystal.fieldSealedR63();
            Vec3 hitPoint=bodyContact.orElse(fxCenter);
            Vec3 away=target.position().subtract(this.position()).multiply(1,0,1).normalize();
            Vec3 impulse=from==null?away:away.scale(.65).add(fxCenter.subtract(from).multiply(1,.12,1).normalize().scale(.35)).normalize();
            // Independent ordinary punches can contact less than ten ticks apart.
            // Use a dedicated cooldown tag only after this actual body/LOS admission.
            boolean ordinary=Unit03SourceRigR53.sharesGroundActions(this)&&target instanceof LivingEntity&&this.getWeapon()==WEAPON_FISTS&&this.getOrdinaryAttackStage()>=0
                    &&!this.isHeavyMotionActive()&&!this.isKickMotionActive(0)&&this.getKnifeMotionType(0)<0
                    &&!EvaCombatR31.active(this)&&pilot!=null&&this.getPilotEntity()==pilot&&!this.isPilotControlLocked();
            float targetFieldBefore=ordinary&&target instanceof EvaUnit01Entity defender?defender.getAtFieldEnergy():Float.NaN;
            int actualSequence=this.entityData.get(DATA_MELEE_SEQUENCE);
            var admission=ordinary?this.ordinaryAcceptedTargetsR45.admit(actualSequence,target.getUUID()):com.projectseele.combat.EvaContactHitsR45.Admission.FIRST;
            if(!admission.allowsDamage())
            {anyHit|=admission.countsAsAcceptedContact();continue;}
            this.combatR64().meets(from,fxCenter,hitPoint);
            var fieldProbe=com.projectseele.world.AtFieldAudioR66.probe(target);
            long actualStartedAt=this.ordinaryAcceptedTargetsR45.startedAt();boolean accepted=false,fieldAbsorbed=false;
            try
            {
                DamageSource contactSource=ordinary?com.projectseele.registry.ModDamageTypesR45.ordinaryContact(this):this.damageSources().mobAttack(this);
                accepted=com.projectseele.physics.CombatDamageTargetsR44.hurt(target,contactSource,damage,hitPoint,impulse,com.projectseele.physics.CombatDamageTargetsR44.Weapon.CONTACT,from!=null?from:wallOrigin);
            }
            finally
            {
                try
                {
                    if(ordinary&&target instanceof EvaUnit01Entity defender)
                        fieldAbsorbed=com.projectseele.combat.EvaContactHitsR45.settledContactR46(false,targetFieldBefore,defender.getAtFieldEnergy());
                }
                finally{if(ordinary)this.ordinaryAcceptedTargetsR45.finishAttempt(actualSequence,actualStartedAt,target.getUUID(),accepted||fieldAbsorbed);}
            }
            // R66: a heavy blow (the right-click kick or knife strike) its field took is the field's cue, even fully
            // absorbed; an ordinary blow on a field keeps its own contact sound and is not heard on the field.
            boolean fieldCue=com.projectseele.world.AtFieldAudioR66.heavyContact(fieldProbe,this.strikeAttackR66(),hitPoint);
            if(!accepted&&!field&&!fieldAbsorbed)continue;
            this.combatR64().toldLanded(target,hitPoint,fxCenter,accepted&&!field&&!fieldAbsorbed);
            if(!anyHit)
            {
                if(knife)EvaMovementSounds.play(this,hitPoint,ModSounds.EVA_KNIFE_CUT.get(),3.8F,1);
                else if(target instanceof LivingEntity living)CombatFoleyR36.impact(this,living,hitPoint,fieldCue,this.isHeavyMotionActive());
                else EvaMovementSounds.play(this,hitPoint,ModSounds.EVA_LAND.get(),1.5F,1.08F);
            }
            if(!accepted){anyHit=true;continue;}
            if(target instanceof LivingEntity living)living.knockback(knockback, this.getX() - target.getX(), this.getZ() - target.getZ());
            anyHit = true;
            // Impact burst on the body actually struck.
            if(field)com.projectseele.fx.AtFieldFX.ripple(serverLevel,target,fxCenter,this.getForward());
        }
        if(!anyHit&&quietMiss)return false;
        // The swing arc itself: a fan of sweep across the strike front.
        Vec3 side = this.getForward().yRot((float) Math.toRadians(90.0D));
        for (int i = -1; i <= 1; i++)
        {
            Vec3 p = fxCenter.add(side.scale(i * 1.6D));
            if(!anyHit)serverLevel.sendParticles(ParticleTypes.CLOUD,p.x,p.y,p.z,1,0,0,0,.02);
        }
        // R63: a blade that meets nothing leaves a thin wake, a quarter of the burst of one that lands.
        int wake = anyHit ? 4 : 1;
        if (knife)
        {
            // High-vibration blade wake.
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    fxCenter.x, fxCenter.y, fxCenter.z, 30 * wake / 4, 2.0D, 1.4D, 2.0D, 0.35D);
        }
        if (lance)
        {
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    fxCenter.x, fxCenter.y, fxCenter.z, 44 * wake / 4, 2.4D, 2.0D, 2.4D, 0.45D);
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    fxCenter.x, fxCenter.y, fxCenter.z, 52 * wake / 4, 2.8D, 2.2D, 2.8D, 0.55D);
        }
        if (!anyHit)
        {
            // A blow that meets nothing is air and nothing else: a lighter, higher swing and the thin fan above. The
            // puff of dust it also threw up where it would have landed read as a hit on something.
            if(!EvaActionFoleyR61.strokeSwung(this))EvaMovementSounds.play(this,fxCenter,ModSounds.EVA_SWING.get(),WHIFF_VOLUME_R63,WHIFF_PITCH_R63);
        }
        return anyHit;
    }

    float getMeleeMultiplier()
    {
        return switch (this.getUnitVariant())
        {
            case UNIT_00 -> 0.85F;
            case UNIT_02 -> 1.20F;
            default -> 1.0F;
        };
    }

    private int fastMeleeCooldownR43(int baseTicks)
    {return Math.max(1,Mth.ceil(this.synchronizedCooldown(baseTicks)/MELEE_RATE_R43));}

    private int synchronizedCooldown(int baseTicks)
    {
        float speed = EvaPilotCapability.attackSpeedMultiplier(
                this.getPilotSynchronization());
        return Math.max(1, Mth.ceil(baseTicks / speed));
    }

    /** Use-key released: fire if fully charged, otherwise just power down. */
    public void releaseCannon(ServerPlayer pilot)
    {releaseCannon((LivingEntity)pilot);}

    public void releaseCannon(LivingEntity pilot)
    {
        if(pilot==null||this.getPilotEntity()!=pilot||this.level().isClientSide)return;
        if(this.fixedCannonOperatingR52()&&pilot instanceof ServerPlayer player&&player.isShiftKeyDown())
        {this.chargingHeld=false;this.entityData.set(DATA_CANNON_CHARGE,0);return;}
        if(this.fixedCannonOperatingR52()&&!com.projectseele.world.TvYashimaStationR52.aim(this,this.fixedCannonAimTargetR52(pilot)))
        {this.suspendFixedCannonR52();return;}
        this.chargingHeld = false;
        if (this.getWeapon() == WEAPON_N2)
        {
            this.entityData.set(DATA_N2_ARM_TICKS, 0);
            return;
        }
        boolean full = this.getCannonCharge() >= SeeleConfig.CANNON_CHARGE_TICKS.get();
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        if(this.getPersistentData().getBoolean("TvMissionCannonAppliedR45")
                &&(!com.projectseele.world.TvMissionEquipmentR45.operational(this)
                ||!com.projectseele.world.TvEncounterRulesR45.cannonPermissionR50(this)))return;
        if(this.getWeapon()==WEAPON_CANNON&&!this.missionCannonRayClearR50(pilot))
        {
            if(pilot instanceof ServerPlayer player)player.sendSystemMessage(Component.translatable("message.projectseele.yashima.shield_blocks"));
            return;
        }
        if (this.isPilotControlLocked() || !full || this.getWeapon() != WEAPON_CANNON
                || this.getCannonCooldown() > 0)
        {
            return;
        }
        this.entityData.set(DATA_CANNON_COOLDOWN, SeeleConfig.CANNON_COOLDOWN_TICKS.get());
        if (this.level() instanceof ServerLevel serverLevel)
        {
            this.fireCannon(serverLevel, pilot);
            com.projectseele.world.TvYashimaDirectorR50.cannonFired(this);
        }
    }

    public void setPilotCrouching(ServerPlayer pilot, boolean crouching)
    {
        if (this.getControllingPassenger() != pilot || this.isPilotControlLocked() || this.fixedCannonOperatingR52()
                || this.isPilotCrouching() == crouching)
        {
            return;
        }
        if ((!crouching||this.isPilotProne()) && !this.hasPoseRoom(crouching?CROUCH_HEIGHT:NORMAL_HEIGHT))
        {
            pilot.displayClientMessage(Component.translatable("msg.projectseele.cannot_stand"), true);
            return;
        }
        if (crouching)
        {
            this.entityData.set(DATA_PRONE, false);
        }
        if(this.getWeapon()==WEAPON_FISTS&&(this.getOrdinaryAttackStage()>=0||this.isHeavyMotionActive()))EvaGameplayMotionR32.releaseToMovement(this);
        this.cancelLiveActionsForStanceChange();
        this.entityData.set(DATA_CROUCHING, crouching);
        this.entityData.set(DATA_SPRINTING, false);
        this.updatePoseDimensions();
        ProjectSeele.LOGGER.info(
                "EVA pilot stance changed: eva={} crouching={} prone={}",
                this.getStringUUID(), this.isPilotCrouching(),
                this.isPilotProne());
    }

    /**
     * R65: a Unit is carried standing. The owner, of the second R65 playtest: "运输机回收时，任何时候都要先把eva体态摆正再
     * 运输"; a Unit lying prone was taken as it lay and hung upside down under the aircraft. Before any aircraft takes a
     * powered Unit, a pilot's prone or crouch is ended here (whoever has the Unit), and the pickup waits until the Unit
     * is up: what it waits for is returned, or "" once the Unit stands. A Unit that has shut down is not asked: it is
     * carried as a hull, righted by the aircraft.
     */
    /** standForTransportR65's note while the get-up plays out (the other notes need the pilot or time). */
    public static final String STANDING_UP_R65="机体正在起身，站稳后再吊装。";
    public String standForTransportR65()
    {
        if(this.level().isClientSide||!this.isPoweredOn()||EvaShutdownR30.displayed(this))return "";
        if(com.projectseele.physics.CombatBodyDynamics.active(this)||CombatFeelR31.restrained(this))return "机体倒地，起身后再吊装。";
        if(this.isPilotProne()||this.isPilotCrouching())
        {
            if(!this.hasStandingRoom())return "机体上方空间不足，无法起身。请移到开阔处等待吊装。";
            if(this.getWeapon()==WEAPON_FISTS&&(this.getOrdinaryAttackStage()>=0||this.isHeavyMotionActive()))EvaGameplayMotionR32.releaseToMovement(this);
            this.cancelLiveActionsForStanceChange();
            this.entityData.set(DATA_PRONE,false);
            this.entityData.set(DATA_CROUCHING,false);
            this.entityData.set(DATA_SPRINTING,false);
            this.updatePoseDimensions();
            ProjectSeele.LOGGER.info("EVA stands up for air transport: eva={}",this.getStringUUID());
            return STANDING_UP_R65;
        }
        // Up from prone or a crouch only when the get-up has played out.
        if(this.rifleStanceLevel(0)>.05F||EvaCapturedLocomotionR44.ownsMultiContactPoseR45(this))return STANDING_UP_R65;
        return "";
    }

    public void toggleProne(ServerPlayer pilot)
    {
        if (this.getControllingPassenger() != pilot || this.isPilotControlLocked() || this.fixedCannonOperatingR52())
        {
            ProjectSeele.LOGGER.info("EVA pilot stance change refused: eva={} pilot={} locked={} weaponHandling={} fixedCannon={}",
                    this.getStringUUID(), this.getControllingPassenger() == pilot, this.isPilotControlLocked(false),
                    EvaWeaponHandlingR45.active(this), this.fixedCannonOperatingR52());
            return;
        }
        boolean prone = !this.isPilotProne();
        if (!prone && !this.hasStandingRoom())
        {
            ProjectSeele.LOGGER.info("EVA pilot stance change refused: eva={} no standing room at {}", this.getStringUUID(), this.position());
            pilot.displayClientMessage(Component.translatable("msg.projectseele.cannot_stand"), true);
            return;
        }
        if(this.getWeapon()==WEAPON_FISTS&&(this.getOrdinaryAttackStage()>=0||this.isHeavyMotionActive()))EvaGameplayMotionR32.releaseToMovement(this);
        this.cancelLiveActionsForStanceChange();
        this.entityData.set(DATA_PRONE, prone);
        this.entityData.set(DATA_CROUCHING, false);
        this.entityData.set(DATA_SPRINTING, false);
        this.updatePoseDimensions();
        ProjectSeele.LOGGER.info(
                "EVA pilot stance changed: eva={} crouching={} prone={}",
                this.getStringUUID(), this.isPilotCrouching(),
                this.isPilotProne());
    }

    public void setPilotSprinting(ServerPlayer pilot, boolean sprinting)
    {
        if (this.getControllingPassenger() == pilot && !this.isPilotControlLocked())
        {
            this.entityData.set(DATA_SPRINTING, sprinting && !this.isPilotCrouching() && !this.isPilotProne()
                    && this.getCannonCharge() <= 0);
        }
    }

    public void pilotJump(ServerPlayer pilot)
    {
        if(CombatFeelR31.restrained(this)||EvaCombatR31.active(this))return;
        if (EvaDogmaClimbR66.toggle(this,pilot)) { this.jumpBufferTicks=0; return; }
        if (this.getControllingPassenger() != pilot || this.isPilotProne()
                ||this.rifleStanceLevel(0)>1.05F||EvaCapturedLocomotionR44.ownsMultiContactPoseR45(this))
        {
            this.jumpBufferTicks = 0;
            return;
        }

        this.jumpBufferTicks = JUMP_BUFFER_TICKS;
        this.tryConsumeBufferedJump(pilot);
    }

    public void pilotJump(ServerPlayer pilot, int requestId)
    {
        if(CombatFeelR31.restrained(this)||EvaCombatR31.active(this))return;
        if (requestId == this.dogmaGripRequestR66) return;
        if (requestId != this.lastJumpRequestId && EvaDogmaClimbR66.toggle(this,pilot))
        {
            this.lastJumpRequestId=requestId;
            this.dogmaGripRequestR66=requestId;
            this.jumpBufferTicks=0;
            return;
        }
        if (requestId == this.lastJumpRequestId)
        {
            // A request that arrived during a transient false ground reading
            // used to expire after 20 ticks. Client retries kept the same ID,
            // so the server rejected them forever until Space was released.
            if (this.jumpBufferTicks <= 0 && !this.explicitJumpInProgress
                    && this.jumpCooldown <= 0)
            {
                this.jumpBufferTicks = JUMP_BUFFER_TICKS;
                this.tryConsumeBufferedJump(pilot);
            }
            return;
        }
        this.lastJumpRequestId = requestId;
        this.pilotJump(pilot);
    }

    private boolean tryConsumeBufferedJump(ServerPlayer pilot)
    {
        // Prone is a deliberate supported posture. Space must not silently
        // stand the airframe up or retain a jump for the next stance change.
        if (this.isPilotProne()||this.rifleStanceLevel(0)>1.05F
                ||EvaCapturedLocomotionR44.ownsMultiContactPoseR45(this))
        {
            this.jumpBufferTicks = 0;
            return false;
        }
        if (this.jumpBufferTicks <= 0 || this.getControllingPassenger() != pilot
                || this.isPilotControlLocked() || this.jumpCooldown > 0
                || this.getCannonCharge() > 0
                || !this.hasJumpSupport())
        {
            return false;
        }
        // Space against a ledge taller than a step climbs it instead.
        if (EvaFieldActionsR45.requestClimb(this, pilot))
        {
            this.jumpBufferTicks = 0;
            this.jumpCooldown = JUMP_COOLDOWN_TICKS;
            return true;
        }
        if ((this.isPilotCrouching() || this.isPilotProne())
                && !this.hasStandingRoom())
        {
            this.jumpBufferTicks = 0;
            pilot.displayClientMessage(Component.translatable(
                    "msg.projectseele.cannot_stand"), true);
            return false;
        }
        if (this.isPilotCrouching())
        {
            this.setPilotCrouching(pilot, false);
            if (this.isPilotCrouching())
            {
                return false;
            }
        }
        // R64 (M4): under the frames core a jump leaves a blow where an evade may, and waits in its buffer until then.
        if(this.combatR64().busy()&&!this.combatR64().evadeOpen())return false;
        this.cancelLiveActionsForStanceChange();
        this.cancelHeavyMotion();
        if(!EvaGameplayMotionR32.prepareJump(this))return false;
        if(EvaGameplayMotionR32.serverMovement(this))
        {
            Vec3 motion=this.getDeltaMovement();this.setDeltaMovement(motion.x,this.jumpSpeedR64(),motion.z);
            this.setOnGround(false);this.hasImpulse=true;
        }
        if (!EvaGameplayMotionR32.sharedJump(this)) this.triggerAnim("strike", "takeoff");
        // A ridden living entity is movement-authoritative on the pilot's
        // client. Setting velocity only on the logical server is overwritten
        // by the next ServerboundMoveVehiclePacket, which previously reduced
        // every configured EVA jump to a one-block hop. The monotonically
        // increasing sequence authorizes the same impulse on that client.
        this.entityData.set(DATA_JUMP_SEQUENCE,
                this.entityData.get(DATA_JUMP_SEQUENCE) + 1);
        this.explicitJumpInProgress = true;
        this.explicitJumpObservedAirborne = false;
        this.explicitJumpAuthorizationTicks = JUMP_BUFFER_TICKS;
        // Do not also send a vanilla velocity impulse. It can arrive one tick
        // before the sequence and add a second, clamped takeoff displacement.
        if (this.getVisualPose() == VISUAL_LIVE_JUMP)
        {
            ProjectSeele.LOGGER.info("Visual live jump accepted velocityY={}", JUMP_VELOCITY);
        }
        this.jumpCooldown = JUMP_COOLDOWN_TICKS;
        this.jumpBufferTicks = 0;
        this.groundedGraceTicks = 0;
        EvaMovementSounds.swing(this,1.0F);
        EvaActionFoleyR61.takeoff(this);
        return true;
    }

    /** R64: the speed a jump leaves the ground at: by the height set for a Unit of the planted model, as up to R63 for the rest. */
    private double jumpSpeedR64(){return EvaLeapR64.on(this)?EvaLeapR64.launch(this):JUMP_VELOCITY;}

    /** R64, server: the body has come down this hard (0 to 1). It does not strike or jump again until it has taken the landing up. */
    void leapLandedR64(float hard)
    {
        this.leapLockR64=EvaLeapR64.stun(hard);
        this.jumpCooldown=Math.max(this.jumpCooldown,this.leapLockR64);
        this.meleeCooldown=Math.max(this.meleeCooldown,this.leapLockR64);
        if(this.level() instanceof ServerLevel level)
        {
            // The ground answers: dust thrown further out than a step's, and a lower thud that carries further.
            level.sendParticles(ParticleTypes.CLOUD,this.getX(),this.getY()+.6D,this.getZ(),Math.round(70*hard),7D,.4D,7D,.09D);
            this.playSound(ModSounds.EVA_LAND.get(),1.9F+1.6F*hard,1F-.3F*hard);
        }
    }

    /** R64: taking a hard landing up, on the server (no blow begins) or on the side that moves the body (it does not move off). */
    public boolean leapLockedR64(){return this.leapLockR64>0||this.leapStunR64>0;}

    private boolean hasJumpSupport()
    {
        if (this.onGround() || this.groundedGraceTicks > 0)
        {
            return true;
        }
        if (Math.abs(this.getDeltaMovement().y) > 0.20D)
        {
            return false;
        }
        AABB body=this.getBoundingBox();
        AABB feet=new AABB(body.minX+.05D,body.minY-JUMP_SUPPORT_PROBE,body.minZ+.05D,
                body.maxX-.05D,body.minY+.01D,body.maxZ-.05D);
        return !this.level().noCollision(this,feet);
    }

    public void exitEva(ServerPlayer pilot)
    {
        if (this.getControllingPassenger() == pilot)
        {
            if (isBerserk()) {
                pilot.displayClientMessage(Component.translatable("hud.projectseele.berserk.eject"), true);
                return;
            }
            boolean inAssignedHangar = this.level() instanceof ServerLevel server
                    && this.isInsideActiveAssignedHangar(server);
            if (this.isLaunchSequenceActive() || this.isCrucified())
            {
                pilot.displayClientMessage(Component.translatable("message.projectseele.launch_interlock"), true);
                return;
            }
            // R64: held by the facility on a sortie that was called off, or that is still being prepared or is on
            // its way back: the route runtime has the way out (the abort's way home) or says what the pilot can do.
            // Up to R63 the request was refused without a word of how to get out, and a cancelled sortie had no way.
            if (!this.isExperimentalUnit() && this.level() instanceof ServerLevel held
                    && (this.isNervLogisticsLocked() || EvaMechanicalFrameR52.active(this))
                    && com.projectseele.world.NervRouteRuntimeR52.claimed(held))
            {
                EvaLogisticsDirector.ActionResult way = com.projectseele.world.NervRouteRuntimeR52.exitHeldR64(
                        held, this.getUnitVariant(), pilot.getUUID());
                if (way != null)
                {
                    pilot.displayClientMessage(com.projectseele.world.OperationText.read(way.message()).copy()
                            .withStyle(way.accepted() ? ChatFormatting.GREEN : ChatFormatting.RED), true);
                    return;
                }
            }
            if (this.isNervLogisticsLocked() && !inAssignedHangar)
            {
                pilot.displayClientMessage(Component.translatable("message.projectseele.launch_interlock"), true);
                return;
            }
            // Eject the pilot inside the entry plug at the dorsal socket rather
            // than dropping them at the airframe's feet. They then sneak to
            // dismount and climb down from the plug.
            if (this.level() instanceof ServerLevel serverLevel
                    && this.isEntryPlugInserted())
            {
                if(!EntryPlugDirector.ejectPilotToPlug(
                        serverLevel,this.getUnitVariant(),this,pilot))
                    pilot.displayClientMessage(Component.translatable("hud.projectseele.plug.extraction_interlock"),true);
                // A rejected physical extraction is not permission to perform
                // an unrelated vanilla dismount and abandon the launch support.
                return;
            }
            pilot.stopRiding();
        }
    }

    /** Automatic EVA pallet SMG: hitscan damage and a brief tracer, never an explosion. */
    public void fireRifle(ServerPlayer pilot)
    { fireRifle((LivingEntity)pilot); }

    private boolean autonomousPilotR30(TrainingPilotEntity pilot)
    {
        return !this.level().isClientSide&&pilot!=null&&this.getPilotEntity()==pilot
                &&pilot.getAssignedVariant()==this.getUnitVariant()&&this.isPoweredOn()&&!this.isPilotControlLocked();
    }
    public boolean autonomousWeaponR30(TrainingPilotEntity pilot,int weapon)
    {
        if(!autonomousPilotR30(pilot)||weapon<WEAPON_FISTS||weapon>WEAPON_SHIELD_R45
                ||!this.armamentAvailable(weapon))return false;
        if(this.hasLiveActionForRender(0))return false;
        // The NPC reasserts its loadout every tick. Re-selecting the same
        // weapon resets charge/hold and prevents a cannon from ever firing.
        if(this.getWeapon()!=weapon)this.selectWeapon(weapon);
        return true;
    }
    public void autonomousDriveR30(TrainingPilotEntity pilot,Vec3 movement,Vec3 aim,boolean sprint)
    {
        if(!autonomousPilotR30(pilot)){this.xxa=this.zza=0;return;}
        if(this.fixedCannonOperatingR52())movement=Vec3.ZERO;
        Vec3 look=aim.subtract(this.position().add(0,45,0));
        float yaw=(float)Math.toDegrees(Math.atan2(-look.x,look.z));
        float pitch=(float)-Math.toDegrees(Math.atan2(look.y,Math.max(.01,look.horizontalDistance())));
        if(!this.fixedCannonOperatingR52()){this.setYRot(Mth.approachDegrees(this.getYRot(),yaw,4));this.yBodyRot=this.getYRot();this.yHeadRot=this.getYRot();}
        pilot.setYRot(yaw);pilot.setXRot(pitch);this.entityData.set(DATA_CANNON_AIM_PITCH,this.clampPilotWeaponPitch(pitch,1));
        this.entityData.set(DATA_CROUCHING,false);if(!this.fixedCannonOperatingR52())this.entityData.set(DATA_PRONE,false);this.entityData.set(DATA_SPRINTING,sprint&&!this.fixedCannonOperatingR52());
        Vec3 local=new Vec3(movement.x,0,movement.z);if(local.lengthSqr()>1)local=local.normalize();local=local.yRot((float)Math.toRadians(this.getYRot()));
        this.pilotMovementRequested=local.lengthSqr()>.001;
        if(this.hasLiveActionForRender(0)&&!EvaGameplayMotionR32.movementMayComposeR45(this))local=Vec3.ZERO;
        this.autonomousInputR30=local;this.autonomousInputAtR30=this.level().getGameTime();
        this.xxa=(float)local.x;this.zza=(float)local.z;this.setSpeed(this.drivingSpeedR30());
    }
    public boolean autonomousMarineBraceR50(TrainingPilotEntity pilot,boolean brace)
    {
        if(!autonomousPilotR30(pilot)||this.getUnitVariant()!=UNIT_02
                ||this.isNervLogisticsLocked()||this.isFirstBattleActive()
                ||EvaShutdownR30.disabled(this))return false;
        this.entityData.set(DATA_CROUCHING,brace);this.entityData.set(DATA_PRONE,false);
        if(brace)this.stopAutonomousR30();
        this.updatePoseDimensions();return true;
    }
    public void autonomousAttackR30(TrainingPilotEntity pilot,int action)
    {
        if(!autonomousPilotR30(pilot))return;
        switch(action)
        {
            case 0->meleeAttack((LivingEntity)pilot);
            case 1->smashAttack((LivingEntity)pilot);
            case 2->stompAttack((LivingEntity)pilot);
            case 3->{setRifleSightHeldR45(pilot,true);if(this.isExperimentalUnit()||rifleSightBlendR45(1)>.85F)fireRifle((LivingEntity)pilot);}
            default->{}
        }
    }
    public void stopAutonomousR30(){if(!this.level().isClientSide){this.xxa=this.zza=0;this.autonomousInputR30=Vec3.ZERO;this.autonomousInputAtR30=this.level().getGameTime();this.pilotMovementRequested=false;this.entityData.set(DATA_SPRINTING,false);}}
    public void autonomousGuardR30(TrainingPilotEntity pilot){if(autonomousPilotR30(pilot))this.raiseAtFieldR54();}
    public void settleAutonomousAttackR30(TrainingPilotEntity pilot)
    {
        if(!autonomousPilotR30(pilot))return;
        this.clearLegacyRecoveryR51();
        this.queuedKnifeInput=-1;this.queuedHeavy=false;this.queuedKickAfterHeavy=false;this.queuedMeleeAfterHeavy=false;
        this.meleeInputBufferTicks=0;this.ordinaryAfterKickBufferTicks=0;this.kickAfterOrdinaryBufferTicks=0;
    }

    private void fireRifle(LivingEntity pilot)
    {
        if(CombatFeelR31.restrained(this)||EvaCombatR31.active(this))return;
        if (this.isPilotControlLocked() || this.getWeapon() != WEAPON_RIFLE
                || this.rifleCooldown > 0 || this.getControllingPassenger() != pilot
                || this.rifleReadyBlend(1)<RIFLE_READY_FOR_FIRE_R45
                || !(this.level() instanceof ServerLevel level))
        {
            return;
        }
        this.rifleCooldown = this.synchronizedCooldown(SeeleConfig.EVA_RIFLE_INTERVAL_TICKS.get());
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,"rifle");
        Vec3 look = this.pilotAimDirection(pilot);
        EvaRifleKinematics.Frame rifle = EvaRifleKinematics.sample(this,1,look);
        Vec3 muzzle = rifle.muzzle();
        this.entityData.set(DATA_RIFLE_RECOIL,1F);
        double range = SeeleConfig.EVA_RIFLE_RANGE.get();

        // Kinematics already resolves the crosshair and the barrel's ground
        // limit. Ballistics must leave that same barrel along its actual axis.
        Vec3 shotDirection = rifle.forward();
        Vec3 farEnd = muzzle.add(shotDirection.scale(range));
        BlockHitResult blockHit = level.clip(
                new ClipContext(muzzle, farEnd, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, this));
        Vec3 end = blockHit.getLocation();
        EntityHitResult entityHit = com.projectseele.physics.CombatDamageTargetsR44.ray(level,muzzle,end,.3,this,pilot);
        if (entityHit != null)
        {
            end = entityHit.getLocation();
            com.projectseele.physics.CombatDamageTargetsR44.hurt(entityHit.getEntity(),pilot instanceof Player human?this.damageSources().playerAttack(human):this.damageSources().mobAttack(pilot),
                    SeeleConfig.EVA_RIFLE_DAMAGE.get().floatValue(),end,shotDirection,com.projectseele.physics.CombatDamageTargetsR44.Weapon.PROJECTILE,muzzle);
        }

        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new ClientboundRifleTracerPacket(this.getId(), muzzle.x,
                        muzzle.y, muzzle.z, end.x, end.y, end.z));
        if (entityHit == null
                && blockHit.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
        {
            BlockState impactState = level.getBlockState(blockHit.getBlockPos());
            if (!impactState.isAir())
            {
                Vec3 normal = Vec3.atLowerCornerOf(
                        blockHit.getDirection().getNormal()).scale(0.18D);
                Vec3 dust = end.add(normal);
                level.sendParticles(new BlockParticleOption(
                                ParticleTypes.BLOCK, impactState),
                        dust.x, dust.y, dust.z, 26,
                        0.72D, 0.72D, 0.72D, 0.24D);
                level.sendParticles(ParticleTypes.POOF,
                        dust.x, dust.y, dust.z, 42,
                        1.6D, 1.6D, 1.6D, 0.18D);
                level.sendParticles(ParticleTypes.LARGE_SMOKE,
                        dust.x, dust.y, dust.z, 30, 1.2D, 1.8D, 1.2D, 0.10D);
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        dust.x, dust.y, dust.z, 12, 1.6D, .7D, 1.6D, .05D);
            }
        }
        else
        {
            level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z,
                    9, 0.35D, 0.35D, 0.35D, 0.18D);
            if(entityHit!=null)level.sendParticles(ParticleTypes.LARGE_SMOKE,
                    end.x,end.y,end.z,24,1.2D,1.6D,1.2D,.12D);
        }
        level.sendParticles(ParticleTypes.SMOKE,
                muzzle.x, muzzle.y, muzzle.z, 3,
                0.12D, 0.12D, 0.12D, 0.025D);
        if(entityHit!=null||blockHit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS)
        {
            // Vanilla's ordinary particle packets stop at 32 metres, shorter
            // than an EVA engagement. Deliver distant impact smoke to the
            // pilot and nearby observers without doubling the close effect.
            for(ServerPlayer observer:level.players())
                if(observer.distanceToSqr(end)>32*32 && (observer==pilot||observer.distanceToSqr(this)<256*256))
                {
                    level.sendParticles(observer,ParticleTypes.LARGE_SMOKE,true,end.x,end.y,end.z,30,1.2D,1.8D,1.2D,.10D);
                    level.sendParticles(observer,ParticleTypes.POOF,true,end.x,end.y,end.z,42,1.6D,1.6D,1.6D,.18D);
                }
        }
        // Superb's gun sounds are data-driven sound definitions, not static
        // registry entries. A direct sound event works like /playsound and
        // resolves its existing client resource without copying the audio.
        var rifleSound=net.minecraftforge.fml.ModList.get().isLoaded("superbwarfare")
                ? net.minecraft.sounds.SoundEvent.createFixedRangeEvent(new net.minecraft.resources.ResourceLocation("superbwarfare","ntw_20_fire_3p"),512F)
                : net.minecraft.sounds.SoundEvent.createFixedRangeEvent(ModSounds.EVA_RIFLE_FIRE.get().getLocation(),512F);
        // The pilot receives one camera-appropriate sound from the confirmed tracer packet.
        level.playSound(pilot instanceof Player human ? human : null, muzzle.x, muzzle.y, muzzle.z, rifleSound,
                SoundSource.PLAYERS, 12F,
                0.93F + this.random.nextFloat() * 0.08F);
    }

    private Vec3 rifleMuzzlePosition(Vec3 aimDirection)
    {
        return EvaRifleKinematics.sample(this,1,aimDirection).muzzle();
    }

    private Vec3 cannonMuzzlePosition(Vec3 aimDirection)
    {
        var fixed=this.fixedCannonBodyR52();if(fixed!=null&&fixed.muzzleR52()!=null)return fixed.muzzleR52();
        if(EvaCannonFrameR45.enabled(this))
            return EvaCannonFrameR45.sample(this,1,aimDirection).muzzle();
        Vec3 horizontal = aimDirection.multiply(1.0D, 0.0D, 1.0D).normalize();
        Vec3 right = new Vec3(horizontal.z, 0.0D, -horizontal.x);
        double horizontalLength = Math.sqrt(aimDirection.x * aimDirection.x
                + aimDirection.z * aimDirection.z);
        Vec3 pitchedUp = horizontal.scale(-aimDirection.y)
                .add(0.0D, horizontalLength, 0.0D).normalize();
        boolean prone = this.isPilotProne();
        double pivotHeight = prone ? CANNON_PRONE_PIVOT_HEIGHT
                : CANNON_STANDING_PIVOT_HEIGHT;
        double pivotForward = prone ? CANNON_PRONE_PIVOT_FORWARD
                : CANNON_STANDING_PIVOT_FORWARD;
        double muzzleForward = prone ? CANNON_PRONE_MUZZLE_FORWARD
                : CANNON_STANDING_MUZZLE_FORWARD;
        double muzzleUp = prone ? CANNON_PRONE_MUZZLE_UP
                : CANNON_STANDING_MUZZLE_UP;
        double muzzleRight = prone ? CANNON_PRONE_MUZZLE_RIGHT
                : CANNON_STANDING_MUZZLE_RIGHT;
        Vec3 pivot = this.position().add(0.0D, pivotHeight, 0.0D)
                .add(horizontal.scale(pivotForward));
        return pivot.add(aimDirection.scale(muzzleForward + MUZZLE_SURFACE_CLEARANCE))
                .add(pitchedUp.scale(muzzleUp)).add(right.scale(muzzleRight));
    }

    private void detonateN2(ServerLevel level, ServerPlayer pilot)
    {
        this.chargingHeld = false;
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        Vec3 groundZero = this.position();
        Vec3 flash = groundZero.add(0.0D, 5.0D, 0.0D);
        StrategicExplosionDirector.startN2(level, groundZero, this);
        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new ClientboundNukeFxPacket(flash.x, flash.y, flash.z, 10.8F, false));
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                flash.x, flash.y, flash.z, 24, 12.0D, 7.0D, 12.0D, 0.0D);
        level.playSound(null, flash.x, flash.y, flash.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 12.0F, 0.38F);
        pilot.stopRiding();
        pilot.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        this.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
    }

    public void disconnectForAirliftR32()
    {
        if(level().isClientSide)return;
        // R66: pickup takes the cable out without a word; set down, the Unit is fresh for a mission station's socket.
        this.umbilicalR66.release(UmbilicalRulesR66.NONE);
        this.umbilicalR66.disarmLaunch();
    }

    private void tickPowerSystem()
    {
        if (!(this.level() instanceof ServerLevel server))
        {
            return;
        }
        // Transport owns the captured inert pose. It neither consumes the
        // onboard reserve nor plugs a cable in while the load is restrained.
        if(EvaAirTransportR31.active(this)&&(!EvaMechanicalFrameR52.active(this)||EvaMechanicalFrameR52.flightCustody(this)))
        {
            this.umbilicalR66.release(UmbilicalRulesR66.NONE);
            this.umbilicalR66.disarmLaunch();
            return;
        }
        if (this.isExperimentalUnit())
        {
            this.umbilicalR66.release(UmbilicalRulesR66.NONE);
            this.entityData.set(DATA_POWER_TICKS, this.getPowerCapacityTicks());
            this.batterySessionArmed = this.isEntryPlugInserted() && this.getPilotEntity() != null;
            return;
        }
        if (this.isBerserk())
        {
            if (this.umbilicalStateR66() == UmbilicalRulesR66.CONNECTED) this.umbilicalR66.release(UmbilicalRulesR66.CUT);
            this.entityData.set(DATA_POWER_TICKS, 0);
            this.entityData.set(DATA_AT_ON, false);
            return;
        }

        boolean controlCircuitClosed = this.isEntryPlugInserted()
                && this.getPilotEntity() != null;
        if (!controlCircuitClosed)
        {
            // R66: an empty Unit keeps its cable and what is left in its battery; only its own cage takes both back.
            if (this.isInsideActiveAssignedHangar(server))
            {
                this.umbilicalR66.release(UmbilicalRulesR66.NONE);
                this.entityData.set(DATA_POWER_TICKS, 0);
                this.batterySessionArmed = false;
            }
            else if (this.umbilicalR66.maintain(server))
            {
                this.chargeFromCableR66();
            }
            this.umbilicalR66.drain(false);
            return;
        }

        // R66: a battery no cage, rack or earlier boarding has set starts full; boarding again in the field keeps
        // what is left, and a Unit at 0 stays at 0 until a cable or rack charges it.
        if (!this.batterySessionArmed)
        {
            this.entityData.set(DATA_POWER_TICKS, UmbilicalRulesR66.boardingBattery(
                    this.getPowerTicks(), this.getPowerCapacityTicks(), false));
            this.batterySessionArmed = true;
        }
        if(this.isCarrierPowerConnected())
        {
            // The travelling rack has its own collector and short rear lead.
            // It never masquerades as a fixed block pylon or drags a cable
            // through the full shaft during ascent.
            this.umbilicalR66.release(UmbilicalRulesR66.NONE);
            this.umbilicalR66.armLaunch();
            this.entityData.set(DATA_POWER_TICKS,Math.min(this.getPowerCapacityTicks(),
                    this.getPowerTicks()+UmbilicalRulesR66.rechargePerTick(this.getPowerCapacityTicks(),EvaUmbilicalR66.rechargeSeconds())));
            return;
        }
        // The pilot cannot use the airframe while its mechanical owner still
        // holds it. Start spending the onboard reserve after actual release.
        if (this.isNervLogisticsLocked() && EvaMechanicalFrameR52.active(this))
        {
            this.umbilicalR66.release(UmbilicalRulesR66.NONE);
            this.umbilicalR66.armLaunch();
            return;
        }
        if (this.isLaunchSequenceActive() || this.isNervLogisticsLocked())
        {
            // No cable in the shaft or while locked; the battery runs. The launch exit may plug the Unit in once released.
            this.umbilicalR66.release(UmbilicalRulesR66.NONE);
            this.umbilicalR66.armLaunch();
        }
        else
        {
            boolean connected = this.umbilicalR66.maintain(server);
            if (!connected)
            {
                // Automatic plugging (the launch exit) is held to the surface's operating regions, as before R66.
                boolean surface = com.projectseele.world.NervAirTransportRuntimeR52.sameOperatingRegion(server,this.position(),this.position())
                        || com.projectseele.world.TvMarineDirectorR50.marinePowerAllowed(this);
                this.umbilicalR66.unplugged(server, surface);
                connected = this.umbilicalStateR66() == UmbilicalRulesR66.CONNECTED;
            }
            if (connected)
            {
                this.chargeFromCableR66();
                // The activity average keeps running, so the countdown is right the moment the cable goes.
                this.umbilicalR66.drain(true);
                return;
            }
        }

        int oldPower = this.getPowerTicks();
        int cost = this.umbilicalR66.drain(true);
        if (oldPower > 0 && cost > 0)
        {
            int nextPower = Math.max(0, oldPower - cost);
            this.entityData.set(DATA_POWER_TICKS, nextPower);
            if (nextPower == 0)
            {
                this.entityData.set(DATA_AT_ON, false);
                this.entityData.set(DATA_SPRINTING, false);
                this.entityData.set(DATA_CANNON_CHARGE, 0);
                this.entityData.set(DATA_N2_ARM_TICKS, 0);
                this.chargingHeld = false;
                this.setDeltaMovement(Vec3.ZERO);
                if (this.getControllingPassenger() instanceof ServerPlayer pilot)
                {
                    pilot.displayClientMessage(Component.translatable(
                            "msg.projectseele.power_depleted"), true);
                }
                this.playSound(SoundEvents.REDSTONE_TORCH_BURNOUT, 2.5F, 0.55F);
            }
        }
    }

    /** On the cable: the battery charges (empty to full in the configured seconds) and the hull mends. */
    private void chargeFromCableR66()
    {
        int capacity = this.getPowerCapacityTicks();
        this.entityData.set(DATA_POWER_TICKS, Math.min(capacity, this.getPowerTicks()
                + UmbilicalRulesR66.rechargePerTick(capacity, EvaUmbilicalR66.rechargeSeconds())));
        if (this.tickCount % 20 == 0 && this.getHealth() < this.getMaxHealth())
        {
            double repair = SeeleConfig.COMMON_SPEC.isLoaded()
                    ? SeeleConfig.UMBILICAL_REPAIR_PER_SECOND.get() : 1.0D;
            if (repair > 0.0D)
            {
                this.heal((float) repair);
            }
        }
    }

    /**
     * Resolves the wet cage in the active facility coordinate frame. S19
     * worlds must never test a parked airframe against the retired GeoFront
     * origin, while legacy development worlds retain their original cage.
     */
    private boolean isInsideActiveAssignedHangar(ServerLevel level)
    {
        if(this.isExperimentalUnit())return false;
        int variant = this.getUnitVariant();
        if (FacilityV2EvaRuntime.ready(level, variant))
        {
            return FacilityV2EvaRuntime.isInsideAssignedCage(
                    level, this.position(), variant);
        }
        return EvaHangarBuilder.isInsideAssignedCage(
                level, this, variant);
    }

    private void tickPilotSynchronization()
    {
        if (!(this.getControllingPassenger() instanceof ServerPlayer pilot))
        {
            return;
        }
        if (this.getActivationTicks() <= 20 && !this.isLaunchSequenceActive()
                && !this.isPowerDepleted() && !this.isCrucified())
        {
            EvaPilotCapability.tickActiveDriving(pilot);
        }
        float synchronization = EvaPilotCapability.synchronization(pilot);
        if (Math.abs(this.getPilotSynchronization() - synchronization) > 0.001F)
        {
            this.entityData.set(DATA_PILOT_SYNCHRONIZATION, synchronization);
        }
    }

    private void tickBerserkState()
    {
        if (level() instanceof ServerLevel server && (tickCount == 1 || tickCount % 20 == 0)) updateStoryBase(server);
        if (!isFirstBattleActive() && getPilotEntity() instanceof ServerPlayer pilot) {
            long age = level().getGameTime() - entityData.get(BERSERK_TRANSITION);
            String line = null;
            if (isBerserk()) {
                if (age == 40) line = "restart";
                if (age == 100) line = "range";
                if (age == 180) line = "answer";
                if (age == 280) line = "orders";
            } else if (berserkRecoveryTicks > 0 && age == 60) line = "recover";
            if (line != null) pilot.displayClientMessage(Component.translatable("radio.projectseele.berserk." + line), false);
        }
        if(this.isBerserk()&&EvaShutdownR30.wreck(this))
        {
            this.finishBerserk();
            // Wreck recovery is owned by the complete bay repair cycle.
            this.berserkRecoveryTicks=0;
            entityData.set(RECOVERY_END, 0L);
            return;
        }
        if (this.berserkRecoveryTicks > 0 && !this.isBerserk())
        {
            this.berserkRecoveryTicks--;
        }
        if (!this.isBerserk())
        {
            if (this.canEnterBerserk())
            {
                this.beginBerserk();
            }
            return;
        }
        if (!(this.level() instanceof ServerLevel server)
                || this.getUnitVariant() != UNIT_01 || this.isCrucified()
                || this.isLaunchSequenceActive())
        {
            this.finishBerserk();
            return;
        }

        if(this.berserkTargetRestorePendingR53&&this.restoreBerserkTargetR53(server))return;

        // The configured interval must not shut the airframe down in the
        // middle of its protected encounter. Target loss/defeat and the
        // authored finale still own the real stop transition below.
        boolean fighting = this.getTarget() instanceof Angel && this.getTarget().isAlive();
        int remaining = Math.max(fighting || this.isFirstBattleActive() ? 1 : 0,
                this.getBerserkTicks() - 1);
        this.entityData.set(DATA_BERSERK_TICKS, Math.max(0, remaining));
        if(com.projectseele.physics.CombatBodyDynamics.active(this))
        {EvaBerserkMotionR34.clear(this);this.getNavigation().stop();if(remaining<=0)this.finishBerserk();return;}
        EvaBerserkMotionR34.tick(this);
        if (this.berserkAttackCooldown > 0)
        {
            this.berserkAttackCooldown--;
        }
        if (this.berserkPounceVisualCooldown > 0)
        {
            this.berserkPounceVisualCooldown--;
        }
        if (--this.berserkTargetSearchCooldown <= 0
                || !(this.getTarget() instanceof Angel) || !this.getTarget().isAlive())
        {
            this.setTarget(this.findNearestBerserkTarget(server));
            this.berserkTargetSearchCooldown = 20;
        }

        LivingEntity target = this.getTarget();
        if(target==null&&!EvaBerserkMotionR34.active(this)&&!this.isFirstBattleActive())
        {this.finishBerserk();return;}
        if (target != null && target.isAlive()&&!EvaBerserkMotionR34.active(this))
        {
            this.getLookControl().setLookAt(target, 30.0F, 30.0F);
            double distance = this.distanceTo(target);
            boolean aligned=true;
            if(EvaGameplayMotionR32.directed(this))
            {
                this.getNavigation().stop();var to=target.position().subtract(this.position()).multiply(1,0,1);
                float wanted=(float)Math.toDegrees(Math.atan2(-to.x,to.z)),yaw=Mth.approachDegrees(this.getYRot(),wanted,7F);
                this.setYRot(yaw);this.yBodyRot=this.yHeadRot=yaw;float error=Math.abs(Mth.wrapDegrees(wanted-yaw));aligned=error<18;
                if(distance>27&&!CombatFeelR31.restrained(this))
                {
                    boolean ground=this.onGround();double speed=error<35?2.6:.35;this.move(MoverType.SELF,CombatSpacingR32.clip(this,this.getForward().multiply(speed,0,speed)));
                    if(ground&&this.level().getBlockCollisions(this,this.getBoundingBox().deflate(.1).move(0,-.15,0)).iterator().hasNext())this.setOnGround(true);
                }
                this.setDeltaMovement(0,this.getDeltaMovement().y,0);
            }
            else this.getNavigation().moveTo(target, 1.45D);
            if (!EvaGameplayMotionR32.directed(this)&&distance > 14.0D && distance <= 36.0D
                    && this.berserkPounceVisualCooldown <= 0)
            {
                this.triggerAnim("strike", "berserk_pounce");
                this.berserkPounceVisualCooldown = 60;
            }
            if (distance <= (EvaGameplayMotionR32.directed(this)?31.0D:14.0D) && Math.abs(target.getY() - this.getY()) <= 16.0D
                    && this.berserkAttackCooldown <= 0&&aligned&&!CombatFeelR31.restrained(this))
            {
                boolean finishing=target instanceof SachielEntity sachiel&&!sachiel.hasUsedFirstBattle()&&sachiel.getHealth()<=sachiel.getMaxHealth()*.32F;
                if(finishing)
                {
                    if(!BerserkFinaleApproachR38.tick(this,(SachielEntity)target))this.berserkClaw(target,server);
                }
                else this.berserkClaw(target, server);
            }
        }
        else
        {
            this.getNavigation().stop();
        }

        // Eye colour is attached to the real eye surface. The old particles
        // used a guessed upright head position and drifted away during motion.
        if (remaining <= 0)
        {
            this.finishBerserk();
        }
    }

    private boolean canEnterBerserk()
    {
        return canArmBerserkR37()&&getHealth()>0&&getHealth()<=50;
    }
    private boolean canArmBerserkR37()
    {
        return getUnitVariant()==UNIT_01&&!isExperimentalUnit()&&!isBerserk()&&berserkRecoveryTicks==0
                &&!EvaDorsalMechanism.dormantAfterBerserk(this)
                &&!isCrucified()&&!isLaunchSequenceActive()&&!isNervLogisticsLocked()&&!isFirstBattleActive()
                &&!EvaAirTransportR31.active(this)&&!EvaShutdownR30.wreck(this)&&!EvaBayRepairR33.active(this)&&getPilotEntity()!=null;
    }

    private void beginBerserk()
    {
        int duration = SeeleConfig.COMMON_SPEC.isLoaded()
                ? SeeleConfig.EVA_BERSERK_DURATION_TICKS.get() : 900;
        ServerPlayer pilot = this.getPilotEntity() instanceof ServerPlayer player
                ? player : null;
        entityData.set(BERSERK_ENTRY_RATIO, getSynchronizationRatio(0));
        entityData.set(BERSERK_TRANSITION, level().getGameTime());
        this.interruptCombatR31();EvaShutdownR30.clear(this);CombatFeelR31.clear(this);
        this.setHealth(50);this.umbilicalR66.release(this.umbilicalStateR66()==UmbilicalRulesR66.CONNECTED?UmbilicalRulesR66.CUT:this.umbilicalStateR66());this.entityData.set(DATA_POWER_TICKS,0);
        this.entityData.set(DATA_BERSERK, true);
        this.entityData.set(DATA_BERSERK_TICKS, duration);
        this.entityData.set(DATA_AT_ON, false);
        this.entityData.set(DATA_WEAPON, WEAPON_FISTS);
        this.entityData.set(DATA_CROUCHING, false);
        this.entityData.set(DATA_PRONE, false);
        this.entityData.set(DATA_SPRINTING, false);
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        this.chargingHeld = false;
        this.updatePoseDimensions();
        this.setNoGravity(false);
        this.berserkAttackCooldown = 0;
        this.berserkTargetSearchCooldown = 0;
        this.berserkPounceVisualCooldown = 0;
        this.berserkPatternR37=0;
        BerserkFinaleApproachR38.clear(this);
        EvaBerserkMotionR34.clear(this);
        EvaBerserkMotionR34.begin(this,0,null);
        if (pilot != null)
        {
            pilot.displayClientMessage(Component.translatable("radio.projectseele.berserk.cut"), false);
        }
        ProjectSeele.LOGGER.warn(
                "EVA Unit-01 berserk: eva={} synchronization={} durationTicks={}",
                this.getStringUUID(), this.getPilotSynchronization(), duration);
    }

    private boolean originalBerserkEncounterR53(com.projectseele.world.TvCampaignSavedData campaign)
    {
        var sortie=campaign.sorties.get(this.getUnitVariant());
        return sortie!=null&&this.getUUID().equals(sortie.eva)&&campaign.angel!=null
                &&!campaign.active.isEmpty()&&!campaign.targetDeathConfirmedR45
                &&!java.util.Set.of("idle","cancel","failure","combat_victory").contains(campaign.phase);
    }

    /** Wait for the saved opponent, not a replacement, during entity restoration. */
    private boolean restoreBerserkTargetR53(ServerLevel server)
    {
        var campaign=com.projectseele.world.TvCampaignSavedData.get(server);
        boolean encounter=this.originalBerserkEncounterR53(campaign);
        // Older saves retained the sortie's original opponent but no mob target.
        if(this.berserkRestoreTargetR53==null&&encounter)
        {
            this.berserkRestoreTargetR53=campaign.angel;
            this.berserkRestoreTargetBlockR53=campaign.lastPosition;
            this.berserkRestoreGenerationR53=campaign.generationR43;
        }
        boolean sameEncounter=encounter&&campaign.angel.equals(this.berserkRestoreTargetR53)
                &&campaign.generationR43==this.berserkRestoreGenerationR53;
        if(this.berserkRestoreTargetR53!=null&&(this.berserkRestoreGenerationR53<0||sameEncounter))
        {
            var target=server.getEntity(this.berserkRestoreTargetR53);
            if(target instanceof LivingEntity living&&living instanceof Angel&&living.isAlive())
            {
                this.setTarget(living);this.berserkTargetSearchCooldown=20;
            }
            else if(target==null&&(sameEncounter||this.berserkRestoreTargetBlockR53!=null
                    &&!server.isPositionEntityTicking(this.berserkRestoreTargetBlockR53)))
            {
                // The campaign retains its original target chunks. A missing
                // entity while that encounter is active is not a death receipt.
                // Death/cancellation/generation change releases this wait.
                this.getNavigation().stop();
                return true;
            }
        }
        this.berserkTargetRestorePendingR53=false;
        this.berserkRestoreTargetR53=null;this.berserkRestoreTargetBlockR53=null;this.berserkRestoreGenerationR53=-1;
        return false;
    }

    @Nullable
    private LivingEntity findNearestBerserkTarget(ServerLevel server)
    {
        int range = SeeleConfig.COMMON_SPEC.isLoaded()
                ? SeeleConfig.EVA_BERSERK_TARGET_RANGE.get() : 128;
        LivingEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : server.getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(range),
                entity -> entity instanceof Angel && entity.isAlive()))
        {
            double distance = this.distanceToSqr(candidate);
            if (distance < nearestDistance)
            {
                nearest = candidate;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private void berserkClaw(LivingEntity target, ServerLevel server)
    {
        if(EvaGameplayMotionR32.directed(this))
        {
            boolean low=EvaGameplayMotionR32.lowContactTargetR49(target,32);
            int kind=low?6:new int[]{2,3,4,3,5,2}[this.berserkPatternR37++%6];
            EvaBerserkMotionR34.begin(this,kind,target);this.berserkAttackCooldown=EvaBerserkMotionR34.duration(this)+2;return;
        }
        this.cancelOrdinaryGroupCAttack();
        this.cancelSideKick();
        this.leftSwing = !this.leftSwing;
        this.entityData.set(DATA_MELEE_LEFT, this.leftSwing);
        this.entityData.set(DATA_MELEE_SEQUENCE,
                (this.entityData.get(DATA_MELEE_SEQUENCE) + 1) & Integer.MAX_VALUE);
        this.triggerAnim("strike", this.leftSwing
                ? "berserk_claw_l" : "berserk_claw_r");
        this.swing(this.leftSwing ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, true);
        float multiplier = SeeleConfig.COMMON_SPEC.isLoaded()
                ? SeeleConfig.EVA_BERSERK_DAMAGE_MULTIPLIER.get().floatValue() : 2.5F;
        float damage = MELEE_FIST_DAMAGE * multiplier;
        if (target.hurt(this.damageSources().mobAttack(this), damage))
        {
            Vec3 away = target.position().subtract(this.position())
                    .multiply(1.0D, 0.0D, 1.0D).normalize();
            target.push(away.x * 1.7D, 0.55D, away.z * 1.7D);
            server.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.55D,
                    target.getZ(), 4, 1.8D, 1.8D, 1.8D, 0.0D);
        }
        this.berserkAttackCooldown = 10;
        EvaMovementSounds.swing(this,3);
    }


    private void finishBerserk()
    {
        if (!this.isBerserk())
        {
            return;
        }
        this.berserkTargetRestorePendingR53=false;
        this.berserkRestoreTargetR53=null;this.berserkRestoreTargetBlockR53=null;this.berserkRestoreGenerationR53=-1;
        var stoppedPose=EvaBodyPose.sample(this,0);
        this.entityData.set(DATA_BERSERK, false);
        this.entityData.set(DATA_BERSERK_TICKS, 0);
        EvaBerserkMotionR34.clear(this);
        EvaDorsalMechanism.afterBerserk(this);
        this.berserkRecoveryTicks = SeeleConfig.COMMON_SPEC.isLoaded()
                ? SeeleConfig.EVA_BERSERK_RECOVERY_TICKS.get() : 6000;
        entityData.set(BERSERK_TRANSITION, level().getGameTime());
        entityData.set(RECOVERY_END, level().getGameTime() + berserkRecoveryTicks);
        if (!isFirstBattleActive() && getPilotEntity() instanceof ServerPlayer pilot)
            pilot.displayClientMessage(Component.translatable("radio.projectseele.berserk.stopped"), false);
        this.getNavigation().stop();
        this.setTarget(null);
        this.setDeltaMovement(Vec3.ZERO);
        this.entityData.set(DATA_WEAPON, WEAPON_FISTS);
        EvaShutdownR30.restAfterFirstBattle(this,stoppedPose);
        this.playSound(SoundEvents.REDSTONE_TORCH_BURNOUT, 3.0F, 0.42F);
        ProjectSeele.LOGGER.warn(
                "EVA Unit-01 berserk ended: eva={} recoveryTicks={}",
                this.getStringUUID(), this.berserkRecoveryTicks);
    }

    /** Equipment handoff locks driving input while its ordinary feet remain supported. */
    public boolean ordinaryStandingSupportLockedR52(){return this.isPilotControlLocked(false);}
    protected boolean isPilotControlLocked()
    {return this.isPilotControlLocked(true);}
    private boolean isPilotControlLocked(boolean includeWeaponHandling)
    {
        if(EvaSwordActionsR45.active(this)||EvaFieldActionsR45.active(this))return true;
        if(includeWeaponHandling&&EvaWeaponHandlingR45.active(this))return true;
        if(com.projectseele.physics.CombatBodyDynamics.active(this))return true;
        if(EvaShutdownR30.disabled(this)||EvaBayRepairR33.active(this))return true;
        return EvaDorsalMechanism.bow(this) > .001F || EvaDorsalMechanism.open(this) > .001F || this.isFirstBattleActive() || this.isNervLogisticsLocked() || this.getActivationTicks() > 20
                || this.isLaunchSequenceActive()
                || this.isPowerDepleted() || this.isBerserk()
                || this.berserkRecoveryTicks > 0;
    }

    private boolean hasStandingRoom()
    {
        return this.hasPoseRoom(NORMAL_HEIGHT);
    }

    /** What fills the standing box (blocks, collidable entities), for the transport wait log. */
    public String standingBlockerR66()
    {
        double halfWidth=bodyCollisionWidthR30()*0.5D;
        AABB box=new AABB(this.getX()-halfWidth,this.getY(),this.getZ()-halfWidth,this.getX()+halfWidth,this.getY()+NORMAL_HEIGHT,this.getZ()+halfWidth);
        var found=new StringBuilder();int blocks=0;
        for(var shape:this.level().getBlockCollisions(this,box))
            if(!shape.isEmpty()&&blocks++<4){var b=shape.bounds();found.append(" block ").append(net.minecraft.util.Mth.floor(b.minX)).append(',').append(net.minecraft.util.Mth.floor(b.minY)).append(',').append(net.minecraft.util.Mth.floor(b.minZ));}
        for(var e:this.level().getEntities(this,box,e->e.canBeCollidedWith()&&this.canCollideWith(e)))
            found.append(" entity ").append(net.minecraft.world.entity.EntityType.getKey(e.getType())).append(' ').append(e.getUUID());
        return "box "+box+" blocks="+blocks+found;
    }

    private boolean hasPoseRoom(double height)
    {
        double halfWidth = bodyCollisionWidthR30() * 0.5D;
        AABB standing = new AABB(this.getX() - halfWidth, this.getY(), this.getZ() - halfWidth,
                this.getX() + halfWidth, this.getY() + height, this.getZ() + halfWidth);
        return this.level().noCollision(this, standing);
    }

    private void fireCannon(ServerLevel level, LivingEntity pilot)
    {
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(this,"cannon");
        this.triggerAnim("strike", this.isPilotProne()
                ? "prone_cannon_fire" : "cannon_fire");
        // Sample the authoritative pilot rotation at the release packet, not
        // the previous entity-data frame. This removes the last one-tick yaw
        // or pitch discrepancy between the optical reticle and impact point.
        Vec3 dir = this.pilotAimDirection(pilot);
        var fixed=this.fixedCannonBodyR52();if(fixed!=null&&fixed.boreR52()!=null)dir=fixed.boreR52();
        // Match the reviewed hand/receiver pivots of the authored standing and
        // prone cannon stances. A fixed standing-height muzzle would otherwise
        // fire more than sixteen blocks above the visible prone weapon.
        Vec3 muzzle = this.cannonMuzzlePosition(dir);
        Vec3 from = muzzle;
        double range = this.effectiveCannonRangeR45();
        Vec3 farEnd = from.add(dir.scale(range));
        var terrain = com.projectseele.world.TvYashimaFirelineR53.clip(level,
                new ClipContext(from, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        BlockHitResult blockHit = terrain.hit();
        Vec3 end = blockHit.getLocation();

        EntityHitResult entityHit = com.projectseele.physics.CombatDamageTargetsR44.ray(level,from,end,.3,this,pilot);
        boolean coreExposed=false,atField=false,coreShot=false,damageAccepted=false;
        float healthBefore=0,healthAfter=0;

        if (entityHit != null)
        {
            end = entityHit.getLocation();
            if (entityHit.getEntity() instanceof RamielEntity ramiel)
            {
                coreExposed=ramiel.isExposed();atField=ramiel.hasAtField();
                coreShot=ramiel.isCoreShot(from,dir);healthBefore=ramiel.getHealth();
                // No ordinary-damage fallback for a sealed core or a shell
                // hit, even when melee has already exhausted its A.T. Field.
                if (coreShot)
                    damageAccepted=ramiel.hurt((pilot instanceof ServerPlayer player?this.damageSources().playerAttack(player):this.damageSources().mobAttack(pilot)),
                            SeeleConfig.CANNON_CORE_DAMAGE.get().floatValue());
                healthAfter=ramiel.getHealth();
            }
            else
            {
                com.projectseele.physics.CombatDamageTargetsR44.hurt(entityHit.getEntity(),(pilot instanceof ServerPlayer player?this.damageSources().playerAttack(player):this.damageSources().mobAttack(pilot)),
                        SeeleConfig.CANNON_MOB_DAMAGE.get().floatValue(),end,dir,com.projectseele.physics.CombatDamageTargetsR44.Weapon.PROJECTILE,muzzle);
            }
        }

        boolean confirmedImpact=terrain.complete()||entityHit!=null||blockHit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK;
        com.projectseele.world.TvYashimaCombatCommsR54.onCannonShot(this,
                entityHit==null?null:entityHit.getEntity(),coreExposed,atField,coreShot,damageAccepted,healthBefore,healthAfter,
                confirmedImpact);

        // The shot itself detonates: damage is immediate, while the mountain-
        // scale crater is carved across later server ticks so one frame never
        // attempts millions of block updates.
        if(confirmedImpact)StrategicExplosionDirector.startCannon(level, end, this);
        final Vec3 impact = end;

        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new ClientboundCannonBeamPacket(muzzle.x, muzzle.y, muzzle.z, end.x, end.y, end.z));
        if(confirmedImpact)
        {
        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new ClientboundNukeFxPacket(impact.x, impact.y, impact.z, 3.6F, false));
        level.sendParticles(ParticleTypes.END_ROD, impact.x, impact.y, impact.z, 54, 1.4D, 1.4D, 1.4D, 0.24D);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                impact.x, impact.y + 1.5D, impact.z, 6, 3.5D, 1.8D, 3.5D, 0.0D);
        for (int i = 2; i <= 24; i += 3)
        {
            level.sendParticles(ParticleTypes.LARGE_SMOKE,
                    impact.x, impact.y + i, impact.z, 8, 1.7D, 1.0D, 1.7D, 0.015D);
        }
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                impact.x, impact.y + 25.0D, impact.z, 70, 9.5D, 2.5D, 9.5D, 0.02D);
        }
        com.projectseele.world.PositronAudioR45.fire(level, this, pilot instanceof ServerPlayer player?player:null, muzzle);
    }

    @Override public double effectiveCannonRangeR45()
    {return this.hasFixedCannonR52()?this.entityData.get(DATA_FIXED_CANNON_RANGE_R52):SeeleConfig.CANNON_RANGE.get();}
    private long lastFriendlyCannonTraceR50=Long.MIN_VALUE;
    private void friendlyCannonTraceR50(String kind,EvaUnit01Entity blocker,Vec3 contact,Vec3 from,Vec3 to)
    {
        long now=this.level().getGameTime();
        if(lastFriendlyCannonTraceR50!=Long.MIN_VALUE&&now-lastFriendlyCannonTraceR50<40)return;
        lastFriendlyCannonTraceR50=now;
        ProjectSeele.LOGGER.info("NERV cannon physical obstruction: shooter={} kind={} blocker={} blockerRoot={} blockerYaw={} contact={} muzzle={} end={}",
                this.getUUID(),kind,blocker.getUUID(),blocker.position(),blocker.getYRot(),contact,from,to);
    }
    /** The same measured muzzle and terrain/body endpoint admit a real friendly plate. */
    public boolean missionCannonRayClearR50(LivingEntity pilot)
    {
        if(!(this.level() instanceof ServerLevel level)||pilot==null||this.getPilotEntity()!=pilot)return false;
        if(!this.getPersistentData().getBoolean("TvMissionCannonAppliedR45")&&!com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this))return true;
        Vec3 direction=this.pilotAimDirection(pilot);var fixed=this.fixedCannonBodyR52();if(fixed!=null&&fixed.boreR52()!=null)direction=fixed.boreR52();
        Vec3 from=this.cannonMuzzlePosition(direction);
        Vec3 to=com.projectseele.world.TvYashimaFirelineR53.clip(level,new ClipContext(from,from.add(direction.scale(this.effectiveCannonRangeR45())),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this)).hit().getLocation();
        var body=com.projectseele.physics.CombatDamageTargetsR44.ray(level,from,to,.3,this,pilot);
        if(body!=null&&com.projectseele.physics.CombatDamageTargetsR44.parent(body.getEntity()) instanceof EvaUnit01Entity friendly)
        {
            var mission=com.projectseele.world.TvCampaignSavedData.get(level);
            if(mission.sorties.values().stream().anyMatch(sortie->friendly.getUUID().equals(sortie.eva)))
            {friendlyCannonTraceR50("body",friendly,body.getLocation(),from,to);return false;}
        }
        if(body!=null)to=body.getLocation();
        var shield=com.projectseele.world.ShieldCoverR48.nearest(level,from,to,this);
        if(shield.isPresent())
        {var contact=shield.get();friendlyCannonTraceR50("shield",contact.holder(),contact.point(),from,to);return false;}
        return true;
    }

    /** NPCs use the real barrel ray, real charge and real pilot damage source. */
    @Override public boolean missionCannonInputR45(TrainingPilotEntity pilot,Vec3 actualAim,boolean hold,boolean release)
    {
        if(this.level().isClientSide||pilot==null||this.getPilotEntity()!=pilot)return false;
        if(!hold&&!release)
        {this.chargingHeld=false;this.entityData.set(DATA_CANNON_CHARGE,0);return true;}
        if(!this.autonomousPilotR30(pilot)||!com.projectseele.world.TvMissionEquipmentR45.cannonAuthorized(this)
                ||!com.projectseele.world.TvMissionEquipmentR45.operational(this)
                ||actualAim==null||!Double.isFinite(actualAim.x)||!Double.isFinite(actualAim.y)||!Double.isFinite(actualAim.z))
        {this.chargingHeld=false;this.entityData.set(DATA_CANNON_CHARGE,0);return false;}
        if(!this.autonomousWeaponR30(pilot,WEAPON_CANNON))return false;
        if(!this.fixedCannonProneR52(pilot,true)||!com.projectseele.world.TvYashimaStationR52.aim(this,actualAim)
                ||!com.projectseele.world.TvYashimaStationR52.fireBlocker(this).isEmpty())
        {
            // Let the already selected cannon posture settle. Switching to
            // fists here restarts the weapon transition on the next NPC input
            // and can prevent the real grip contacts from ever becoming ready.
            this.chargingHeld=false;this.entityData.set(DATA_CANNON_CHARGE,0);return false;
        }
        Vec3 direction=actualAim.subtract(this.cannonMuzzlePosition(this.getForward())).normalize();
        // Solve against the measured muzzle, not the old head-height approximation.
        for(int iteration=0;iteration<6;iteration++)direction=actualAim.subtract(this.cannonMuzzlePosition(direction)).normalize();
        float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        float pitch=(float)-Math.toDegrees(Math.atan2(direction.y,Math.max(.001,direction.horizontalDistance())));
        pilot.setYRot(yaw);pilot.setXRot(pitch);
        Vec3 actualDirection=this.pilotAimDirection(pilot);var fixed=this.fixedCannonBodyR52();if(fixed!=null&&fixed.boreR52()!=null)actualDirection=fixed.boreR52();
        Vec3 muzzle=this.cannonMuzzlePosition(actualDirection);
        if(release)
        {
            if(!(this.level() instanceof ServerLevel level))return false;
            var mission=com.projectseele.world.TvCampaignSavedData.get(level);
            if(mission.angel==null||!(level.getEntity(mission.angel) instanceof RamielEntity ramiel)||!ramiel.isCoreShot(muzzle,actualDirection))return false;
            this.releaseCannon((LivingEntity)pilot);
        }
        else this.setChargingHeld(hold);
        return true;
    }

    /** Exact optical/fire ray shared by cannon and pallet SMG. */
    private Vec3 pilotAimDirection(LivingEntity pilot)
    {
        float pitch = this.clampPilotWeaponPitch(pilot.getXRot(),1);
        this.entityData.set(DATA_CANNON_AIM_PITCH, pitch);
        return Vec3.directionFromRotation(pitch, this.clampPilotWeaponYaw(pilot.getYRot(),1)).normalize();
    }

    // ----- per-tick combat state -----

    @Override protected void playStepSound(BlockPos position,net.minecraft.world.level.block.state.BlockState state)
    {
        // Human-sized vanilla step intervals do not match this rig's stride.
        // EvaMovementSounds emits the measured left/right contact events.
    }

    @Override
    public void aiStep()
    {
        if (EvaDogmaClimbR66.active(this))
        {
            if (this.level().isClientSide) EvaDogmaClimbR66.face(this); else EvaDogmaClimbR66.step(this);
        }
        else if (EvaLanceDrawR66.active(this))
        {
            if (this.level().isClientSide) EvaLanceDrawR66.face(this); else EvaLanceDrawR66.step(this);
        }
        else if (this.level().isClientSide) this.lanceDrawFromR66=null;
        if (!this.level().isClientSide && this.tickCount % 20 == 0 && this.tickCount >= this.dogmaGripHintR66
                && EvaDogmaClimbR66.hint(this)) this.dogmaGripHintR66=this.tickCount+400;
        if(!this.level().isClientSide)this.expireLegacyRecoveryR51();
        this.refreshTvPersonnelClockHoldR44();
        EvaBayRepairR33.tick(this);
        EvaShutdownR30.tick(this);
        EvaFieldActionsR45.tick(this);
        EvaSwordActionsR45.tick(this);
        EvaWeaponHandlingR45.tick(this);
        EvaGameplayMotionR32.tick(this);
        EvaSprintR50.tick(this);
        EvaMotionModelR64.tick(this);
        EvaCombatModelR64.tick(this);
        EvaMotionModelR64.serverKeys(this,(float)gaitKeyR64(SeeleConfig.EVA_WALK_SPEED_SCALE),(float)gaitKeyR64(SeeleConfig.EVA_RUN_SPEED_SCALE));
        this.slopeAheadR64=EvaMotionModelR64.walks(this)?Mth.lerp(.25F,this.slopeAheadR64,this.slopeProbeR64()):0;
        if(SLOPE_DIAG_R64&&this.tickCount%10==0&&this.isVehicle())
            ProjectSeele.LOGGER.info("R64SLOPE {} tick {}: slope ahead {} scale {} walks {} on ground {} speed {}",
                    this.level().isClientSide?"client":"server",this.tickCount,this.slopeAheadR64,
                    EvaMotionModelR64.slopeScale(this,this.isPilotSprinting(),this.slopeAheadR64),EvaMotionModelR64.walks(this),
                    this.onGround(),this.getSpeed());
        if(!this.level().isClientSide&&this.getPilotEntity() instanceof ServerPlayer player
                &&(player.zza<-.15F||Math.abs(player.xxa)>.15F)
                &&this.entityData.get(DATA_LIVE_ACTION_PHASE)>=.72F
                &&(this.getOrdinaryAttackStage()>=0||this.isHeavyMotionActive())
                &&!CombatFeelR31.hitPaused(this)&&!this.isPilotControlLocked()&&!this.combatR64().busy())
        {
            // Preserve wind-up/contact. A deliberate retreat can leave the recovery
            // rather than committing the player to another buffered stationary combo.
            EvaGameplayMotionR32.releaseToMovement(this);
            this.cancelLiveActionsForStanceChange();
            this.cancelHeavyMotion();
        }
        EvaCombatIntentR32.tick(this);
        EvaCombatR31.tick(this);
        this.oldCarrierRiseR26=this.entityData.get(DATA_CARRIER_RISE_R26);
        FIRST_BATTLE.clientPhysics(this);
        if(this.isFirstBattleActive())
        {
            EvaCombatSupportR33.release(this);
            // Directed motion skips the ordinary power tick, but observers
            // still need the real circuit state after a same-tick restart.
            this.syncPowerVisualsR53();
            FirstBattleClip.applyKinematics(this);this.syncPassengerAssembly();return;
        }
        if(!EvaShutdownR30.retainsPoseR45(this))this.updateRiflePoseSignals();
        // Contact ownership and the position/phase pair must see the phase
        // belonging to this position, not the previous tick's gait.
        EvaCombatSupportR33.tick(this);
        boolean preserveUnpilotedFacing = this.getPilotEntity() == null
                && !this.isBerserk()
                && !this.isNervLogisticsLocked()
                && !this.isLaunchSequenceActive()
                && !this.hasActiveCarrierMotion();
        float preservedYaw = this.getYRot();
        float preservedPitch = this.getXRot();
        if (this.level().isClientSide)
        {
            // In place of vanilla's step a third of the way to the newest packet (super.aiStep with lerpSteps > 0).
            if (this.packetPlaybackR66.active() && this.packetPlaybackR66())
            {
                this.packetPlaybackR66.step(this.packetPointR66);
                this.setPos(this.packetPointR66[0], this.packetPointR66[1], this.packetPointR66[2]);
                this.setYRot((float) this.packetPointR66[3]);
                this.setXRot((float) this.lerpXRot);
                this.lerpSteps = 0;
            }
            else this.packetPlaybackR66.reset();
        }
        super.aiStep();
        if (this.level().isClientSide) this.stepRootR64();
        EvaTerrainSupport.tick(this);
        if (this.isNervLogisticsLocked())
        {
            // Vanilla body/head control also runs for nested entry-plug
            // passengers. Keep the mechanical frame authoritative on both
            // sides; mouse look belongs to the pilot camera, not the rack.
            float railYaw = this.entityData.get(DATA_NERV_LOGISTICS_YAW);
            this.setRot(railYaw, 0.0F);
            this.yRotO = this.yBodyRot = this.yBodyRotO = railYaw;
            this.yHeadRot = this.yHeadRotO = railYaw;
            this.xRotO = 0.0F;
        }
        if (preserveUnpilotedFacing)
        {
            // BodyRotationControl runs inside super.aiStep(). Restore the
            // chassis frame after vanilla collision/head tracking, including
            // interpolation history, so touching a parked or lab EVA cannot
            // rotate it for one render frame before the server correction.
            this.setRot(preservedYaw, preservedPitch);
            this.yRotO = preservedYaw;
            this.yBodyRot = preservedYaw;
            this.yBodyRotO = preservedYaw;
            this.yHeadRot = preservedYaw;
            this.yHeadRotO = preservedYaw;
        }
        if (this.level().isClientSide)
        {
            this.updateClientAnimationSignals();
            this.syncClientCarrierFrameR35();
            return;
        }
        this.refreshTvMissionEquipmentR45();
        // The pilot is sealed inside the entry plug within the airframe; keep
        // the body hidden so it is never seen perched on the giant frame.
        if (this.getControllingPassenger() instanceof ServerPlayer sealedPilot)
        {
            sealedPilot.setInvisible(true);
        }
        boolean heldR64=CombatFeelR31.hitPaused(this);
        if(!heldR64)
        {
        // R64 (M4): the frames core begins and ends its rows before the old clocks run, and tests their contacts
        // after the body has been moved to this tick's place in the clip (below).
        {
            LivingEntity pilotR64=this.getPilotEntity();
            if(!(pilotR64 instanceof ServerPlayer)&&!(pilotR64 instanceof TrainingPilotEntity))pilotR64=null;
            this.combatR64().before(pilotR64);
        }
        if (this.ordinaryAttackComboGraceTicks > 0)
        {
            this.ordinaryAttackComboGraceTicks--;
        }
        if (this.ordinaryAfterKickBufferTicks > 0)
        {
            this.ordinaryAfterKickBufferTicks--;
        }
        if (this.kickAfterOrdinaryBufferTicks > 0)
        {
            this.kickAfterOrdinaryBufferTicks--;
        }
        if (this.ordinaryAttackVisualTicks > 0)
        {
            this.applyLiveCombatRootMotion(true);
        }
        else if (this.kickVisualTicks > 0)
        {
            this.applyLiveCombatRootMotion(false);
        }
        else if (this.knifeVisualTicks > 0
                && this.getWeapon() == WEAPON_KNIFE)
        {
            this.applyKnifeRootMotion();
        }
        LivingEntity combatPilot=this.getPilotEntity();
        if(!(combatPilot instanceof ServerPlayer)&&!(combatPilot instanceof TrainingPilotEntity))combatPilot=null;
        if(EvaGameplayMotionR32.ready(this)&&this.getOrdinaryAttackStage()>=0)
        {
            this.pendingOrdinaryContactTicks=0;
            float phase=this.entityData.get(DATA_LIVE_ACTION_PHASE);
            if(!gameplayOrdinaryContactR32&&EvaGameplayMotionR32.inContactWindowR45(this,EvaGameplayMotionR32.ordinary(this.getOrdinaryAttackStage()),phase)&&combatPilot!=null&&!this.isPilotControlLocked())
                gameplayOrdinaryContactR32=this.gameplayContactR32(combatPilot,EvaGameplayMotionR32.ordinary(this.getOrdinaryAttackStage()),false);
        }
        else if (this.pendingOrdinaryContactTicks > 0)
        {
            this.pendingOrdinaryContactTicks--;
            if (this.pendingOrdinaryContactTicks == 0)
            {
                int contactStage = this.pendingOrdinaryContactStage;
                this.pendingOrdinaryContactStage = -1;
                if (combatPilot != null
                        && !this.isPilotControlLocked())
                {
                    this.resolveOrdinaryGroupCContact(combatPilot, contactStage);
                }
            }
        }
        if(this.kickVisualTicks>0&&!this.kickContactR60&&combatPilot!=null&&!this.isPilotControlLocked())
        {
            float phase=this.entityData.get(DATA_LIVE_ACTION_PHASE);
            float contact=EvaGameplayMotionR32.kickReady(this)?EvaGameplayMotionR32.contactPhase(this,"kick"):KICK_CONTACT_FRAME/(float)KICK_FRAME_INTERVALS;
            if(phase>=contact-KICK_WINDOW_LEAD_R60&&phase<=contact+KICK_WINDOW_TAIL_R60)this.kickContactR60=this.sideKickContactR60(combatPilot);
        }
        if (this.pendingKickContactTicks > 0)
        {
            this.pendingKickContactTicks--;
            if (this.pendingKickContactTicks == 0
                    && !this.kickContactR60
                    && combatPilot != null
                    && !this.isPilotControlLocked())
            {
                this.resolveSideKickContact(combatPilot);
            }
        }
        boolean ordinaryEnded = false;
        boolean heavyEnded = false;
        if (this.isPilotControlLocked() || !(combatPilot != null))
            this.cancelHeavyMotion();
        if (this.heavyTicks > 0)
        {
            if (this.getWeapon() != WEAPON_FISTS || ((this.isPilotProne() || this.isPilotCrouching()) && !EvaGameplayMotionR32.lowAttackReadyR44(this)) || this.isPilotControlLocked())
                this.cancelHeavyMotion();
            else
            {
                float phase = this.combatR64().phase(++this.heavyElapsed,Mth.clamp(this.heavyElapsed / (float)this.heavyDuration, 0, 1));
                float swingPhase=EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.swingSoundPhaseR45(this,"heavy"):.40F;
                if(!this.combatR64().busy()&&EvaGameplayMotionR32.directed(this)&&heavyElapsed>=heavyDuration*swingPhase&&heavyElapsed-1<heavyDuration*swingPhase)EvaMovementSounds.swing(this,2.8F);
                this.entityData.set(DATA_LIVE_ACTION_PHASE, phase);
                this.applyAuthoredRootDelta(EvaGameplayMotionR32.ready(this)?EvaGameplayMotionR32.root(this,"heavy",phase):EvaLiveCombatMotion.heavy(phase),this.heavyElapsed==1);
                if(EvaGameplayMotionR32.ready(this))
                {
                    if(!this.heavyContact&&EvaGameplayMotionR32.inContactWindowR45(this,"heavy",phase)&&combatPilot!=null)this.heavyContact=this.gameplayContactR32(combatPilot,"heavy",true);
                }
                else if (!this.heavyContact && phase >= .45F && combatPilot != null)
                {
                    this.heavyContact = true;
                    if (this.getTags().contains("seele_motion_lab")) ProjectSeele.LOGGER.info("EVA heavy contact tick={} phase={}", this.tickCount, phase);
                    this.resolveHeavyContact(combatPilot);
                }
                heavyEnded = --this.heavyTicks == 0;
                if (heavyEnded)
                {
                    if(EvaGameplayMotionR32.naturalRecovery(this))EvaGameplayMotionR32.releaseToMovement(this);
                    this.entityData.set(DATA_HEAVY_ACTIVE, false);
                }
            }
        }
        if (this.pendingKnifeContactTicks > 0 && --this.pendingKnifeContactTicks == 0
                && this.getWeapon() == WEAPON_KNIFE && this.knifeVisualTicks > 0
                && ((!this.isPilotCrouching() && !this.isPilotProne()) || EvaGameplayMotionR32.lowAttackReadyR44(this))
                && !this.isPilotControlLocked()
                && combatPilot != null)
        {
            this.resolveKnifeContact(combatPilot);
        }
        this.combatR64().contact(combatPilot);
        if (this.ordinaryAttackVisualTicks > 0)
        {
            // Buffered follow-ups leave from the braking pose. Waiting for the
            // full neutral release made every attack restart the whole body.
            if(EvaGameplayMotionR32.phrases(this)&&this.entityData.get(DATA_LIVE_ACTION_PHASE)>=EvaGameplayMotionR32.releasePhase(this)
                    &&this.meleeInputBufferTicks>0&&this.legacyRecoveryValidR51(LegacyRecoveryQueueR51.MELEE,combatPilot)
                    &&!this.queuedHeavy&&this.kickAfterOrdinaryBufferTicks==0
                    &&combatPilot!=null&&!this.isPilotControlLocked())
            {
                this.meleeInputBufferTicks=0;
                this.beginOrdinaryGroupCAttack();
            }
            this.ordinaryAttackVisualTicks--;
            if (this.ordinaryAttackVisualTicks == 0)
            {
                if(EvaGameplayMotionR32.naturalRecovery(this))EvaGameplayMotionR32.releaseToMovement(this);
                this.entityData.set(DATA_ORDINARY_ATTACK_STAGE, -1);
                ordinaryEnded = true;
            }
        }
        boolean kickEnded = false;
        if (this.kickVisualTicks > 0)
        {
            this.kickVisualTicks--;
            kickEnded = this.kickVisualTicks == 0;
            if (kickEnded)
            {
                if(EvaGameplayMotionR32.kickReady(this))EvaGameplayMotionR32.releaseToMovement(this);
                this.entityData.set(DATA_KICK_ACTIVE, false);
            }
        }
        if (this.knifeVisualTicks > 0)
        {
            this.knifeVisualTicks--;
            if (this.knifeVisualTicks == 0)
            {
                if(EvaGameplayMotionR32.knifeReady(this))EvaGameplayMotionR32.releaseToMovement(this);
                this.entityData.set(DATA_KNIFE_TYPE, -1);
            }
        }
        this.tickLanceStrikesR66();
        if (this.meleeCooldown > 0)
        {
            this.meleeCooldown--;
        }
        if (this.meleeInputBufferTicks > 0)
        {
            this.meleeInputBufferTicks--;
        }
        if (this.smashCooldown > 0)
        {
            this.smashCooldown--;
        }
        if (this.stompCooldown > 0)
        {
            this.stompCooldown--;
        }
        if (combatPilot != null
                && !this.isPilotControlLocked() && this.isMeleeWeapon())
        {
            // Natural source completion changes active/stage flags, not its
            // sequence. Validate before the new action increments that stamp.
            this.expireLegacyRecoveryR51();
            if(this.queuedHeavy&&!this.queuedHeavyValidR51(combatPilot))this.queuedHeavy=false;
            if (this.queuedHeavy && this.smashCooldown==0 && this.ordinaryAttackVisualTicks == 0 && this.kickVisualTicks == 0 && !this.isHeavyMotionActive())
            {
                this.queuedHeavy = false;
                this.smashAttack(combatPilot);
            }
            else if (this.queuedKickAfterHeavy && this.heavyTicks==0 && this.ordinaryAttackVisualTicks==0
                    &&this.kickVisualTicks==0&&this.knifeVisualTicks==0&&this.stompCooldown==0)
            {
                this.queuedKickAfterHeavy = false;
                this.queuedMeleeAfterHeavy = false;
                this.stompAttack(combatPilot);
            }
            else if (this.queuedMeleeAfterHeavy && this.heavyTicks==0 && this.ordinaryAttackVisualTicks==0
                    &&this.kickVisualTicks==0&&this.knifeVisualTicks==0&&this.meleeCooldown==0)
            {
                this.queuedMeleeAfterHeavy = false;
                this.meleeAttack(combatPilot);
            }
            else if (this.queuedKnifeInput >= 0 && this.knifeVisualTicks == 0
                    && this.getWeapon() == WEAPON_KNIFE
                    && (this.queuedKnifeInput == 1 ? this.smashCooldown == 0 : this.meleeCooldown == 0))
            {
                int queued = this.queuedKnifeInput;
                this.queuedKnifeInput = -1;
                if (queued == 1) this.smashAttack(combatPilot);
                else this.meleeAttack(combatPilot);
            }
            else if (this.kickAfterOrdinaryBufferTicks > 0 && this.ordinaryAttackVisualTicks==0
                    &&this.heavyTicks==0&&this.kickVisualTicks==0&&this.knifeVisualTicks==0&&this.stompCooldown==0)
            {
                this.stompAttack(combatPilot);
            }
            else if (this.ordinaryAfterKickBufferTicks > 0 && this.kickVisualTicks==0
                    &&this.heavyTicks==0&&this.ordinaryAttackVisualTicks==0&&this.knifeVisualTicks==0&&this.meleeCooldown==0)
            {
                this.meleeAttack(combatPilot);
            }
            else if (this.meleeInputBufferTicks > 0
                    && this.meleeCooldown == 0)
            {
                this.meleeAttack(combatPilot);
            }
        }
        if (this.rifleCooldown > 0)
        {
            this.rifleCooldown--;
        }
        }
        this.combatR64().told(heldR64);
        if(this.leapLockR64>0)this.leapLockR64--;
        if (this.jumpCooldown > 0)
        {
            this.jumpCooldown--;
        }
        if (this.onGround())
        {
            this.groundedGraceTicks = JUMP_COYOTE_TICKS;
        }
        if (this.jumpBufferTicks > 0)
        {
            boolean consumed = this.getControllingPassenger() instanceof ServerPlayer pilot
                    && this.tryConsumeBufferedJump(pilot);
            if (!consumed)
            {
                this.jumpBufferTicks--;
            }
        }
        if (!this.onGround() && this.groundedGraceTicks > 0)
        {
            // Consume after the buffered attempt so the first three airborne
            // ticks all retain their intended coyote-time opportunity.
            this.groundedGraceTicks--;
        }
        if (this.getControllingPassenger() != null && !this.isEntryPlugInserted())
        {
            // Covers passenger restoration and development commands that use
            // startRiding directly instead of the normal plug interaction.
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        }
        if (this.getActivationTicks() > 0 && !this.refreshTvPersonnelClockHoldR44())
        {
            this.entityData.set(DATA_ACTIVATION_TICKS, this.getActivationTicks() - 1);
        }
        this.tickPilotSynchronization();
        this.tickPowerSystem();
        this.tickBerserkState();
        this.tickSortieParkingLock();
        this.tickLaunchSequence();
        this.syncPowerVisualsR53();
        if (!this.onGround())
        {
            this.serverAirborneTicks++;
            if (this.explicitJumpInProgress)
            {
                this.explicitJumpObservedAirborne = true;
                this.wasAirborne = true;
            }
            else
            {
                double verticalSpeed = this.getDeltaMovement().y * 20.0D;
                boolean confirmedFall = this.serverAirborneTicks
                        >= PASSIVE_FALL_CONFIRM_TICKS
                        && (this.fallDistance >= PASSIVE_FALL_MIN_DROP
                        || this.serverAirborneTicks
                                >= PASSIVE_FALL_SPEED_CONFIRM_TICKS
                        && verticalSpeed <= PASSIVE_FALL_MIN_SPEED);
                if (confirmedFall)
                {
                    this.wasAirborne = true;
                }
            }
        }
        else
        {
            this.serverAirborneTicks = 0;
            if (this.explicitJumpInProgress
                    && !this.explicitJumpObservedAirborne)
            {
                if (this.explicitJumpAuthorizationTicks > 0)
                {
                    this.explicitJumpAuthorizationTicks--;
                }
                else
                {
                    this.explicitJumpInProgress = false;
                }
            }
            if (this.wasAirborne)
            {
                this.wasAirborne = false;
                this.explicitJumpInProgress = false;
                this.explicitJumpObservedAirborne = false;
                this.explicitJumpAuthorizationTicks = 0;
                boolean movingThroughLanding =
                        this.getDeltaMovement().horizontalDistanceSqr() > 0.01D
                        || this.isPilotSprinting()
                        || this.pilotMovementRequested;
                if (!movingThroughLanding && !EvaGameplayMotionR32.sharedJump(this))
                {
                    this.triggerAnim("strike", "land");
                }
                if (this.level() instanceof ServerLevel serverLevel)
                {
                    serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(),
                            this.getY() + 0.4D, this.getZ(), 22, 3.2D, 0.25D,
                            3.2D, 0.04D);
                }
                this.playSound(ModSounds.EVA_LAND.get(),1.9F,1);
            }
        }
        int cooldown = this.getCannonCooldown();
        if (cooldown > 0)
        {
            this.entityData.set(DATA_CANNON_COOLDOWN, cooldown - 1);
        }

        int charge = this.getCannonCharge();
        boolean canCharge = !this.isPilotControlLocked()
                && this.chargingHeld && this.getWeapon() == WEAPON_CANNON
                && this.getCannonCooldown() <= 0 && this.getControllingPassenger() != null
                &&com.projectseele.world.TvEncounterRulesR45.cannonPermissionR50(this);
        if (canCharge)
        {
            if (charge < SeeleConfig.CANNON_CHARGE_TICKS.get())
            {
                this.entityData.set(DATA_CANNON_CHARGE, charge + 1);
            }
        }
        else if (charge > 0 && (!this.chargingHeld||!com.projectseele.world.TvEncounterRulesR45.cannonPermissionR50(this)))
        {
            this.entityData.set(DATA_CANNON_CHARGE, 0);
        }
        EvaActionFoleyR61.cannonCharge(this);

        int n2Arm = this.getN2ArmTicks();
        boolean canArmN2 = !this.isPilotControlLocked()
                && this.chargingHeld && this.getWeapon() == WEAPON_N2
                && this.getControllingPassenger() instanceof ServerPlayer;
        if (canArmN2)
        {
            int next = Math.min(SeeleConfig.N2_ARM_TICKS.get(), n2Arm + 1);
            this.entityData.set(DATA_N2_ARM_TICKS, next);
            if (next >= SeeleConfig.N2_ARM_TICKS.get()
                    && this.getControllingPassenger() instanceof ServerPlayer pilot)
            {
                this.detonateN2((ServerLevel) this.level(), pilot);
            }
        }
        else if (n2Arm > 0)
        {
            this.entityData.set(DATA_N2_ARM_TICKS, 0);
        }

        var fieldData=this.getPersistentData();
        int shieldHits=fieldData.getCompound("R48YashimaShieldHits").getInt("Hits");
        if(fieldData.getBoolean("R48YashimaFieldBurnout")&&shieldHits>0&&shieldHits<3
                &&this.getHealth()>0&&!EvaShutdownR30.wreck(this))
        {fieldData.remove("R48YashimaFieldBurnout");fieldData.putBoolean("R54YashimaAtRecharge",true);}
        if(fieldData.getBoolean("R48YashimaFieldBurnout"))
        {
            this.entityData.set(DATA_AT_ON,false);
            this.entityData.set(DATA_AT_ENERGY,0F);
        }
        else if (this.atRegenDelay > 0)
        {
            this.atRegenDelay--;
        }
        else if (this.getAtFieldEnergy() < this.getAtFieldCapacity())
        {
            this.entityData.set(DATA_AT_ENERGY,
                    Math.min(this.getAtFieldCapacity(), this.getAtFieldEnergy() + AT_FIELD_REGEN));
        }
        if (this.isAtFieldOn() && this.getAtFieldEnergy() <= 0.0F)
        {
            this.entityData.set(DATA_AT_ON, false);
            this.playSound(ModSounds.CRYSTAL_BREAK.get(), 2.0F, 1.2F);
        }
        com.projectseele.world.TvYashimaCombatCommsR54.autoAtFieldR54(this);
        if (this.getControllingPassenger() == null
                && !this.getTags().contains("seele_motion_lab"))
        {
            this.pilotMovementRequested = false;
            this.clearJumpRequestState();
            this.clearPilotMotion();
        }
    }

    private void armLaunchBed(BlockPos bed)
    {
        this.launchBedPos = bed.immutable();
        this.launchLockedYaw = this.getYRot();
        this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_LOCKED);
        this.entityData.set(DATA_LAUNCH_TICKS, this.getActivationTicks());
        this.launchCarrierY = bed.getY();
        this.launchContinuousRoute = this.isContinuousSortie();
        this.launchCommandReleased = false;
        this.launchRecoveryPending = false;
        this.launchPassengerRestoreGraceTicks = 0;
        this.entityData.set(DATA_CROUCHING, false);
        this.entityData.set(DATA_PRONE, false);
        this.entityData.set(DATA_SPRINTING, false);
        this.updatePoseDimensions();
        this.setNoGravity(true);
        this.enforceLaunchLock();
        ProjectSeele.LOGGER.info("NERV launch locked: eva={} bed={} targetY={}",
                this.getStringUUID(), bed.toShortString(), this.launchTargetY());
    }

    /**
     * A same-dimension destination lodestone is the real surface carrier.
     * Legacy external launch complexes retain their original 32-block travel,
     * while an integrated NERV shaft derives its complete height from the two
     * physical station markers.
     */
    private boolean isContinuousSortie()
    {
        boolean logicalSurfaceDestination =
                this.level() instanceof ServerLevel serverLevel
                && this.sortieDestinationBed != null
                && IntegratedNervMapBuilder.isSurfaceStation(
                        serverLevel, this.sortieDestinationBed);
        return this.launchBedPos != null
                && this.sortieDestinationDimension != null
                && this.sortieDestinationDimension.equals(this.level().dimension())
                && this.sortieDestinationBed != null
                && this.sortieDestinationBed.getY() > this.launchBedPos.getY()
                && this.sortieDestinationBed.getX() == this.launchBedPos.getX()
                && this.sortieDestinationBed.getZ() == this.launchBedPos.getZ()
                && (logicalSurfaceDestination
                    || this.level().getBlockState(this.sortieDestinationBed)
                            .is(Blocks.LODESTONE));
    }

    private double launchTargetY()
    {
        if (this.launchContinuousRoute && this.sortieDestinationBed != null)
        {
            // The Tokyo-3 hatch itself occupies destination Y+1.  The old
            // route stopped on a second 29x29 slab at destination Y, leaving
            // a redundant visible lid beneath all three animated doors.
            // Arrive one block higher so the closed physical hatch is the
            // only surface support plane.
            return this.sortieDestinationBed.getY() + 2.0D;
        }
        return this.launchBedPos == null ? this.getY()
                : this.launchBedPos.getY() + LAUNCH_TARGET_ABOVE_BED;
    }

    private int launchDeckY()
    {
        if (this.launchContinuousRoute && this.sortieDestinationBed != null)
        {
            return this.sortieDestinationBed.getY() + 1;
        }
        return this.launchBedPos == null ? Mth.floor(this.getY()) - 1
                : this.launchBedPos.getY() + (int) LAUNCH_TARGET_ABOVE_BED - 1;
    }

    private int launchAscentTicks()
    {
        if (this.launchBedPos == null)
        {
            return LAUNCH_ASCENT_TICKS;
        }
        double distance = Math.max(0.0D,
                this.launchTargetY() - (this.launchBedPos.getY() + 1.0D));
        int originalTicks=Math.max(LAUNCH_ASCENT_TICKS,
                Mth.ceil(distance / CONTINUOUS_ASCENT_BLOCKS_PER_TICK));
        // The speed impression belongs to the first rail segment. Compressing
        // the entire 491 m route to 33 ticks erased the climb between launch
        // and arrival. Both sides sample the same staged curve above.
        return originalTicks;
    }

    private void tickSortieParkingLock()
    {
        if (this.sortieParkingBed == null || !this.hasSortieDestination()
                || this.isLaunchSequenceActive() || this.getControllingPassenger() != null)
        {
            return;
        }
        // A saved lower-bed address is not a lease to move a deployed hull.
        // Ejection removes the controlling passenger while this address can
        // still name the old launch cage, including after a cold reload.
        Vec3 feet = Vec3.atBottomCenterOf(this.sortieParkingBed.above());
        if (!this.isNervLogisticsLocked() || this.hasActiveCarrierMotion() || EvaShutdownR30.disabled(this)
                || this.position().distanceToSqr(feet) > .25D)
        {
            this.sortieParkingBed = null;
            return;
        }
        if (!this.level().getBlockState(this.sortieParkingBed).is(Blocks.LODESTONE))
        {
            ProjectSeele.LOGGER.error(
                    "NERV sortie parking lock lost its bed: eva={} bed={}",
                    this.getStringUUID(), this.sortieParkingBed.toShortString());
            this.clearSortieDestination();
            this.setNoGravity(false);
            return;
        }
        this.getNavigation().stop();
        this.setTarget(null);
        this.setPos(this.sortieParkingBed.getX() + 0.5D,
                this.sortieParkingBed.getY() + 1.0D,
                this.sortieParkingBed.getZ() + 0.5D);
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(SILO_BAY_YAW, 0.0F);
        this.yRotO = this.yBodyRot = this.yHeadRot = SILO_BAY_YAW;
        this.fallDistance = 0.0F;
        this.setNoGravity(true);
        this.hasImpulse = true;
    }

    /** Hold the complete airframe on its audited bed until catapult release. */
    private void enforceLaunchLock()
    {
        if (this.launchBedPos == null)
        {
            return;
        }
        this.getNavigation().stop();
        this.setTarget(null);
        this.setPos(this.launchBedPos.getX() + 0.5D, this.launchBedPos.getY() + 1.0D,
                this.launchBedPos.getZ() + 0.5D);
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(this.launchLockedYaw, 0.0F);
        this.yRotO = this.yBodyRot = this.yHeadRot = this.launchLockedYaw;
        this.fallDistance = 0.0F;
        this.hasImpulse = true;
        this.syncPassengerAssembly();
    }

    private void beginLaunchAscent()
    {
        if (this.launchBedPos == null || !this.level().getBlockState(this.launchBedPos).is(Blocks.LODESTONE))
        {
            this.resetLaunchSequence();
            return;
        }
        ServerLevel serverLevel = this.level() instanceof ServerLevel activeLevel
                ? activeLevel : null;
        if (this.launchContinuousRoute
                && (serverLevel == null
                    || !this.isContinuousSortie()
                    || !isContinuousSortieRouteClear(serverLevel,
                            this.launchBedPos, this.sortieDestinationBed)))
        {
            if (this.getControllingPassenger() instanceof ServerPlayer pilot)
            {
                pilot.displayClientMessage(Component.translatable("message.projectseele.launch.obstructed"),
                        true);
            }
            ProjectSeele.LOGGER.error(
                    "NERV continuous sortie preflight failed: eva={} lower={} upper={} obstruction={}",
                    this.getStringUUID(), this.launchBedPos.toShortString(),
                    this.sortieDestinationBed == null ? "missing"
                            : this.sortieDestinationBed.toShortString(),
                    serverLevel == null || this.sortieDestinationBed == null ? "missing"
                            : describeContinuousSortieObstruction(
                            serverLevel, this.launchBedPos,
                            this.sortieDestinationBed));
            this.resetLaunchSequence();
            return;
        }
        int ascentTicks = this.launchAscentTicks();
        Vec3 launchFrom = new Vec3(
                this.launchBedPos.getX() + 0.5D,
                this.launchBedPos.getY() + 1.0D,
                this.launchBedPos.getZ() + 0.5D);
        Vec3 launchTo = new Vec3(
                launchFrom.x, this.launchTargetY(), launchFrom.z);
        this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_ASCENT);
        this.entityData.set(DATA_LAUNCH_TICKS, ascentTicks);
        this.setSurfaceCarrier(false);
        this.setNoGravity(true);
        this.setPos(launchFrom.x, launchFrom.y, launchFrom.z);
        this.beginCarrierMotion(launchFrom, launchTo, ascentTicks);
        this.setDeltaMovement(Vec3.ZERO);
        ProjectSeele.LOGGER.info("NERV launch ascent: eva={} ticks={}",
                this.getStringUUID(), ascentTicks);
        com.projectseele.world.FacilityAudioR21.beginCatapultR48(this);
        if (serverLevel != null)
        {
            com.projectseele.world.LaunchSteamEffects.emit(serverLevel,this.launchBedPos,0);
            serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.4D, this.getZ(),
                    72, 4.2D, 0.7D, 4.2D, 0.16D);
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 2.0D, this.getZ(),
                    36, 4.0D, 2.5D, 4.0D, 0.08D);
        }
    }

    /**
     * Advances a launch whose entity section stopped ticking while no human
     * player rides the airframe. EvaLogisticsDirector calls this only after
     * observing an unchanged entity tick counter, so ordinary launches are
     * never double-ticked.
     */
    public boolean tickDormantNervLaunch()
    {
        if (this.level().isClientSide || !this.isLaunchSequenceActive())
        {
            return false;
        }
        this.tickLaunchSequence();
        return true;
    }

    private void tickLaunchSequence()
    {
        if(this.refreshTvPersonnelClockHoldR44())return;
        int phase = this.getLaunchPhase();
        if (phase == LAUNCH_IDLE)
        {
            return;
        }
        if (phase == LAUNCH_LOCKED)
        {
            if (!this.hasLaunchPassenger())
            {
                if (this.launchPassengerRestoreGraceTicks > 0)
                {
                    this.launchPassengerRestoreGraceTicks--;
                    this.enforceLaunchLock();
                    return;
                }
                this.resetLaunchSequence();
                return;
            }
            this.launchPassengerRestoreGraceTicks = 0;
            this.enforceLaunchLock();
            if (!this.launchCommandReleased)
            {
                // Activation may finish while the airframe is transported.
                // Hold above the release threshold until operations explicitly
                // authorizes the carrier; never infer permission from time.
                int interlockTicks = Math.max(21, this.getActivationTicks());
                this.entityData.set(DATA_ACTIVATION_TICKS, interlockTicks);
                this.entityData.set(DATA_LAUNCH_TICKS, interlockTicks);
                return;
            }
            if (this.getActivationTicks() <= 20)
            {
                this.beginLaunchAscent();
                return;
            }
            this.entityData.set(DATA_LAUNCH_TICKS, this.getActivationTicks());
            return;
        }
        if (phase == LAUNCH_ASCENT)
        {
            if (this.launchBedPos == null)
            {
                this.resetLaunchSequence();
                return;
            }
            if (this.launchRecoveryPending && !this.recoverMovingCarrier())
            {
                return;
            }
            if (!this.hasLaunchPassenger())
            {
                if (this.launchPassengerRestoreGraceTicks > 0)
                {
                    this.launchPassengerRestoreGraceTicks--;
                    this.setDeltaMovement(Vec3.ZERO);
                    return;
                }
                this.resetLaunchSequence();
                return;
            }
            this.launchPassengerRestoreGraceTicks = 0;
            double targetY = this.launchTargetY();
            int ascentTicks = this.launchAscentTicks();
            int remainingTicks = Math.max(0, this.getLaunchTicks() - 1);
            if(this.level() instanceof ServerLevel steamLevel)
                com.projectseele.world.LaunchSteamEffects.emit(steamLevel,this.launchBedPos,ascentTicks-remainingTicks);
            Vec3 sampled = this.sampleCarrierMotion(0.0F);
            this.setPos(sampled.x, sampled.y, sampled.z);
            this.setDeltaMovement(Vec3.ZERO);
            this.setRot(this.launchLockedYaw, 0.0F);
            this.yRotO = this.yBodyRot = this.yHeadRot = this.launchLockedYaw;
            this.fallDistance = 0.0F;
            this.hasImpulse = true;
            this.syncPassengerAssembly();
            if (!this.updateMovingCarrier())
            {
                if (this.getControllingPassenger() instanceof ServerPlayer pilot)
                {
                    pilot.displayClientMessage(Component.translatable("message.projectseele.launch.obstruction_entered"),
                            true);
                }
                ProjectSeele.LOGGER.error(
                        "NERV carrier obstruction during ascent: eva={} y={}",
                        this.getStringUUID(), Mth.floor(this.getY()) - 1);
                this.resetLaunchSequence();
                return;
            }
            this.entityData.set(DATA_LAUNCH_TICKS, remainingTicks);
            com.projectseele.world.LaunchAudioR66.legacyAscent(this, targetY);
            if (remainingTicks <= 0)
            {
                this.setPos(this.launchBedPos.getX() + 0.5D, targetY,
                        this.launchBedPos.getZ() + 0.5D);
                this.endCarrierMotion();
                this.clearMovingCarrierBelowSurface();
                boolean continuousRoute = this.launchContinuousRoute;
                if (this.completeLinkedSortie())
                {
                    return;
                }
                if (continuousRoute)
                {
                    this.resetLaunchSequence();
                    return;
                }
                this.launchCarrierY = this.launchDeckY();
                this.setPos(this.launchBedPos.getX() + 0.5D, targetY, this.launchBedPos.getZ() + 0.5D);
                this.syncPassengerAssembly();
                // Close only after the complete EVA/passenger assembly has
                // cleared the deck plane; otherwise a timeout could build
                // 121 solid blocks through a still-rising body.
                this.setSurfaceCarrier(true);
                this.setDeltaMovement(0.0D, 0.12D, 0.0D);
                this.setNoGravity(false);
                this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_CLEAR);
                this.entityData.set(DATA_LAUNCH_TICKS, LAUNCH_CLEAR_TICKS);
                ProjectSeele.LOGGER.info("NERV launch surface clear: eva={} y={}",
                        this.getStringUUID(), targetY);
                if (this.getControllingPassenger() instanceof ServerPlayer pilot)
                {
                    pilot.displayClientMessage(Component.translatable(
                            "message.projectseele.launch_surface_clear"), true);
                }
                // R66: the owner's stop cue (it replaced the piston sound) as the rack halts at the deck.
                com.projectseele.world.LaunchAudioR66.legacyStop(this);
                if (this.level() instanceof ServerLevel serverLevel)
                {
                    serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY(), this.getZ(),
                            54, 5.0D, 0.4D, 5.0D, 0.09D);
                }
                return;
            }
            return;
        }
        if (phase == LAUNCH_CLEAR && this.launchContinuousRoute
                && this.sortieDestinationBed != null)
        {
            this.enforceContinuousSurfaceArrival();
            int remainingTicks = this.getLaunchTicks() - 1;
            if (remainingTicks <= 0)
            {
                // The R16 telescopic leaves take longer than the arrival sync
                // timer. Releasing human control on that timer alone restores
                // gravity over an open shaft; dummy standby hid the failure.
                this.entityData.set(DATA_LAUNCH_TICKS, 0);
                if (this.level() instanceof ServerLevel serverLevel
                        && NervSiloDoorEntity.hasClosedSurfaceSupport(
                                serverLevel, this.sortieDestinationBed))
                {
                    this.finishTransferredSortie(this.launchLockedYaw);
                }
            }
            else
            {
                this.entityData.set(DATA_LAUNCH_TICKS, remainingTicks);
            }
            return;
        }
        int remainingTicks = this.getLaunchTicks() - 1;
        if (remainingTicks <= 0)
        {
            this.resetLaunchSequence();
        }
        else
        {
            this.entityData.set(DATA_LAUNCH_TICKS, remainingTicks);
            this.fallDistance = 0.0F;
        }
    }

    /** Move one ephemeral visual deck below the EVA without repainting blocks. */
    private boolean updateMovingCarrier()
    {
        if (this.launchBedPos == null
                || !(this.level() instanceof ServerLevel serverLevel))
        {
            return false;
        }
        int bedY = this.launchBedPos.getY();
        int deckY = this.launchDeckY();
        int desiredY = Mth.clamp(Mth.floor(this.getY()) - 1, bedY, deckY);
        double visualY = Mth.clamp(this.getY() - 1.0D,
                (double) bedY, (double) deckY);
        if (desiredY > bedY && desiredY < deckY
                && !this.canPlaceMovingCarrierLayer(desiredY))
        {
            return false;
        }
        // Remove a layer left by an older build exactly once. New builds use
        // one no-save renderer entity and never modify the shaft every tick.
        if (this.launchCarrierY > bedY && this.launchCarrierY < deckY
                && this.hasMovingCarrierSignature(this.launchCarrierY))
        {
            this.setMovingCarrierLayer(this.launchCarrierY, false);
        }
        if (desiredY > bedY)
        {
            NervCarrierVisuals.update(serverLevel, this,
                    this.launchBedPos.getX() + 0.5D, visualY,
                    this.launchBedPos.getZ() + 0.5D);
        }
        else
        {
            NervCarrierVisuals.remove(serverLevel, this);
        }
        boolean changed = desiredY != this.launchCarrierY;
        this.launchCarrierY = desiredY;
        int travelled = desiredY - bedY;
        if (changed && (travelled == 1 || travelled == 16
                || desiredY == deckY - 1))
        {
            ProjectSeele.LOGGER.info(
                    "NERV carrier progress: eva={} carrierY={} travelled={}/{}",
                    this.getStringUUID(), desiredY, travelled, deckY - bedY);
        }
        return true;
    }

    private void clearMovingCarrierBelowSurface()
    {
        if (this.launchBedPos == null
                || !(this.level() instanceof ServerLevel serverLevel))
        {
            return;
        }
        NervCarrierVisuals.remove(serverLevel, this);
        int bedY = this.launchBedPos.getY();
        int deckY = this.launchDeckY();
        if (this.launchCarrierY > bedY && this.launchCarrierY < deckY
                && this.hasMovingCarrierSignature(this.launchCarrierY))
        {
            this.setMovingCarrierLayer(this.launchCarrierY, false);
        }
    }

    private boolean recoverMovingCarrier()
    {
        this.launchRecoveryPending = false;
        if (this.launchBedPos == null
                || !this.level().getBlockState(this.launchBedPos).is(Blocks.LODESTONE))
        {
            this.resetLaunchSequence();
            return false;
        }
        int bedY = this.launchBedPos.getY();
        int deckY = this.launchDeckY();
        int inferredY = Mth.clamp(Mth.floor(this.getY()) - 1, bedY, deckY);
        int savedY = this.launchCarrierY;
        // Entity and chunk saves are not atomic, so either the stored layer or
        // the layer immediately around the restored feet may survive. Only an
        // exact 29x29 carrier signature is eligible for removal; never sweep
        // an entire shaft merely because player blocks share its materials.
        for (int candidateY : new int[] {
                savedY, savedY - 1, savedY + 1,
                inferredY, inferredY - 1, inferredY + 1})
        {
            if (candidateY > bedY && candidateY < deckY
                    && this.hasMovingCarrierSignature(candidateY))
            {
                this.setMovingCarrierLayer(candidateY, false);
            }
        }
        this.launchCarrierY = NO_LAUNCH_CARRIER;
        if (!this.updateMovingCarrier())
        {
            this.resetLaunchSequence();
            return false;
        }
        ProjectSeele.LOGGER.info("NERV carrier recovered: eva={} bed={} carrierY={}",
                this.getStringUUID(), this.launchBedPos.toShortString(), this.launchCarrierY);
        return true;
    }

    private boolean hasMovingCarrierSignature(int y)
    {
        if (this.launchBedPos == null || !(this.level() instanceof ServerLevel serverLevel))
        {
            return false;
        }
        for (int x = -LAUNCH_CARRIER_HALF; x <= LAUNCH_CARRIER_HALF; x++)
        {
            for (int z = -LAUNCH_CARRIER_HALF; z <= LAUNCH_CARRIER_HALF; z++)
            {
                BlockPos block = new BlockPos(this.launchBedPos.getX() + x, y,
                        this.launchBedPos.getZ() + z);
                boolean rim = Math.abs(x) == LAUNCH_CARRIER_HALF
                        || Math.abs(z) == LAUNCH_CARRIER_HALF;
                if (rim ? !serverLevel.getBlockState(block).is(Blocks.IRON_BLOCK)
                        : !serverLevel.getBlockState(block).is(Blocks.LIGHT_GRAY_CONCRETE))
                {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean canPlaceMovingCarrierLayer(int y)
    {
        if (this.launchBedPos == null || !(this.level() instanceof ServerLevel serverLevel))
        {
            return false;
        }
        for (int x = -LAUNCH_CARRIER_HALF; x <= LAUNCH_CARRIER_HALF; x++)
        {
            for (int z = -LAUNCH_CARRIER_HALF; z <= LAUNCH_CARRIER_HALF; z++)
            {
                if (!withinLaunchShaftClearance(x, z))
                {
                    continue;
                }
                BlockPos block = new BlockPos(this.launchBedPos.getX() + x, y,
                        this.launchBedPos.getZ() + z);
                if (!serverLevel.getBlockState(block).isAir())
                {
                    return false;
                }
            }
        }
        return true;
    }

    private void setMovingCarrierLayer(int y, boolean present)
    {
        if (this.launchBedPos == null || !(this.level() instanceof ServerLevel serverLevel))
        {
            return;
        }
        for (int x = -LAUNCH_CARRIER_HALF; x <= LAUNCH_CARRIER_HALF; x++)
        {
            for (int z = -LAUNCH_CARRIER_HALF; z <= LAUNCH_CARRIER_HALF; z++)
            {
                BlockPos block = new BlockPos(this.launchBedPos.getX() + x, y,
                        this.launchBedPos.getZ() + z);
                boolean rim = Math.abs(x) == LAUNCH_CARRIER_HALF
                        || Math.abs(z) == LAUNCH_CARRIER_HALF;
                if (present)
                {
                    var desired = rim ? Blocks.IRON_BLOCK.defaultBlockState()
                            : Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
                    if (!serverLevel.getBlockState(block).equals(desired))
                    {
                        serverLevel.setBlock(block, desired, 2);
                    }
                }
                else if (serverLevel.getBlockState(block).is(Blocks.IRON_BLOCK)
                        || serverLevel.getBlockState(block).is(Blocks.LIGHT_GRAY_CONCRETE))
                {
                    serverLevel.setBlock(block, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Opens/closes the split surface carrier without touching unrelated player blocks. */
    private void setSurfaceCarrier(boolean closed)
    {
        if (this.launchBedPos == null || !(this.level() instanceof ServerLevel serverLevel))
        {
            return;
        }
        // A continuous Tokyo-3 sortie uses NervSiloDoorEntity at Y+1 as its
        // only surface hatch.  Never recreate the retired Y=79 carrier lid.
        if (this.launchContinuousRoute)
        {
            return;
        }
        setSurfaceCarrierAt(serverLevel, this.launchBedPos,
                this.launchDeckY(), closed);
    }

    private static void setSurfaceCarrierAt(ServerLevel level, BlockPos bed,
                                            int deckY, boolean closed)
    {
        boolean flushTokyo3Door =
                IntegratedNervMapBuilder.isSurfaceStation(level, bed);
        for (int x = -LAUNCH_CARRIER_HALF; x <= LAUNCH_CARRIER_HALF; x++)
        {
            for (int z = -LAUNCH_CARRIER_HALF; z <= LAUNCH_CARRIER_HALF; z++)
            {
                BlockPos deck = new BlockPos(bed.getX() + x, deckY, bed.getZ() + z);
                if (closed)
                {
                    var desired = x == 0 && z == 0
                            && level.getBlockState(deck).is(Blocks.LODESTONE)
                            ? Blocks.LODESTONE.defaultBlockState()
                            : flushTokyo3Door
                            ? Blocks.SMOOTH_STONE.defaultBlockState()
                            : (Math.abs(x) == LAUNCH_CARRIER_HALF
                                    || Math.abs(z) == LAUNCH_CARRIER_HALF)
                            ? Blocks.IRON_BLOCK.defaultBlockState()
                            : Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
                    if (!level.getBlockState(deck).equals(desired))
                    {
                        level.setBlock(deck, desired, 2);
                    }
                }
                else if (level.getBlockState(deck).is(Blocks.IRON_BLOCK)
                        || level.getBlockState(deck).is(Blocks.LIGHT_GRAY_CONCRETE))
                {
                    level.setBlock(deck, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Completes a linked launch; integrated maps keep the same entity and dimension. */
    private boolean completeLinkedSortie()
    {
        if (this.sortieDestinationDimension == null || this.sortieDestinationBed == null
                || !(this.level() instanceof ServerLevel sourceLevel)
                || !this.hasLaunchPassenger())
        {
            return false;
        }
        ServerPlayer pilot = this.getControllingPassenger() instanceof ServerPlayer player
                ? player : null;
        ServerLevel destination = sourceLevel.getServer().getLevel(
                this.sortieDestinationDimension);
        BlockPos destinationBed = this.sortieDestinationBed;
        boolean logicalSurfaceStation = destination != null
                && destination == sourceLevel
                && IntegratedNervMapBuilder.isSurfaceStation(
                        destination, destinationBed);
        if (destination == null
                || !logicalSurfaceStation
                && !destination.getBlockState(destinationBed)
                        .is(Blocks.LODESTONE))
        {
            if (pilot != null)
            {
                pilot.displayClientMessage(Component.translatable("message.projectseele.launch.no_link"), true);
            }
            ProjectSeele.LOGGER.error(
                    "NERV cross-dimension sortie refused: eva={} dimension={} bed={}",
                    this.getStringUUID(), this.sortieDestinationDimension.location(),
                    destinationBed.toShortString());
            return false;
        }

        if (destination == sourceLevel)
        {
            /*
             * The complete route was checked before motion and every moving
             * carrier layer was checked again during ascent.  At this point
             * the EVA is already above the surface plane; rechecking the
             * entire shaft races the owned Y+1 weather seal as it begins to
             * close and can falsely abort a successful sortie.
             */
            if (this.launchBedPos == null)
            {
                if (pilot != null)
                {
                    pilot.displayClientMessage(Component.translatable("message.projectseele.launch.lost_origin"),
                            true);
                }
                ProjectSeele.LOGGER.error(
                    "NERV continuous sortie origin lost: eva={} lower={} upper={}",
                    this.getStringUUID(),
                    "missing",
                    destinationBed.toShortString());
                return false;
            }

            BlockPos lowerBed = this.launchBedPos;
            int rise = destinationBed.getY() - lowerBed.getY();
            float arrivalYaw = this.launchLockedYaw;
            Vec3 arrival = new Vec3(destinationBed.getX() + 0.5D,
                    destinationBed.getY() + 2.0D,
                    destinationBed.getZ() + 0.5D);
            this.setPos(arrival.x, arrival.y, arrival.z);
            this.syncPassengerAssembly();
            this.beginContinuousSurfaceArrival(arrivalYaw);
            if (pilot != null)
            {
                pilot.displayClientMessage(Component.translatable("message.projectseele.launch.shaft_clear"), true);
            }
            sourceLevel.sendParticles(ParticleTypes.CLOUD,
                    arrival.x, arrival.y, arrival.z,
                    90, 5.0D, 0.8D, 5.0D, 0.14D);
            sourceLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    arrival.x, arrival.y + 3.0D, arrival.z,
                    48, 4.0D, 4.0D, 4.0D, 0.08D);
            ProjectSeele.LOGGER.info(
                    "NERV continuous sortie complete: eva={} dimension={} lower={} upper={} rise={}",
                    this.getStringUUID(), sourceLevel.dimension().location(),
                    lowerBed.toShortString(), destinationBed.toShortString(), rise);
            return true;
        }

        // The integrated GeoFront/Tokyo-3 map always uses one continuous
        // dimension, so a synthetic training pilot never has to cross a
        // dimension boundary. Keep this legacy transfer path player-only:
        // moving an arbitrary passenger separately would break vehicle UUID
        // ownership and the one-airframe fleet contract.
        if (pilot == null)
        {
            ProjectSeele.LOGGER.error(
                    "NERV legacy cross-dimension sortie requires a human pilot: eva={} destination={}",
                    this.getStringUUID(), destination.dimension().location());
            return false;
        }

        if (!isSortieShaftClear(destination, destinationBed))
        {
            pilot.displayClientMessage(Component.translatable("message.projectseele.launch.alternate"), true);
            return false;
        }

        destination.getChunkAt(destinationBed);
        Vec3 arrival = new Vec3(destinationBed.getX() + 0.5D,
                destinationBed.getY() + LAUNCH_TARGET_ABOVE_BED,
                destinationBed.getZ() + 0.5D);
        float arrivalYaw = this.launchLockedYaw;
        pilot.stopRiding();
        Entity moved = this.changeDimension(destination,
                directTeleporter(arrival, new Vec3(0.0D, 0.12D, 0.0D),
                        arrivalYaw, 0.0F));
        if (!(moved instanceof EvaUnit01Entity relocated))
        {
            if (!this.isRemoved())
            {
                pilot.startRiding(this, true);
            }
            ProjectSeele.LOGGER.error(
                    "NERV cross-dimension sortie transfer failed: eva={} destination={}",
                    this.getStringUUID(), destination.dimension().location());
            return false;
        }

        relocated.finishTransferredSortie(arrivalYaw);
        setSurfaceCarrierAt(destination, destinationBed,
                destinationBed.getY() + (int) LAUNCH_TARGET_ABOVE_BED - 1, true);
        pilot.teleportTo(destination, arrival.x, arrival.y + 1.0D, arrival.z,
                arrivalYaw, 0.0F);
        if (!pilot.startRiding(relocated, true))
        {
            ProjectSeele.LOGGER.error(
                    "NERV sortie arrived but pilot remount failed: eva={} pilot={}",
                    relocated.getStringUUID(), pilot.getGameProfile().getName());
        }
        pilot.displayClientMessage(Component.translatable("message.projectseele.launch.surface_clear"), true);
        destination.sendParticles(ParticleTypes.CLOUD, arrival.x, arrival.y, arrival.z,
                90, 5.0D, 0.8D, 5.0D, 0.14D);
        destination.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                arrival.x, arrival.y + 3.0D, arrival.z,
                48, 4.0D, 4.0D, 4.0D, 0.08D);
        ProjectSeele.LOGGER.info(
                "NERV cross-dimension sortie complete: eva={} source={} destination={} bed={}",
                relocated.getStringUUID(), sourceLevel.dimension().location(),
                destination.dimension().location(), destinationBed.toShortString());
        return true;
    }

    private void finishTransferredSortie(float yaw)
    {
        this.setCarrierRiseProgress(0);
        this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_IDLE);
        this.entityData.set(DATA_LAUNCH_TICKS, 0);
        // A completed or aborted launch is a hard boundary for the cockpit
        // activation film.  Keeping the old activation counter here let the
        // 100% SYNCHRONIZATION panel survive after the carrier had already
        // released the EVA, even though no activation sequence remained.
        this.entityData.set(DATA_ACTIVATION_TICKS, 0);
        this.launchBedPos = null;
        this.launchCarrierY = NO_LAUNCH_CARRIER;
        this.launchContinuousRoute = false;
        this.launchCommandReleased = false;
        this.launchRecoveryPending = false;
        this.launchPassengerRestoreGraceTicks = 0;
        this.launchLockedYaw = yaw;
        this.clearSortieDestination();
        this.setNoGravity(false);
        this.setDeltaMovement(Vec3.ZERO);
        this.setOnGround(true);
        this.fallDistance = 0.0F;
        this.setRot(yaw, 0.0F);
        this.yRotO = this.yBodyRot = this.yHeadRot = yaw;
    }

    private void beginContinuousSurfaceArrival(float yaw)
    {
        this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_CLEAR);
        this.entityData.set(DATA_LAUNCH_TICKS, CONTINUOUS_SURFACE_SYNC_TICKS);
        this.entityData.set(DATA_ACTIVATION_TICKS, 0);
        this.launchCarrierY = NO_LAUNCH_CARRIER;
        this.launchRecoveryPending = false;
        this.launchPassengerRestoreGraceTicks = 0;
        this.launchLockedYaw = yaw;
        this.setNoGravity(true);
        this.enforceContinuousSurfaceArrival();
    }

    private void enforceContinuousSurfaceArrival()
    {
        if (this.sortieDestinationBed == null)
        {
            return;
        }
        BlockPos bed = this.sortieDestinationBed;
        this.setPos(bed.getX() + 0.5D, bed.getY() + 2.0D,
                bed.getZ() + 0.5D);
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(this.launchLockedYaw, 0.0F);
        this.yRotO = this.yBodyRot = this.yHeadRot = this.launchLockedYaw;
        this.fallDistance = 0.0F;
        this.hasImpulse = true;
        this.syncPassengerAssembly();
        if (this.level() instanceof ServerLevel serverLevel
                && this.getLaunchTicks() > 0)
        {
            serverLevel.getChunkSource().broadcastAndSend(this,
                    new ClientboundTeleportEntityPacket(this));
            if (this.getControllingPassenger() instanceof ServerPlayer pilot)
            {
                SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> pilot),
                        new ClientboundEvaArrivalSyncPacket(this.getId(),
                                this.getX(), this.getY(), this.getZ(),
                                this.launchLockedYaw, 0.0F));
            }
        }
    }

    /**
     * Applies the server's physical shaft-exit position on the locally driven
     * vehicle. The normal teleport packet is ignored for local vehicle
     * authority, which otherwise leaves the pilot visually inside the shaft.
     */
    public void applyClientArrivalSync(double x, double y, double z,
            float yaw, float pitch)
    {
        if (!this.level().isClientSide)
        {
            return;
        }
        this.syncPacketPositionCodec(x, y, z);
        // Clear inherited interpolation before returning local vehicle authority.
        super.lerpTo(x,y,z,yaw,pitch,0,true);
        this.setPos(x, y, z);
        this.xo = x;
        this.yo = y;
        this.zo = z;
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(yaw, pitch);
        this.yRotO = yaw;
        this.xRotO = pitch;
        this.yBodyRot = yaw;
        this.yBodyRotO = yaw;
        this.yHeadRot = yaw;
        this.yHeadRotO = yaw;
        this.fallDistance = 0.0F;
        this.setOnGround(true);
        this.hasImpulse = true;
        this.clientJumpImpulsePending = false;
        for (Entity passenger : this.getPassengers())
        {
            this.positionRider(passenger, (entity, riderX, riderY, riderZ) ->
            {
                entity.setPos(riderX, riderY, riderZ);
                entity.xo = riderX;
                entity.yo = riderY;
                entity.zo = riderZ;
                entity.setDeltaMovement(Vec3.ZERO);
                entity.fallDistance = 0.0F;
            });
            if (passenger instanceof EntryPlugCarrierEntity plug)
            {
                plug.syncPilotPositionNow();
            }
        }
    }

    private static boolean isSortieShaftClear(ServerLevel level, BlockPos bed)
    {
        for (int y = 1; y <= (int) LAUNCH_TARGET_ABOVE_BED - 1; y++)
        {
            for (int x = -LAUNCH_CARRIER_HALF;
                 x <= LAUNCH_CARRIER_HALF; x++)
            {
                for (int z = -LAUNCH_CARRIER_HALF;
                     z <= LAUNCH_CARRIER_HALF; z++)
                {
                    if (!withinLaunchShaftClearance(x, z))
                    {
                        continue;
                    }
                    if (!level.getBlockState(bed.offset(x, y, z)).isAir())
                    {
                        return false;
                    }
                }
            }
        }
        return true;
    }


    private static boolean isContinuousSortieRouteClear(ServerLevel level,
                                                         BlockPos lowerBed,
                                                         BlockPos upperBed)
    {
        return findContinuousSortieObstruction(level, lowerBed, upperBed)
                == null;
    }

    private static String describeContinuousSortieObstruction(
            ServerLevel level, BlockPos lowerBed, BlockPos upperBed)
    {
        BlockPos obstruction = findContinuousSortieObstruction(
                level, lowerBed, upperBed);
        return obstruction == null ? "none"
                : obstruction.toShortString() + "="
                + level.getBlockState(obstruction);
    }

    private static BlockPos findContinuousSortieObstruction(
            ServerLevel level, BlockPos lowerBed, BlockPos upperBed)
    {
        if (lowerBed.getX() != upperBed.getX()
                || lowerBed.getZ() != upperBed.getZ()
                || upperBed.getY() <= lowerBed.getY())
        {
            return lowerBed;
        }
        for (int y = lowerBed.getY() + 1; y < upperBed.getY(); y++)
        {
            for (int x = -LAUNCH_CARRIER_HALF;
                 x <= LAUNCH_CARRIER_HALF; x++)
            {
                for (int z = -LAUNCH_CARRIER_HALF;
                     z <= LAUNCH_CARRIER_HALF; z++)
                {
                    if (!withinLaunchShaftClearance(x, z))
                    {
                        continue;
                    }
                    BlockPos position = new BlockPos(lowerBed.getX() + x, y,
                            lowerBed.getZ() + z);
                    if (!isSortieClearance(level, position))
                    {
                        return position;
                    }
                }
            }
        }
        for (int y = upperBed.getY() + 1;
             y <= upperBed.getY() + CONTINUOUS_EXIT_HEADROOM; y++)
        {
            for (int x = -LAUNCH_CARRIER_HALF;
                 x <= LAUNCH_CARRIER_HALF; x++)
            {
                for (int z = -LAUNCH_CARRIER_HALF;
                     z <= LAUNCH_CARRIER_HALF; z++)
                {
                    if (!withinLaunchShaftClearance(x, z))
                    {
                        continue;
                    }
                    BlockPos position = new BlockPos(upperBed.getX() + x,
                            y, upperBed.getZ() + z);
                    if (!isSortieClearance(level, position))
                    {
                        return position;
                    }
                }
            }
        }
        return null;
    }

    private static boolean withinLaunchShaftClearance(int x, int z)
    {
        return x * x + z * z
                <= LAUNCH_CARRIER_HALF * LAUNCH_CARRIER_HALF;
    }

    private static boolean isSortieClearance(ServerLevel level,
                                              BlockPos position)
    {
        var state = level.getBlockState(position);
        return state.isAir() || state.canBeReplaced();
    }

    private static ITeleporter directTeleporter(Vec3 position, Vec3 velocity,
                                                 float yaw, float pitch)
    {
        return new ITeleporter()
        {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destination,
                                            Function<ServerLevel, PortalInfo> defaultPortalInfo)
            {
                return new PortalInfo(position, velocity, yaw, pitch);
            }
        };
    }

    private void resetLaunchSequence()
    {
        this.endCarrierMotion();
        boolean abandoned = !this.hasLaunchPassenger();
        if (this.getLaunchPhase() == LAUNCH_ASCENT)
        {
            this.clearMovingCarrierBelowSurface();
            if (this.launchBedPos != null)
            {
                this.setPos(this.launchBedPos.getX() + 0.5D, this.launchBedPos.getY() + 1.0D,
                        this.launchBedPos.getZ() + 0.5D);
                this.syncPassengerAssembly();
                this.setSurfaceCarrier(true);
            }
        }
        this.entityData.set(DATA_LAUNCH_PHASE, LAUNCH_IDLE);
        this.entityData.set(DATA_LAUNCH_TICKS, 0);
        // Every completion and abort path converges here.  The cockpit
        // activation film must end with the launch state instead of remaining
        // pinned at its final 100% frame after the carrier releases the EVA.
        this.entityData.set(DATA_ACTIVATION_TICKS, 0);
        this.launchBedPos = null;
        this.launchCarrierY = NO_LAUNCH_CARRIER;
        this.launchContinuousRoute = false;
        this.launchCommandReleased = false;
        this.launchRecoveryPending = false;
        this.launchPassengerRestoreGraceTicks = 0;
        this.launchLockedYaw = this.getYRot();
        if (abandoned)
        {
            // A timed-out passenger restore is a real aborted insertion. Do
            // not leave the seated plug or activation overlay latched forever.
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
        }
        if (!this.isCrucified())
        {
            this.setNoGravity(false);
        }
    }

    /** R66: an operator's /kill or the N2 self-destruct: the only death that takes a canonical Unit out of the world. */
    private boolean operatorKillR66;
    private boolean nonFinitePositionLoggedR66;

    @Override
    public void die(DamageSource source)
    {
        if(!source.is(DamageTypes.GENERIC_KILL)){EvaShutdownR30.fail(this);return;}
        this.operatorKillR66=true;
        EvaShutdownR30.clear(this);
        // /kill or lethal combat during ascent must not strand a carrier
        // layer inside the shaft or leave the surface aperture open.
        if (this.isLaunchSequenceActive())
        {
            this.resetLaunchSequence();
        }
        super.die(source);
    }

    @Override public boolean isAlive(){return EvaShutdownR30.wreck(this)?!isRemoved():super.isAlive();}
    @Override public boolean isDeadOrDying(){return EvaShutdownR30.wreck(this)?false:super.isDeadOrDying();}
    @Override public void kill()
    {
        if(EvaShutdownR30.wreck(this)){remove(RemovalReason.KILLED);return;}
        super.kill();
    }

    /**
     * R66: a canonical Unit at zero health lies where it fell, disabled, unless an operator killed it. Vanilla removes a
     * body twenty ticks after its health reaches zero, and with it the plug and pilot inside; a scripted hit can bring
     * health to zero without the wreck state (EvaShutdownR30.fail refuses during berserk).
     */
    @Override
    protected void tickDeath()
    {
        if(!this.level().isClientSide&&!this.operatorKillR66&&com.projectseele.world.DestroyedOriginalsR66.canonicalUnit(this))
        {
            this.finishBerserk();
            EvaShutdownR30.fail(this);
            this.deathTime=0;
            if(EvaShutdownR30.wreck(this))return;
        }
        super.tickDeath();
    }

    /** R66: a position that is not a number would file the Unit under chunk 0,0 and drop it from the loaded world. */
    @Override
    public void setPos(double x, double y, double z)
    {
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))
        {
            if(!this.nonFinitePositionLoggedR66)
                ProjectSeele.LOGGER.error("R66 refused a non-finite position for EVA {} ({}, {}, {}); it stays at {}",
                        this.getUUID(),x,y,z,this.position(),new Throwable("non-finite position"));
            this.nonFinitePositionLoggedR66=true;
            return;
        }
        super.setPos(x,y,z);
    }

    @Override
    public void remove(RemovalReason reason)
    {
        if(!this.level().isClientSide)com.projectseele.world.DestroyedOriginalsR66.removed(this,reason);
        this.clearJumpRequestState();
        // An unloaded Unit keeps its socket, as its cable physically does.
        if (reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION) this.umbilicalR66.removed();
        if (reason == RemovalReason.DISCARDED && this.isLaunchSequenceActive())
        {
            this.resetLaunchSequence();
        }
        super.remove(reason);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player)
    {
        super.startSeenByPlayer(player);
        // R66: the cable's path is not synchronized data; a new viewer is sent it once, then its changes.
        this.umbilicalR66.seenBy(player);
    }

    /**
     * The EVA A.T. Field: while raised it nullifies ordinary damage outright;
     * Angel attacks tear chunks out of the field energy instead, spilling
     * into hull damage only once the pool runs dry.
     */
    @Override
    public boolean hurt(DamageSource source, float amount)
    {
        if(amount>0&&com.projectseele.world.ShieldCoverR48.blocksFallback(this,source))return false;
        if(this.isBerserk()&&!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))return false;
        // An evade timed onto a blow lets it pass: no damage, no reaction, and the evade plays on.
        if(amount>0&&EvaFieldActionsR45.slipsR63(this,source))return false;
        if(EvaShutdownR30.wreck(this)&&source.is(DamageTypes.GENERIC_KILL)){remove(RemovalReason.KILLED);return true;}
        if(EvaShutdownR30.wreck(this)&&!source.is(DamageTypes.GENERIC_KILL))return false;
        if(this.isFirstBattleActive()&&!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))return false;
        if (source.is(DamageTypeTags.IS_FALL))
        {
            return false;
        }
        if ((this.isNervLogisticsLocked() || this.isLaunchSequenceActive())
                && source.is(DamageTypes.IN_WALL))
        {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
        {
            return this.applyHullDamage(source, amount);
        }
        if (AtFieldRules.bypassesAtField(source))
        {
            return this.applyHullDamage(source, amount);
        }
        if (this.isAtFieldOn() && amount > 0.0F)
        {
            this.atRegenDelay = AT_FIELD_REGEN_DELAY;
            boolean evaMelee = source.getEntity() instanceof EvaUnit01Entity attacker
                    && attacker.isMeleeWeapon() && !source.is(DamageTypeTags.IS_EXPLOSION);
            if (source.getEntity() instanceof Angel || evaMelee)
            {
                float energy = this.getAtFieldEnergy();
                // Unit-00 can physically interpose itself in Ramiel's ray.
                // Kneeling behind the shield doubles its already superior
                // field efficiency, making the Yashima cover role practical.
                float costMultiplier = this.getUnitVariant() == UNIT_00
                        ? (this.isShieldBraced() ? 0.30F : 0.60F) : 1.0F;
                float fieldCost = amount * costMultiplier;
                float absorbed = Math.min(energy, fieldCost);
                this.entityData.set(DATA_AT_ENERGY, energy - absorbed);
                this.rippleAt(source);
                float leftover = (fieldCost - absorbed) / costMultiplier;
                return leftover > 0.0F && this.applyHullDamage(source, leftover);
            }
            // Conventional weapons cannot even scratch the field.
            this.rippleAt(source);
            return false;
        }
        return this.applyHullDamage(source, amount);
    }

    private boolean applyHullDamage(DamageSource source, float amount)
    {
        float healthBefore = this.getHealth();
        if(canArmBerserkR37()&&!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))amount=Math.min(amount,Math.max(0,healthBefore-1));
        boolean accepted = super.hurt(source, amount);
        if (accepted && healthBefore - getHealth() > getMaxHealth() * .15F)
            entityData.set(SHOCK_END, level().getGameTime() + 100);
        if(accepted&&canEnterBerserk())this.beginBerserk();
        float actualHullDamage = Math.max(0.0F, healthBefore - this.getHealth());
        // R66: only a heavy hit, or one near the plug from behind, cuts the cable (UmbilicalRulesR66.severs).
        if (accepted && actualHullDamage > 0.0F && !this.isNervLogisticsLocked())
        {
            this.umbilicalR66.hullHit(source, actualHullDamage);
        }
        // Hull damage affects the airframe. Synchronization no longer copies
        // that damage into the protected cockpit occupant's vanilla health.
        return accepted;
    }

    private boolean actualYashimaRayR48(DamageSource source)
    {
        if(!(this.level() instanceof ServerLevel server)||!this.isAlive()||EvaShutdownR30.wreck(this)
                ||this.isFirstBattleActive()||!(source.getEntity() instanceof RamielEntity ramiel)
                ||ramiel.level()!=server||server.getEntity(ramiel.getUUID())!=ramiel
                ||server.getEntity(this.getUUID())!=this)return false;
        var mission=com.projectseele.world.TvCampaignSavedData.get(server);
        return java.util.Set.of("alert","approach","combat").contains(mission.phase)&&mission.generationR43>0
                &&com.projectseele.world.TvEncounterRulesR45.missionRamielAnchor(ramiel)!=null;
    }

    private static com.projectseele.combat.AtFieldCueRulesR66.Attack ramielBeamR66(DamageSource source)
    {return com.projectseele.world.AtFieldAudioR66.ramielBeam(source.getEntity());}

    /** Called only after the real shield surface intercepted one accepted mission shot. */
    public boolean receiveYashimaShieldHitR48(DamageSource source,boolean third)
    {
        if(!actualYashimaRayR48(source)||!EvaShieldRigR47.equipped(this)
                ||!(com.projectseele.world.TvMissionEquipmentR45.shieldLoanAuthorizedR48(this)
                   ||com.projectseele.world.EquipmentVaultsR47.physicalShieldLoanAuthorizedR48(this)))return false;
        float before=getHealth();
        boolean fieldRaised=isAtFieldOn()&&getAtFieldEnergy()>0;
        // R66: Ramiel's beam on the shielding Unit's raised field is the field's heavy hit, once per beam.
        if(fieldRaised)com.projectseele.world.AtFieldAudioR66.heavyContact(this,ramielBeamR66(source),com.projectseele.world.AtFieldAudioR66.fieldPoint(this),true);
        entityData.set(DATA_AT_ON,false);entityData.set(DATA_AT_ENERGY,0F);
        getPersistentData().remove("R48YashimaFieldBurnout");
        getPersistentData().putBoolean("R54YashimaAtRecharge",true);atRegenDelay=AT_FIELD_REGEN_DELAY;
        this.playSound(ModSounds.CRYSTAL_BREAK.get(),2F,1.2F);
        float damage=fieldRaised?getMaxHealth()/3F:getMaxHealth()*.5F;
        if(third||before<=damage)EvaShutdownR30.fail(this);
        else setHealth(before-damage);
        ProjectSeele.LOGGER.info("Yashima shield impact: eva={} third={} health={} -> {}",getUUID(),third,before,getHealth());
        return true;
    }

    /** An exposed hull is disabled, retaining its original entity and cockpit occupants. */
    public boolean receiveUnshieldedYashimaBeamR48(DamageSource source)
    {
        if(!actualYashimaRayR48(source))return false;
        if(this.isBerserk())return true;
        // R66: a raised field the beam burns through still takes its heavy hit first.
        if(isAtFieldOn()&&getAtFieldEnergy()>0)com.projectseele.world.AtFieldAudioR66.heavyContact(this,ramielBeamR66(source),com.projectseele.world.AtFieldAudioR66.fieldPoint(this),true);
        entityData.set(DATA_AT_ON,false);entityData.set(DATA_AT_ENERGY,0F);
        getPersistentData().putBoolean("R48YashimaFieldBurnout",true);
        EvaShutdownR30.fail(this);
        ProjectSeele.LOGGER.info("Yashima exposed hull disabled: eva={}",getUUID());
        return true;
    }

    private void rippleAt(DamageSource source)
    {
        AtFieldFX.touched(this);
        // Damage nobody dealt (a wall at the head, fire) is absorbed without showing the field.
        if (!(this.level() instanceof ServerLevel serverLevel) || source.getEntity() == null && source.getDirectEntity() == null)
        {
            return;
        }
        Vec3 origin = AtFieldFX.origin(source);
        Vec3 center = this.position().add(0.0D, this.getBbHeight() * 0.55D, 0.0D);
        Vec3 dir = origin != null && origin.distanceToSqr(center) > 1.0E-4D
                ? origin.subtract(center).normalize()
                : this.getForward();
        AtFieldFX.ripple(serverLevel,center.add(dir.scale(Math.max(8.0D,this.getBbWidth()))),dir,Math.max(10.5F,this.getBbHeight()*.55F));
    }

    // ----- piloting -----

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        if (!this.isVehicle() && !player.isSecondaryUseActive())
        {
            return this.level().isClientSide
                    ? InteractionResult.SUCCESS : this.tryEnterFromPlug(player, false);
        }
        return super.mobInteract(player, hand);
    }

    /**
     * Server-authoritative boarding entry used by the extended plug ray.
     * Vanilla entity interaction has already performed a hit test and calls
     * the overload that skips only the redundant narrow aim-cone check.
     */
    public InteractionResult tryEnterFromPlug(Player player)
    {
        return this.tryEnterFromPlug(player, true);
    }

    /** Command helpers may skip only the look cone after placing the pilot on an audited gantry. */
    public InteractionResult tryEnterFromPlug(Player player, boolean requireAim)
    {
        if (this.level().isClientSide)
        {
            return InteractionResult.SUCCESS;
        }
        if (this.isVehicle() || player.isPassenger())
        {
            return InteractionResult.FAIL;
        }
        if (this.isNervLogisticsLocked())
        {
            // A canonical wet-cage EVA may only receive its pilot through the
            // suspended physical capsule. Allowing the compatibility socket
            // here skipped black standby, LCL fill and the visible insertion.
            player.displayClientMessage(Component.translatable(
                    "message.projectseele.board_external_entry_plug"), true);
            return InteractionResult.CONSUME;
        }
        if (this.isLaunchSequenceActive())
        {
            player.displayClientMessage(
                    Component.translatable("message.projectseele.launch_interlock"), true);
            return InteractionResult.CONSUME;
        }
        if (this.isBerserk() || this.berserkRecoveryTicks > 0)
        {
            player.displayClientMessage(Component.translatable(
                    this.isBerserk() ? "msg.projectseele.berserk_active"
                            : "msg.projectseele.berserk_recovery",
                    Math.max(0, (this.isBerserk() ? this.getBerserkTicks() : this.berserkRecoveryTicks) / 20)), true);
            return InteractionResult.CONSUME;
        }

        BlockPos launchBed = this.findLaunchBed();
        if (launchBed != null)
        {
            if (this.launchBedClaimedByAnother(launchBed))
            {
                player.displayClientMessage(
                        Component.translatable("message.projectseele.launch_bed_occupied"), true);
                return InteractionResult.CONSUME;
            }
        }

        // Everything below through line-of-sight is evaluated against the
        // transform the player can currently see. A rejected interaction must
        // never snap or rotate an EVA as a side effect.
        double relativeHeight = player.getY() - this.getY();
        Vec3 horizontal = new Vec3(player.getX() - this.getX(), 0.0D,
                player.getZ() - this.getZ());
        double distance = horizontal.length();
        Vec3 rear = this.getForward().multiply(-1.0D, 0.0D, -1.0D).normalize();
        double rearDot = distance > 1.0E-4D
                ? horizontal.scale(1.0D / distance).dot(rear) : -1.0D;
        if (relativeHeight < SILO_ENTRY_MIN_HEIGHT || relativeHeight > SILO_ENTRY_MAX_HEIGHT
                || distance < SILO_ENTRY_MIN_DISTANCE || distance > SILO_ENTRY_MAX_DISTANCE
                || rearDot < SILO_ENTRY_MIN_REAR_DOT)
        {
            player.displayClientMessage(
                    Component.translatable("message.projectseele.use_entry_gantry"), true);
            return InteractionResult.CONSUME;
        }
        if ((requireAim && !this.isEntryPlugTargeted(player)) || !this.hasClearEntryPlugPath(player))
        {
            player.displayClientMessage(
                    Component.translatable("message.projectseele.aim_entry_plug"), true);
            return InteractionResult.CONSUME;
        }

        if (launchBed != null)
        {
            // Authorization succeeded. Only now may the launch fixture pull a
            // slightly displaced caged airframe onto its audited bed/yaw.
            this.alignForSiloBoarding(launchBed);
        }
        this.entityData.set(DATA_ACTIVATION_TICKS, 120);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        if (!player.startRiding(this, true))
        {
            this.entityData.set(DATA_ACTIVATION_TICKS, 0);
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
            return InteractionResult.FAIL;
        }
        if (EvaShutdownR30.mode(this) == EvaShutdownR30.EMPTY
                && !com.projectseele.physics.CombatBodyDynamics.active(this))
        {
            EvaShutdownR30.clear(this);
        }
        if (launchBed != null)
        {
            this.armLaunchBed(launchBed);
            player.displayClientMessage(Component.translatable("message.projectseele.launch_locked"), true);
        }
        return InteractionResult.CONSUME;
    }

    /** Installs the visible automated pilot through the same entry-plug state. */
    public boolean boardTrainingPilot(TrainingPilotEntity pilot)
    {
        if (this.level().isClientSide || this.isVehicle()
                || pilot.isPassenger() || this.isLaunchSequenceActive())
        {
            return false;
        }
        this.entityData.set(DATA_ACTIVATION_TICKS, 120);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        if (!pilot.startRiding(this, true))
        {
            this.entityData.set(DATA_ACTIVATION_TICKS, 0);
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
            return false;
        }
        return true;
    }

    public boolean boardFromExternalPlug(Entity passenger)
    {
        return this.boardFromExternalPlug(passenger,
                EntryPlugCarrierEntity.CABIN_TRANSFER_PERCENT);
    }

    /**
     * Transfers the pilot without restarting the cockpit sequence. The
     * external capsule owns dark/LCL/A10 progress up to the dorsal socket; the
     * airframe continues from that exact percentage while its optical feed
     * clears.
     */
    public boolean boardFromExternalPlug(Entity passenger,
                                         int completedPercent)
    {
        if (EvaBayRepairR33.active(this) || EvaShutdownR30.wreck(this) || this.level().isClientSide || this.isVehicle()
                || passenger.isPassenger() || this.isLaunchSequenceActive()
                || !(passenger instanceof Player
                    || passenger instanceof TrainingPilotEntity))
        {
            return false;
        }
        int safeProgress = Mth.clamp(completedPercent, 0, 100);
        int remainingTicks = Mth.clamp(
                Mth.ceil(120.0F * (100 - safeProgress) / 100.0F), 1, 120);
        this.entityData.set(DATA_ACTIVATION_TICKS, remainingTicks);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, true);
        if (!passenger.startRiding(this, true))
        {
            this.entityData.set(DATA_ACTIVATION_TICKS, 0);
            this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
            return false;
        }
        if (EvaShutdownR30.mode(this) == EvaShutdownR30.EMPTY)
        {
            EvaShutdownR30.clear(this);
        }
        return true;
    }

    public boolean isTrainingPilotActive()
    {
        return this.getPilotEntity() instanceof TrainingPilotEntity;
    }

    private void alignForSiloBoarding(BlockPos bed)
    {
        this.setPos(bed.getX() + 0.5D, bed.getY() + 1.0D, bed.getZ() + 0.5D);
        this.setDeltaMovement(Vec3.ZERO);
        this.setRot(SILO_BAY_YAW, 0.0F);
        this.yRotO = this.yBodyRot = this.yHeadRot = SILO_BAY_YAW;
        this.fallDistance = 0.0F;
    }

    private boolean hasClearEntryPlugPath(Player player)
    {
        Vec3 eye = player.getEyePosition();
        Vec3 socket = this.getEntryPlugSocketPosition();
        BlockHitResult hit = this.level().clip(new ClipContext(
                eye, socket, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(socket)
                        <= EvaScale.fromLegacy(0.75D)
                        * EvaScale.fromLegacy(0.75D);
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger()
    {
        LivingEntity pilot = this.getPilotEntity();
        return pilot != null ? pilot : super.getControllingPassenger();
    }

    /** The shaft currently owns the position of the piloted chassis. */
    public boolean isGrippingDogmaWall()
    {
        return EvaDogmaClimbR66.active(this);
    }

    public void setDogmaClimbInput(ServerPlayer pilot,int encoded)
    {
        if (!this.level().isClientSide && this.getControllingPassenger()==pilot && this.isGrippingDogmaWall()
                && encoded>=0 && encoded<=2)
        {
            this.dogmaDirectionR66=encoded-1;
            this.dogmaInputUntilR66=this.level().getGameTime()+6;
        }
    }

    /**
     * Carrier rails and launch machinery own the chassis transform while their
     * locks are active. Leaving local vehicle authority enabled made the pilot
     * send a competing move packet for every rendered frame; the server then
     * rejected and logged tens of thousands of "moved wrongly" packets during
     * one sortie. Remote entity tracking still keeps the pilot's client on the
     * server-authored carrier path.
     */
    @Override
    public boolean isControlledByLocalInstance()
    {
        if (this.heldByMoveR66()) return !this.level().isClientSide;
        if(this.fixedCannonOperatingR52())return !this.level().isClientSide;
        if(this.level().isClientSide&&EvaMechanicalFrameR52.active(this))return false;
        if(EvaMechanicalFrameR52.ballisticCustodyR52(this))return !this.level().isClientSide;
        if(EvaShutdownR30.disabled(this))return !this.level().isClientSide;
        if(EvaSwordActionsR45.active(this)||EvaFieldActionsR45.active(this))return !this.level().isClientSide;
        if(this.isBerserk()||com.projectseele.physics.CombatBodyDynamics.active(this)||com.projectseele.physics.CombatBodyDynamics.ownsGroundAction(this))return !this.level().isClientSide;
        if(!this.level().isClientSide&&!this.isNervLogisticsLocked()&&!this.isLaunchSequenceActive()&&!this.isFirstBattleActive()
                &&(this.getPilotEntity() instanceof TrainingPilotEntity||EvaShutdownR30.displayed(this)&&this.getPilotEntity()==null))return true;
        return !this.isFirstBattleActive() && !this.isNervLogisticsLocked()
                && !this.isLaunchSequenceActive()
                && super.isControlledByLocalInstance();
    }

    @Override
    protected void tickRidden(Player player, Vec3 input)
    {
        if (this.heldByMoveR66()) return;
        if(this.level().isClientSide&&com.projectseele.physics.CombatBodyDynamics.ownsGroundAction(this))return;
        if (!this.level().isClientSide)
        {
            float aimPitch = !this.isCrucified()
                    && !this.isPilotControlLocked()
                    && (this.getWeapon() == WEAPON_CANNON || this.getWeapon() == WEAPON_RIFLE)
                    ? this.clampPilotWeaponPitch(player.getXRot(),1)
                    : 0.0F;
            if (Math.abs(this.getCannonAimPitch() - aimPitch) > 0.01F)
            {
                this.entityData.set(DATA_CANNON_AIM_PITCH, aimPitch);
            }
        }
        if (this.fixedCannonOperatingR52() || this.isCrucified() || this.isPilotControlLocked())
        {
            // Activation interlocks, launch rails and ritual restraints all
            // own the chassis transform. Pilot view input must not rotate it.
            this.setDeltaMovement(EvaShutdownR30.displayed(this)||this.isBerserk()?new Vec3(0,this.getDeltaMovement().y,0):Vec3.ZERO);
            return;
        }
        float previousBodyYaw = this.getYRot();
        super.tickRidden(player, input);
        boolean moving = Math.abs(input.x) + Math.abs(input.z) > 0.01D;
        float deadZone = moving ? PILOT_BODY_MOVING_DEAD_ZONE
                : PILOT_BODY_IDLE_DEAD_ZONE;
        boolean longHull=this.rifleStanceInitialized && this.entityData.get(DATA_RIFLE_STANCE)>1.05F;
        if(longHull)deadZone=0;
        // A held rifle keeps turning the hull onto the sight line; the chest
        // twist covers the lag, so the stock never has to leave the chest.
        if(this.getWeapon()==WEAPON_RIFLE)deadZone=0;
        float maxTurn = moving ? PILOT_BODY_MOVING_TURN_PER_TICK
                : PILOT_BODY_IDLE_TURN_PER_TICK;
        // R64 (M1): the planted model turns by its speed, a walk quicker than a run, the fast run slowest.
        if(EvaMotionModelR64.walks(this))
            maxTurn=!moving?EvaMotionModelR64.TURN_STANDING:EvaSprintR50.blend(this,1)>.5F?EvaMotionModelR64.TURN_SPRINT
                    :this.isPilotSprinting()?EvaMotionModelR64.TURN_RUN:EvaMotionModelR64.TURN_WALK;
        if(EvaGameplayMotionR32.directed(this)&&EvaCombatSupportR33.strike(this))
        {
            float phase=isHeavyMotionActive()?heavyMotionProgress(0):getOrdinaryAttackProgress(0);
            maxTurn=Math.min(maxTurn,phase<.30F?4:phase<.68F?1.5F:6);
        }
        float delta = Mth.wrapDegrees(player.getYRot() - previousBodyYaw);
        float remaining = Math.max(0.0F, Math.abs(delta) - deadZone);
        float turn = Math.copySign(Math.min(remaining, maxTurn), delta);
        float bodyYaw = previousBodyYaw + turn;
        if(longHull && turn != 0F)
        {
            // A long capsule can translate through a passage yet cannot rotate
            // through its side wall. Keep mouse look free and limit only the hull.
            if(!hasHullTurningRoom(bodyYaw))
            {
                float low=0,high=1;
                for(int i=0;i<9;i++)
                {
                    float mid=(low+high)*.5F;
                    if(hasHullTurningRoom(previousBodyYaw+turn*mid))low=mid;else high=mid;
                }
                bodyYaw=previousBodyYaw+turn*low;
            }
        }
        // Preserve the previous tick for render interpolation. Assigning both
        // values to the camera yaw made the sixty-block chassis teleport under
        // the pilot whenever the mouse moved.
        bodyYaw=this.combatR64().yaw(previousBodyYaw,bodyYaw,player.getYRot());
        this.setRot(bodyYaw, 0.0F);
        if(longHull)this.setBoundingBox(stanceBounds(bodyYaw));
        this.yRotO = previousBodyYaw;
        this.yBodyRotO = previousBodyYaw;
        this.yHeadRotO = previousBodyYaw;
        this.yBodyRot = bodyYaw;
        this.yHeadRot = bodyYaw;
        // The player renderer is cancelled client-side while mounted. Do not
        // leave the pilot invisibility flag set after an older cockpit pass.
        if (player.isInvisible())
        {
            player.setInvisible(false);
        }
    }

    @Override
    protected void addPassenger(Entity passenger)
    {
        super.addPassenger(passenger);
    }

    @Override
    protected void removePassenger(Entity passenger)
    {
        super.removePassenger(passenger);
        // Vanilla rebuilds the client passenger list by removing and then
        // re-adding even an unchanged passenger. This is not a server ejection.
        // Clearing unchanged synced fields here leaves them false indefinitely
        // because the server has no new metadata value to transmit.
        if(this.level().isClientSide)
        {
            return;
        }
        if (passenger instanceof EntryPlugCarrierEntity plug)
        {
            this.clearEntryPlugLink(plug);
        }
        if (passenger instanceof ServerPlayer leavingPilot)
        {
            leavingPilot.setInvisible(false);
        }
        this.clearJumpRequestState();
        this.meleeInputBufferTicks = 0;
        this.cancelOrdinaryGroupCAttack();
        this.cancelSideKick();
        this.chargingHeld = false;
        this.entityData.set(DATA_CANNON_CHARGE, 0);
        this.entityData.set(DATA_N2_ARM_TICKS, 0);
        this.entityData.set(DATA_CANNON_AIM_PITCH, 0.0F);
        this.entityData.set(DATA_ACTIVATION_TICKS, 0);
        this.entityData.set(DATA_ENTRY_PLUG_INSERTED, false);
        if (this.isLaunchSequenceActive())
        {
            this.resetLaunchSequence();
        }
        this.clearPilotMotion();
    }



    /** Stop input-driven motion without making a prone Unit pop upright. */
    private void clearPilotMotion()
    {
        this.cancelLiveActionsForStanceChange();
        this.entityData.set(DATA_CROUCHING, false);
        this.entityData.set(DATA_SPRINTING, false);
        this.updatePoseDimensions();
    }

    private void clearJumpRequestState()
    {
        this.jumpBufferTicks = 0;
        this.groundedGraceTicks = 0;
        this.lastJumpRequestId = Integer.MIN_VALUE;
        // Request ids are a counter of each client's own: the next pilot's could match the last grip's.
        this.dogmaGripRequestR66 = Integer.MIN_VALUE;
        this.clientJumpImpulsePending = false;
        this.explicitJumpInProgress = false;
        this.explicitJumpObservedAirborne = false;
        this.explicitJumpAuthorizationTicks = 0;
        this.serverAirborneTicks = 0;
        this.clientExplicitJumpInProgress = false;
        this.clientExplicitJumpObservedAirborne = false;
        this.clientExplicitJumpAuthorizationTicks = 0;
        this.clientVisualAirborne = false;
        this.clientVisualAscending = false;
        this.clientVisualAirTicks = 0;
    }

    private void updatePoseDimensions()
    {
        boolean crouching = this.isPilotCrouching();
        boolean prone = this.isPilotProne();
        if (this.crouchingDimensions != crouching || this.proneDimensions != prone)
        {
            this.crouchingDimensions = crouching;
            this.proneDimensions = prone;
            this.refreshDimensions();
        }
        else if(this.rifleStanceInitialized&&this.isExperimentalUnit()&&Math.abs(this.getDimensions(this.getPose()).width-this.getBbWidth())>.001F)
        {
            this.refreshDimensions();
        }
    }

    @Override
    public boolean isImmobile()
    {
        return super.isImmobile() || this.isCrucified() || (!this.isBerserk() && this.isPilotControlLocked());
    }

    @Override
    protected void doPush(Entity other)
    {
        // Vanilla selects players using the entire giant bounding box, then
        // calls player.push(this). Empty space between a wreck's limbs must
        // not repel a crew member as though the whole box were solid.
        // The pilot rides this Unit, and push() does nothing to a rider of the
        // same vehicle: asked first, so the body is not posed and its hulls
        // projected for nothing. On the pilot's client that was every tick, a
        // millisecond and a half of each (R66 frame-time measurement,
        // 2026-12-02: frames with a client tick were 5 ms slower).
        if(other.isPassengerOfSameVehicle(this))return;
        if(other instanceof Player&&!com.projectseele.physics.CombatBodyContacts.overlap(this,other.getBoundingBox()))return;
        super.doPush(other);
    }

    @Override
    public boolean isPushable()
    {
        // A sixty-block airframe is not a vanilla shoulder-to-shoulder mob.
        // Allowing ordinary entity push made an on-foot player impart a tiny
        // displacement; PathfinderMob then turned the complete render body to
        // face that collision vector. EVA movement remains authoritative via
        // pilot input, berserk AI, carrier rails and launch machinery.
        return false;
    }

    @Override
    public void lerpMotion(double x, double y, double z)
    {
        // The rider simulates a sequence-authorized jump. The server's living-
        // vehicle velocity is zeroed by vanilla, and motion packets also clamp
        // speeds to 3.9; applying either midway through flight truncates jumps.
        if (this.level().isClientSide && this.isControlledByLocalInstance()
                && !this.isPilotControlLocked()
                && (this.clientJumpImpulsePending || this.clientExplicitJumpInProgress))
        {
            return;
        }
        super.lerpMotion(x, y, z);
    }

    @Override
    public void travel(Vec3 input)
    {
        if (this.heldByMoveR66()) return;
        if(CombatFeelR31.travel(this))return;
        if(!this.level().isClientSide&&this.getPilotEntity() instanceof TrainingPilotEntity
                &&com.projectseele.world.NervPilotCombatR30.controls(this)&&this.autonomousInputAtR30!=Long.MIN_VALUE&&this.level().getGameTime()-this.autonomousInputAtR30<=2)
        {
            // Mob MoveControl's WAIT state clears zza after the controller's
            // server-start tick. Apply the owned intent at the physics boundary.
            input=this.hasLiveActionForRender(0)&&!EvaGameplayMotionR32.movementMayComposeR45(this)?Vec3.ZERO:this.autonomousInputR30;this.setSpeed(this.drivingSpeedR30());
        }
        if(EvaMechanicalFrameR52.ballisticCustodyR52(this))
        {
            EvaMechanicalFrameR52.travelBallisticR52(this);
            return;
        }
        if(EvaShutdownR30.displayed(this))
        {
            var resting=EvaShutdownR30.restBounds(this);
            if(resting!=null&&this.getDeltaMovement().lengthSqr()<.01)
            {
                var sole=new AABB(resting.minX+.05,resting.minY-.15,resting.minZ+.05,resting.maxX-.05,resting.minY+.01,resting.maxZ-.05);
                if(this.level().getBlockCollisions(this,sole).iterator().hasNext()){this.setDeltaMovement(Vec3.ZERO);this.setOnGround(true);return;}
            }
            // Frozen joints are not an antigravity lock. Only the movement
            // authority integrates the disabled hull, using native collisions.
            if(this.isControlledByLocalInstance())
            {
                Vec3 velocity=this.getDeltaMovement();this.move(MoverType.SELF,velocity);
                double gravity=this.isNoGravity()?0:this.getAttributeValue(net.minecraftforge.common.ForgeMod.ENTITY_GRAVITY.get());
                this.setDeltaMovement(this.onGround()?Vec3.ZERO:new Vec3(velocity.x*.91,(this.verticalCollision?0:velocity.y-gravity)*.98,velocity.z*.91));
                this.resetFallDistance();
            }
            return;
        }
        if (this.fixedCannonOperatingR52() || this.isCrucified() || (!this.isBerserk() && this.isPilotControlLocked()))
        {
            this.setDeltaMovement(Vec3.ZERO);
            return;
        }
        var airframe=this.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if(airframe!=null)
        {
            boolean leap=EvaLeapR64.on(this),own=this.level().isClientSide&&this.isControlledByLocalInstance();
            // R64: what the body covered over the ground in the tick before this one.
            double stepX=this.getX()-this.leapAtXR64,stepZ=this.getZ()-this.leapAtZR64;
            this.leapAtXR64=this.getX();this.leapAtZR64=this.getZ();
            // (Only a jump: a body stepping down a terraced slope is off the ground every other tick.)
            boolean flying=leap&&!this.onGround()&&!EvaAirDriveR59.drives(this)
                    &&(this.level().isClientSide?this.clientExplicitJumpInProgress:this.explicitJumpInProgress);
            if(flying&&!this.leapFlyingR64)
            {
                // Off the ground it goes on as it was going over the ground. Vanilla leaves a body in the air only
                // what the ground's friction left of its last step, about half: a jump from a run came down as
                // if from a walk. (A step longer than a body can take is a body that was put there.)
                double step=Math.hypot(stepX,stepZ);
                if(step>EvaLeapR64.CARRY_MOST)stepX=stepZ=step=0;
                this.leapCarryR64=step;
                Vec3 motion=this.getDeltaMovement();
                this.setDeltaMovement(stepX,own?motion.y/EvaLeapR64.OWN_SIDE:motion.y,stepZ);
            }
            else if(leap&&own&&(!this.onGround()||this.getDeltaMovement().y>0))
            {
                // And it gets back what aiStep took off a body its own side drives.
                Vec3 motion=this.getDeltaMovement();
                this.setDeltaMovement(flying?motion.x/EvaLeapR64.OWN_SIDE:motion.x,motion.y/EvaLeapR64.OWN_SIDE,flying?motion.z/EvaLeapR64.OWN_SIDE:motion.z);
            }
            this.leapFlyingR64=flying;
            double rising=this.getDeltaMovement().y;
            double pull=leap?rising>0?EvaLeapR64.RISE:this.onGround()?AIRFRAME_GRAVITY:EvaLeapR64.FALL
                    :this.onGround()?AIRFRAME_GRAVITY:rising>0?AIR_RISE_GRAVITY:AIR_FALL_GRAVITY;
            if(airframe.getBaseValue()!=pull)airframe.setBaseValue(pull);
            if(!this.onGround()){this.leapFallR64=Math.max(this.leapFallR64,-rising);this.leapLandedAtR64=this.getDeltaMovement().horizontalDistance();this.leapAirTicksR64++;}
        }
        EvaAirDriveR59.apply(this);
        if(!EvaImmersionR50.travel(this,input))super.travel(input);
        if(this.leapFlyingR64&&!this.onGround())
        {
            // R64: in the air nothing slows it over the ground but its pilot. Vanilla's air friction is given back,
            // and the keys add no more than the speed it left the ground with (or than AIR_OWN, for a body that
            // left it standing).
            Vec3 motion=this.getDeltaMovement();
            double x=motion.x/EvaLeapR64.AIR_FRICTION,z=motion.z/EvaLeapR64.AIR_FRICTION,speed=Math.hypot(x,z),most=Math.max(this.leapCarryR64,EvaLeapR64.AIR_OWN);
            if(speed>most){x*=most/speed;z*=most/speed;}
            this.setDeltaMovement(x,motion.y,z);
        }
        if(this.onGround())
        {
            // R64: come down hard, the body takes the landing up before it moves off.
            if(this.leapFallR64>0)
            {
                // (And a body that comes down faster over the ground than it can run does not run on: it brakes.
                // Only out of the air, though: a fast run is off the ground for a tick at every kerb it steps
                // down, and where the client waits for a chunk; braked there, it stopped and set off again.)
                this.leapStunR64=!EvaLeapR64.on(this)?0:Math.max(EvaLeapR64.stun(EvaLeapR64.hard(this.leapFallR64)),
                        this.leapAirTicksR64>=EvaLeapR64.BRAKE_AIR_TICKS&&this.leapLandedAtR64>EvaLeapR64.LAND_RUNNING?EvaLeapR64.BRAKE_TICKS:0);
                this.leapFallR64=0;
            }
            else if(this.leapStunR64>0)this.leapStunR64--;
            this.leapAirTicksR64=0;
        }
        if (this.level().isClientSide)
        {
            if (this.isControlledByLocalInstance())
            {
                // Ridden vehicles report their local position to the server.
                // Predict only the server-authorized action phase, otherwise
                // vanilla reports a stationary vehicle over the server root.
                this.predictAuthoritativeActionRoot();
            }
            else
            {
                this.clientRootFamily = -1;
            }
        }
        // LivingEntity calls this only after it has selected the local pilot
        // as vehicle authority. Applying the synchronized impulse here avoids
        // both the pre-travel friction pass and the non-authoritative branch
        // that zeros remote ridden entities.
        if (this.level().isClientSide && this.clientJumpImpulsePending
                && this.isControlledByLocalInstance())
        {
            Vec3 motion = this.getDeltaMovement();
            this.setDeltaMovement(motion.x, this.jumpSpeedR64(), motion.z);
            this.hasImpulse = true;
            this.clientJumpImpulsePending = false;
            if (this.getVisualPose() == VISUAL_LIVE_JUMP)
            {
                ProjectSeele.LOGGER.info(
                        "Visual live jump client travel impulse applied velocityY={} localAuthority={}",
                        this.getDeltaMovement().y, this.isControlledByLocalInstance());
            }
        }
    }

    @Override
    protected Vec3 getRiddenInput(Player player, Vec3 input)
    {
        // On the shaft's wall the keys climb. The stride they would have gathered is not kept for the moment the
        // wall lets go: held forward up a whole wall, the Unit walked on by itself for half a second at the lip.
        if (this.heldByMoveR66()) { this.riddenInputR58 = Vec3.ZERO; return Vec3.ZERO; }
        Vec3 wanted = this.pilotInputR58(player);
        if (wanted == null) { this.riddenInputR58 = Vec3.ZERO; return Vec3.ZERO; }
        if(this.leapStunR64>0)wanted=Vec3.ZERO;
        // A sixty-metre body gathers into its stride and runs out of it: the
        // pilot's input reaches full speed over ~8 ticks and lets go over ~6,
        // where vanilla friction alone gave 3. The gait blend (6 ticks) now
        // keeps up with the body instead of trailing a sliding start.
        Vec3 held = this.riddenInputR58;
        if(EvaMotionModelR64.walks(this))
        {
            // On release brake momentum towards a drop. A hole between two trees must never generate
            // fresh input in the opposite direction or walk the chassis back and forth between edges.
            if(EDGE_BACK_R64&&wanted.lengthSqr()<1e-4D&&Math.abs(held.z)>.001D&&this.edgeR64()*held.z>0)
                held=new Vec3(held.x,0,0);
            // R64 (M1): to full speed and back in a set time, along the line from what is held to what is asked.
            double most=1D/(this.isPilotSprinting()?EvaMotionModelR64.RUN_RAMP_TICKS:EvaMotionModelR64.WALK_RAMP_TICKS);
            // R64: braking out of a landing the keys are let go of in three ticks (a run's ten carried a fast run 60 blocks on).
            if(this.leapStunR64>0)most=Math.max(most,1D/3);
            Vec3 change=wanted.subtract(held);double length=change.length();
            held=length<=most?wanted:held.add(change.scale(most/length));
            this.riddenInputR58=held;
            return held;
        }
        boolean gathering = wanted.lengthSqr() >= held.lengthSqr();
        double step = gathering ? RIDDEN_GATHER_R58 : RIDDEN_RELEASE_R58;
        held = new Vec3(Mth.approach((float) held.x, (float) wanted.x, (float) step), 0,
                Mth.approach((float) held.z, (float) wanted.z, (float) step));
        this.riddenInputR58 = held;
        return held;
    }

    private Vec3 pilotInputR58(Player player)
    {
        if(this.fixedCannonOperatingR52()){this.pilotMovementRequested=false;return null;}
        if(this.isBerserk()){this.pilotMovementRequested=false;return null;}
        if(com.projectseele.physics.CombatBodyDynamics.active(this)){this.pilotMovementRequested=false;return null;}
        if(CombatFeelR31.restrained(this))return null;
        if(EvaShutdownR30.disabled(this)){this.pilotMovementRequested=false;return null;}
        if (this.getActivationTicks() > 20 || this.isLaunchSequenceActive())
        {
            this.pilotMovementRequested = false;
            return null;
        }
        this.pilotMovementRequested = Math.abs(player.xxa) > 0.01F
                || Math.abs(player.zza) > 0.01F;
        if (this.hasLiveActionForRender(0.0F)&&!EvaGameplayMotionR32.movementMayComposeR45(this))
        {
            // Captured planted feet travel with the authoritative action root.
            // Held movement resumes when the action finishes; it is not added
            // on top of the capture as a second, sliding trajectory.
            return null;
        }
        // R64: between its crouch and the ground it does not move (the body slid 37 to 46 blocks through that,
        // held forward, with no step under it).
        if(EvaMotionModelR64.goingDown(this))return Vec3.ZERO;
        double strafe = this.isPilotProne() ? 0.28D
                : this.isPilotCrouching() ? 0.45D : 0.7D;
        if(EvaMotionModelR64.walks(this))
        {
            // R64 (M1): a leg takes a walking step's length only ahead of the body. Sideways and backward the
            // planted model goes at a share of its walk, whatever the run and dash keys say.
            double pace=EvaMotionModelR64.walkShare(this,this.isPilotSprinting())/EvaSprintR50.speed(this);
            return new Vec3(player.xxa*EvaMotionModelR64.SIDE_SHARE*pace,0.0D,
                    player.zza>=0.0F?player.zza:player.zza*EvaMotionModelR64.BACK_SHARE*pace);
        }
        return new Vec3(player.xxa * strafe, 0.0D,
                player.zza >= 0.0F ? player.zza : player.zza * 0.6D);
    }

    private static final double RIDDEN_GATHER_R58 = 0.10D, RIDDEN_RELEASE_R58 = 0.12D;
    private Vec3 riddenInputR58 = Vec3.ZERO;

    @Override
    protected float getRiddenSpeed(Player player)
    {return drivingSpeedR30();}
    private float drivingSpeedR30()
    {
        if (this.getActivationTicks() > 20 || this.isLaunchSequenceActive())
        {
            return 0.0F;
        }
        // Sniper stance: charging the cannon roots the Unit.
        if (this.getCannonCharge() > 0 || this.getN2ArmTicks() > 0)
        {
            return 0.02F;
        }
        float synchronizationSpeed = EvaMotionModelR64.mobility(this, this.getPilotSynchronization());
        float variantSpeed = switch (this.getUnitVariant())
        {
            case UNIT_00 -> this.isPilotSprinting() ? 0.65F : 0.36F;
            case UNIT_02 -> this.isPilotSprinting() ? 0.90F : 0.48F;
            default -> this.isPilotSprinting() ? SPRINT_SPEED : WALK_SPEED;
        };
        // R64 (C12): the owner's speed keys, 1 by default.
        variantSpeed*=(float)EvaMotionModelR64.speedKey(this,this.isPilotSprinting(),
                this.isPilotSprinting()?gaitKeyR64(SeeleConfig.EVA_RUN_SPEED_SCALE):gaitKeyR64(SeeleConfig.EVA_WALK_SPEED_SCALE));
        // R64 (M1): the planted model's gait tier sets the walk and the run.
        variantSpeed*=EvaMotionModelR64.speedScale(this,this.isPilotSprinting());
        // R64 (M2): and the slope ahead holds it.
        variantSpeed*=EvaMotionModelR64.slopeScale(this,this.isPilotSprinting(),this.slopeAheadR64);
        float stance=this.rifleStanceInitialized?this.entityData.get(DATA_RIFLE_STANCE):this.isPilotProne()?3:this.isPilotCrouching()?1:0;
        float speed=stance<=1?Mth.lerp(stance,variantSpeed,CROUCH_SPEED):Mth.lerp(Mth.clamp((stance-1)/2,0,1),CROUCH_SPEED,EvaMotionModelR64.ground(this)?EvaMotionModelR64.CRAWL_SPEED:PRONE_SPEED);
        return speed * synchronizationSpeed * EvaSprintR50.speed(this);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose)
    {
        EntityDimensions dimensions = super.getDimensions(pose);
        float width=bodyCollisionWidthR30();
        if(this.rifleStanceInitialized&&this.getVisualPose()==VISUAL_NORMAL&&!this.isFirstBattleActive())
        {
            float stance=this.entityData.get(DATA_RIFLE_STANCE);
            float low=Mth.clamp((stance-1)/2,0,1);
            float height=stance<=1?Mth.lerp(stance,NORMAL_HEIGHT,CROUCH_HEIGHT):Mth.lerp(low,CROUCH_HEIGHT,PRONE_HEIGHT);
            return EntityDimensions.scalable(Mth.lerp(low,width,Math.max(28F,width)),height);
        }
        if (this.proneDimensions)
        {
            return EntityDimensions.scalable(PRONE_WIDTH, PRONE_HEIGHT);
        }
        return this.crouchingDimensions ? EntityDimensions.scalable(width, CROUCH_HEIGHT) : width>NORMAL_WIDTH?EntityDimensions.scalable(width,dimensions.height):dimensions;
    }
    private float bodyCollisionWidthR30()
    {
        return this.rifleStanceInitialized&&this instanceof EvaPrototypeEntity un&&EvaBodyPose.hasOwnUnRig(this)?un.getUNSerial()==1?28F:22F:NORMAL_WIDTH;
    }

    @Override
    public AABB getBoundingBoxForCulling()
    {
        // The narrow movement hull omits arms, the carried shield and most of
        // a prone body. Terrain-section culling can hide that hull while the
        // sixty-metre model is still in plain view above the terrain.
        double reach = EvaScale.NORMAL_HEIGHT * .5D + 4;
        AABB visible=this.getBoundingBox().minmax(new AABB(
                this.getX() - reach, this.getY() - 8, this.getZ() - reach,
                this.getX() + reach, this.getY() + EvaScale.NORMAL_HEIGHT + 12,
                this.getZ() + reach));
        if(this.level().isClientSide&&EvaMechanicalFrameR52.active(this))
        {
            // The shell is drawn on the mechanical presentation clock, which
            // can lag the newest native position during flight and handoff.
            // Cull the presented frame as well; never build collision meshes.
            var first=EvaMechanicalFrameR52.frame(this,0).translation();
            var last=EvaMechanicalFrameR52.frame(this,1).translation();
            visible=visible.minmax(new AABB(first,last).inflate(EvaScale.NORMAL_HEIGHT+12));
        }
        else if(this.level().isClientSide&&this.hasActiveCarrierMotion())
            visible=visible.minmax(new AABB(this.carrierRenderPosition(0),this.carrierRenderPosition(1)).inflate(EvaScale.NORMAL_HEIGHT+12));
        return visible;
    }

    @Override
    protected AABB makeBoundingBox()
    {
        // Entity.move already translated the native box. Its final setPos
        // must not rebuild that box from the preceding mechanical sample.
        if(this.getPersistentData().getBoolean("MechanicalNativeMoveR53"))return this.getBoundingBox();
        if(this.rifleStanceInitialized&&EvaMechanicalFrameR52.serviceSourceHeldR52(this))return EvaMechanicalFrameR52.serviceBoundsR52(this);
        if(this.rifleStanceInitialized&&EvaMechanicalFrameR52.active(this))return EvaMechanicalFrameR52.bounds(this);
        AABB physical=com.projectseele.physics.CombatBodyDynamics.bounds(this);if(physical!=null)return physical;
        AABB resting=EvaShutdownR30.restBounds(this);if(resting!=null)return resting;
        return stanceBounds(this.getYRot());
    }

    @Override
    public void updateFluidHeightAndDoFluidPushing(java.util.function.Predicate<net.minecraft.world.level.material.FluidState> predicate)
    {
        if(this.isNervLogisticsLocked()||this.isLaunchSequenceActive()||this.hasActiveCarrierMotion()||this.isFirstBattleActive())
        {
            // Rails and restraints own this transform. Vanilla's human-scale
            // fluid scan traversed every voxel of three 60-metre wet airframes
            // each tick even though its current impulse was immediately erased.
            this.forgeFluidTypeHeight.clear();this.fluidHeight.clear();return;
        }
        // Keep the original water/flow calculation whenever any section can
        // contain fluid, including waterlogged blocks. Dry giants need not
        // inspect every voxel of their full-height collision box each tick.
        if(com.projectseele.physics.FluidSectionPresenceR53.empty(this.level(),this.getBoundingBox()))return;
        super.updateFluidHeightAndDoFluidPushing(predicate);
    }

    private AABB stanceBounds(float bodyYaw)
    {
        AABB normal=super.makeBoundingBox();
        if(!this.rifleStanceInitialized||this.getVisualPose()!=VISUAL_NORMAL||this.isFirstBattleActive()||this.isNervLogisticsLocked()||this.isLaunchSequenceActive())return normal;
        float low=Mth.clamp((this.entityData.get(DATA_RIFLE_STANCE)-1)/2,0,1);
        if(low<=.001F)return normal;
        // Actual terminal stance spans about 26 x 60 blocks. A square 48-block
        // footprint blocked walls beside the body and did not describe its length.
        float width=bodyCollisionWidthR30();double halfWidth=Mth.lerp(low,width,Math.max(28F,width))/2D,halfLength=Mth.lerp(low,width,62)/2D;
        double yaw=Math.toRadians(bodyYaw),c=Math.abs(Math.cos(yaw)),s=Math.abs(Math.sin(yaw));
        double x=c*halfWidth+s*halfLength,z=s*halfWidth+c*halfLength;
        return new AABB(this.getX()-x,normal.minY,this.getZ()-z,this.getX()+x,normal.maxY,this.getZ()+z);
    }

    private boolean hasHullTurningRoom(float yaw)
    {
        AABB b=stanceBounds(yaw);
        // Leave lateral clearance for the next movement tick. Deflating the
        // sides admitted a thin wall overlap and vanilla then blocked sliding.
        return this.level().noCollision(this,new AABB(b.minX-.08,b.minY+.02,b.minZ-.08,b.maxX+.08,b.maxY-.02,b.maxZ+.08));
    }

    @Override
    public void onSyncedDataUpdated(java.util.List<SynchedEntityData.DataValue<?>> values)
    {
        super.onSyncedDataUpdated(values);
        if(this.level().isClientSide&&actionSignalClock!=null)
        {
            // SynchedEntityData invokes this after all per-field callbacks.
            // Source counters and phase therefore describe the same packet,
            // including positive first phases and either callback ordering.
            boolean phaseUpdated=values.stream().anyMatch(value->value.id()==DATA_LIVE_ACTION_PHASE.getId());
            actionSignalClock.acceptAction(this.recoveryInputStampR51(),this.entityData.get(DATA_LIVE_ACTION_PHASE),phaseUpdated);
            // R64 (flow): the row's own clock is set by the same packet (a new row's clock is told with its first phase).
            if(phaseUpdated&&this.rowViewR64!=null&&values.stream().noneMatch(EvaRowClockR64::told))
                this.rowViewR64.heard(this.entityData.get(DATA_LIVE_ACTION_PHASE),net.minecraft.Util.getNanos()/5.0e7D);
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key)
    {
        super.onSyncedDataUpdated(key);
        EvaMechanicalFrameR52.onSyncedDataUpdatedR52(this,key);
        if(this.level().isClientSide&&key==DATA_RIFLE_SIGHT_R45&&rifleSightClockR45!=null)
            rifleSightClockR45.accept(this.entityData.get(DATA_RIFLE_SIGHT_R45),false,false);
        if(this.level().isClientSide&&(key==DATA_TV_PERSONNEL_CLOCK_HELD_R44||key==DATA_TV_PERSONNEL_FROZEN_R44))this.clientCarrierFramePendingR35=true;
        if(this.tickCount>0&&EvaShutdownR30.updatesBounds(key))this.refreshDimensions();
        if(this.level().isClientSide&&this.entityData.get(DATA_CARRIER_MOTION_START)!=0
                &&(key==DATA_CARRIER_MOTION_ACTIVE||key==DATA_CARRIER_MOTION_START||key==DATA_CARRIER_FROM_X||key==DATA_CARRIER_FROM_Y||key==DATA_CARRIER_FROM_Z||key==DATA_CARRIER_TO_X||key==DATA_CARRIER_TO_Y||key==DATA_CARRIER_TO_Z))this.clientCarrierFramePendingR35=true;
        if(DATA_RIFLE_STANCE.equals(key)&&rifleSignalTicks!=null)
        {
            this.rifleStanceInitialized=true;this.refreshDimensions();
        }
        if(this.level().isClientSide&&rifleSignalTicks!=null)
        {
            java.util.List<EntityDataAccessor<Float>> keys=java.util.List.of(DATA_RIFLE_CROUCH,DATA_RIFLE_PRONE,DATA_RIFLE_READY,DATA_RIFLE_RECOIL,DATA_RIFLE_GAIT,DATA_RIFLE_MOVE,DATA_RIFLE_RUN,DATA_RIFLE_STANCE);
            int index=keys.indexOf(key);
            if(index>=0){float value=this.entityData.get(keys.get(index));rifleSignalPrevious[index]=this.tickCount<2?value:rifleSignalCurrent[index];rifleSignalCurrent[index]=value;rifleSignalTicks[index]=this.tickCount;if(poseSignalClocks!=null)poseSignalClocks[index].accept(value,index==4,false);}
        }
        if (DATA_LIVE_ACTION_PHASE.equals(key))
        {
            float phase = this.entityData.get(DATA_LIVE_ACTION_PHASE);
            this.clientActionPhasePrevious = phase < this.clientActionPhase
                    ? phase : this.clientActionPhase;
            this.clientActionPhase = phase;
            this.clientActionPhaseTick = this.tickCount;
        }
        if (DATA_CROUCHING.equals(key) || DATA_PRONE.equals(key))
        {
            this.updatePoseDimensions();
            this.clientMeleeStartTick = -1000;
            this.clientSmashStartTick = -1000;
            this.clientKickStartTick = -1000;
        }
        if (DATA_KNIFE_TYPE.equals(key) && this.entityData.get(DATA_KNIFE_TYPE) < 0
                && this.getWeapon() == WEAPON_KNIFE)
        {
            this.clientMeleeStartTick = -1000;
            this.clientSmashStartTick = -1000;
        }
        if (DATA_MELEE_SEQUENCE.equals(key))
        {
            int sequence = this.entityData.get(DATA_MELEE_SEQUENCE);
            if (sequence != this.clientMeleeSequence)
            {
                this.clientMeleeSequence = sequence;
                this.clientMeleeWeapon = this.getWeapon();
                this.clientMeleeLeft = this.entityData.get(DATA_MELEE_LEFT);
                this.clientOrdinaryAttackStage =
                        this.entityData.get(DATA_ORDINARY_ATTACK_STAGE);
                this.clientMeleeStartTick = this.tickCount;
            }
        }
        if (DATA_ORDINARY_ATTACK_STAGE.equals(key))
        {
            // Synched-data callbacks arrive in accessor-id order. The melee
            // sequence precedes this field, so reading the stage only from the
            // sequence callback always lagged one click and dropped the first.
            this.clientOrdinaryAttackStage =
                    this.entityData.get(DATA_ORDINARY_ATTACK_STAGE);
        }
        if (DATA_SMASH_SEQUENCE.equals(key))
        {
            int sequence = this.entityData.get(DATA_SMASH_SEQUENCE);
            if (sequence != this.clientSmashSequence)
            {
                this.clientSmashSequence = sequence;
                this.clientSmashWeapon = this.getWeapon();
                this.clientSmashStartTick = this.tickCount;
            }
        }
        if (DATA_KICK_SEQUENCE.equals(key))
        {
            int sequence = this.entityData.get(DATA_KICK_SEQUENCE);
            if (sequence != this.clientKickSequence)
            {
                this.clientKickSequence = sequence;
                this.clientKickStartTick = this.tickCount;
            }
        }
        if (DATA_JUMP_SEQUENCE.equals(key) && this.level().isClientSide)
        {
            int sequence = this.entityData.get(DATA_JUMP_SEQUENCE);
            if (sequence != this.clientJumpSequence)
            {
                this.clientJumpSequence = sequence;
                this.clientJumpImpulsePending = this.isControlledByLocalInstance();
                this.clientExplicitJumpInProgress = true;
                this.clientExplicitJumpObservedAirborne = false;
                this.clientExplicitJumpAuthorizationTicks =
                        JUMP_BUFFER_TICKS;
                this.clientVisualAirborne = true;
                this.clientVisualAscending = true;
                if (this.getVisualPose() == VISUAL_LIVE_JUMP)
                {
                    ProjectSeele.LOGGER.info("Visual live jump client sequence received sequence={}",
                            sequence);
                }
            }
        }
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move)
    {
        if (!this.hasPassenger(passenger))
        {
            return;
        }
        if (passenger instanceof EntryPlugCarrierEntity plug
                && plug.isLockedToEva())
        {
            var frame = EntryPlugKinematics.lockedTransform(this);
            // Free driving has no logistics producer to publish the capsule
            // stream. A vanilla rider move alone leaves its client seat at
            // the launch outlet while the server pilot follows the body.
            if (!this.level().isClientSide && !this.isNervLogisticsLocked()
                    && !EvaMechanicalFrameR52.active(this))
                plug.setCanonicalTransform(frame);
            Vec3 seated = frame.translation();
            move.accept(passenger, seated.x, seated.y, seated.z);
            return;
        }
        Vec3 seat = this.getPilotCameraSeatPosition(passenger);
        move.accept(passenger, seat.x, seat.y, seat.z);
    }

    /**
     * Camera socket shared by direct legacy riders and the pilot nested inside
     * the persistent entry plug.
     */
    public Vec3 getPilotCameraSeatPosition(Entity passenger)
    {
        return this.getPilotCameraSeatPosition(passenger,1F);
    }

    public Vec3 getPilotCameraSeatPosition(Entity passenger,float partial)
    {
        var reaction=CombatFeelR31.beat(this);
        if(EvaAirTransportR31.active(this)||EvaShutdownR30.displayed(this)||reaction!=null&&(reaction.kind()==CombatFeelR31.DOWN||reaction.kind()==CombatFeelR31.THROWN))
            return EvaBodyPose.opticalEye(this,partial).subtract(0,passenger.getEyeHeight(),0);
        if(this.isFirstBattleActive()&&FirstBattleClip.ready())
            return FirstBattleClip.point(FIRST_BATTLE.spec(this),true,"eye_blocks",FIRST_BATTLE.time(this,partial)).subtract(0,passenger.getEyeHeight(),0);
        if(this.isNervLogisticsLocked()||this.hasActiveCarrierMotion())
        {
            // The transport fixture owns this pose. A walking/rifle optical
            // socket must not introduce motion into a mechanically held EVA.
            Vec3 root=this.hasActiveCarrierMotion()?this.carrierRenderPosition(partial):this.getPosition(partial);
            double yaw=Math.toRadians(this.getYRot()),forward=EvaScale.fromLegacy(1);
            return root.add(-Math.sin(yaw)*forward,EvaScale.fromLegacy(24.63)-passenger.getEyeHeight(),Math.cos(yaw)*forward);
        }
        if(this instanceof EvaPrototypeEntity un&&un.isEyeLaserActive())return EvaUNOptics.eye(un,partial).subtract(0,passenger.getEyeHeight(),0);
        if(this.getWeapon()==WEAPON_RIFLE&&this.isPoweredOn()&&this.getVisualPose()==VISUAL_NORMAL
                &&(!this.isVisuallyAirborneForRender()||EvaGameplayMotionR32.sharedJumpActive(this,partial))&&EvaBodyPose.hasSupportedStances())
            return EvaRifleKinematics.sample(this,partial,this.getAimDirectionForPoseCapture(partial)).eye()
                    .subtract(0,passenger.getEyeHeight(),0);
        // The full-body owner also owns the head during strikes and jumps.
        // Falling back to a fixed standing socket here made first person
        // jump several metres away from the actual rendered optical point.
        if(!(this instanceof EvaPrototypeEntity)&&EvaGameplayMotionR32.sharedBody(this,partial)
                &&EvaGameplayMotionR32.sharedWeapon(this))
            return EvaBodyPose.opticalEye(this,partial).subtract(0,passenger.getEyeHeight(),0);
        if((this.getWeapon()==WEAPON_FISTS||this.getWeapon()==WEAPON_KNIFE)&&this.isPoweredOn()&&this.getVisualPose()==VISUAL_NORMAL&&!this.isVisuallyAirborneForRender()&&!this.hasLiveActionForRender(partial)&&EvaBodyPose.hasTerrainStances())
            return EvaBodyPose.opticalEye(this,partial).subtract(0,passenger.getEyeHeight(),0);
        // At the fixed emplacement the drawn head, the camera and the shot's
        // optical origin are the same solved point.
        if(this.fixedCannonOperatingR52()&&this.getWeapon()==WEAPON_CANNON&&this.isPilotProne()&&this.isPoweredOn()&&!this.isBerserk())
            return EvaBodyPose.opticalEye(this,partial).subtract(0,passenger.getEyeHeight(),0);
        // The pilot rides at the animated rig's head socket. First person sees
        // the same world entity and the same evaluated bones as third person.
        float rad = (float) Math.toRadians(Mth.rotLerp(partial,this.yBodyRotO,this.yBodyRot));
        // All three reviewed Tiger bodies share the same 192-pixel height and
        // semantic rig contract. Keep one eye-socket calculation so Unit-00
        // and Unit-02 cannot fall back to the former SmOd seat coordinates.
        boolean proneView = this.isPilotProne() || this.getVisualPose() == VISUAL_PRONE
                || this.getVisualPose() == VISUAL_CRAWL
                || this.getVisualPose() == VISUAL_PRONE_CANNON
                || this.getVisualPose() == VISUAL_PRONE_KNIFE_CONTACT
                || this.getVisualPose() == VISUAL_PRONE_LANCE_CONTACT
                || this.getVisualPose() == VISUAL_PRONE_RIFLE;
        boolean crouchView = this.isPilotCrouching() || this.getVisualPose() == VISUAL_CROUCH
                || this.getVisualPose() == VISUAL_CROUCH_WALK
                || this.getVisualPose() == VISUAL_CROUCH_KNIFE_CONTACT
                || this.getVisualPose() == VISUAL_CROUCH_LANCE_CONTACT
                || this.getVisualPose() == VISUAL_CROUCH_RIFLE_CONTACT;
        // These coordinates place the camera on the visible face plane rather
        // than at the neck pivot inside the chest shell. Tiger/SmOd's local
        // -Z face direction is entity-forward after rendering, so every stance
        // uses the same positive forward socket convention. Express Y as the
        // desired eye position because Camera adds the player's own eye height
        // after positionRider.
        float crouch=this.getVisualPose()==VISUAL_NORMAL?this.rifleCrouchBlend(partial):crouchView?1:0;
        float prone=this.getVisualPose()==VISUAL_NORMAL?this.rifleProneBlend(partial):proneView?1:0;
        double targetEyeHeight=EvaScale.fromLegacy(Mth.lerp(prone,Mth.lerp(crouch,24.63D,19.70D),7.00D));
        double forward=EvaScale.fromLegacy(Mth.lerp(prone,Mth.lerp(crouch,1D,.8D),12D));
        // A right-shouldered rifle puts its receiver immediately beside the
        // EVA's face. Offset the optical eye toward the left eye by less than
        // one block so the stock sits at the screen edge like a human sight
        // picture instead of covering half the display. This moves only the
        // rider socket; weapon and arms remain the shared world skeleton.
        double lateral = this.getWeapon() == WEAPON_RIFLE
                ? EvaScale.fromLegacy(0.90D) : 0.0D;
        double seatHeight = targetEyeHeight - passenger.getEyeHeight();
        return new Vec3(
                Mth.lerp(partial,this.xo,this.getX()) - Math.sin(rad) * forward + Math.cos(rad) * lateral,
                Mth.lerp(partial,this.yo,this.getY()) + seatHeight,
                Mth.lerp(partial,this.zo,this.getZ()) + Math.cos(rad) * forward + Math.sin(rad) * lateral);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger)
    {
        // Step out at the Unit's feet instead of dropping from plug height.
        float rad = (float) Math.toRadians(this.yBodyRot);
        double dismount = EvaScale.fromLegacy(5.5D);
        return new Vec3(this.getX() + Math.sin(rad) * dismount, this.getY(),
                this.getZ() - Math.cos(rad) * dismount);
    }

    // ----- durability -----

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source)
    {
        return false;
    }

    @Override
    public boolean fireImmune()
    {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distance)
    {
        return false;
    }

    @Override
    public boolean hasExactlyOnePlayerPassenger()
    {
        // A locked capsule makes the canonical EVA the root of the same
        // world-owned ride graph; never move it into a player's RootVehicle.
        return !com.projectseele.world.NervOriginalActorsR52.worldOwnedVehicleR54(this)
                &&super.hasExactlyOnePlayerPassenger();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source)
    {
        return SoundEvents.IRON_GOLEM_DAMAGE;
    }

    @Override
    protected SoundEvent getDeathSound()
    {
        return SoundEvents.IRON_GOLEM_DEATH;
    }

    @Override
    protected float getSoundVolume()
    {
        return 2.5F;
    }

    private void updateClientAnimationSignals()
    {
        if (this.hasActiveCarrierMotion() || this.isNervLogisticsLocked())
        {
            this.clientVisualHorizontalSpeed *= 0.55D;
            this.clientVisualVerticalSpeed *= 0.55D;
            this.clientVisualMoving = false;
            this.clientVisualAirborne = false;
            this.clientVisualAscending = false;
            this.clientVisualRunning = false;
            this.clientVisualRunReleaseTicks = 0;
            this.clientVisualGroundTicks = 2;
            this.clientVisualAirTicks = 0;
            this.clientExplicitJumpInProgress = false;
            this.clientExplicitJumpObservedAirborne = false;
            this.clientExplicitJumpAuthorizationTicks = 0;
            return;
        }
        double dx = this.getX() - this.xo;
        double dy = this.getY() - this.yo;
        double dz = this.getZ() - this.zo;
        double horizontal = Math.sqrt(dx * dx + dz * dz) * 20.0D;
        double vertical = dy * 20.0D;
        if (!Double.isFinite(horizontal) || horizontal > 160.0D)
        {
            horizontal = 0.0D;
        }
        if (!Double.isFinite(vertical) || Math.abs(vertical) > 160.0D)
        {
            vertical = 0.0D;
        }
        double speedGain = horizontal > this.clientVisualHorizontalSpeed
                ? 0.48D : 0.22D;
        this.clientVisualHorizontalSpeed = Mth.lerp(speedGain,
                this.clientVisualHorizontalSpeed, horizontal);
        this.clientVisualVerticalSpeed = Mth.lerp(0.38D,
                this.clientVisualVerticalSpeed, vertical);

        /*
         * Run/walk is a gait, not a one-packet animation trigger.  Keep the
         * chosen run gait authoritative across brief input/data latency and
         * while the chassis still carries run-speed momentum.  The old direct
         * boolean branch could alternate RUN/WALK on consecutive client ticks;
         * GeckoLib then restarted the 0.8 s loop before the second footfall.
         */
        if (this.hasVisualRunIntent())
        {
            this.clientVisualRunning = true;
            this.clientVisualRunReleaseTicks = 6;
        }
        else if (this.clientVisualRunning)
        {
            if (this.clientVisualHorizontalSpeed >= 10.25D)
            {
                this.clientVisualRunReleaseTicks = 6;
            }
            else if (this.clientVisualRunReleaseTicks > 0)
            {
                this.clientVisualRunReleaseTicks--;
            }
            else
            {
                this.clientVisualRunning = false;
            }
        }

        // Hysteresis prevents stair edges and one late position packet from
        // toggling idle/walk every other client tick.
        if(!this.groundGaitTravelR64(this.clientVisualHorizontalSpeed))this.clientVisualMoving=false;
        else if (this.clientVisualMoving)
        {
            if (this.clientVisualHorizontalSpeed < 0.16D)
            {
                this.clientVisualMoving = false;
            }
        }
        else if (this.clientVisualHorizontalSpeed > 0.42D)
        {
            this.clientVisualMoving = true;
        }

        if (this.onGround())
        {
            this.clientVisualGroundTicks++;
            this.clientVisualAirTicks = 0;
            if (this.clientExplicitJumpInProgress
                    && this.clientExplicitJumpObservedAirborne
                    && this.clientVisualGroundTicks
                            >= (this.clientVisualMoving ? 1 : 2))
            {
                this.clientExplicitJumpInProgress = false;
                this.clientExplicitJumpObservedAirborne = false;
                this.clientExplicitJumpAuthorizationTicks = 0;
                this.clientVisualAirborne = false;
                this.clientVisualAscending = false;
            }
            else if (this.clientExplicitJumpInProgress)
            {
                this.clientVisualAirborne = true;
                if (!this.clientExplicitJumpObservedAirborne
                        && this.clientExplicitJumpAuthorizationTicks > 0)
                {
                    this.clientExplicitJumpAuthorizationTicks--;
                }
                if (!this.clientExplicitJumpObservedAirborne
                        && this.clientExplicitJumpAuthorizationTicks <= 0)
                {
                    this.clientExplicitJumpInProgress = false;
                    this.clientVisualAirborne = false;
                    this.clientVisualAscending = false;
                }
            }
            else
            {
                this.clientVisualAirborne = false;
                this.clientVisualAscending = false;
            }
        }
        else
        {
            if (this.clientVisualAirTicks == 0)
            {
                this.clientAirborneStartY = this.getY();
            }
            this.clientVisualAirTicks++;
            this.clientVisualGroundTicks = 0;
            if (this.clientExplicitJumpInProgress)
            {
                this.clientExplicitJumpObservedAirborne = true;
                this.clientVisualAirborne = true;
                if (this.clientVisualAscending
                        && this.clientVisualVerticalSpeed < -0.15D)
                {
                    // A jump has one apex. Interpolation may wobble around
                    // zero, but FALL must never flip back into JUMP.
                    this.clientVisualAscending = false;
                }
            }
            else
            {
                double drop = this.clientAirborneStartY - this.getY();
                boolean confirmedFall = this.clientVisualAirTicks
                        >= PASSIVE_FALL_CONFIRM_TICKS
                        && (drop >= PASSIVE_FALL_MIN_DROP
                        || this.clientVisualAirTicks
                                >= PASSIVE_FALL_SPEED_CONFIRM_TICKS
                        && this.clientVisualVerticalSpeed
                                <= PASSIVE_FALL_MIN_SPEED);
                // R64 (M2): a Unit the planted model walks is off the ground from terrace to terrace as it runs
                // down a slope, for longer and further than this takes for a fall. Drawn as falling it went
                // between the falling pose and its run seven times down a slope of 130 blocks, the pelvis 7
                // blocks up and down with each change. It begins to fall only where no ground is within a step
                // under it. (Begins: a Unit that is falling goes on falling until it lands. Asked every tick, a
                // Unit dropped from a height stopped falling 24 blocks over the ground and was drawn standing on
                // it, 40 blocks down in a frame, while its box came down the rest of the way.)
                if (confirmedFall && !this.clientVisualAirborne && EvaMotionModelR64.walks(this)
                        && this.groundUnderR64(EvaMotionModelR64.FALL_GROUND))
                    confirmedFall = false;
                this.clientVisualAirborne = confirmedFall;
                this.clientVisualAscending = false;
            }
        }
    }

    private boolean visuallyMoving(AnimationState<EvaUnit01Entity> state)
    {
        return this.level().isClientSide
                ? this.clientVisualMoving : state.isMoving();
    }

    /** Tiny position corrections on irregular support do not start a mounted gait with the keys released. */
    public boolean groundGaitTravelR64(double blocksPerSecond)
    {
        if(blocksPerSecond>2||!(this.getPilotEntity() instanceof Player pilot))return true;
        if(this.level().isClientSide&&!pilot.isLocalPlayer())return this.entityData.get(DATA_RIFLE_MOVE)>.05F;
        return Math.abs(pilot.xxa)>.01F||Math.abs(pilot.zza)>.01F;
    }

    public boolean isVisuallyMovingForRender()
    {
        return this.level().isClientSide
                ? this.clientVisualMoving
                : this.getDeltaMovement().horizontalDistanceSqr() > 0.0004D;
    }

    public double visualHorizontalSpeedForRender()
    {
        return this.level().isClientSide
                ? this.clientVisualHorizontalSpeed
                : this.getDeltaMovement().horizontalDistance() * 20.0D;
    }

    public double visualVerticalSpeedForRender()
    {
        return this.visualVerticalSpeed();
    }

    public boolean isVisuallyAirborneForRender()
    {
        return this.visuallyAirborne();
    }

    /** R64 (M2): the rise of the ground ahead of the body over the run to it, eased over a few ticks (up positive). */
    private float slopeAheadR64;
    private final double[] slopeTrailXR64=new double[6],slopeTrailZR64=new double[6];
    private int slopeTrailAtR64;
    /** R64 (M2), server: the body stood on something at the end of the last move its pilot's side reported. */
    private boolean replaySupportedR64;
    /** Review only: what the slope ahead is read as and what it leaves of the speed, every half second. */
    private static final boolean SLOPE_DIAG_R64=Boolean.getBoolean("projectseele.plantedDiagR64");

    /**
     * The rise of the ground from under the body to a little ahead of it, the way it is going, over the run
     * between: 0 standing, with no ground at either place, or where what is there is a ledge or a drop and not a
     * slope. (From under the body and not from its own height: its box rests on the terrace under its leading
     * edge, half its depth up the slope already, and read from there a slope of one in one came to 0.3.)
     */
    private float slopeProbeR64()
    {
        // The way it has gone over the last six ticks. (Its velocity is no guide: the side that drives the body
        // keeps none between ticks.)
        int at=this.slopeTrailAtR64=(this.slopeTrailAtR64+1)%this.slopeTrailXR64.length;
        double goneX=this.getX()-this.slopeTrailXR64[at],goneZ=this.getZ()-this.slopeTrailZR64[at];
        this.slopeTrailXR64[at]=this.getX();this.slopeTrailZR64[at]=this.getZ();
        double flat=Math.hypot(goneX,goneZ);
        if(flat<.3D||flat>120D)return 0;
        double run=EvaMotionModelR64.SLOPE_AHEAD;
        double here=this.groundAtR64(this.getX(),this.getZ()),ahead=this.groundAtR64(this.getX()+goneX/flat*run,this.getZ()+goneZ/flat*run);
        if(Double.isNaN(here)||Double.isNaN(ahead))return 0;
        double slope=(ahead-here)/run;
        return Math.abs(slope)>EvaMotionModelR64.SLOPE_MOST?0:(float)slope;
    }

    /** The ground the body could stand on at a place, within 30 blocks of its own height; NaN with none. */
    private double groundAtR64(double x,double z)
    {
        Vec3 from=new Vec3(x,this.getY()+30,z),to=new Vec3(x,this.getY()-30,z);
        for(int i=0;i<6;i++)
        {
            var hit=this.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
            if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK||i==0&&hit.getLocation().y>this.getY()+29.5)return Double.NaN;
            BlockPos pos=hit.getBlockPos();BlockState state=this.level().getBlockState(pos);
            if(!EvaObstacleCollision.ignores(this,state,pos,state.getCollisionShape(this.level(),pos,net.minecraft.world.phys.shapes.CollisionContext.of(this))))
                return hit.getLocation().y;
            from=new Vec3(x,pos.getY()-.001,z);
        }
        return Double.NaN;
    }

    /** -Dprojectseele.edgeBackR64=false: a Unit left standing over an edge stays there, as up to M2. */
    private static final boolean EDGE_BACK_R64=!"false".equals(System.getProperty("projectseele.edgeBackR64"));

    /**
     * R64 (M3): 1 standing with the toes of either foot over a drop of more than EDGE_DROP blocks and the heels
     * on the ground, -1 with the heels over one and the toes on the ground, 0 otherwise. (A slope of one in one
     * falls 5.5 blocks under the toes, a kerb less than the drop asked for: neither is an edge.)
     */
    private int edgeR64()
    {
        if(!this.onGround())return 0;
        float radians=this.yBodyRot*Mth.DEG_TO_RAD;
        double fx=-Mth.sin(radians),fz=Mth.cos(radians),lx=Mth.cos(radians),lz=Mth.sin(radians);
        boolean front=false,back=false;
        for(int side=-1;side<=1;side+=2)
        {
            double sx=this.getX()+lx*side*EvaMotionModelR64.EDGE_HALF,sz=this.getZ()+lz*side*EvaMotionModelR64.EDGE_HALF;
            front|=this.dropAtR64(sx+fx*EvaMotionModelR64.EDGE_TOE,sz+fz*EvaMotionModelR64.EDGE_TOE);
            back|=this.dropAtR64(sx-fx*EvaMotionModelR64.EDGE_HEEL,sz-fz*EvaMotionModelR64.EDGE_HEEL);
        }
        return front&&!back?1:back&&!front?-1:0;
    }

    /** Nothing to stand on at a place from a little over the feet's level down to EDGE_DROP under it. */
    private boolean dropAtR64(double x,double z)
    {
        Vec3 from=new Vec3(x,this.getY()+1.5,z),to=new Vec3(x,this.getY()-EvaMotionModelR64.EDGE_DROP,z);
        return this.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this)).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** Any block the body could stand on within this far under its box. */
    private boolean groundUnderR64(double depth)
    {
        AABB box=this.getBoundingBox();
        return this.level().getBlockCollisions(this,new AABB(box.minX+1,box.minY-depth,box.minZ+1,box.maxX-1,box.minY,box.maxZ-1)).iterator().hasNext();
    }

    private boolean visuallyAirborne()
    {
        return this.level().isClientSide
                ? this.clientVisualAirborne
                : this.explicitJumpInProgress || this.wasAirborne;
    }

    private double visualVerticalSpeed()
    {
        return this.level().isClientSide
                ? this.clientVisualVerticalSpeed
                : this.getDeltaMovement().y * 20.0D;
    }

    // ----- GeckoLib -----

    private double locomotionAnimationSpeed()
    {
        if (this.getVisualPose() != VISUAL_NORMAL || this.getActivationTicks() > 0
                || this.isCrucified() || this.visuallyAirborne())
        {
            return 1.0D;
        }
        Vec3 motion = this.getDeltaMovement();
        double blocksPerSecond = this.level().isClientSide
                ? this.clientVisualHorizontalSpeed
                : Math.sqrt(motion.x * motion.x + motion.z * motion.z) * 20.0D;
        if (blocksPerSecond < 0.05D)
        {
            return 1.0D;
        }
        double speed;
        if (this.isPilotProne())
        {
            speed = blocksPerSecond * CRAWL_CYCLE_SECONDS / CRAWL_STRIDE_BLOCKS;
        }
        else if (this.isPilotCrouching())
        {
            speed = blocksPerSecond * CROUCH_CYCLE_SECONDS / CROUCH_STRIDE_BLOCKS;
        }
        else if (this.isVisualRunRequested())
        {
            speed = blocksPerSecond * RUN_CYCLE_SECONDS / RUN_STRIDE_BLOCKS
                    * RUN_CADENCE_GAIN;
        }
        else
        {
            speed = blocksPerSecond * WALK_CYCLE_SECONDS / WALK_STRIDE_BLOCKS
                    * WALK_CADENCE_GAIN;
        }
        return Mth.clamp(speed, 0.45D, 1.35D);
    }


    private PlayState continueBaseAnimation(
            AnimationState<EvaUnit01Entity> state, RawAnimation animation,
            int selection)
    {
        if (this.level().isClientSide
                && selection != this.clientBaseAnimationSelection)
        {
            this.clientBaseAnimationSelection = selection;
            ProjectSeele.LOGGER.info(
                    "EVA base animation selection: eva={} selection={} sprint={} moving={} airborne={} speed={} pose={}",
                    this.getId(), selection, this.isVisualRunRequested(),
                    this.clientVisualMoving, this.clientVisualAirborne,
                    this.clientVisualHorizontalSpeed, this.getVisualPose());
        }
        return state.isCurrentAnimation(animation)
                ? PlayState.CONTINUE : state.setAndContinue(animation);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers)
    {
        controllers.add(new AnimationController<>(this, "base", 2, state ->
        {
            if (this.isCrucified())
            {
                return state.setAndContinue(ANIM_CRUCIFIED);
            }
            // Cage restraint, plug insertion, carrier transfer and launch
            // ascent all keep one inert airframe silhouette.  The pilot may
            // see the activation sequence in the capsule, but the full body
            // cannot jump to a combat/aim pose before surface release.
            if (this.isNervLogisticsLocked())
            {
                return state.setAndContinue(ANIM_DORMANT);
            }
            if (this.isBerserk())
            {
                return state.setAndContinue(this.visuallyMoving(state)
                        ? ANIM_BERSERK_RUN : ANIM_IDLE);
            }
            switch (this.getVisualPose())
            {
                case VISUAL_IDLE -> { return state.setAndContinue(ANIM_VISUAL_IDLE); }
                case VISUAL_WALK_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_WALK); }
                case VISUAL_RUN_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_RUN); }
                case VISUAL_JUMP -> { return state.setAndContinue(ANIM_VISUAL_JUMP); }
                case VISUAL_FALL -> { return state.setAndContinue(ANIM_VISUAL_FALL); }
                case VISUAL_CROUCH_WALK -> { return state.setAndContinue(ANIM_VISUAL_CROUCH_WALK); }
                case VISUAL_CRAWL -> { return state.setAndContinue(ANIM_VISUAL_CRAWL); }
                case VISUAL_KNIFE_READY -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_READY); }
                case VISUAL_LANCE_READY -> { return state.setAndContinue(ANIM_VISUAL_LANCE_READY); }
                case VISUAL_KNIFE_WINDUP -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_WINDUP); }
                case VISUAL_KNIFE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_CONTACT); }
                case VISUAL_KNIFE_RECOVERY -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_RECOVERY); }
                case VISUAL_CROUCH -> { return state.setAndContinue(ANIM_CROUCH); }
                case VISUAL_PRONE -> { return state.setAndContinue(ANIM_PRONE); }
                case VISUAL_LANCE_WINDUP -> { return state.setAndContinue(ANIM_VISUAL_LANCE_WINDUP); }
                case VISUAL_LANCE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_LANCE_CONTACT); }
                case VISUAL_LANCE_RECOVERY -> { return state.setAndContinue(ANIM_VISUAL_LANCE_RECOVERY); }
                case VISUAL_CANNON -> { return state.setAndContinue(ANIM_VISUAL_CANNON); }
                case VISUAL_PRONE_CANNON -> { return state.setAndContinue(ANIM_PRONE); }
                case VISUAL_RIFLE -> { return state.setAndContinue(ANIM_VISUAL_RIFLE); }
                case VISUAL_CROUCH_KNIFE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_CROUCH_KNIFE_CONTACT); }
                case VISUAL_PRONE_KNIFE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_PRONE_KNIFE_CONTACT); }
                case VISUAL_CROUCH_LANCE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_CROUCH_LANCE_CONTACT); }
                case VISUAL_PRONE_LANCE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_PRONE_LANCE_CONTACT); }
                case VISUAL_N2_READY -> { return state.setAndContinue(ANIM_VISUAL_N2_READY); }
                case VISUAL_RIFLE_WALK_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_RIFLE_WALK_CONTACT); }
                case VISUAL_CROUCH_RIFLE_CONTACT -> { return state.setAndContinue(ANIM_VISUAL_CROUCH_RIFLE_CONTACT); }
                case VISUAL_PRONE_RIFLE -> { return state.setAndContinue(ANIM_VISUAL_PRONE_RIFLE); }
                case VISUAL_LIVE_MELEE -> { return state.setAndContinue(ANIM_VISUAL_IDLE); }
                case VISUAL_LIVE_KNIFE -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_READY); }
                case VISUAL_LIVE_LANCE -> { return state.setAndContinue(ANIM_VISUAL_LANCE_READY); }
                case VISUAL_LIVE_RIFLE -> { return state.setAndContinue(ANIM_VISUAL_RIFLE); }
                case VISUAL_LIVE_KNIFE_HEAVY -> { return state.setAndContinue(ANIM_VISUAL_KNIFE_READY); }
                case VISUAL_LIVE_JUMP -> { return state.setAndContinue(ANIM_JUMP); }
                default -> { }
            }
            if (!this.isPoweredOn())
            {
                return this.continueBaseAnimation(state, ANIM_DORMANT, 1);
            }
            if (this.getActivationTicks() > 0)
            {
                return this.continueBaseAnimation(state, ANIM_ACTIVATION, 2);
            }
            // Stance changes resize the hitbox and can leave the Unit one
            // frame off the ground. Keep the requested pose authoritative so
            // PRONE never flashes back to an upright jump/fall animation.
            if (this.isPilotProne())
            {
                return state.setAndContinue(this.visuallyMoving(state)
                        ? ANIM_CRAWL : ANIM_PRONE);
            }
            if (this.isPilotCrouching())
            {
                return state.setAndContinue(this.visuallyMoving(state)
                        ? ANIM_CROUCH_WALK : ANIM_CROUCH);
            }
            if (this.visuallyAirborne())
            {
                boolean ascending = this.level().isClientSide
                        ? this.clientVisualAscending
                        : this.visualVerticalSpeed() > 0.35D;
                return this.continueBaseAnimation(state,
                        ascending ? ANIM_JUMP : ANIM_FALL,
                        ascending ? 3 : 4);
            }
            if (this.visuallyMoving(state))
            {
                boolean running = this.isVisualRunRequested();
                return this.continueBaseAnimation(state,
                        running ? ANIM_RUN : ANIM_WALK,
                        running ? 5 : 6);
            }
            return this.continueBaseAnimation(state, ANIM_IDLE, 7);
        }).setAnimationSpeedHandler(entity -> entity.locomotionAnimationSpeed()));
        controllers.add(new AnimationController<>(this, "arms", 3, state ->
        {
            if (this.isCrucified() || this.isBerserk()
                    || this.isNervLogisticsLocked()
                    || !this.isPoweredOn())
            {
                return PlayState.STOP;
            }
            if (this.isShieldBraced())
            {
                return state.setAndContinue(ANIM_SHIELD_BRACE);
            }
            if (this.getWeapon() == WEAPON_N2
                    && !this.isPilotProne()
                    && this.getVisualPose() == VISUAL_NORMAL)
            {
                return state.setAndContinue(ANIM_N2_READY);
            }
            if (this.getWeapon() == WEAPON_KNIFE
                    && this.getVisualPose() == VISUAL_NORMAL)
            {
                return state.setAndContinue(this.isPilotProne()
                        ? ANIM_PRONE_KNIFE_READY : ANIM_KNIFE_READY);
            }
            if ((this.getWeapon() == WEAPON_CANNON || this.getWeapon() == WEAPON_RIFLE)
                    && (this.isPilotProne() || this.getVisualPose() == VISUAL_PRONE_CANNON))
            {
                return state.setAndContinue(this.getWeapon() == WEAPON_RIFLE
                        ? ANIM_PRONE_RIFLE_AIM : ANIM_PRONE_AIM);
            }
            if (this.getWeapon() == WEAPON_LANCE
                    && this.getVisualPose() == VISUAL_NORMAL)
            {
                return state.setAndContinue(this.isPilotProne()
                        ? ANIM_PRONE_LANCE_READY : ANIM_LANCE_CARRY);
            }
            if ((this.getWeapon() == WEAPON_CANNON || this.getWeapon() == WEAPON_RIFLE)
                    && !this.isPilotProne()
                    && this.getVisualPose() == VISUAL_NORMAL)
            {
                return state.setAndContinue(this.getWeapon() == WEAPON_RIFLE
                        ? ANIM_RIFLE_AIM : ANIM_AIM);
            }
            return PlayState.STOP;
        }));
        controllers.add(new AnimationController<>(this, "strike", 3, state ->
        {
            var trigger=state.getController().getTriggeredAnimation();
            boolean fast=trigger!=null&&java.util.List.of(ANIM_MELEE,ANIM_MELEE_LEFT,ANIM_KNIFE,ANIM_KNIFE_LEFT,
                    ANIM_KNIFE_HEAVY,ANIM_LANCE_THRUST,ANIM_PRONE_MELEE,ANIM_PRONE_MELEE_LEFT,ANIM_PRONE_KNIFE,
                    ANIM_PRONE_KNIFE_HEAVY,ANIM_PRONE_LANCE_THRUST,ANIM_CROUCH_MELEE,ANIM_CROUCH_MELEE_LEFT,
                    ANIM_CROUCH_KNIFE,ANIM_CROUCH_KNIFE_HEAVY,ANIM_CROUCH_LANCE_THRUST,ANIM_STOMP).contains(trigger);
            state.getController().setAnimationSpeed(fast?MELEE_RATE_R43:1);
            if (this.isCrucified() || this.isNervLogisticsLocked()
                    || !this.isPoweredOn())
            {
                state.getController().stop();
                return PlayState.STOP;
            }
            if (ANIM_LAND.equals(
                    state.getController().getTriggeredAnimation())
                    && this.isVisuallyMovingForRender())
            {
                state.getController().stop();
                return PlayState.STOP;
            }
            // receiveTriggeredAnimations asks GeckoLib to consult this
            // predicate during a trigger. Returning STOP unconditionally
            // cancelled every melee/knife/lance clip on its first frame.
            return state.getController().isPlayingTriggeredAnimation()
                    ? PlayState.CONTINUE : PlayState.STOP;
        })
                .triggerableAnim("melee", ANIM_MELEE)
                .triggerableAnim("melee_left", ANIM_MELEE_LEFT)
                .triggerableAnim("knife", ANIM_KNIFE)
                .triggerableAnim("knife_left", ANIM_KNIFE_LEFT)
                .triggerableAnim("knife_heavy", ANIM_KNIFE_HEAVY)
                .triggerableAnim("lance_thrust", ANIM_LANCE_THRUST)
                .triggerableAnim("prone_melee", ANIM_PRONE_MELEE)
                .triggerableAnim("prone_melee_left", ANIM_PRONE_MELEE_LEFT)
                .triggerableAnim("prone_knife", ANIM_PRONE_KNIFE)
                .triggerableAnim("prone_knife_heavy", ANIM_PRONE_KNIFE_HEAVY)
                .triggerableAnim("prone_lance_thrust", ANIM_PRONE_LANCE_THRUST)
                .triggerableAnim("prone_smash", ANIM_PRONE_SMASH)
                .triggerableAnim("crouch_melee", ANIM_CROUCH_MELEE)
                .triggerableAnim("crouch_melee_left", ANIM_CROUCH_MELEE_LEFT)
                .triggerableAnim("crouch_knife", ANIM_CROUCH_KNIFE)
                .triggerableAnim("crouch_knife_heavy", ANIM_CROUCH_KNIFE_HEAVY)
                .triggerableAnim("crouch_lance_thrust", ANIM_CROUCH_LANCE_THRUST)
                .triggerableAnim("crouch_smash", ANIM_CROUCH_SMASH)
                .triggerableAnim("smash", ANIM_SMASH)
                .triggerableAnim("cannon_fire", ANIM_CANNON_FIRE)
                .triggerableAnim("prone_cannon_fire", ANIM_PRONE_CANNON_FIRE)
                .triggerableAnim("rifle_fire", ANIM_RIFLE_FIRE)
                .triggerableAnim("prone_rifle_fire", ANIM_PRONE_RIFLE_FIRE)
                .triggerableAnim("takeoff", ANIM_TAKEOFF)
                .triggerableAnim("land", ANIM_LAND)
                .triggerableAnim("stomp", ANIM_STOMP)
                .triggerableAnim("berserk_roar", ANIM_BERSERK_ROAR)
                .triggerableAnim("berserk_claw_r", ANIM_BERSERK_CLAW_R)
                .triggerableAnim("berserk_claw_l", ANIM_BERSERK_CLAW_L)
                .triggerableAnim("berserk_pounce", ANIM_BERSERK_POUNCE)
                .receiveTriggeredAnimations());
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache()
    {
        return this.geoCache;
    }

    /** Client helper for smooth HUD/FOV: 0..1 charge with partial ticks. */
    public float chargeProgress()
    {
        return Mth.clamp(this.getCannonCharge() / (float) SeeleConfig.CANNON_CHARGE_TICKS.get(), 0.0F, 1.0F);
    }
}
