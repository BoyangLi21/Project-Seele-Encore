package com.projectseele.world;

/**
 * R66: the jointed arms and the lean of one staff member at work, in the player model's pixels (StaffReachR66), eased
 * from frame to frame so that one gesture runs into the next. Between gestures the hands are where the game's own
 * arms hang and {@link #drawn} is false: the game's arms are shown again, in the same place.
 * Index 0 is the right arm, 1 the left. Pure: StaffConsoleR66Test plays every gesture at every station through it.
 */
public final class StaffArmsR66
{
    private static final float LEAN_OVER = .16F, EAR_X = 4.7F, EAR_Y = -3.2F, EAR_Z = -.8F;

    public final float[][] shoulder = new float[2][], elbow = new float[2][], hand = new float[2][];
    public float forward, over;
    public boolean drawn;
    private final float[] ear = new float[2];
    private float last = Float.NaN;

    /** Which way the game's own arm hangs after its model animation (ModelPart order: x, then y, then z). */
    public static float[] hanging(float xRot, float yRot, float zRot)
    {
        double sx = Math.sin(xRot), cx = Math.cos(xRot), x = sx * Math.sin(yRot), z = sx * Math.cos(yRot);
        return new float[]{(float) (x * Math.cos(zRot) - cx * Math.sin(zRot)), (float) (x * Math.sin(zRot) + cx * Math.cos(zRot)), (float) z};
    }

    /**
     * @param time   the figure's running clock in ticks; a second call at the same time changes nothing (shadow passes)
     * @param age    ticks since the gesture {@code packed} began
     * @param target the gesture's point
     * @param right  the resting right arm's direction, {@code left} the left one's (hanging)
     */
    public void update(float time, int packed, float age, int seed, float[] target, float[] right, float[] left, float width)
    {
        int kind = StaffGestureR66.kind(packed);
        float b = StaffGestureR66.blend(packed, age);
        float wantForward = 0, wantOver = 0;
        int hands = StaffReachR66.handFor(target);
        if (b > 0) switch (kind)
        {
            case StaffGestureR66.PRESS -> wantForward = Math.max(0, StaffReachR66.leanFor(target, hands, width)) * b;
            case StaffGestureR66.TYPE -> wantForward = Math.max(0, Math.max(StaffReachR66.leanFor(key(target, -1), -1, width),
                    StaffReachR66.leanFor(key(target, 1), 1, width))) * b;
            case StaffGestureR66.LEAN ->
            {
                wantForward = .07F * b;
                wantOver = Math.copySign(LEAN_OVER, target[0]) * b;
            }
            default -> { }
        }
        float step = time - last, ease = !(step >= 0 && step < 10) ? 1 : 1 - (float) Math.exp(-.6F * step);
        last = time;
        forward += (wantForward - forward) * ease;
        over += (wantOver - over) * ease;
        boolean resting = b <= 0 && Math.abs(forward) < .01F && Math.abs(over) < .01F;
        for (int i = 0; i < 2; i++)
        {
            int side = i == 0 ? -1 : 1;
            float[] hang = i == 0 ? right : left, joint = StaffReachR66.shoulder(side, width, forward, over), goal = new float[3];
            for (int k = 0; k < 3; k++) goal[k] = joint[k] + hang[k] * (StaffReachR66.UPPER + StaffReachR66.FORE - .02F);
            float[] rest = goal.clone();
            float atEar = 0;
            if (b > 0) switch (kind)
            {
                case StaffGestureR66.PRESS ->
                {
                    // Off the hip, over the desk's edge and down on to the key.
                    if (side == hands) mix(goal, target, b, 2.2F * (float) Math.sin(Math.PI * b));
                }
                case StaffGestureR66.TYPE ->
                {
                    float[] at = key(target, side);
                    if (StaffReachR66.leanFor(at, side, width) >= 0)
                    {
                        float lift = 1.3F * StaffGestureR66.tap(seed, side, age);
                        at[1] -= .6F * lift;
                        at[2] += .8F * lift;
                        mix(goal, at, b, 1.5F * (float) Math.sin(Math.PI * b));
                    }
                }
                case StaffGestureR66.REPORT ->
                {
                    if (side < 0)
                    {
                        mix(goal, StaffReachR66.lean(side * EAR_X, EAR_Y, EAR_Z, forward, over), b, 0);
                        // Up in front of the chest, not through it.
                        goal[2] -= 3.5F * (float) Math.sin(Math.PI * b);
                        atEar = b;
                    }
                }
                case StaffGestureR66.POINT ->
                {
                    if (side == hands)
                    {
                        float far = Math.max(1, StaffReachR66.distance(joint, target));
                        float[] out = new float[3];
                        for (int k = 0; k < 3; k++) out[k] = joint[k] + (target[k] - joint[k]) / far * 9.6F;
                        mix(goal, out, b, 0);
                        goal[2] -= 3 * (float) Math.sin(Math.PI * b);
                    }
                }
                default -> { }
            }
            ear[i] += (atEar - ear[i]) * ease;
            if (hand[i] == null || !drawn) hand[i] = rest.clone();
            for (int k = 0; k < 3; k++) hand[i][k] += (goal[k] - hand[i][k]) * ease;
            if (b > 0 || StaffReachR66.distance(hand[i], rest) > .25F) resting = false;
            float[] pole = StaffReachR66.deskPole(side), up = StaffReachR66.earPole(side);
            for (int k = 0; k < 3; k++) pole[k] += (up[k] - pole[k]) * ear[i];
            shoulder[i] = joint;
            elbow[i] = StaffReachR66.elbow(joint, hand[i], pole);
        }
        drawn = !resting;
    }

    /** Where a typing hand rests: either side of the panel's working point, drawn in towards the body's middle. */
    public static float[] key(float[] target, int side)
    {
        return new float[]{target[0] * .5F + side * 2.6F, target[1], target[2]};
    }

    private static void mix(float[] from, float[] to, float b, float raise)
    {
        for (int k = 0; k < 3; k++) from[k] += (to[k] - from[k]) * b;
        from[1] -= raise;
    }
}
