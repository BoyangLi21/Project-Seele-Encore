package com.projectseele.world;

/**
 * R66: what a staff member's body is doing, packed into the one activity number NervStaffEntity already syncs (with
 * the press target and start tick it already had), so the console work needs no packet of its own. The low four bits
 * keep the old values: 0 nothing, 1 on the way, 2 the press that carries a real order (NervStaffDialogue).
 */
public final class StaffGestureR66
{
    public static final int NONE = 0, WALK = 1, ORDER_PRESS = 2, PRESS = 3, TYPE = 4, LOOK = 5, LEAN = 6, REPORT = 7, POINT = 8;
    /** Seated; at work (the body follows the entity's own turn, not its head). */
    public static final int SEATED = 1 << 4, WORK = 1 << 5;
    private static final int LENGTH_SHIFT = 6, LENGTH_MASK = 63, SUB_SHIFT = 12;

    /** A press: the hand is on the key from CONTACT to RELEASE. */
    public static final int PRESS_TICKS = 24, CONTACT = 9, RELEASE = 14;
    private static final int EASE = 8;

    private StaffGestureR66() {}

    /** {@code ticks} is kept in tens, at most 630; the point to a sixteenth of its block (the block goes beside it). */
    public static int pack(int kind, int ticks, boolean seated, double x, double y, double z)
    {
        int length = Math.max(1, Math.min(LENGTH_MASK, (ticks + 9) / 10));
        return kind | (seated ? SEATED : 0) | WORK | length << LENGTH_SHIFT
                | sub(x) << SUB_SHIFT | sub(y) << SUB_SHIFT + 4 | sub(z) << SUB_SHIFT + 8;
    }

    private static int sub(double v)
    {
        return (int) Math.floor((v - Math.floor(v)) * 16) & 15;
    }

    public static int kind(int packed)
    {
        return packed & 15;
    }

    public static boolean seated(int packed)
    {
        return (packed & SEATED) != 0;
    }

    public static boolean working(int packed)
    {
        return (packed & WORK) != 0;
    }

    public static int ticks(int packed)
    {
        return (packed >> LENGTH_SHIFT & LENGTH_MASK) * 10;
    }

    /** The point's offset in its block along an axis (0 x, 1 y, 2 z). */
    public static double offset(int packed, int axis)
    {
        return ((packed >> SUB_SHIFT + 4 * axis & 15) + .5) / 16;
    }

    /** How far into the gesture the body is, 0..1, {@code age} ticks after it began. */
    public static float blend(int packed, float age)
    {
        int kind = kind(packed);
        if (kind < PRESS || kind == LOOK || age < 0) return 0;
        if (kind == PRESS) return smooth(age < RELEASE ? age / CONTACT : (PRESS_TICKS - 2 - age) / (PRESS_TICKS - 2 - RELEASE));
        return smooth(Math.min(age, ticks(packed) - age) / EASE);
    }

    /** A typing hand's lift off the keys, 0 on the key to 1: short runs of keys with pauses, each hand its own time. */
    public static float tap(int seed, int side, float age)
    {
        float beat = age / 3.4F + (seed & 15) * .37F + (side > 0 ? .5F : 0);
        int run = (int) Math.floor(beat / 7);
        if ((run * 73 + seed * 31 + side >> 2 & 3) == 0) return 0;
        float wave = (float) Math.sin(beat * Math.PI);
        return wave * wave;
    }

    private static float smooth(float t)
    {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
