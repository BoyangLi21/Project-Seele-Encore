package com.projectseele.entity;

/**
 * R66: on a climb the forearms take the hands' turn (the owner, 2026-11-30: climbing a building or the shaft, the
 * hands and arms still look awkward).
 * <p>
 * A palm set flat to a wall, or laid on a ledge's top, is turned about the forearm's length against the way the
 * elbow alone leaves the forearm: by 60 to 105 degrees on the shaft's wall, by 130 to 170 over a ledge (measured
 * on captures). The arm as drawn has its forearm rolled by the elbow's hinge only and its hand given the turn it
 * was asked for, so all of that stood in the wrist, wrung round. While a Unit climbs, the drawn arm's forearm
 * takes this share of it (EvaRigTransforms.pronate, the last step of EvaPoseGraph's commit), as a forearm does.
 */
public final class EvaClimbHandsR66
{
    /** The share of a hand's turn about its forearm's length that the forearm takes. */
    public static final float SHARE=.8F;

    private EvaClimbHandsR66(){}

    /** {@link #SHARE} while this Unit is on the shaft's wall or climbing over a ledge, 0 otherwise. */
    public static float forearmShare(EvaUnit01Entity eva)
    {
        boolean climbing=EvaDogmaClimbR66.active(eva)
                ||EvaFieldActionsR45.active(eva)&&EvaFieldActionsR45.CLIMB.equals(EvaFieldActionsR45.clip(eva));
        return climbing?SHARE:0;
    }
}
