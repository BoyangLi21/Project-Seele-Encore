package com.projectseele.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.projectseele.util.WeakIdentityMap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * The Lance of Longinus in a Unit's hands, from its own clips (R66): a stance, a walk, a run and a walk backward, a
 * thrust and a sweep, made from captures of a long weapon held as a spear is (tools/finale/lance_mocap.py; a private
 * asset, never in the repository). Up to R65 the lance had the poses keyed in August: one still stance for the
 * trunk and the arms over the bare-handed legs, and one thrust for both attacks.
 * <p>
 * The clips' bodies are read by {@link EvaBodyPose} as its other clips are and go through the same terrain layers.
 * What is kept here is what a body clip cannot carry: the line the lance lies on. Standing and walking it rides on
 * the chest where the stance has it; in a strike each frame has its own, through the two wrists as the capture left
 * them. The renderer lays the lance on that line and closes both fists on it.
 * <p>
 * A strike is timed on each client from the Unit's own attack counters, which every client has: the light attack
 * is the thrust, the heavy attack the sweep. What they hit and when is decided as before, on the server, as the
 * attack is asked for.
 */
public final class EvaLanceHoldR66
{
    public static final String FILE="eva_lance_hold_r66.json";
    public static final String STANCE="lance_stance_r66",WALK="lance_walk_r66",RUN="lance_run_r66",BACK="lance_back_r66",THRUST="lance_thrust_r66",SWEEP="lance_sweep_r66";
    /** -Dprojectseele.lanceHoldR66=false: hold the lance as up to R65 (review only). */
    private static final boolean ENABLED=!"false".equals(System.getProperty("projectseele.lanceHoldR66"));
    /** Ticks a strike eases in from the stance over, and out to it. */
    private static final float IN=2,OUT=4;
    /** Ticks a strike that the next one cuts short takes to give way to it. */
    private static final float OVER=4;

    /**
     * The lance's line in the pose's space: where the right hand holds the shaft, which way it points, how far ahead
     * of that hand the left one is (blocks); and how the performer's arms hold it: which way the back of each hand
     * faces, and which way each elbow stands off the line from its shoulder to its wrist.
     */
    public record Line(Vector3f grip,Vector3f along,float ahead,Vector3f backRight,Vector3f backLeft,Vector3f elbowRight,Vector3f elbowLeft) {}
    /** A strike going on: its clip, how far through it is (0 to 1), and how much of the body it has (0 to 1). */
    public record Strike(String clip,float phase,float weight) {}
    private record Lines(float seconds,float contact,float[][] rows) {}
    /**
     * Where the stance stands and holds, in the pose's space: the lance's line, and the two ankles. What leads into
     * the stance ends on these (the draw out of Lilith).
     */
    public record Stance(Vector3f grip,Vector3f along,Vector3f ankleLeft,Vector3f ankleRight) {}
    private static Stance stance;

    /** In the chest's own frame: the stance's line and arms, which the chest carries through the gaits. */
    private static Line carry;
    private static String carryBone="torso_upper";
    private static final Map<String,Lines> STRIKES=new HashMap<>();

    private static final class Clock {int melee,smash;boolean seen;String clip,wasClip;double start,wasStart,wasCut;}
    private static final WeakIdentityMap<EvaUnit01Entity,Clock> CLOCKS=new WeakIdentityMap<>();

    /** From {@link EvaBodyPose}'s reload: the lines that go with the clips of the file, or nothing with no file. */
    static void load(JsonObject file)
    {
        carry=null;
        stance=null;
        STRIKES.clear();
        if (file==null || !file.has("carry") || !file.getAsJsonObject("carry").has("back_r")) return;
        if (file.has("stance"))
        {
            JsonObject s=file.getAsJsonObject("stance");
            stance=new Stance(vector(s.getAsJsonArray("grip"),0),vector(s.getAsJsonArray("along"),0).normalize(),
                    vector(s.getAsJsonArray("ankle_l"),0),vector(s.getAsJsonArray("ankle_r"),0));
        }
        JsonObject c=file.getAsJsonObject("carry");
        carryBone=c.get("bone").getAsString();
        carry=new Line(vector(c.getAsJsonArray("grip"),0),vector(c.getAsJsonArray("along"),0).normalize(),c.get("left_hand_ahead_blocks").getAsFloat(),
                vector(c.getAsJsonArray("back_r"),0).normalize(),vector(c.getAsJsonArray("back_l"),0).normalize(),
                vector(c.getAsJsonArray("elbow_r"),0).normalize(),vector(c.getAsJsonArray("elbow_l"),0).normalize());
        for (String name : new String[]{THRUST,SWEEP})
        {
            JsonObject clip=file.getAsJsonObject("clips").getAsJsonObject(name);
            if (clip==null || !clip.has("lance")) continue;
            JsonArray rows=clip.getAsJsonArray("lance");
            // each row: the line through the two wrists (7), the backs of the right and the left hand (6), and how far
            // the lance is turned to the middle line about the right hand (radians, to the left; a thrust's)
            int width=rows.get(0).getAsJsonArray().size();
            if (width<13) continue;
            float[][] lines=new float[rows.size()][14];
            for (int i=0;i<lines.length;i++) for (int j=0;j<Math.min(width,14);j++) lines[i][j]=rows.get(i).getAsJsonArray().get(j).getAsFloat();
            STRIKES.put(name,new Lines(clip.get("duration_seconds").getAsFloat(),clip.has("contact_phase") ? clip.get("contact_phase").getAsFloat() : .4F,lines));
        }
    }

    private static Vector3f vector(JsonArray a,int from)
    {
        return new Vector3f(a.get(from).getAsFloat(),a.get(from+1).getAsFloat(),a.get(from+2).getAsFloat());
    }

    /** Ticks from a strike's beginning to the moment its point arrives (the server lands the hit then). */
    public static int contactTicks(String clip)
    {
        Lines lines=STRIKES.get(clip);
        return lines==null ? 0 : Math.max(0,Math.round(lines.seconds()*20*lines.contact()));
    }

    /** The stance's own line and ankles, or null without the clips (or with them switched off). */
    public static Stance stance()
    {
        return ENABLED && carry!=null && STRIKES.size()==2 ? stance : null;
    }

    /** Whether this Unit holds the lance by its own clips: they are there, the lance is in its hands, and it is on its feet. */
    public static boolean holds(EvaUnit01Entity e)
    {
        return ENABLED && carry!=null && STRIKES.size()==2 && e.getWeapon()==EvaUnit01Entity.WEAPON_LANCE && !e.isExperimentalUnit()
                && e.getUnitVariant()<=2 && EvaBodyPose.hasCombatClip(e,STANCE) && !e.isPilotProne() && !e.isPilotCrouching();
    }

    /**
     * The strike this Unit is in, or null. Client only: it is read off the attack counters as they change. A
     * counter seen for the first time starts nothing (a Unit met in the middle of its fight).
     */
    public static Strike strike(EvaUnit01Entity e,float partial)
    {
        if (!e.level().isClientSide || !holds(e)) return null;
        Clock clock=CLOCKS.computeIfAbsent(e,ignored->new Clock());
        int melee=e.meleeSequenceR66(),smash=e.smashSequenceR66();
        double now=e.level().getGameTime()+partial;
        if (!clock.seen) {clock.seen=true;clock.melee=melee;clock.smash=smash;}
        // (It begins on the tick the counter was seen on, whatever part of a tick the asker is drawing: this is asked
        // by several things in a frame, each with its own part of the tick, and one that asked from earlier in the
        // tick than the one who saw the counter change found the strike not begun and ended it.)
        if (smash!=clock.smash || melee!=clock.melee)
        {
            // A strike asked for while the last is still on its way back cuts it short: it gives way over a few
            // ticks (giving) and is not dropped where it is.
            long begun=e.level().getGameTime();
            boolean going=clock.clip!=null && begun-clock.start<STRIKES.get(clock.clip).seconds()*20;
            clock.wasClip=going ? clock.clip : null;
            clock.wasStart=clock.start;
            clock.wasCut=begun;
            clock.clip=smash!=clock.smash ? SWEEP : THRUST;
            clock.start=begun;
            clock.smash=smash;
            clock.melee=melee;
        }
        if (clock.clip==null) return null;
        float ticks=STRIKES.get(clock.clip).seconds()*20,t=(float)Math.max(0,now-clock.start);
        if (t>=ticks) {clock.clip=null;return null;}
        float weight=EvaKeyPosesR57.ease(t/IN)*EvaKeyPosesR57.ease((ticks-t)/OUT);
        return new Strike(clock.clip,t/ticks,weight);
    }

    /**
     * The strike the one going on cut short, while it still gives way to it (its own weight falling to nothing over
     * a few ticks); null with none. With keys pressed one after the other the light attack comes again before the
     * thrust is back in the stance.
     */
    public static Strike giving(EvaUnit01Entity e,float partial)
    {
        if (strike(e,partial)==null) return null;
        Clock clock=CLOCKS.get(e);
        if (clock==null || clock.wasClip==null) return null;
        double now=e.level().getGameTime()+partial;
        float since=(float)Math.max(0,now-clock.wasCut);
        if (since>=OVER) {clock.wasClip=null;return null;}
        float ticks=STRIKES.get(clock.wasClip).seconds()*20,t=(float)Mth.clamp(now-clock.wasStart,0,ticks);
        return new Strike(clock.wasClip,t/ticks,EvaKeyPosesR57.ease(t/IN)*EvaKeyPosesR57.ease((ticks-t)/OUT)*(1-EvaKeyPosesR57.ease(since/OVER)));
    }

    /** The stance's line and arms as this body's chest carries them now (the pose's space). */
    public static Line carried(EvaBodyPose.Sample pose)
    {
        Matrix4f chest=pose.matrix(carryBone);
        return new Line(chest.transformPosition(new Vector3f(carry.grip())),chest.transformDirection(new Vector3f(carry.along())).normalize(),carry.ahead(),
                chest.transformDirection(new Vector3f(carry.backRight())).normalize(),chest.transformDirection(new Vector3f(carry.backLeft())).normalize(),
                chest.transformDirection(new Vector3f(carry.elbowRight())).normalize(),chest.transformDirection(new Vector3f(carry.elbowLeft())).normalize());
    }

    /**
     * How much of the arms is a strike's own (0 to 1): the share of the body the strike going on, and one it cut
     * short, have between them. With all of it the wrists are where the clip has them and the lance lies through
     * the two palms; with none the chest carries the lance and the hands go to it.
     */
    public static float owning(EvaUnit01Entity e,float partial)
    {
        Strike strike=strike(e,partial);
        if (strike==null) return 0;
        Strike cut=giving(e,partial);
        return 1-(1-strike.weight())*(cut==null ? 1 : 1-cut.weight());
    }

    /**
     * How far the lance is turned about the right hand towards the line the Unit faces along (radians, to the left):
     * a thrust's point comes onto that line as it goes out, the performer having thrust beside his body.
     */
    public static float toTheMiddle(EvaUnit01Entity e,float partial)
    {
        float turn=0;
        for (Strike strike : new Strike[]{giving(e,partial),strike(e,partial)}) if (strike!=null)
        {
            float[][] rows=STRIKES.get(strike.clip()).rows();
            float at=Mth.clamp(strike.phase(),0,1)*(rows.length-1);
            int a=(int)at,b=Math.min(a+1,rows.length-1);
            turn=Mth.lerp(strike.weight(),turn,Mth.lerp(at-a,rows[a][13],rows[b][13]));
        }
        return turn;
    }

    /**
     * The lance's line for a body as posed, and how its arms hold it: carried on its chest as the stance has them,
     * and in a strike more and more the strike's own (the line and the hands' faces from the clip's rows, the elbows
     * as the clip's own arms have them). {@code pose} is the body before the hands are closed on the shaft: its
     * chest is read from it, and in a strike its arms.
     */
    public static Line line(EvaUnit01Entity e,EvaBodyPose.Sample pose,float partial)
    {
        Matrix4f chest=pose.matrix(carryBone);
        Vector3f grip=chest.transformPosition(new Vector3f(carry.grip())),along=chest.transformDirection(new Vector3f(carry.along())).normalize();
        Vector3f backRight=chest.transformDirection(new Vector3f(carry.backRight())).normalize(),backLeft=chest.transformDirection(new Vector3f(carry.backLeft())).normalize();
        Vector3f elbowRight=chest.transformDirection(new Vector3f(carry.elbowRight())).normalize(),elbowLeft=chest.transformDirection(new Vector3f(carry.elbowLeft())).normalize();
        float ahead=carry.ahead();
        // (a strike cut short first, as far as it still has the body; then the one going on)
        for (Strike strike : new Strike[]{giving(e,partial),strike(e,partial)}) if (strike!=null)
        {
            float[][] rows=STRIKES.get(strike.clip()).rows();
            float at=Mth.clamp(strike.phase(),0,1)*(rows.length-1);
            int a=(int)at,b=Math.min(a+1,rows.length-1);
            float part=at-a,w=strike.weight();
            grip.lerp(row(rows,a,b,part,0),w);
            along.lerp(row(rows,a,b,part,3).normalize(),w).normalize();
            ahead=Mth.lerp(w,ahead,Mth.lerp(part,rows[a][6],rows[b][6]));
            backRight.lerp(row(rows,a,b,part,7).normalize(),w).normalize();
            backLeft.lerp(row(rows,a,b,part,10).normalize(),w).normalize();
            elbow(pose,"r",elbowRight,w);
            elbow(pose,"l",elbowLeft,w);
        }
        return new Line(grip,along,ahead,backRight,backLeft,elbowRight,elbowLeft);
    }

    /**
     * The lance at a strike's contact, from its clip's own row in the pose's space: grip xyz, along xyz, and how far
     * ahead of the grip the front hand is (blocks). Null without the clips. The server lands the strike along this
     * shaft (owner 2026-11-30, "改，沿枪身"), so the hit is where the lance is drawn.
     */
    public static float[] contactRow(String clip)
    {
        Lines lines=ENABLED ? STRIKES.get(clip) : null;
        if (lines==null) return null;
        float[][] rows=lines.rows();
        float at=Mth.clamp(lines.contact(),0,1)*(rows.length-1);
        int a=(int)at,b=Math.min(a+1,rows.length-1);
        float part=at-a;
        Vector3f grip=row(rows,a,b,part,0),along=row(rows,a,b,part,3).normalize();
        return new float[]{grip.x,grip.y,grip.z,along.x,along.y,along.z,Mth.lerp(part,rows[a][6],rows[b][6])};
    }

    /** The struck stretch of the shaft in the world, front hand to point: a contact row through the Unit's frame. */
    public static Vec3[] shaft(Matrix4f world,float[] row,float held,float grip)
    {
        Vector3f at=new Vector3f(row[0],row[1],row[2]),along=new Vector3f(row[3],row[4],row[5]).normalize();
        Vector3f front=world.transformPosition(new Vector3f(along).mul(row[6]/EvaScale.RENDER_SCALE).add(at));
        Vector3f point=world.transformPosition(new Vector3f(along).mul((held-grip)/EvaScale.RENDER_SCALE).add(at));
        return new Vec3[]{new Vec3(front.x,front.y,front.z),new Vec3(point.x,point.y,point.z)};
    }

    private static Vector3f row(float[][] rows,int a,int b,float part,int from)
    {
        return new Vector3f(rows[a][from],rows[a][from+1],rows[a][from+2]).lerp(new Vector3f(rows[b][from],rows[b][from+1],rows[b][from+2]),part);
    }

    /**
     * Turns {@code carried} towards the way this pose's own elbow stands off the line from its shoulder to its wrist,
     * by {@code weight}; less where the arm is nearly straight and its elbow stands off it by too little to tell.
     */
    private static void elbow(EvaBodyPose.Sample pose,String side,Vector3f carried,float weight)
    {
        Vector3f shoulder=pose.matrix("arm_"+side).transformPosition(new Vector3f(pose.rig.get("arm_"+side).pivot()));
        Vector3f elbow=pose.matrix("forearm_"+side).transformPosition(new Vector3f(pose.rig.get("forearm_"+side).pivot()));
        Vector3f wrist=pose.matrix("hand_"+side).transformPosition(new Vector3f(pose.rig.get("hand_"+side).pivot()));
        Vector3f reach=wrist.sub(shoulder);
        float length=reach.length();
        if (length<1e-4F) return;
        reach.div(length);
        Vector3f off=elbow.sub(shoulder);
        off.fma(-off.dot(reach),reach);
        float stands=off.length();
        if (stands<1e-4F) return;
        carried.lerp(off.div(stands),weight*EvaKeyPosesR57.ease(stands/(.12F*length))).normalize();
    }

    private EvaLanceHoldR66() {}
}
