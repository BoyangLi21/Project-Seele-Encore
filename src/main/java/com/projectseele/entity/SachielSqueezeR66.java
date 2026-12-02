package com.projectseele.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * R66: the real Sachiel's march down a Tokyo-3 street. The streets are some 22 blocks between fronts; the Angel is 25
 * across its shoulders and its arms swing out near 30 a side, so walking face first it scraped its arms through the
 * buildings on both sides (owner, 2026-12-02). It edges down the street sideways instead, facing the side its target
 * is on: front to back it is 16 deep, which a street holds. Its arms draw in and hang straight at its flanks, swinging a
 * little with the steps, and its box narrows to the folded body, so that it passes where that body passes (a bus stop
 * left the 18-wide box no way past). Folding happens only on the march, never in a fight: there the arms come free and
 * the box is the full one again.
 */
public final class SachielSqueezeR66
{
    /** Ticks for the arms to draw in or come free. */
    public static final int FOLD_TICKS=20;
    /** The box while folded, measured against the posed hulls: the folded body reaches 7.2 back and 8.3 ahead. */
    public static final float FOLDED_WIDTH=14F;
    /** The upper arm turned about its own length (the elbow's spike stops standing out), the elbow straight (its hinge reaches -87 degrees), the step's sway. */
    static final float ARM_TWIST=90F,ELBOW=-85F,SWAY=3F;

    /** One tick of the fold toward {@code folded}. */
    public static float approach(float now,boolean folded)
    {return Mth.approach(now,folded?1F:0F,1F/FOLD_TICKS);}

    /** How far the arms are drawn in, eased. */
    public static float weight(float before,float now,float partial)
    {float w=Mth.clamp(Mth.lerp(partial,before,now),0,1);return w*w*(3-2*w);}

    /** Draws the arms in by the actor's fold weight; the elbow solver after it keeps them within their hinges. */
    public static void pose(SachielEntity actor,EvaBodyPose.Sample pose,float partial)
    {
        float w=actor.squeezeWeightR66(partial);if(w<=1e-3F)return;
        // The arms hang and swing as one with the side step: both the same way, a pendulum behind the hips.
        float sway=SWAY*Mth.DEG_TO_RAD*Mth.sin(SachielTacticsR34.phase(actor,partial)*Mth.TWO_PI);
        for(String side:new String[]{"l","r"})
        {
            float mirror=side.equals("l")?1:-1;
            fold(pose,"arm_"+side,new Quaternionf().rotationZ(sway).rotateY(-ARM_TWIST*mirror*Mth.DEG_TO_RAD),w);
            fold(pose,"forearm_"+side,new Quaternionf().rotationX(ELBOW*Mth.DEG_TO_RAD),w);
            fold(pose,"hand_"+side,new Quaternionf(),w);
        }
        pose.dirty();
    }
    private static void fold(EvaBodyPose.Sample pose,String bone,Quaternionf target,float w)
    {
        var rotation=pose.rotations.get(bone);if(rotation==null)return;
        rotation.slerp(target,w);var position=pose.positions.get(bone);if(position!=null)position.mul(1-w);
    }

    /**
     * The facing for edging from {@code from} to {@code to}: square to the street (its heading rounded to the city's
     * grid, so a slant in the line does not turn the body) and toward {@code aim}'s side. NaN for no heading.
     */
    public static float sidleYaw(Vec3 from,Vec3 to,Vec3 aim)
    {
        double dx=to.x-from.x,dz=to.z-from.z;if(dx*dx+dz*dz<1e-8)return Float.NaN;
        float street=Math.round((float)Math.toDegrees(Math.atan2(-dx,dz))/90F)*90F;
        float left=Mth.wrapDegrees(street+90),right=Mth.wrapDegrees(street-90);
        if(aim==null)return right;
        double ax=aim.x-from.x,az=aim.z-from.z;
        return facing(left,ax,az)>facing(right,ax,az)?left:right;
    }
    private static double facing(float yaw,double x,double z)
    {double r=Math.toRadians(yaw);return -Math.sin(r)*x+Math.cos(r)*z;}

    private SachielSqueezeR66(){}
}
