package com.projectseele.entity;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * R66: the real Sachiel's march down a Tokyo-3 street. With the fight clips' arms it is 57 blocks across at the
 * forearms, and walking face first it scraped them through the buildings on both sides (owner, 2026-12-02); edging
 * down sideways was turned down (2026-12-03), an Angel walks forward. So on the march it walks face first as in
 * episode 1, its arms let down at its flanks: the upper arm as the rig rests (the elbow's spike back), the forearm 72
 * degrees short of straight (its hinge reaches -87), the hand in line, and the arms swinging a little against the legs,
 * the left forward as the right foot leads. That is 34 across at the hands, the trunk 20 and the legs 15. Its box
 * narrows to 14, so that it passes where the legs pass (a bus stop left the 18-wide box no way past); the line it walks
 * is SurfaceAngelCorridorR66. Only on the march, never in a fight: there the arms come free and the box is the full one.
 */
public final class SachielSqueezeR66
{
    /** Ticks for the arms to let down or come free. */
    public static final int FOLD_TICKS=20;
    /** The march box: the legs are 15 across and keep 2 blocks from every block on the walked line (measured offline). */
    public static final float FOLDED_WIDTH=14F;
    /** The forearm's bend, the arms' swing to either side of hanging, and where in the advance clip the right foot passes the left going forward. */
    static final float ELBOW=-72F,SWING=7F,LEAD_PHASE=.31F;

    /** One tick of the fold toward {@code folded}. */
    public static float approach(float now,boolean folded)
    {return Mth.approach(now,folded?1F:0F,1F/FOLD_TICKS);}

    /** How far the arms are let down, eased. */
    public static float weight(float before,float now,float partial)
    {float w=Mth.clamp(Mth.lerp(partial,before,now),0,1);return w*w*(3-2*w);}

    /** The arms' swing in degrees at a step phase, the left arm's sign: forward (+) while the right foot leads. */
    public static float swing(float phase)
    {return SWING*Mth.sin((phase-LEAD_PHASE)*Mth.TWO_PI);}

    /** Lets the arms down by the actor's fold weight; the elbow solver after it keeps them within their hinges. */
    public static void pose(SachielEntity actor,EvaBodyPose.Sample pose,float partial)
    {
        float w=actor.squeezeWeightR66(partial);if(w<=1e-3F)return;
        float swing=swing(SachielTacticsR34.phase(actor,partial))*Mth.DEG_TO_RAD;
        for(String side:new String[]{"l","r"})
        {
            float mirror=side.equals("l")?1:-1;
            fold(pose,"arm_"+side,new Quaternionf().rotationX(swing*mirror),w);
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

    private SachielSqueezeR66(){}
}
