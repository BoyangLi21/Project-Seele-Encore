package com.projectseele.entity;

import com.google.gson.JsonObject;
import com.projectseele.ProjectSeele;
import com.projectseele.combat.EvaContactHitsR45;
import com.projectseele.physics.CombatDamageTargetsR44;
import com.projectseele.util.WeakIdentityMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Independent Unit-02 sword actions; the root-owned API supplies the actual blade geometry. */
public final class EvaSwordActionsR45
{
    private static final WeakIdentityMap<EvaUnit01Entity,Runtime> STATES=new WeakIdentityMap<>();
    private static final int CUT_AFTER_CONTACT=1;
    private static final boolean DIAG=Boolean.getBoolean("projectseele.poseDiag");
    /** -Dprojectseele.swordDiagR66=true: why a press started no stroke, and what each tick of a stroke's contact window met. */
    private static final boolean TRACE=Boolean.getBoolean("projectseele.swordDiagR66");
    private static void trace(String format,Object... values){if(TRACE)ProjectSeele.LOGGER.info("R66SWORD "+format,values);}
    private static final class Runtime
    {
        final EvaContactHitsR45 hits=new EvaContactHitsR45();
        int sequence,elapsed,nextStage,queued=-1;boolean soundPlayed,swingPlayed;long lastStep=Long.MIN_VALUE,inputAt;
        EvaAnatomicalHandsR45.SwordBladeR45 previous;Vec3 root;
    }
    public static boolean active(EvaUnit01Entity e){return !EvaWeaponHandlingR45.swordActionR45(e).isEmpty();}
    public static String clip(EvaUnit01Entity e){return EvaWeaponHandlingR45.swordActionR45(e).getString("clip");}
    public static float progress(EvaUnit01Entity e,float partial){return active(e)?e.swordActionProgressR45(partial):0;}
    public static boolean dispatchReadyR45(EvaUnit01Entity e)
    {
        if(e.isExperimentalUnit()||e.getUnitVariant()!=2)return false;
        var rig=EvaBodyPose.neutralForTransportR32(e).rig;
        if(!rig.containsKey("lance")||!rig.containsKey("hand_r"))return false;
        for(String name:java.util.List.of("sword_a","sword_b","sword_c","sword_heavy"))if(authored(e,name)==null)return false;
        return true;
    }
    private static JsonObject authored(EvaUnit01Entity e,String name)
    {
        var profile=EvaGameplayMotionR32.profile(e.getUnitVariant());String key="r32_"+name;
        if(profile==null||!profile.has("clips")||!profile.getAsJsonObject("clips").has(key)
                ||!EvaBodyPose.combatCaptureReadyR31(e,key))return null;
        var c=profile.getAsJsonObject("clips").getAsJsonObject(key);
        if(!c.has("source_duration_seconds")||!c.has("trajectory_m")||!c.has("contact_phase"))return null;
        double seconds=c.get("source_duration_seconds").getAsDouble(),contact=c.get("contact_phase").getAsDouble();
        if(!Double.isFinite(seconds)||seconds<=0||seconds*20>Integer.MAX_VALUE
                ||!Double.isFinite(contact)||contact<0||contact>1||c.getAsJsonArray("trajectory_m").size()<2)return null;
        for(var value:c.getAsJsonArray("trajectory_m"))
        {var point=value.getAsJsonArray();if(point.size()!=3)return null;for(int i=0;i<3;i++)if(!Double.isFinite(point.get(i).getAsDouble()))return null;}
        return c;
    }
    private static boolean owner(EvaUnit01Entity e,LivingEntity pilot)
    {
        return pilot!=null&&e.getPilotEntity()==pilot&&e.isAlive()&&!e.isExperimentalUnit()&&e.getUnitVariant()==2
                &&e.getWeapon()==EvaUnit01Entity.WEAPON_SWORD_R45&&e.isPoweredOn()&&e.onGround()
                &&!e.isNervLogisticsLocked()&&!e.isLaunchSequenceActive()&&!e.isFirstBattleActive()&&!e.isBerserk()
                &&!EvaShutdownR30.disabled(e)&&!EvaBayRepairR33.active(e)&&!EvaAirTransportR31.active(e)
                &&!com.projectseele.physics.CombatBodyDynamics.active(e)&&!CombatFeelR31.restrained(e)
                &&e.getActivationTicks()==0&&!e.isPilotProne()&&!e.isPilotCrouching()&&e.rifleStanceLevel(0)<.01F;
    }
    public static boolean request(EvaUnit01Entity e,LivingEntity pilot,boolean heavy)
    {
        if(e.level().isClientSide)return false;
        if(!owner(e,pilot)||!EvaEquipmentResourcesR45.ready(e,6))
        {
            if(TRACE&&pilot!=null&&e.getWeapon()==EvaUnit01Entity.WEAPON_SWORD_R45)
                trace("press refused: owner {} ready {} (variant {} powered {} ground {} locked {} launch {} battle {} berserk {} shutdown {} repair {} air {} dynamics {} restrained {} activation {} prone {} crouch {} rifle {})",
                        owner(e,pilot),EvaEquipmentResourcesR45.ready(e,6),e.getUnitVariant(),e.isPoweredOn(),e.onGround(),e.isNervLogisticsLocked(),e.isLaunchSequenceActive(),
                        e.isFirstBattleActive(),e.isBerserk(),EvaShutdownR30.disabled(e),EvaBayRepairR33.active(e),EvaAirTransportR31.active(e),
                        com.projectseele.physics.CombatBodyDynamics.active(e),CombatFeelR31.restrained(e),e.getActivationTicks(),e.isPilotProne(),e.isPilotCrouching(),e.rifleStanceLevel(0));
            return false;
        }
        var runtime=STATES.computeIfAbsent(e,k->new Runtime());
        if(active(e))
        {if(heavy||runtime.queued!=1)runtime.queued=heavy?1:0;runtime.inputAt=e.level().getGameTime();return true;}
        if(e.isPilotControlLocked()||e.hasLiveActionForRender(0)||EvaCombatR31.active(e)||e.hasLegacyStrikeForRender())
        {trace("press refused: control locked {} live action {} combat {} legacy strike {}",e.isPilotControlLocked(),e.hasLiveActionForRender(0),EvaCombatR31.active(e),e.hasLegacyStrikeForRender());return false;}
        if(heavy&&!e.swordHeavyAvailableR45()){trace("press refused: heavy on cooldown");return false;}
        String name=heavy?"sword_heavy":new String[]{"sword_a","sword_b","sword_c"}[runtime.nextStage];
        var authored=authored(e,name);if(authored==null){trace("press refused: clip {} not ready",name);return false;}
        com.projectseele.world.CombatCommandBriefR47.attackCommitted(e,"sword");
        e.interruptCombatR31();EvaGameplayMotionR32.beginAction(e);
        var state=new CompoundTag();int sequence=runtime.sequence=(runtime.sequence+1)&Integer.MAX_VALUE;
        state.putString("clip",name);state.putInt("sequence",sequence);state.putLong("since",e.level().getGameTime());
        state.putUUID("pilot",pilot.getUUID());state.putBoolean("heavy",heavy);
        state.putInt("duration",e.swordSourceTicksR45(authored.get("source_duration_seconds").getAsDouble()));
        runtime.elapsed=0;runtime.lastStep=Long.MIN_VALUE;runtime.previous=null;runtime.queued=-1;
        runtime.soundPlayed=false;runtime.swingPlayed=false;runtime.root=sourceRoot(authored,0);runtime.hits.begin(sequence,state.getLong("since"));
        if(!heavy)runtime.nextStage=(runtime.nextStage+1)%3;else {runtime.nextStage=0;e.swordBeginHeavyCooldownR45();}
        if(DIAG)ProjectSeele.LOGGER.info("R57 SWORD STROKE clip={} tick={}",name,e.level().getGameTime());
        trace("stroke {} begins at {} for {} ticks",name,e.level().getGameTime(),state.getInt("duration"));
        EvaWeaponHandlingR45.swordActionR45(e,state);e.swordActionPhaseR45(0);return true;
    }
    public static boolean cancelByPilotR45(EvaUnit01Entity e,LivingEntity pilot)
    {if(!active(e)||!owner(e,pilot))return false;clear(e);return true;}
    public static void clear(EvaUnit01Entity e)
    {
        if(!e.level().isClientSide&&!EvaWeaponHandlingR45.swordActionR45(e).isEmpty())
            EvaWeaponHandlingR45.swordActionR45(e,new CompoundTag());
        var runtime=STATES.get(e);if(runtime!=null){runtime.hits.end();runtime.previous=null;runtime.root=null;runtime.queued=-1;runtime.nextStage=0;}
    }
    private static Vec3 sourceRoot(JsonObject clip,float phase)
    {
        var points=clip.getAsJsonArray("trajectory_m");
        // The sword clips return to their start in their last frames: held where that begins.
        float at=Math.min(EvaRootClosureR63.holdFrom(points,()->EvaGameplayMotionR32.forwardR63(points)),phase*(points.size()-1));int a=(int)at,b=Math.min(a+1,points.size()-1);
        var x=points.get(a).getAsJsonArray();var y=points.get(b).getAsJsonArray();
        return new Vec3(net.minecraft.util.Mth.lerp(at-a,x.get(0).getAsDouble(),y.get(0).getAsDouble()),0,
                net.minecraft.util.Mth.lerp(at-a,x.get(2).getAsDouble(),y.get(2).getAsDouble()));
    }
    private static boolean valid(EvaAnatomicalHandsR45.SwordBladeR45 frame)
    {
        if(frame==null||frame.base()==null||frame.tip()==null||!Double.isFinite(frame.radius())||frame.radius()<=0)return false;
        for(Vec3 p:java.util.List.of(frame.base(),frame.tip()))if(!Double.isFinite(p.x)||!Double.isFinite(p.y)||!Double.isFinite(p.z))return false;
        return frame.base().distanceToSqr(frame.tip())>0;
    }
    public static void tick(EvaUnit01Entity e)
    {
        if(e.level().isClientSide||!active(e))return;
        var state=EvaWeaponHandlingR45.swordActionR45(e);var pilot=e.getPilotEntity();var runtime=STATES.get(e);
        if(runtime==null||!owner(e,pilot)||!state.hasUUID("pilot")||!state.getUUID("pilot").equals(pilot.getUUID())){clear(e);return;}
        long now=e.level().getGameTime();if(runtime.lastStep==now)return;runtime.lastStep=now;
        if(CombatFeelR31.hitPaused(e))return;
        var authored=authored(e,state.getString("clip"));if(authored==null){clear(e);return;}
        float at=Math.min(1,++runtime.elapsed/(float)state.getInt("duration"));e.swordActionPhaseR45(at);
        if(!runtime.swingPlayed&&at>=(misdated(e,state.getString("clip"))?A_SWING:EvaGameplayMotionR32.swingSoundPhaseR45(e,state.getString("clip"))))
        {runtime.swingPlayed=true;EvaMovementSounds.swing(e,state.getBoolean("heavy")?2.8F:2.1F);}
        Vec3 stood=e.position();
        Vec3 next=sourceRoot(authored,at);e.moveCombatRootR34(next.subtract(runtime.root));runtime.root=next;
        boolean window=cutting(e,state.getString("clip"),at);
        // The blade at the moments between the last tick and this one (see SAMPLES), each set back to where the
        // unit stood then. The phase is put back before the tick's own blade is taken, so the body's pose and
        // what the clients are sent are this tick's.
        var chain=new java.util.ArrayList<EvaAnatomicalHandsR45.SwordBladeR45>();
        if(window&&runtime.previous!=null)
        {
            chain.add(runtime.previous);
            float from=(runtime.elapsed-1)/(float)state.getInt("duration");Vec3 step=e.position().subtract(stood);
            for(int k=1;k<SAMPLES;k++)
            {
                float part=k/(float)SAMPLES;e.swordActionPhaseR45(from+(at-from)*part);
                var mid=EvaAnatomicalHandsR45.swordBladeWorldR45(e,0);
                if(!valid(mid))continue;
                Vec3 back=step.scale(part-1);
                chain.add(new EvaAnatomicalHandsR45.SwordBladeR45(mid.base().add(back),mid.tip().add(back),mid.radius()));
            }
            e.swordActionPhaseR45(at);
        }
        var blade=EvaAnatomicalHandsR45.swordBladeWorldR45(e,0);
        if(TRACE)
        {
            if(!valid(blade))trace("{} phase {} window {}: no blade ({})",state.getString("clip"),at,window,blade);
            else
            {
                // Where the blade is from the unit: to its right, above its feet, ahead of it.
                Vec3 ahead=e.getForward().multiply(1,0,1).normalize(),right=new Vec3(-ahead.z,0,ahead.x),b=blade.base().subtract(e.position()),t=blade.tip().subtract(e.position());
                trace("{} phase {} window {} base right {} up {} ahead {} tip right {} up {} ahead {}",state.getString("clip"),String.format("%.3f",at),window,
                        String.format("%.1f",b.dot(right)),String.format("%.1f",b.y),String.format("%.1f",b.dot(ahead)),
                        String.format("%.1f",t.dot(right)),String.format("%.1f",t.y),String.format("%.1f",t.dot(ahead)));
            }
        }
        if(valid(blade))
        {
            chain.add(blade);
            if(window)contact(e,pilot,runtime,state,chain);
            runtime.previous=blade;
        }
        else runtime.previous=null;
        boolean fresh=now-runtime.inputAt<=e.swordInputBufferTicksR45();
        // A stroke pressed for during b, c or the heavy cuts in a tick after the
        // blade has passed through its contact window: playing out every
        // recovery made the combo stop and start (in source ticks, before the
        // pilot's attack-speed scaling: b 31 to the next stroke, now 17; c 34,
        // now 19; heavy 39, now 17). a, whose contact comes at 90%, plays out.
        String clip=state.getString("clip");
        boolean cut=runtime.queued>=0&&fresh&&!clip.equals("sword_a")
                &&runtime.elapsed>=EvaGameplayMotionR32.contactEndR57(e,clip)*state.getInt("duration")+CUT_AFTER_CONTACT;
        if(runtime.elapsed>=state.getInt("duration")||cut)
        {
            int queued=runtime.queued,nextStage=runtime.nextStage;
            EvaGameplayMotionR32.releaseToMovement(e);e.finishCapturedActionEndpointR45();clear(e);
            if(queued>=0&&fresh){runtime.nextStage=nextStage;request(e,pilot,queued==1);}
        }
    }
    /**
     * The first stroke's cut, as shares of its clip: the blade comes up from low on the left across the front of
     * the unit and out to its right between four and seven tenths, its tip thirty-six to forty-one blocks ahead
     * (measured 2026-12-01, each tick of the stroke with -Dprojectseele.swordDiagR66=true). The swing is heard a
     * little before it.
     * <p>
     * The clip's own contact phase is 0.9, taken from the fastest moment of the captured hand, which is the
     * flourish after the cut. The window round it (0.69 to 0.98) is the blade coming down at the unit's right
     * side, so the first stroke, the one every single press gives, met a body in front of it only by an
     * outstretched arm (the owner, 2026-12-01: Unit-02's sword seems to do nothing). The other strokes' phases
     * are right and are used as they are.
     */
    private static final float A_CUT_FROM=.40F,A_CUT_TO=.74F,A_SWING=.33F;
    private static boolean misdated(EvaUnit01Entity e,String clip)
    {return clip.equals("sword_a")&&EvaGameplayMotionR32.contactPhase(e,clip)>=.8F;}
    private static boolean cutting(EvaUnit01Entity e,String clip,float at)
    {return misdated(e,clip)?at>=A_CUT_FROM&&at<=A_CUT_TO:EvaGameplayMotionR32.inContactWindowR45(e,clip,at);}
    /**
     * How many times the blade is looked at in each tick of a cut. The strokes are captured at sixty frames a
     * second and played a third faster, four frames to a tick; in the tick of the cut the blade's tip goes forty
     * to ninety blocks and the blade turns more than a right angle. From one look a tick the heavy chop went from
     * the right shoulder straight to the ground thirty blocks ahead, and over a body standing twenty blocks
     * away it was a matter of a block or two whether the sheet between the two looks touched it.
     */
    private static final int SAMPLES=4;
    /** How far in from the blade's root, towards the unit's axis, the line tested for a cut starts (a share). */
    private static final double HILT_REACH=.4;
    /** The most a blade turns between two of the pieces a tick's sweep is tested in (radians: twenty degrees). */
    private static final double SWEEP_PIECE=Math.toRadians(20);
    /**
     * The blade between two ticks, part of the way (0 to 1) from the first to the second: its base goes straight,
     * the blade turns about it at an even rate. Between two looks the blade is not one flat sheet: that cuts the
     * corner of the arc it really swept.
     */
    private static Vec3[] between(EvaAnatomicalHandsR45.SwordBladeR45 before,EvaAnatomicalHandsR45.SwordBladeR45 after,double part)
    {
        Vec3 base=before.base().lerp(after.base(),part),a=before.tip().subtract(before.base()),b=after.tip().subtract(after.base());
        double la=a.length(),lb=b.length();Vec3 na=a.scale(1/la),nb=b.scale(1/lb);
        double angle=Math.acos(Math.max(-1,Math.min(1,na.dot(nb))));
        Vec3 direction;
        if(angle<1e-4||Math.PI-angle<1e-4)direction=na.lerp(nb,part);
        else direction=na.scale(Math.sin((1-part)*angle)/Math.sin(angle)).add(nb.scale(Math.sin(part*angle)/Math.sin(angle)));
        if(direction.lengthSqr()<1e-8)direction=na;
        return new Vec3[]{base,base.add(direction.normalize().scale(la+(lb-la)*part))};
    }
    private static boolean clearRay(EvaUnit01Entity e,Vec3 from,Vec3 to)
    {return e.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,e)).getType()==HitResult.Type.MISS;}
    private static float field(net.minecraft.world.entity.Entity target)
    {
        if(target instanceof EvaUnit01Entity eva)return eva.getAtFieldEnergy();
        if(target instanceof Angel angel)return angel.getAtField();return Float.NaN;
    }
    private static void contact(EvaUnit01Entity e,LivingEntity pilot,Runtime runtime,CompoundTag state,
            java.util.List<EvaAnatomicalHandsR45.SwordBladeR45> chain)
    {
        var before=chain.get(0);var after=chain.get(chain.size()-1);
        double radius=0;for(var blade:chain)radius=Math.max(radius,blade.radius());
        // A body the unit stands right against is inside the blade's arc: the heavy stroke after two others swept
        // thirty blocks out, behind a Sachiel fifteen blocks away, and met nothing. What is swung through such a
        // body is the guard, the hands and the forearms, so each look's line starts four tenths of the way in
        // from the blade's root towards the unit's own axis.
        var reached=new java.util.ArrayList<EvaAnatomicalHandsR45.SwordBladeR45>();
        for(var blade:chain)
        {
            Vec3 axis=new Vec3(e.getX(),blade.base().y,e.getZ());
            reached.add(new EvaAnatomicalHandsR45.SwordBladeR45(blade.base().lerp(axis,HILT_REACH),blade.tip(),blade.radius()));
        }
        chain=reached;
        // The sweep in sheets: from each look at the blade to the next, in pieces of at most twenty degrees of turn.
        var blades=new java.util.ArrayList<Vec3[]>();
        blades.add(new Vec3[]{chain.get(0).base(),chain.get(0).tip()});
        for(int k=1;k<chain.size();k++)
        {
            var a=chain.get(k-1);var b=chain.get(k);
            Vec3 from=a.tip().subtract(a.base()).normalize(),to=b.tip().subtract(b.base()).normalize();
            int pieces=Math.max(1,Math.min(9,(int)Math.ceil(Math.acos(Math.max(-1,Math.min(1,from.dot(to))))/SWEEP_PIECE)));
            for(int i=1;i<pieces;i++)blades.add(between(a,b,i/(double)pieces));
            blades.add(new Vec3[]{b.base(),b.tip()});
        }
        double x=Double.POSITIVE_INFINITY,y=x,z=x,mx=Double.NEGATIVE_INFINITY,my=mx,mz=mx;
        for(Vec3[] blade:blades)for(Vec3 p:blade){x=Math.min(x,p.x);y=Math.min(y,p.y);z=Math.min(z,p.z);mx=Math.max(mx,p.x);my=Math.max(my,p.y);mz=Math.max(mz,p.z);}
        var area=new AABB(x,y,z,mx,my,mz).inflate(radius);float damage=e.swordDamageR45(state.getBoolean("heavy"));
        var candidates=CombatDamageTargetsR44.candidates(e.level(),area,e,pilot);
        if(TRACE)trace("  sweep in {} sheets from {} looks, candidates {}",blades.size()-1,chain.size(),candidates.stream().map(c->c.getType().toShortString()).toList());
        for(var target:candidates)
        {
            java.util.Optional<Vec3> point=java.util.Optional.empty();
            for(int i=0;i+1<blades.size()&&point.isEmpty();i++)
                point=CombatDamageTargetsR44.clipBladeSweepR45(target,blades.get(i)[0],blades.get(i)[1],blades.get(i+1)[1],blades.get(i+1)[0],radius);
            if(point.isEmpty()){trace("  {} not met by the sweep",target.getType().toShortString());continue;}
            Vec3 p=point.get();
            if(!clearRay(e,before.base(),p)||!clearRay(e,after.base(),p)
                    ||!clearRay(e,e.position().add(0,Math.max(2,before.base().y-e.getY()),0),before.base())
                    ||!clearRay(e,e.position().add(0,Math.max(2,after.base().y-e.getY()),0),after.base()))
            {
                if(TRACE)trace("  {} met at {} but a block is in the way: base-before {} base-after {} body-before {} body-after {}",target.getType().toShortString(),p,
                        clearRay(e,before.base(),p),clearRay(e,after.base(),p),clearRay(e,e.position().add(0,Math.max(2,before.base().y-e.getY()),0),before.base()),
                        clearRay(e,e.position().add(0,Math.max(2,after.base().y-e.getY()),0),after.base()));
                continue;
            }
            int sequence=state.getInt("sequence");var admission=runtime.hits.admit(sequence,target.getUUID());
            if(!admission.allowsDamage()){trace("  {} met at {}: not admitted ({})",target.getType().toShortString(),p,admission);continue;}
            boolean accepted=false,absorbed=false;float beforeField=field(target);long started=runtime.hits.startedAt();
            Vec3 direction=target.position().subtract(e.position()).multiply(1,0,1).normalize();
            try
            {
                // Only an admitted real blade/body/LOS contact reaches this cooldown-tagged source.
                var source=com.projectseele.registry.ModDamageTypesR45.ordinaryContact(e);
                accepted=CombatDamageTargetsR44.hurt(target,source,damage,p,direction,CombatDamageTargetsR44.Weapon.CONTACT);
            }
            finally
            {
                try{absorbed=EvaContactHitsR45.settledContactR46(false,beforeField,field(target));}
                finally{runtime.hits.finishAttempt(sequence,started,target.getUUID(),accepted||absorbed);}
            }
            trace("  {} hit at {} for {}: accepted {} absorbed {}",target.getType().toShortString(),p,damage,accepted,absorbed);
            if((accepted||absorbed)&&!runtime.soundPlayed){runtime.soundPlayed=true;e.swordContactSoundR45(p);}
            if(accepted&&target instanceof LivingEntity living)
                living.knockback(state.getBoolean("heavy")?2:1.1,e.getX()-target.getX(),e.getZ()-target.getZ());
        }
    }
    private EvaSwordActionsR45() {}
}
