package com.projectseele.entity;

/**
 * R66: what a climbing Unit's wrists may do (the owner, 2026-11-30 and again 2026-12-02: climbing a building or
 * the shaft, the arms and hands still go wrong).
 * <p>
 * The climbs ask each hand for a turn: flat to a wall with its fingers up, laid on a ledge's top with its fingers
 * ahead. With the elbows pointed back off the wall the forearms came up to the wall turned the other way, and the
 * hand was wrung round its forearm by 130 to 170 degrees to get there. Rolling the forearm itself to take most of
 * that (2026-11-30) wrung the elbow instead, by up to 99 degrees, and the share of it jumped near a half turn: the
 * elbow is a hinge and the skin round it was twisted with the forearm. Now the elbows point out to the sides, as
 * an arm hangs from a ledge or climbs (the palm then comes up towards the wall), the ledge climb's arms are solved
 * on their hinges, and the hand as drawn is kept within what a forearm and a wrist do (EvaRigTransforms.limitWrist,
 * the last step of EvaPoseGraph's commit): at most TWIST_MOST degrees round the forearm, of which the forearm
 * takes FOREARM_SHARE and the wrist the rest, and BEND_MOST off it. (Hung back off the shaft's plate the hands are
 * ahead of the shoulders, and no way of pointing the elbows lays the palm on the plate: it asked 90 to 99 degrees
 * round the forearm, and the hand stood half turned at a limit of 45.)
 */
public final class EvaClimbHandsR66
{
    /** The most a hand is turned about its forearm's length while climbing (degrees either way): a forearm's own range. */
    public static final float TWIST_MOST=90;
    /** The share of that turn the forearm takes (the elbow's skin is wrung by it), the wrist taking the rest. */
    public static final float FOREARM_SHARE=.4F;
    /** The most a hand is bent off its forearm's line while climbing (degrees). */
    public static final float BEND_MOST=80;

    private EvaClimbHandsR66(){}

    /** Whether this Unit is on the shaft's wall or climbing over a ledge. */
    public static boolean climbing(EvaUnit01Entity eva)
    {
        return EvaDogmaClimbR66.active(eva)
                ||EvaFieldActionsR45.active(eva)&&EvaFieldActionsR45.CLIMB.equals(EvaFieldActionsR45.clip(eva));
    }
}
