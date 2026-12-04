package com.projectseele.entity;

import com.projectseele.fx.AtFieldFX;
import com.projectseele.fx.CrossExplosionFX;
import com.projectseele.network.ClientboundNukeFxPacket;
import com.projectseele.network.SeeleNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Third Angel: a close-range giant that ends the fight with a cross-shaped self-destruction. */
public class SachielEntity extends Monster implements Angel, GeoEntity, SiegeAnchorAware, FirstBattleSignals.Actor
{
    private static final FirstBattleSignals.SignalSet FIRST_BATTLE=new FirstBattleSignals.SignalSet(SachielEntity.class);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> FIELD=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> STRIKE_AGE=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> STRIKE_MODE=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<org.joml.Vector3f> STRIKE_AIM=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.VECTOR3);
    private static final net.minecraft.network.syncher.EntityDataAccessor<CompoundTag> STRIKE_FROM=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG);
    private final EvaPoseSignalClock strikeClock=new EvaPoseSignalClock();private boolean strikeHit;private LivingEntity strikeTarget;
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> ARMOR_BEAM_AGE_R52=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<org.joml.Vector3f> ARMOR_BEAM_AIM_R52=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.VECTOR3);
    private final EvaPoseSignalClock armorBeamClockR52=new EvaPoseSignalClock();
    /** R66: arms drawn in and box narrowed for the march down a street (SachielSqueezeR66). */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> SQUEEZE_R66=net.minecraft.network.syncher.SynchedEntityData.defineId(SachielEntity.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private boolean squeezedR66;private float squeezeR66,squeezeBeforeR66;
    public boolean isSqueezedR66(){return squeezedR66;}
    /** Server: fold or free the arms; the box changes with it on both sides. */
    public void setSqueezedR66(boolean folded)
    {if(level().isClientSide||folded==squeezedR66)return;squeezedR66=folded;entityData.set(SQUEEZE_R66,folded);refreshDimensions();}
    public float squeezeWeightR66(float partial){return SachielSqueezeR66.weight(squeezeBeforeR66,squeezeR66,partial);}
    @Override public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose)
    {var full=super.getDimensions(pose);return squeezedR66?net.minecraft.world.entity.EntityDimensions.scalable(SachielSqueezeR66.FOLDED_WIDTH,full.height):full;}
    public boolean isArmorBeamR52(){return entityData.get(ARMOR_BEAM_AGE_R52)>=0;}
    public float armorBeamAgeR52(float partial){return level().isClientSide?armorBeamClockR52.sample(FirstBattleSignals.clientFrameTime()):entityData.get(ARMOR_BEAM_AGE_R52);}
    public Vec3 armorBeamAimR52(){return new Vec3(entityData.get(ARMOR_BEAM_AIM_R52));}
    public boolean beginArmorBeamR52(Vec3 aim)
    {
        if(level().isClientSide||aim==null||!Double.isFinite(aim.lengthSqr())||isArmorBeamR52()||isStrikeActive()||isFirstBattleActive()||isSelfDestructing()||meleeRecovery>0||CombatFeelR31.restrained(this)||!SachielGameplayMotionR32.ready())return false;
        entityData.set(ARMOR_BEAM_AIM_R52,aim.toVector3f());entityData.set(ARMOR_BEAM_AGE_R52,0);getNavigation().stop();playSound(com.projectseele.registry.ModSounds.BEAM_CHARGE.get(),3F,1.62F);return true;
    }
    public void cancelArmorBeamR52(){if(isArmorBeamR52()){entityData.set(ARMOR_BEAM_AGE_R52,-1);meleeRecovery=Math.max(meleeRecovery,8);}}
    private float committedStrikeYaw;
    private int strikeChoice,meleeRecovery;
    private float strikeAdvance;
    /** R66 phase F: the strike's contact radius, and how far from the body a hand or arm lance can reach (shoulder 54 up, hand 26.5 out, lance 38 on). */
    private static final double STRIKE_RADIUS=1.1,STRIKE_REACH=80;
    private final AngelCableCutsR66 cableCuts=new AngelCableCutsR66("Sachiel");
    /** The Angel's cable cuts, for the plate attack's armour beam (SurfaceAngelAssaultR52). */
    public AngelCableCutsR66 cableCutsR66(){return cableCuts;}
    private static String strikeName(int mode)
    {return switch(mode){case SachielStrike.JAB->"jab";case SachielStrike.PILE->"arm lance";case SachielStrike.HOOK->"hook";case SachielStrike.OVERHEAD->"overhead";case SachielStrike.SHOVE->"shove";case SachielStrike.STOMP->"stomp";default->"strike";};}
    public boolean isStrikeActive(){return entityData.get(STRIKE_AGE)>=0;}
    public boolean isSelfDestructing(){return selfDestructTicks>=0;}
    public int strikeMode(){return entityData.get(STRIKE_MODE);}
    public float strikeAge(float partial){return level().isClientSide?strikeClock.sample(FirstBattleSignals.clientFrameTime()):entityData.get(STRIKE_AGE);}
    public Vec3 strikeAim(){return new Vec3(entityData.get(STRIKE_AIM));}
    public CompoundTag strikeEntryR36(){return entityData.get(STRIKE_FROM);}
    public boolean strikeReadyR34(){return meleeRecovery<=0;}
    public boolean lastStrikeConnectedR36(){return strikeHit;}
    @Override public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(key.equals(STRIKE_AGE)&&strikeClock!=null&&level().isClientSide)strikeClock.accept(entityData.get(STRIKE_AGE),false,true);if(key.equals(ARMOR_BEAM_AGE_R52)&&armorBeamClockR52!=null&&level().isClientSide)armorBeamClockR52.accept(entityData.get(ARMOR_BEAM_AGE_R52),false,true);
        if(key.equals(SQUEEZE_R66)&&level().isClientSide&&squeezedR66!=entityData.get(SQUEEZE_R66)){squeezedR66=entityData.get(SQUEEZE_R66);refreshDimensions();}}
    @Override public boolean doHurtTarget(net.minecraft.world.entity.Entity entity)
    {
        if(!(entity instanceof LivingEntity living))return false;
        int[] pattern={SachielStrike.JAB,SachielStrike.HOOK,SachielStrike.SHOVE,SachielStrike.OVERHEAD,SachielStrike.HOOK};
        int mode=pattern[strikeChoice%pattern.length];
        if(SachielGameplayMotionR32.ready())
        {
            var reaction=CombatFeelR31.beat(living);
            boolean low=living instanceof EvaUnit01Entity eva&&eva.isPilotProne()||reaction!=null&&(reaction.kind()==CombatFeelR31.DOWN||reaction.kind()==CombatFeelR31.THROWN);
            if(low&&distanceTo(living)<25)mode=SachielStrike.STOMP;
            else if(distanceTo(living)<17&&strikeChoice%2==0)mode=SachielStrike.SHOVE;
            else if(distanceTo(living)>31&&spearCooldown<=15)mode=SachielStrike.PILE;
        }
        return beginStrike(living,mode);
    }
    public void cancelStrikeR31()
    {if(isStrikeActive()){entityData.set(STRIKE_AGE,-1);strikeTarget=null;strikeHit=false;meleeRecovery=Math.max(meleeRecovery,6);}getNavigation().stop();}
    /** -Dprojectseele.sachielBreakSmoothR63=false, review only: a strike broken off drops to the standing pose at once, to measure against. */
    private static final boolean BREAK_SMOOTH_R63=!"false".equals(System.getProperty("projectseele.sachielBreakSmoothR63"));
    /**
     * R63: calls off a strike of its own to step away. A strike knocked out of its hands (cancelStrikeR31) is taken
     * over by the reaction to the blow; one it gives up itself is let down from where the wind-up had brought the
     * body, as at the end of a strike. Given up without that, a raised arm dropped to the standing pose in a frame.
     */
    public void callOffStrikeR63()
    {
        if(level().isClientSide||!isStrikeActive())return;
        if(BREAK_SMOOTH_R63&&SachielGameplayMotionR32.naturalRecovery())
        {
            var release=EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0));
            release.putLong("r40_release_at",level().getGameTime());release.putFloat("r40_release_yaw",getYRot());
            release.putDouble("r40_release_x",getX());release.putDouble("r40_release_z",getZ());entityData.set(STRIKE_FROM,release);
        }
        cancelStrikeR31();
    }
    /**
     * R63: gives up a strike it has begun for another at once, with none of the pause a strike that is called off
     * leaves behind. For the answer to a Unit's blow, while its own is still in the wind-up.
     */
    public boolean breakIntoR63(LivingEntity target,int mode)
    {
        // Everything beginStrike asks for but the free arm, before the strike in hand is given up for it.
        if(level().isClientSide||!isStrikeActive()||isFirstBattleActive()||!target.isAlive()||meleeRecovery>0||CombatFeelR31.restrained(this))return false;
        // The new strike starts from where the old one has brought the body, read while the old one still holds
        // it: read after it was given up, that was the standing pose, and a raised arm dropped to it in a frame.
        var from=BREAK_SMOOTH_R63&&SachielGameplayMotionR32.phrases()?EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0)):null;
        entityData.set(STRIKE_AGE,-1);strikeTarget=null;strikeHit=false;
        if(!beginStrike(target,mode))return false;
        if(from!=null)entityData.set(STRIKE_FROM,from);
        return true;
    }
    /**
     * R64: the jab that gets in ahead of a Unit's heavy blow does not wait for Sachiel's own recovery. It comes
     * out of the rest of a strike that has been thrown (after its contact; not out of a jab) or out of the pause
     * that follows one. Sachiel is in one or the other nearly all the time it is not winding up: asked for a jab
     * at every heavy blow it threw 10 of 17, and with the dice as they are 2 of the 8 it rolled.
     */
    public boolean jabOutOfRecoveryR64(LivingEntity target)
    {
        if(level().isClientSide||isFirstBattleActive()||!target.isAlive()||CombatFeelR31.restrained(this))return false;
        if(isStrikeActive())
        {
            // Still to be thrown, or being thrown: that is no recovery.
            if(strikeMode()==SachielStrike.JAB||entityData.get(STRIKE_AGE)<=SachielStrike.contactEnd(strikeMode()))return false;
        }
        else if(meleeRecovery<=0)return false;
        var from=BREAK_SMOOTH_R63&&SachielGameplayMotionR32.phrases()?EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0)):null;
        entityData.set(STRIKE_AGE,-1);strikeTarget=null;strikeHit=false;meleeRecovery=0;
        if(!beginStrike(target,SachielStrike.JAB))return false;
        if(from!=null)entityData.set(STRIKE_FROM,from);
        return true;
    }
    /**
     * R64 (M5): the next strike of a string. It comes out of the rest of the strike before it (once that has been
     * thrown) or out of the pause that follows one, from the pose the body is in; with the arm free it is begun
     * as any strike.
     */
    public boolean followStrikeR64(LivingEntity target,int mode)
    {
        if(level().isClientSide||isFirstBattleActive()||!target.isAlive()||CombatFeelR31.restrained(this))return false;
        if(isStrikeActive())
        {
            if(entityData.get(STRIKE_AGE)<=SachielStrike.contactEnd(strikeMode()))return false;
        }
        else if(meleeRecovery<=0)return beginStrike(target,mode);
        var from=BREAK_SMOOTH_R63&&SachielGameplayMotionR32.phrases()?EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0)):null;
        entityData.set(STRIKE_AGE,-1);strikeTarget=null;strikeHit=false;meleeRecovery=0;
        if(!beginStrike(target,mode))return false;
        if(from!=null)entityData.set(STRIKE_FROM,from);
        return true;
    }
    public boolean beginStrike(LivingEntity target,int mode)
    {
        if(level().isClientSide||isStrikeActive()||isFirstBattleActive()||!target.isAlive()||meleeRecovery>0||CombatFeelR31.restrained(this))return false;
        if(SachielGameplayMotionR32.phrases())entityData.set(STRIKE_FROM,EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0)));
        mode=Math.max(1,Math.min(SachielGameplayMotionR32.ready()?6:5,mode));strikeTarget=target;strikeHit=false;committedStrikeYaw=yBodyRot;strikeChoice++;
        strikeAdvance=mode==SachielStrike.PILE?0:(float)Math.min(mode==SachielStrike.OVERHEAD?2:5,Math.max(0,distanceTo(target)-17));
        entityData.set(STRIKE_MODE,mode);entityData.set(STRIKE_AIM,strikeAimFor(target,mode).toVector3f());entityData.set(STRIKE_AGE,0);getNavigation().stop();return true;
    }
    /** Block-directed stomp uses the same authored motion and sole contact as a combat stomp. */
    public boolean beginArmorStrikeR52(Vec3 aim)
    {
        if(level().isClientSide||aim==null||!Double.isFinite(aim.lengthSqr())||isStrikeActive()||isFirstBattleActive()
                ||meleeRecovery>0||CombatFeelR31.restrained(this)||!SachielGameplayMotionR32.ready())return false;
        if(SachielGameplayMotionR32.phrases())entityData.set(STRIKE_FROM,EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0)));
        strikeTarget=null;strikeHit=false;committedStrikeYaw=yBodyRot;strikeAdvance=0;strikeChoice++;
        entityData.set(STRIKE_MODE,SachielStrike.STOMP);entityData.set(STRIKE_AIM,aim.toVector3f());entityData.set(STRIKE_AGE,0);
        getNavigation().stop();return true;
    }
    private Vec3 strikeAimFor(LivingEntity target,int mode)
    {
        if(mode==SachielStrike.STOMP&&SachielGameplayMotionR32.ready())
        {
            var pose=SachielGameplayMotionR32.pose(this,SachielStrike.contactStart(mode)+2);
            String foot="foot_"+(SachielStrike.strikingLeft(mode)?"l":"r");
            var at=com.projectseele.physics.CombatBodyContacts.soleLocal(this,pose,SachielStrike.strikingLeft(mode)?"l":"r");
            var world=new Vec3(SachielStrike.root(this,0).transformPosition(at));
            return com.projectseele.physics.CombatBodyContacts.bearingAim(target,world);
        }
        return com.projectseele.physics.CombatBodyContacts.strikeAim(this,target);
    }
    private void tickStrike()
    {
        if(CombatFeelR31.hitPaused(this))return;
        int mode=strikeMode(),age=entityData.get(STRIKE_AGE)+1;entityData.set(STRIKE_AGE,age);getNavigation().stop();setDeltaMovement(getDeltaMovement().multiply(0,1,0));
        AngelTellsR64.strike(this,mode,age);
        if(age<=SachielStrike.windup(mode)-4&&strikeTarget!=null&&strikeTarget.isAlive())
        {
            Vec3 to=strikeTarget.position().subtract(position());float wanted=(float)Math.toDegrees(Math.atan2(-to.x,to.z));
            committedStrikeYaw=net.minecraft.util.Mth.approachDegrees(committedStrikeYaw,wanted,3);
            entityData.set(STRIKE_AIM,strikeAimFor(strikeTarget,mode).toVector3f());
        }
        setYRot(committedStrikeYaw);yBodyRot=yHeadRot=committedStrikeYaw;
        double step=strikeAdvance*(SachielStrike.drive(mode,age)-SachielStrike.drive(mode,age-1));
        if(SachielGameplayMotionR32.ready())
        {
            Vec3 local=SachielGameplayMotionR32.travel(mode,age).subtract(SachielGameplayMotionR32.travel(mode,age-1));double yaw=Math.toRadians(committedStrikeYaw);
            Vec3 movement=new Vec3(Math.cos(yaw)*local.x+Math.sin(yaw)*local.z,0,Math.sin(yaw)*local.x-Math.cos(yaw)*local.z).scale(35);
            movement=CombatSpacingR32.clip(this,movement);
            boolean ground=onGround();move(net.minecraft.world.entity.MoverType.SELF,movement);
            if(ground&&level().getBlockCollisions(this,getBoundingBox().deflate(.1).move(0,-.15,0)).iterator().hasNext())setOnGround(true);
        }
        else if(step>0){double yaw=Math.toRadians(committedStrikeYaw);move(net.minecraft.world.entity.MoverType.SELF,new Vec3(-Math.sin(yaw)*step,0,Math.cos(yaw)*step));}
        if(age==SachielStrike.windup(mode))CombatFoleyR36.swing(this);
        boolean strikeLive=age>=(SachielGameplayMotionR32.ready()?SachielStrike.windup(mode):SachielStrike.contactStart(mode))&&age<=SachielStrike.contactEnd(mode);
        boolean striking=strikeLive&&!strikeHit&&strikeTarget!=null&&strikeTarget.isAlive();
        // R66 phase F: the live hand or arm lance cuts a plugged cable it passes through, hit or miss, on a plate too.
        ServerLevel cableLevel=strikeLive&&level() instanceof ServerLevel server&&AngelCableCutsR66.armed(server,getBoundingBox().inflate(STRIKE_REACH))?server:null;
        if(striking||cableLevel!=null)
        {
            for(int sample=0;sample<=4&&(cableLevel!=null||!strikeHit);sample++)
            {
            for(int hand=0;hand<(SachielStrike.bothHands(mode)?2:1)&&(cableLevel!=null||!strikeHit);hand++)
            {
            boolean left=SachielStrike.bothHands(mode)?hand==1:SachielStrike.strikingLeft(mode);
            float time=age-1+sample/4F;var f=SachielStrike.sample(this,time,1,left);
            var prior=SachielStrike.sample(this,time-.25F,1,left);
            Vec3 start=mode==SachielStrike.PILE?f.hand():prior.hand().subtract(f.direction().scale(1.4));Vec3 tip=mode==SachielStrike.PILE?f.tip():f.hand().add(f.direction().scale(1.4));
            var wall=level().clip(new net.minecraft.world.level.ClipContext(start,tip,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this));
            if(cableLevel!=null)cableCuts.attack(strikeChoice).beam(cableLevel,strikeName(mode),start,wall.getLocation(),STRIKE_RADIUS);
            if(!striking||strikeHit)continue;
            var contact=com.projectseele.physics.CombatBodyContacts.clip(strikeTarget,start,wall.getLocation(),1.1);
            if(contact.isPresent())
            {
                Vec3 impact=contact.orElse(start);
                // The overhead knocks a Unit the way the hand is going. The frame's direction runs along the forearm,
                // and against a Unit taller than Sachiel's shoulder that points up (0.88 to 0.96 of it): a blow
                // brought down on a Unit threw it upward.
                Vec3 struck=f.direction(),going=f.hand().subtract(prior.hand());
                if(mode==SachielStrike.OVERHEAD&&going.lengthSqr()>1.0E-4)struck=going.normalize();
                strikeHit=true;boolean hit=com.projectseele.event.EvaHitFeedback.hurt(strikeTarget,damageSources().mobAttack(this),mode==SachielStrike.PILE?55:(float)getAttributeValue(Attributes.ATTACK_DAMAGE),impact,struck);
                if(hit)
                {
                    if(!(strikeTarget instanceof EvaUnit01Entity))strikeTarget.push(f.direction().x*.65,.16,f.direction().z*.65);
                    CombatFoleyR36.impact(this,strikeTarget,impact,false,mode==SachielStrike.OVERHEAD||mode==SachielStrike.STOMP);
                }
            }
            }
            }
        }
        if(age>=SachielStrike.duration(mode))
        {
            if(SachielGameplayMotionR32.naturalRecovery())
            {
                var release=EvaShutdownR30.encode(SachielBodyPoseR35.sample(this,0));
                release.putLong("r40_release_at",level().getGameTime());release.putFloat("r40_release_yaw",getYRot());
                release.putDouble("r40_release_x",getX());release.putDouble("r40_release_z",getZ());entityData.set(STRIKE_FROM,release);
            }
            entityData.set(STRIKE_AGE,-1);strikeTarget=null;meleeRecovery=mode==SachielStrike.OVERHEAD||mode==SachielStrike.STOMP?16:mode==SachielStrike.JAB&&strikeHit?4:8;
        }
    }
    private boolean firstBattleUsed,firstBattleDeathResolved;
    private float firstBattlePreviousField;
    @Override public FirstBattleSignals.SignalSet firstBattleSignals(){return FIRST_BATTLE;}
    @Override public boolean isFirstBattleEva(){return false;}
    public boolean isFirstBattleActive(){return FIRST_BATTLE.active(this);}
    public boolean hasUsedFirstBattle(){return firstBattleUsed;}
    @Override protected void defineSynchedData(){super.defineSynchedData();FIRST_BATTLE.define(this.entityData);SachielTacticsR34.define(this.entityData);this.entityData.define(FIELD,900F);this.entityData.define(STRIKE_AGE,-1);this.entityData.define(STRIKE_MODE,0);this.entityData.define(STRIKE_AIM,new org.joml.Vector3f());this.entityData.define(STRIKE_FROM,new CompoundTag());this.entityData.define(ARMOR_BEAM_AGE_R52,-1);this.entityData.define(ARMOR_BEAM_AIM_R52,new org.joml.Vector3f());this.entityData.define(SQUEEZE_R66,false);}
    public void beginFirstBattle(FirstBattleSignals.Spec spec,int partner)
    {
        cancelArmorBeamR52();
        entityData.set(STRIKE_AGE,-1);strikeTarget=null;firstBattlePreviousField=atField;firstBattleUsed=true;selfDestructTicks=-1;this.getNavigation().stop();FIRST_BATTLE.begin(this,spec,partner,-1);setFirstBattleField(900);
    }
    public void endFirstBattle(){if(isFirstBattleActive())FIRST_BATTLE.end(this);}
    public void recoverFirstBattle(){endFirstBattle();setFirstBattleField(firstBattlePreviousField);}
    public void setFirstBattleField(float value){atField=Math.max(0,value);this.entityData.set(FIELD,atField);}
    public void finishFirstBattle(EvaUnit01Entity eva,net.minecraft.server.level.ServerPlayer pilot)
    {
        if(firstBattleDeathResolved||!this.isAlive())return;firstBattleDeathResolved=true;this.setLastHurtByPlayer(pilot);this.setHealth(0);this.die(this.damageSources().mobAttack(eva));
    }
    @Override public void aiStep()
    {
        FIRST_BATTLE.clientPhysics(this);if(isFirstBattleActive()){FirstBattleClip.applyKinematics(this);return;}
        if(!level().isClientSide&&CombatFeelR31.travel(this))return;
        if(!level().isClientSide&&CombatFeelR31.hitPaused(this)){setDeltaMovement(0,getDeltaMovement().y,0);getNavigation().stop();return;}
        super.aiStep();
    }
    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.Sachiel.idle");
    private static final RawAnimation ANIM_WALK = RawAnimation.begin().thenLoop("animation.Sachiel.move");
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private static final float AT_FIELD_MAX = 900.0F;
    private float atField = AT_FIELD_MAX;
    private int spearCooldown = 45;
    private int selfDestructTicks = -1;
    /** Ticks the self-destruct countdown may wait for a Unit busy with a blow or a fall, and how many it has waited. */
    private static final int FINALE_HOLD=100;
    private int finaleHoldR66;
    /** Whether a piloted Unit near is mid-blow, staggered or falling, or Sachiel is falling: the finale may come after. */
    private boolean finaleBusyR66()
    {
        if(com.projectseele.physics.CombatBodyDynamics.active(this)||CombatFeelR31.restrained(this))return true;
        for(var eva:this.level().getEntitiesOfClass(EvaUnit01Entity.class,this.getBoundingBox().inflate(60,80,60),e->e.getPilotEntity()!=null))
            if(com.projectseele.physics.CombatBodyDynamics.active(eva)||CombatFeelR31.restrained(eva)||EvaCombatR31.active(eva)||eva.hasLiveActionForRender(0))return true;
        return false;
    }
    private DamageSource selfDestructSource;
    private java.util.UUID selfDestructAttacker;
    private boolean resolvingSelfDestruct;
    private boolean applyingOrdinaryDamage;
    private DamageSource deferredOrdinaryDeath;
    private BlockPos siegeBeacon;

    public SachielEntity(EntityType<? extends SachielEntity> type, Level level)
    {
        super(type, level);
        this.setMaxUpStep(2.0F);
    }
    // A summoned Angel can be left outside player simulation range and revisited.
    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override protected net.minecraft.world.phys.AABB makeBoundingBox()
    {var box=com.projectseele.physics.CombatBodyDynamics.bounds(this);return box==null?super.makeBoundingBox():box;}
    @Override public boolean canAttack(net.minecraft.world.entity.LivingEntity target)
    {return !(target instanceof EvaUnit01Entity eva&&EvaShutdownR30.wreck(eva))&&super.canAttack(target);}

    @Override public void move(net.minecraft.world.entity.MoverType type,Vec3 motion)
    {
        if(tickCount>0&&!isFirstBattleActive()&&!CombatFeelR31.restrained(this))motion=CombatSpacingR32.clip(this,motion);
        super.move(type,motion);
    }

    public static AttributeSupplier.Builder createAttributes()
    {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 800.0D)
                .add(Attributes.ARMOR, 10.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.28D)
                .add(Attributes.ATTACK_DAMAGE, 42.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.FOLLOW_RANGE, 96.0D);
    }

    @Override
    protected void registerGoals()
    {
        this.goalSelector.addGoal(1,new SachielIntentR64(this));
        this.goalSelector.addGoal(1,new SachielTacticsR36(this));
        this.goalSelector.addGoal(1,new SachielTacticsR34(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0D, true){@Override public boolean canUse(){return !SachielGameplayMotionR32.directed()&&super.canUse();}});
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.65D));
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, EvaUnit01Entity.class, true));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public void tick()
    {
        super.tick();
        squeezeBeforeR66=squeezeR66;squeezeR66=SachielSqueezeR66.approach(squeezeR66,squeezedR66);
        // Folded only while the surface march drives it (AI off); anything else that moves it gets its arms back.
        if(squeezedR66&&!level().isClientSide&&(!isNoAi()||isFirstBattleActive()||isDeadOrDying()))setSqueezedR66(false);
        if(isDeadOrDying()){if(!level().isClientSide)cancelArmorBeamR52();return;}
        if(isFirstBattleActive()){if(!level().isClientSide)cancelArmorBeamR52();return;}
        if(!this.level().isClientSide&&!firstBattleUsed&&this.getHealth()<=this.getMaxHealth()*.32F&&this.tickCount%5==0)
        {
            // Contact root motion can temporarily clear vanilla's onGround bit.
            // Retry once the pair settles; rifle damage is eligible as well.
            for(var eva:this.level().getEntitiesOfClass(EvaUnit01Entity.class,this.getBoundingBox().inflate(48,80,48),e->e.getPilotEntity()!=null))
                if(com.projectseele.event.FirstBattleDirector.tryStart(this,eva,false))return;
        }
        if (this.level().isClientSide)
        {
            return;
        }
        this.entityData.set(FIELD,this.atField);
        if(isFirstBattleActive())return;
        if(CombatFeelR31.restrained(this))
        {var reaction=CombatFeelR31.beat(this);if(reaction!=null&&reaction.kind()>=CombatFeelR31.STAGGER&&reaction.kind()<=CombatFeelR31.THROWN){cancelStrikeR31();cancelArmorBeamR52();}return;}
        if(meleeRecovery>0)meleeRecovery--;
        if (this.selfDestructTicks >= 0)
        {
            this.setDeltaMovement(Vec3.ZERO);
            // R66 (the owner, 2026-12-02: the execution did not come again). The finale is still looked for every
            // five ticks above; while a piloted Unit near is in the middle of a blow, staggered or falling, or
            // Sachiel itself is falling, the countdown waits for it (FINALE_HOLD ticks at most), and in its last
            // tick the scene is laid even among buildings (FirstBattleDirector.tryStart's last).
            if(!firstBattleUsed&&finaleHoldR66<FINALE_HOLD&&finaleBusyR66()){finaleHoldR66++;return;}
            if(this.selfDestructTicks==1&&!firstBattleUsed)
                for(var eva:this.level().getEntitiesOfClass(EvaUnit01Entity.class,this.getBoundingBox().inflate(60,80,60),e->e.getPilotEntity()!=null))
                    if(com.projectseele.event.FirstBattleDirector.tryStart(this,eva,false,true))return;
            if (--this.selfDestructTicks <= 0)
            {
                selfDestruct();
            }
            return;
        }
        if(isArmorBeamR52())
        {
            getNavigation().stop();setDeltaMovement(getDeltaMovement().multiply(0,1,0));
            if(!CombatFeelR31.hitPaused(this)){int age=entityData.get(ARMOR_BEAM_AGE_R52)+1;entityData.set(ARMOR_BEAM_AGE_R52,age);if(age==SachielArmorBeamR52.CHARGE)playSound(com.projectseele.registry.ModSounds.BEAM_FIRE.get(),4F,1.35F);if(age>=SachielArmorBeamR52.DURATION)cancelArmorBeamR52();}
            return;
        }
        if(isStrikeActive()){if(spearCooldown>0)spearCooldown--;tickStrike();return;}
        LivingEntity target = this.getTarget();
        if(!SachielGameplayMotionR32.directed()&&target!=null&&target.isAlive()&&distanceToSqr(target)<34*34&&meleeRecovery==0&&hasLineOfSight(target))
        {doHurtTarget(target);if(isStrikeActive())return;}
        if ((target == null || !target.isAlive()) && this.siegeBeacon != null)
        {
            if (this.distanceToSqr(Vec3.atCenterOf(this.siegeBeacon)) > 64.0D)
            {
                this.getNavigation().moveTo(this.siegeBeacon.getX() + 0.5D,
                        this.siegeBeacon.getY(), this.siegeBeacon.getZ() + 0.5D,
                        1.0D);
            }
            else
            {
                this.getNavigation().stop();
            }
        }
        if (!SachielGameplayMotionR32.directed()&&target != null && target.isAlive() && --this.spearCooldown <= 0)
        {
            this.spearCooldown = 75;
            if (this.distanceToSqr(target) > 100.0D && this.distanceToSqr(target) < 3600.0D
                    && this.hasLineOfSight(target))
            {
                beginStrike(target,2);
            }
        }
        if (this.getHealth() <= this.getMaxHealth() * 0.14F)
        {
            // R65: the finale's last chance before Sachiel destroys itself, as for a lethal blow.
            if(!firstBattleUsed)for(var eva:this.level().getEntitiesOfClass(EvaUnit01Entity.class,this.getBoundingBox().inflate(48,80,48),e->e.getPilotEntity()!=null))
                if(com.projectseele.event.FirstBattleDirector.tryStart(this,eva,false))return;
            rememberSelfDestructSource(getLastDamageSource());
            this.selfDestructTicks = 60;
            CombatFoleyR36.selfDestructWarning(this,60);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount)
    {
        if(isFirstBattleActive())return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)&&super.hurt(source,amount);
        if (this.selfDestructTicks >= 0)
        {
            return false;
        }
        if (this.atField > 0.0F && !com.projectseele.combat.AtFieldRules.bypassesAtField(source))
        {
            if (source.getEntity() instanceof EvaUnit01Entity eva && eva.isMeleeWeapon())
            {
                float fieldBefore=this.atField;
                this.atField = Math.max(0.0F, this.atField - amount);
                CombatFoleyR36.fieldBroken(this,fieldBefore,this.atField);
                this.entityData.set(FIELD,this.atField);
                if (this.level() instanceof ServerLevel server)
                {
                    AtFieldFX.ripple(server, this, this.getBoundingBox().getCenter(), eva.getForward());
                }
                return true;
            }
            if (amount > 0.0F && this.level() instanceof ServerLevel server)
            {
                AtFieldFX.blocked(server, this, source);
            }
            return false;
        }
        // Let vanilla/Forge accept the hit, apply armor, resistance and
        // absorption, and test a totem before deciding whether it was lethal.
        // A scoped die interception defers only that accepted lethal result;
        // LivingDeathEvent and loot still belong to the actual finale.
        boolean previousApplying=applyingOrdinaryDamage;
        DamageSource previousDeath=deferredOrdinaryDeath,lethal;
        boolean accepted;
        applyingOrdinaryDamage=true;deferredOrdinaryDeath=null;
        try
        {
            accepted=super.hurt(source,amount);
            lethal=deferredOrdinaryDeath;
        }
        finally
        {
            applyingOrdinaryDamage=previousApplying;
            deferredOrdinaryDeath=previousDeath;
        }
        if(accepted&&lethal!=null)
        {
            if(lethal.getEntity() instanceof EvaUnit01Entity eva&&com.projectseele.event.FirstBattleDirector.tryStart(this,eva,false))return true;
            rememberSelfDestructSource(lethal);
            this.selfDestructTicks = 45;
            CombatFoleyR36.selfDestructWarning(this,45);
            return true;
        }
        if(accepted&&source.getEntity() instanceof EvaUnit01Entity eva)com.projectseele.event.FirstBattleDirector.tryStart(this,eva,false);
        return accepted;
    }

    @Override
    public void die(DamageSource source)
    {
        if(applyingOrdinaryDamage&&!resolvingSelfDestruct&&!isFirstBattleActive()&&!dead&&getHealth()<=0)
        {
            deferredOrdinaryDeath=source;
            setHealth(1.0F);
            return;
        }
        super.die(source);
    }

    private void rememberSelfDestructSource(DamageSource source)
    {
        selfDestructSource = source;
        selfDestructAttacker = source != null && source.getEntity() != null ? source.getEntity().getUUID() : null;
    }

    private void selfDestruct()
    {
        if (!(this.level() instanceof ServerLevel server) || dead || isRemoved() || resolvingSelfDestruct)
        {
            return;
        }
        DamageSource source = selfDestructSource;
        if (source == null)
        {
            var attacker = selfDestructAttacker == null ? null : server.getEntity(selfDestructAttacker);
            source = attacker instanceof Player player ? damageSources().playerAttack(player)
                    : attacker instanceof LivingEntity living ? damageSources().mobAttack(living) : damageSources().generic();
        }
        if (source.getEntity() instanceof LivingEntity attacker) setLastHurtByMob(attacker);
        if (source.getEntity() instanceof Player player) setLastHurtByPlayer(player);
        else if (source.getEntity() instanceof EvaUnit01Entity eva && eva.getPilotEntity() instanceof Player player)
            setLastHurtByPlayer(player);
        selfDestructTicks = -1;
        resolvingSelfDestruct = true;
        try { die(source); }
        finally { resolvingSelfDestruct = false; }
        // A canceled Forge death neither explodes nor completes the mission.
        if (!dead) return;
        setHealth(0);
        com.projectseele.event.FirstBattleMission.naturalResolution(this);
        discard();
    }

    @Override
    protected void dropAllDeathLoot(DamageSource source)
    {
        // Resolve the blast before vanilla loot so this blast cannot consume its own reward.
        if (resolvingSelfDestruct && level() instanceof ServerLevel server) selfDestructBlast(server);
        super.dropAllDeathLoot(source);
    }

    private void selfDestructBlast(ServerLevel server)
    {
        Vec3 center = this.position().add(0.0D, 8.0D, 0.0D);
        CrossExplosionFX.spawn(server, center, 2.2F);
        SeeleNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(server::dimension),
                new ClientboundNukeFxPacket(center.x, center.y, center.z, 3.2F, false));
        // Owner 2026-12-01: the self-destruct cratered the city. NONE keeps its damage, knockback, sound and the
        // client's large explosion; the blocks stay.
        server.explode(this, this.getX(), this.getY() + 4.0D, this.getZ(), 16.0F, ExplosionInteraction.NONE);
    }

    @Override
    public void setSiegeBeacon(BlockPos beacon)
    {
        this.siegeBeacon = beacon == null ? null : beacon.immutable();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        FIRST_BATTLE.save(this,tag);tag.putFloat("SachielAtField",atField);tag.putInt("SachielSelfDestruct",selfDestructTicks);tag.putBoolean("FirstBattleUsed",firstBattleUsed);tag.putBoolean("FirstBattleDeathResolved",firstBattleDeathResolved);tag.putFloat("FirstBattlePreviousField",firstBattlePreviousField);
        if (selfDestructAttacker != null) tag.putUUID("SachielSelfDestructAttackerR53", selfDestructAttacker);
        tag.putInt("StrikeChoiceR31",strikeChoice);tag.putInt("MeleeRecoveryR31",meleeRecovery);
        if (this.siegeBeacon != null)
        {
            tag.putLong("SiegeBeacon", this.siegeBeacon.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        entityData.set(STRIKE_AGE,-1);entityData.set(ARMOR_BEAM_AGE_R52,-1);strikeTarget=null;strikeHit=false;
        strikeChoice=Math.max(0,tag.getInt("StrikeChoiceR31"));meleeRecovery=Math.max(0,Math.min(30,tag.getInt("MeleeRecoveryR31")));
        atField=tag.contains("SachielAtField")?tag.getFloat("SachielAtField"):900;this.entityData.set(FIELD,atField);
        selfDestructTicks=tag.contains("SachielSelfDestruct")?tag.getInt("SachielSelfDestruct"):-1;firstBattleUsed=tag.getBoolean("FirstBattleUsed");firstBattleDeathResolved=tag.getBoolean("FirstBattleDeathResolved");firstBattlePreviousField=tag.getFloat("FirstBattlePreviousField");FIRST_BATTLE.restore(this,tag);
        selfDestructSource = null;
        selfDestructAttacker = tag.hasUUID("SachielSelfDestructAttackerR53") ? tag.getUUID("SachielSelfDestructAttackerR53") : null;
        this.siegeBeacon = tag.contains("SiegeBeacon")
                ? BlockPos.of(tag.getLong("SiegeBeacon")) : null;
    }

    public float getAtField()
    {
        return this.level().isClientSide?this.entityData.get(FIELD):this.atField;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers)
    {
        controllers.add(new AnimationController<>(this, "base", 6, state ->
                state.setAndContinue(state.isMoving()&&!CombatFeelR31.restrained(this)&&!isStrikeActive() ? ANIM_WALK : ANIM_IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache()
    {
        return this.geoCache;
    }

    /** R66: the UN prologue's actor is sent to players by its stage, never by vanilla tracking. */
    @Override
    public boolean broadcastToPlayer(net.minecraft.server.level.ServerPlayer player)
    {
        return !getTags().contains(com.projectseele.world.SachielPrologueR66.TAG) && super.broadcastToPlayer(player);
    }
    /** R66: a giant standing dry is not read cell by cell for fluids each tick (FluidSectionPresenceR53.dry). */
    @Override
    protected boolean updateInWaterStateAndDoFluidPushing()
    {
        if(com.projectseele.physics.FluidSectionPresenceR53.dry(this.level(),this.getBoundingBox()))
        {
            this.fluidHeight.clear();this.forgeFluidTypeHeight.clear();this.wasTouchingWater=false;
            return false;
        }
        return super.updateInWaterStateAndDoFluidPushing();
    }
}
