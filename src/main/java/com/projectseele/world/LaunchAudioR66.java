package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.registry.ModSounds;
import com.projectseele.util.WeakIdentityMap;
import java.util.EnumSet;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * R66: the six surfacing cues the owner chose on 2026-11-30 (Codex original synthesis, docs/ASSETS.md). Each plays
 * once per launch at the moment its mechanism moves. The cues of the moving machine (catapult, rush, stop,
 * restraints) are heard by street listeners where they happen and by the pilot through the plug, never both; the
 * road hatch and the guide rails are only where they are.
 * <p>
 * The surfacing redo calls these by name: {@link #railExtend} as the two guide rails begin to rise (no rail moves
 * yet), and it may move the others to its own moments. With the same launch data and task a second call for a
 * cue is ignored.
 */
public final class LaunchAudioR66
{
    public enum Cue
    {
        CATAPULT("launch_catapult",192,true),
        HATCH_SLIDE("launch_hatch_slide",128,false),
        RAIL_EXTEND("launch_rail_extend",112,false),
        RUSH("launch_rush",128,true),
        STOP("launch_stop",192,true),
        RESTRAINT_RELEASE("launch_restraint_release",64,true);

        /** The sound event's name. */
        public final String event;
        /** Blocks it reaches: the server sends it no farther and sounds.json fades it out there. */
        public final int reach;
        /** The pilot hears it through the plug, not from where it happens. */
        public final boolean cockpit;
        Cue(String event,int reach,boolean cockpit){this.event=event;this.reach=reach;this.cockpit=cockpit;}
    }

    private static final String KEY="LaunchAudioR66";
    /**
     * The top of a surface hatch lies this far below the feet of a Unit stopped over it (the deployment receiver's
     * hatch frame is 3.98 under the stopped root, and the Unit lands 3 lower): the rush begins as the head comes up
     * through that plane.
     */
    static final double MOUTH_BELOW_STOP=4;

    /**
     * Plays a cue. With launch data and its task, only the first call for this launch plays (kept in the data, so
     * a reload does not play it again). Returns whether it played.
     */
    public static boolean play(Cue cue,ServerLevel level,@Nullable EvaUnit01Entity eva,Vec3 point,@Nullable CompoundTag launchData,@Nullable UUID task)
    {
        if(launchData!=null&&task!=null&&!once(launchData,task,cue))return false;
        var event=ModSounds.LAUNCH.get(cue).get();
        if(cue.cockpit)FacilityRouteAudioR53.mechanical(level,eva,point,event,1F,1F,1F);
        else level.playSound(null,point.x,point.y,point.z,event,SoundSource.BLOCKS,1F,1F);
        ProjectSeele.LOGGER.info("R66 launch cue {} eva={} at {}",cue,eva==null?"none":eva.getId(),
                String.format(java.util.Locale.ROOT,"%.1f %.1f %.1f",point.x,point.y,point.z));
        return true;
    }

    /** For the surfacing redo: the two guide rails begin to push up out of the road at hatchCentre. */
    public static boolean railExtend(ServerLevel level,@Nullable EvaUnit01Entity eva,Vec3 hatchCentre,@Nullable CompoundTag launchData,@Nullable UUID task)
    {return play(Cue.RAIL_EXTEND,level,eva,hatchCentre,launchData,task);}

    /** The rack's shoulder clamps, where the stop's blow and the restraints' latches are heard. */
    public static Vec3 shoulders(EvaUnit01Entity eva){return eva.position().add(0,eva.getBbHeight()*.82,0);}

    public static boolean played(CompoundTag launchData,UUID task,Cue cue)
    {
        var tag=launchData.getCompound(KEY);
        return tag.hasUUID("Task")&&tag.getUUID("Task").equals(task)&&tag.getBoolean(cue.name());
    }

    private static boolean once(CompoundTag launchData,UUID task,Cue cue)
    {
        var tag=launchData.getCompound(KEY);
        if(!tag.hasUUID("Task")||!tag.getUUID("Task").equals(task)){tag=new CompoundTag();tag.putUUID("Task",task);}
        if(tag.getBoolean(cue.name()))return false;
        tag.putBoolean(cue.name(),true);launchData.put(KEY,tag);
        return true;
    }

    /**
     * Each committed step of a rack launch (NervRouteRuntimeR52): the rush as the head comes up through the road,
     * the stop as the rack arrives at its top. stopFeetY is where the Unit's feet stand when it has.
     */
    static void ascent(ServerLevel level,EvaUnit01Entity eva,CompoundTag data,UUID task,double stopFeetY,boolean arrived)
    {
        double mouth=stopFeetY-MOUTH_BELOW_STOP;
        if(eva.getY()+eva.getBbHeight()>=mouth&&!played(data,task,Cue.RUSH))
            play(Cue.RUSH,level,eva,new Vec3(eva.getX(),mouth,eva.getZ()),data,task);
        if(arrived)play(Cue.STOP,level,eva,shoulders(eva),data,task);
    }

    /** The in-shaft rail friction ends where the rush takes over. */
    static boolean leftShaft(CompoundTag data,UUID task){return played(data,task,Cue.RUSH);}

    // The older bed launch (EvaUnit01Entity LAUNCH_LOCKED/ASCENT/CLEAR), with no task data: once per catapult start.
    private static final WeakIdentityMap<EvaUnit01Entity,EnumSet<Cue>> LEGACY=new WeakIdentityMap<>();

    public static void legacyCatapult(EvaUnit01Entity eva)
    {
        if(!(eva.level() instanceof ServerLevel level))return;
        LEGACY.put(eva,EnumSet.of(Cue.CATAPULT));
        play(Cue.CATAPULT,level,eva,eva.position().add(0,2,0),null,null);
    }

    /** One ascent tick of the bed launch: the rush as the head comes up through the deck. */
    public static void legacyAscent(EvaUnit01Entity eva,double deckY)
    {
        if(!(eva.level() instanceof ServerLevel level))return;
        var played=LEGACY.get(eva);
        if(played==null||played.contains(Cue.RUSH)||eva.getY()+eva.getBbHeight()<deckY)return;
        played.add(Cue.RUSH);
        play(Cue.RUSH,level,eva,new Vec3(eva.getX(),deckY,eva.getZ()),null,null);
    }

    /** The bed launch's rack stops at the deck. */
    public static void legacyStop(EvaUnit01Entity eva)
    {
        if(!(eva.level() instanceof ServerLevel level))return;
        var played=LEGACY.get(eva);
        if(played!=null&&!played.add(Cue.STOP))return;
        play(Cue.STOP,level,eva,shoulders(eva),null,null);
    }

    private LaunchAudioR66(){}
}
