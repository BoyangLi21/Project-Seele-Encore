package com.projectseele.entity;

/**
 * Lilith's sealing spear: drawing it leaves a saved "removed" mode that no story flag brings back, and the
 * extended right-click finds the shaft from the observation gallery but not across the chamber.
 * Geometry is the formal world's: Lilith at (30.5, -1264, 348.5), containment scale 1.95, gallery floor y -1230.
 */
public final class LilithSpearR66Test
{
    private static final double OX = 30.5, OY = -1264.0, OZ = 348.5, SCALE = 1.95;

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static double ray(double[] eye, double[] look, double slack)
    {
        double length = Math.sqrt(look[0] * look[0] + look[1] * look[1] + look[2] * look[2]);
        return LilithSpearR66.rayHit(eye[0] - OX, eye[1] - OY, eye[2] - OZ,
                look[0] / length, look[1] / length, look[2] / length, SCALE, LilithSpearR66.PLAYER_REACH, slack);
    }

    /** Closest point of the spear axis to a world position. */
    private static double[] nearestOnSpear(double[] at)
    {
        double ax = OX + LilithSpearR66.BUTT_X * SCALE, ay = OY + LilithSpearR66.BUTT_Y * SCALE, az = OZ + LilithSpearR66.BUTT_Z * SCALE;
        double bx = OX + LilithSpearR66.TIP_X * SCALE, by = OY + LilithSpearR66.TIP_Y * SCALE, bz = OZ + LilithSpearR66.TIP_Z * SCALE;
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double t = ((at[0] - ax) * dx + (at[1] - ay) * dy + (at[2] - az) * dz) / (dx * dx + dy * dy + dz * dz);
        t = Math.max(0, Math.min(1, t));
        return new double[]{ax + dx * t, ay + dy * t, az + dz * t};
    }

    private static double[] minus(double[] a, double[] b)
    {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double length(double[] v)
    {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    public static void main(String[] args)
    {
        // Saved modes survive a reload; anything unknown falls back to the story.
        for (String mode : LilithSpearR66.MODES)
            check(LilithSpearR66.readMode(mode).equals(mode), mode + " was not kept across a reload");
        check(LilithSpearR66.readMode("").equals("auto"), "a missing mode must follow the story");
        check(LilithSpearR66.readMode("withdrawn").equals("auto"), "an unknown mode must follow the story");
        check(LilithSpearR66.MODES.contains(LilithSpearR66.WITHDRAWN), "the drawn state must be a saved mode");

        // The story only decides in auto; fixed modes never read it.
        check(LilithSpearR66.shown("auto", () -> false), "before episode 22 the spear is in place");
        check(!LilithSpearR66.shown("auto", () -> true), "after episode 22 the spear is gone");
        check(LilithSpearR66.shown("present", () -> { throw new AssertionError("present read the story"); }), "present shows the spear");
        check(!LilithSpearR66.shown("removed", () -> { throw new AssertionError("removed read the story"); }), "removed hides the spear");

        // No second lance: once drawn, the spear stays hidden whatever the story says, so a second draw finds nothing.
        String afterDraw = LilithSpearR66.readMode(LilithSpearR66.WITHDRAWN);
        check(!LilithSpearR66.shown(afterDraw, () -> false) && !LilithSpearR66.shown(afterDraw, () -> true),
                "a drawn spear came back");

        // From the last row of the gallery floor (the formal world's cell 19, -1230, 288), looking up at the butt
        // beyond it.
        double[] eye = {19.5, -1230.0 + 1.62, 288.5};
        double[] target = nearestOnSpear(eye);
        double[] look = minus(target, eye);
        double gap = length(look);
        check(gap > 4.5 && gap < LilithSpearR66.PLAYER_REACH - 2, "the shaft is " + gap + " blocks from the gallery eye");
        double hit = ray(eye, look, 0);
        check(hit >= 0 && Math.abs(hit - gap) < 1.0, "the gallery look at the shaft missed (" + hit + ")");
        check(ray(eye, new double[]{0, 1, 0}, 0) < 0, "a look straight up beside the butt drew the spear");
        check(ray(eye, new double[]{0, -1, 0}, 0) < 0, "looking at the floor drew the spear");
        check(ray(eye, new double[]{0, 0, 1}, 0) < 0, "a level look across the chamber reached the spear");

        // Too far back along the same line.
        double[] far = {eye[0] - look[0] / gap * 20, eye[1] - look[1] / gap * 20, eye[2] - look[2] / gap * 20};
        check(ray(far, look, 0) < 0, "the spear was drawn from " + (gap + 20) + " blocks");

        // Just outside the shaft: the client refuses, the server's one-block slack for a stale view accepts.
        double width = LilithSpearR66.RADIUS * SCALE + 0.5;
        double[] beside = {target[0] + width, target[1], target[2]};
        double[] grazing = minus(beside, eye);
        check(ray(eye, grazing, 0) < 0, "a miss beside the shaft drew the spear");
        check(ray(eye, grazing, LilithSpearR66.SERVER_SLACK) >= 0, "the server slack did not cover a stale view");

        // The client search box has to reach Lilith's origin from anywhere the spear can be clicked.
        double butt = Math.sqrt(LilithSpearR66.BUTT_X * LilithSpearR66.BUTT_X + LilithSpearR66.BUTT_Y * LilithSpearR66.BUTT_Y
                + LilithSpearR66.BUTT_Z * LilithSpearR66.BUTT_Z);
        double tip = Math.sqrt(LilithSpearR66.TIP_X * LilithSpearR66.TIP_X + LilithSpearR66.TIP_Y * LilithSpearR66.TIP_Y
                + LilithSpearR66.TIP_Z * LilithSpearR66.TIP_Z);
        check(LilithSpearR66.SEARCH_RADIUS >= 2 * Math.max(butt, tip) + LilithSpearR66.PLAYER_REACH,
                "the client search box misses a scale-2 specimen");
        // A piloted EVA (17 x 60 hull) grips the shaft where it stands under it, not outside Heaven's Door.
        check(evaReaches(25.5, -1264, 290), "an EVA under the shaft could not grip it");
        check(!evaReaches(25.5, -1264, 200), "an EVA outside Heaven's Door gripped the shaft");
        check(!evaReaches(70.5, -1264, 300), "an EVA by the east wall gripped the shaft");
        check(!evaReaches(25.5, -1330, 290), "an EVA far below the shaft gripped it");
        System.out.printf("LilithSpearR66Test: shaft %.1f blocks from the gallery eye, drawn once, hidden after%n", gap);
    }

    private static boolean evaReaches(double x, double y, double z)
    {
        return LilithSpearR66.hullReaches(x - 8.5 - OX, y - OY, z - 8.5 - OZ, x + 8.5 - OX, y + 60 - OY, z + 8.5 - OZ, SCALE);
    }

    private LilithSpearR66Test() {}
}
