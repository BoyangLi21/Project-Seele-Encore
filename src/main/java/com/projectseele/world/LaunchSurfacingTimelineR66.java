package com.projectseele.world;

/**
 * Episode 1 surfacing at the three Tokyo-3 street exits (storyboard EP01_SURFACING_STORYBOARD): the road
 * splits and slides aside, two guide rails rise first, the rack with the Unit shoots up between them and
 * stops hard, the Unit gives at the knees and settles. Pure timing only; times are game ticks counted from
 * the server's predicted stop at the exit (negative before it).
 */
public final class LaunchSurfacingTimelineR66
{
    /** Exit ports of the street exits (the exit2 entries of r53_outlet_frames.json), rack root at street level. */
    public static final double[][] STREET_EXITS = {{-11.5, 84, -35.5}, {30.5, 84, -35.5}, {72.5, 84, -35.5}};
    /** Frame height of the street hatch leaves; their closed top lies flush with the lawn at y 81. */
    public static final double HATCH_Y = 80.02;
    /** Half the hatch aperture (31 x 31) and where the road plates come to rest beside it (SiloHatchMechanism.pocketX). */
    public static final double HALF_OPENING = 15.5, POCKET = 16.4;
    public static final int STRIPS = 4;

    /** The ascent brakes this many times harder than the route's launch profile: it shoots out and stops short. */
    public static final double STOP_DECELERATION_FACTOR = 2.0;

    public static final int RAIL_START = -50, RAIL_END = -20, RUSH = -16;
    /** Rail tops reach the Unit's head, 58 m over the street; they run on below the street inside the shaft. */
    public static final double RAIL_RISE = 58, RAIL_BELOW = 8;
    public static final int RAIL_RETRACT_TICKS = 16;
    /** Rails stay up this long after the stop unless the rack or hatch moves first. */
    public static final int RAIL_HOLD_TICKS = 1200;
    /** How long a received surfacing is kept after its stop. */
    public static final int EXPIRE_AFTER = RAIL_HOLD_TICKS + RAIL_RETRACT_TICKS + 20;

    /** Settle: the head drops this share of the body height, comes back past level a little, and rests. */
    public static final double SETTLE_DEPTH = .022, SETTLE_DECAY = 4.5, SETTLE_HALF_PERIOD = 5.5;
    public static final int SETTLE_TICKS = 40;
    /**
     * The Unit stands clamped in the rack this long after the stop before the shoulder jaws let go: the settle, then
     * a beat. In the episode it stands so for some seconds (the night silhouette, the eyes) before the last safety
     * is released; with no hold the jaws' latches rang in the stop's own echo.
     */
    public static final int RELEASE_HOLD_TICKS = 70;

    /** Hatch progress windows of the road plates: unlatch (drop to their tier), slide aside, then rest in the pocket. */
    public static final float DROP_FROM = .20F, SLIDE_FROM = .30F, SLIDE_TO = .62F;

    private LaunchSurfacingTimelineR66() {}

    /** Index of the street exit at this horizontal position, or -1. */
    public static int streetExit(double x, double z)
    {
        for (int i = 0; i < STREET_EXITS.length; i++)
        {
            double dx = x - STREET_EXITS[i][0], dz = z - STREET_EXITS[i][2];
            if (dx * dx + dz * dz <= 1.5 * 1.5) return i;
        }
        return -1;
    }

    /** True for a street hatch leaf frame: one of the three exits, at street height. */
    public static boolean streetHatch(double x, double y, double z)
    {
        return Math.abs(y - HATCH_Y) < .5 && streetExit(x, z) >= 0;
    }

    public static double ascentDeceleration(double launchDeceleration)
    {
        if (!Double.isFinite(launchDeceleration) || launchDeceleration <= 0)
            throw new IllegalArgumentException("Positive launch deceleration required");
        return launchDeceleration * STOP_DECELERATION_FACTOR;
    }

    /** Game tick of the stop for a clock now at clockTicks of a profile lasting durationSeconds. */
    public static long arrivalTick(long now, double durationSeconds, long clockTicks)
    {
        if (!Double.isFinite(durationSeconds) || durationSeconds < 0 || clockTicks < 0)
            throw new IllegalArgumentException("Finite route clock required");
        return now + Math.max(0, (long) Math.ceil(durationSeconds * 20 - 1e-9) - clockTicks);
    }

    private static double smooth(double t)
    {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /**
     * Rail extension, 0 (below the street) to 1 (at the head), at t ticks from the stop. Fast servo travel,
     * a slight overrun at the end of stroke, then locked.
     */
    public static double railExtension(double t)
    {
        if (t <= RAIL_START) return 0;
        double span = RAIL_END - RAIL_START, u = (t - RAIL_START) / span;
        if (u >= 1.25) return 1;
        if (u >= 1) return 1 + .015 * Math.sin(Math.PI * (u - 1) / .25);
        return smooth(u);
    }

    /** Retraction once released: 1 down to 0 over RAIL_RETRACT_TICKS ticks after it started. */
    public static double railRetraction(double sinceRelease)
    {
        if (sinceRelease <= 0) return 1;
        return 1 - smooth(sinceRelease / RAIL_RETRACT_TICKS);
    }

    /**
     * Downward head displacement as a share of body height, after ticks past the stop: inertia carries the body
     * down into the knees, it springs back a little past level and comes to rest. Zero before the stop and after
     * SETTLE_TICKS.
     */
    public static double settle(double after)
    {
        if (after <= 0 || after >= SETTLE_TICKS) return 0;
        return SETTLE_DEPTH * Math.exp(-after / SETTLE_DECAY) * Math.sin(Math.PI * after / SETTLE_HALF_PERIOD)
                * smooth((SETTLE_TICKS - after) / 8);
    }

    /** Shake envelope 0..1 after the stop. */
    public static double stopShake(double after)
    {
        return after < 0 || after > 60 ? 0 : Math.exp(-after / 7);
    }

    /** Push envelope 0..1 after the catapult release. */
    public static double launchShake(double after)
    {
        return after < 0 || after > 80 ? 0 : (1 - Math.exp(-after / 1.5)) * Math.exp(-after / 14);
    }

    /** Observer falloff of the stop shake with distance from the exit, 1 near the opening and 0 past 200 m. */
    public static double shakeFalloff(double distance)
    {
        return distance <= 30 ? 1 : distance >= 200 ? 0 : 1 - smooth((distance - 30) / 170);
    }

    /**
     * One road plate of a half, index 0 at the seam to STRIPS-1 at the rim, at hatch progress open:
     * {inner x, outer x, drop below the closed top}. Plates drop to their own tier (the seam plate lowest) so
     * they slide under one another and rest stacked in the pocket beside the opening.
     */
    public static double[] strip(int index, float open)
    {
        if (index < 0 || index >= STRIPS || !Float.isFinite(open) || open < 0 || open > 1)
            throw new IllegalArgumentException("Actual road plate and hatch progress required");
        double width = HALF_OPENING / STRIPS, closed = index * width;
        double drop = tierDrop(index) * smooth((open - DROP_FROM) / (SLIDE_FROM - DROP_FROM));
        double x = closed + (POCKET - closed) * smooth((open - SLIDE_FROM) / (SLIDE_TO - SLIDE_FROM));
        return new double[] {x, x + width, drop};
    }

    public static double tierDrop(int index)
    {
        return .35 + (STRIPS - 1 - index) * .24;
    }

    /** Plate thickness under its top. */
    public static final double STRIP_THICKNESS = .2;

    /** Glow from the open shaft, 0..1, from hatch progress. */
    public static double glow(float open)
    {
        return smooth((open - SLIDE_FROM) / (SLIDE_TO - SLIDE_FROM));
    }
}
