package com.projectseele.world;

/**
 * R66: how a staff member's arm gets to a console, in the player model's own pixels (x to the figure's left, y down
 * from the neck, z to its back; the hips at y 12, the feet at 24). The trunk leans about the hips, so the legs stay
 * where they stand; the arm is the game's 12-pixel arm cut at the elbow: 4 pixels from the shoulder joint to the
 * elbow and 6 on to the fingertips, so that an arm stretched out is exactly the game's own straight one.
 * <p>
 * The server asks it whether a key can be touched from where somebody stands, the renderer draws what it answers.
 * No game classes: StaffConsoleR66Test proves every station of the table with it.
 */
public final class StaffReachR66
{
    public static final float UPPER = 4, FORE = 6, HIP = 12;
    /** A hand at work keeps the elbow a little bent. */
    public static final float STRETCH = 9.7F;
    public static final float MAX_LEAN = (float) Math.toRadians(30);
    /** The arm's axis from the body's middle: the wide arm and the slim one. */
    public static final float SHOULDER = 6, SHOULDER_SLIM = 5.5F;
    /** The leg is the game's 12-pixel leg cut at the knee. */
    public static final float THIGH = 6;
    /**
     * Seated on a low seat the thighs lie level and the shins stand, the soles still where the figure's feet are: the
     * hips, and all that is above them, are a thigh's length lower. In blocks.
     */
    public static final double SEAT_DROP = THIGH / 16;

    private StaffReachR66() {}

    /** An offset from the feet, in blocks, as the standing figure's pixels; {@code yaw} is the body's, in degrees. */
    public static float[] local(double dx, double dy, double dz, float yaw)
    {
        double a = Math.toRadians(yaw), sin = Math.sin(a), cos = Math.cos(a);
        double ahead = -sin * dx + cos * dz, left = cos * dx + sin * dz;
        return new float[]{(float) (left * 16), (float) (24 - dy * 16), (float) (-ahead * 16)};
    }

    /** Where a point of the upright trunk goes when it leans forward and over to the left (radians), about the hips. */
    public static float[] lean(float x, float y, float z, float forward, float over)
    {
        float v = y - HIP;
        float cos = (float) Math.cos(forward), sin = (float) Math.sin(forward);
        float y1 = v * cos - z * sin, z1 = v * sin + z * cos;
        float cosZ = (float) Math.cos(over), sinZ = (float) Math.sin(over);
        return new float[]{x * cosZ - y1 * sinZ, HIP + x * sinZ + y1 * cosZ, z1};
    }

    /** side -1 the right arm, +1 the left. */
    public static float[] shoulder(int side, float width, float forward, float over)
    {
        return lean(side * width, 2, 0, forward, over);
    }

    /** How far the hips are down, in pixels, with the thighs {@code sit} (0 hanging to 1 level) of the way up. */
    public static float drop(float sit)
    {
        return THIGH - THIGH * (float) Math.cos(Math.max(0, Math.min(1, sit)) * Math.PI / 2);
    }

    /** The least forward lean that lets the hand touch the point, or -1 where none does. */
    public static float leanFor(float[] target, int side, float width)
    {
        // A key behind the belt buckle, or well over the head, is not worked at all.
        if (target[2] > -2 || target[1] < -8) return -1;
        for (float forward = 0; forward <= MAX_LEAN + 1e-4F; forward += .01F)
            if (distance(shoulder(side, width, forward, 0), target) <= STRETCH) return forward;
        return -1;
    }

    /** The hand for a key: the right one unless the key lies clearly to the left. */
    public static int handFor(float[] target)
    {
        return target[0] > 2 ? 1 : -1;
    }

    public static boolean reachable(float[] target)
    {
        return leanFor(target, handFor(target), SHOULDER) >= 0;
    }

    /**
     * The elbow between a shoulder and a hand, bent towards {@code pole}. Moves {@code hand} in to the arm's length
     * where it is further, and out to what a folded arm leaves where it is nearer.
     */
    public static float[] elbow(float[] shoulder, float[] hand, float[] pole)
    {
        float dx = hand[0] - shoulder[0], dy = hand[1] - shoulder[1], dz = hand[2] - shoulder[2];
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-3F)
        {
            dy = 1;
            length = 1;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        float d = Math.max(FORE - UPPER + .2F, Math.min(UPPER + FORE - .001F, length));
        hand[0] = shoulder[0] + dx * d;
        hand[1] = shoulder[1] + dy * d;
        hand[2] = shoulder[2] + dz * d;
        float along = dx * pole[0] + dy * pole[1] + dz * pole[2];
        float px = pole[0] - dx * along, py = pole[1] - dy * along, pz = pole[2] - dz * along;
        float size = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (size < 1e-3F)
        {
            px = 0;
            py = 0;
            pz = 1;
            size = 1;
        }
        float cos = Math.max(-1, Math.min(1, (UPPER * UPPER + d * d - FORE * FORE) / (2 * UPPER * d)));
        float out = UPPER * (float) Math.sqrt(1 - cos * cos) / size, on = UPPER * cos;
        return new float[]{shoulder[0] + dx * on + px * out, shoulder[1] + dy * on + py * out, shoulder[2] + dz * on + pz * out};
    }

    /** At a console the elbow hangs under the hand's line, a little out from the body. */
    public static float[] deskPole(int side)
    {
        return new float[]{side * .45F, 1, .35F};
    }

    /** A hand at the ear: the elbow out to the side and forward. */
    public static float[] earPole(int side)
    {
        return new float[]{side, .6F, -.5F};
    }

    public static float distance(float[] a, float[] b)
    {
        float x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
