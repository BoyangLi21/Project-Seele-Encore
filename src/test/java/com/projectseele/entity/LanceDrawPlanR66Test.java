package com.projectseele.entity;

/**
 * The lance drawn out of Lilith: the spear only moves with a hand closed on it, a hand changes its place on the
 * shaft only while it is lifted off it and never while the other is, the fork is free at the tick the plan names,
 * and the action ends with the hands where the lance is held afterwards.
 * {@code full} is her spear's length over the held lance's in the formal world (100.2 over 68).
 */
public final class LanceDrawPlanR66Test
{
    private static final float FULL = 100.2F / LanceDrawPlanR66.HELD;

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static boolean holds(float[] grip)
    {
        return grip[1] >= .999F && grip[2] < 1.0E-3F;
    }

    public static void main(String[] args)
    {
        float step = .25F, moved = 0;
        int both = 0, one = 0;
        for (float t = 0; t <= LanceDrawPlanR66.END; t += step)
        {
            float[] left = LanceDrawPlanR66.grip("l", t, FULL), right = LanceDrawPlanR66.grip("r", t, FULL);
            float[] leftNext = LanceDrawPlanR66.grip("l", t + step, FULL), rightNext = LanceDrawPlanR66.grip("r", t + step, FULL);
            float drawn = LanceDrawPlanR66.drawn(t), next = LanceDrawPlanR66.drawn(t + step);
            if (t < LanceDrawPlanR66.GRIP_AT) check(Math.abs(drawn) < 1.0E-4F, "the spear moves before the hand has closed on it, at " + t);
            if (t >= LanceDrawPlanR66.GRIP_AT)
            {
                check(holds(left) || holds(right), "no hand holds the lance at " + t);
                if (holds(left) && holds(right)) both++; else one++;
            }
            // Past the first shudder the spear only comes out.
            if (t >= 28) check(next >= drawn - 1.0E-4F, "the spear goes back into her at " + t);
            // The two long heaves are made with both hands on.
            if (t >= 46 && t <= 60 || t >= 72 && t <= 86)
                check(holds(left) && holds(right), "a heave with one hand at " + t);
            // A hand's place on the shaft changes only while it is off it, and the other holds meanwhile.
            if (Math.abs(leftNext[0] - left[0]) > 1.0E-4F)
                check(!holds(left) || !holds(leftNext), "the left hand slides on the shaft at " + t);
            if (Math.abs(rightNext[0] - right[0]) > 1.0E-4F)
                check(!holds(right) || !holds(rightNext), "the right hand slides on the shaft at " + t);
            if (left[1] >= .999F && left[2] > 1.0E-3F) check(holds(right), "both hands off the shaft at " + t);
            if (right[1] >= .999F && right[2] > 1.0E-3F) check(holds(left), "both hands off the shaft at " + t);
            moved = Math.max(moved, next - drawn);
        }
        check(Math.abs(LanceDrawPlanR66.drawn(LanceDrawPlanR66.END) - LanceDrawPlanR66.DRAWN) < 1.0E-3F, "the spear is not drawn its whole way");
        check(LanceDrawPlanR66.DRAWN > LanceDrawPlanR66.EMBEDDED + 2, "the fork is not drawn clear of her");
        check(LanceDrawPlanR66.drawn(LanceDrawPlanR66.FREE_AT) >= LanceDrawPlanR66.EMBEDDED
                && LanceDrawPlanR66.drawn(LanceDrawPlanR66.FREE_AT - 1) < LanceDrawPlanR66.EMBEDDED, "FREE_AT is not the tick the fork leaves her chest");
        check(LanceDrawPlanR66.FREE_AT < LanceDrawPlanR66.TURN_AT, "the Unit turns away before the fork is out");
        float[] left = LanceDrawPlanR66.grip("l", LanceDrawPlanR66.END, FULL), right = LanceDrawPlanR66.grip("r", LanceDrawPlanR66.END, FULL);
        check(holds(left) && Math.abs(left[0] - LanceDrawPlanR66.REAR) < 1.0E-3F, "the left hand does not end at the butt");
        check(holds(right) && Math.abs(right[0] - LanceDrawPlanR66.GRIP) < 1.0E-3F, "the right hand does not end at the grip");
        check(LanceDrawPlanR66.REAR < LanceDrawPlanR66.GRIP && LanceDrawPlanR66.GRIP < LanceDrawPlanR66.HELD, "the grips are not on the lance");
        check(Math.abs(LanceDrawPlanR66.weight(LanceDrawPlanR66.END)) < 1.0E-3F, "the Unit does not end standing even");
        System.out.printf("LanceDrawPlanR66Test: drawn %.1f blocks, free at tick %d, both hands on for %.0f%% of the time held, fastest %.2f blocks a tick%n",
                LanceDrawPlanR66.DRAWN, LanceDrawPlanR66.FREE_AT, 100.0 * both / (both + one), moved / step);
    }

    private LanceDrawPlanR66Test() {}
}
