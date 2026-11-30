package com.projectseele.entity;

import com.projectseele.registry.ModSounds;
import com.projectseele.util.WeakIdentityMap;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Sparse positional cues. Contact, air and material sounds have distinct roles. */
public final class CombatFoleyR36
{
    private static final WeakIdentityMap<LivingEntity,Long> STEPS=new WeakIdentityMap<>();
    private static void play(LivingEntity actor,Vec3 point,SoundEvent sound,float volume,float pitch)
    {
        if(actor.level().isClientSide||actor.isSilent())return;
        actor.level().playSound(null,point.x,point.y,point.z,SoundEvent.createFixedRangeEvent(sound.getLocation(),384),actor instanceof Angel?SoundSource.HOSTILE:SoundSource.PLAYERS,volume,pitch);
    }
    public static void step(LivingEntity actor,Vec3 foot,boolean soil,float load)
    {
        long now=actor.level().getGameTime();if(now-STEPS.getOrDefault(actor,-100L)<3)return;STEPS.put(actor,now);
        var ground=actor.level().getBlockState(net.minecraft.core.BlockPos.containing(foot.x,foot.y-.2,foot.z));
        soil|=ground.is(net.minecraft.tags.BlockTags.DIRT)||ground.is(net.minecraft.tags.BlockTags.SAND)||ground.is(net.minecraft.tags.BlockTags.LEAVES);
        play(actor,foot,actor instanceof SachielEntity?ModSounds.SACHIEL_FOOT.get():soil?ModSounds.EVA_FOOT_SOIL.get():ModSounds.EVA_FOOT_CONCRETE.get(),2.5F*load,
                .96F+.08F*actor.getRandom().nextFloat());
    }
    /** Owner 2026-11-22: never on an attack (punch, kick, knife, slam, grab reach); only body moves and transport. */
    public static void load(EvaUnit01Entity actor)
    {play(actor,actor.position().add(0,actor.getBbHeight()*.57,0),ModSounds.EVA_JOINT_LOAD.get(),.8F,1);}
    /** Called once by a transport job after stable physical bearing contact. */
    public static void airliftTouchdown(EvaUnit01Entity actor,Vec3 contact)
    {
        play(actor,contact,ModSounds.EVA_LAND.get(),4.2F,.92F);
        play(actor,contact.add(0,actor.getBbHeight()*.18,0),
                ModSounds.EVA_JOINT_LOAD.get(),.9F,.86F);
        com.projectseele.ProjectSeele.LOGGER.info("EVA transport load transferred: unit={} contact={}",actor.getUUID(),contact);
    }
    public static void swing(SachielEntity actor)
    {play(actor,SachielStrike.sample(actor,0).hand(),ModSounds.SACHIEL_SWING.get(),1.5F,1);}
    /** An Angel's blow leaving, on the shared giant-limb air sound. */
    public static void angelSwing(LivingEntity actor,Vec3 point,float volume,float pitch)
    {play(actor,point,ModSounds.SACHIEL_SWING.get(),volume,pitch);}
    /** Plays once, when an Angel's field pool first reaches empty. */
    public static void fieldBroken(LivingEntity actor,float before,float after)
    {if(before>0&&after<=0){play(actor,actor.getBoundingBox().getCenter(),ModSounds.EVA_AT_TEAR.get(),3F,1);com.projectseele.world.CombatVoiceR66.fieldBroken(actor);}}
    /** A self-destruct countdown, on the charge sound stretched to its length. */
    public static void selfDestructWarning(LivingEntity actor,int ticks)
    {play(actor,actor.getBoundingBox().getCenter(),ModSounds.BEAM_CHARGE.get(),3F,net.minecraft.util.Mth.clamp(52F/ticks,.5F,2F));}
    /**
     * A blow's contact. fieldCue: a field took this heavy blow and AtFieldAudioR66 sounds it, so the blow adds
     * nothing (R66: a field is heard only there; an ordinary blow on a field keeps its contact sound).
     */
    public static void impact(LivingEntity actor,LivingEntity target,Vec3 point,boolean fieldCue,boolean heavy)
    {
        if(fieldCue)return;
        var sound=heavy?ModSounds.EVA_IMPACT_HEAVY.get():target instanceof EvaUnit01Entity?ModSounds.EVA_ARMOR_IMPACT.get():ModSounds.EVA_IMPACT.get();
        play(actor,point,sound,heavy?4.4F:3.2F,1);
    }
    private CombatFoleyR36(){}
}
