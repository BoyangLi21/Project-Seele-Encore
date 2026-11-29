package com.projectseele.client;

/**
 * R66, day and night on the surface of Tokyo-3 (pure logic; {@link SurfaceDayNightClientR66} applies it).
 * <p>
 * The surface and the GeoFront cavern are one dimension, whose type keeps a fixed noon (fixed_time 6000) so that the
 * server's spawning and the unlit cavern stay as they are. The world's clock still runs, and the client draws the
 * surface by it: the sun and moon, the sky, the light map's night and the shader pack's time follow the vanilla
 * time of day of the real clock while the camera is at or above {@link #SURFACE_Y}. Below it the cavern keeps its
 * fixed noon. Crossing that height in a lift the view fades over {@link #FADE_TICKS} instead of jumping; a teleport
 * snaps.
 */
public final class SurfaceDayNightR66
{
    /** The camera sees the surface sky from this height up (TvGeoFrontEffects draws the cavern's haze below it). */
    public static final double SURFACE_Y = -128;
    /** The fade between the surface's clock and the cavern's fixed noon: two seconds. */
    public static final int FADE_TICKS = 40;
    /** A camera that moves this far in one tick has been put somewhere else: no fade. */
    public static final double SNAP_BLOCKS = 64;
    /** The cavern's angle: the vanilla time of day of the fixed 6000. */
    public static final float NOON = 0F;
    /** The Yashima operation's night: midnight, as TvYashimaNightClientR54 has always drawn it. */
    public static final float MIDNIGHT = .5F;

    /** Vanilla DimensionType.timeOfDay of a day time, as for a dimension without a fixed time: 0 noon, 0.5 midnight. */
    public static float timeOfDay(long dayTime)
    {
        double d0 = frac(dayTime / 24000.0D - 0.25D);
        double d1 = 0.5D - Math.cos(d0 * Math.PI) / 2.0D;
        return (float) (d0 * 2.0D + d1) / 3.0F;
    }

    /** The day time (0 to 23999) whose {@link #timeOfDay} is this angle: the shader pack's worldTime for it. */
    public static int dayTimeOf(float angle)
    {
        double target = frac(angle), low = 0, high = 1;
        // timeOfDay rises steadily with the day's fraction (its slope is never below 2/3).
        for (int i = 0; i < 40; i++)
        {
            double middle = (low + high) / 2;
            if ((middle * 2.0D + 0.5D - Math.cos(middle * Math.PI) / 2.0D) / 3.0D < target) low = middle;
            else high = middle;
        }
        return (int) Math.floorMod(Math.round(((low + high) / 2 + 0.25D) * 24000.0D), 24000L);
    }

    /** From one angle toward another the short way round the day: 0 gives {@code from}, 1 gives {@code to}. */
    public static float blendAngle(float from, float to, float t)
    {
        float apart = to - from;
        apart -= (float) Math.floor(apart + .5F);
        float angle = (float) frac(from + apart * t);
        return angle >= 1F ? 0F : angle;
    }

    /** The angle drawn: the cavern's noon at fade 0, the surface's own angle at fade 1, eased between. */
    public static float angle(float surfaceAngle, float fade)
    {
        if (fade >= 1) return surfaceAngle;
        if (fade <= 0) return NOON;
        return blendAngle(NOON, surfaceAngle, smooth(fade));
    }

    /** The camera's height is the surface's. */
    public static boolean surface(double cameraY)
    {
        return cameraY >= SURFACE_Y;
    }

    /** The camera moved too far in one tick to have ridden there. */
    public static boolean teleported(double dx, double dy, double dz)
    {
        return dx * dx + dy * dy + dz * dz >= SNAP_BLOCKS * SNAP_BLOCKS;
    }

    /** One client tick of the fade toward the surface (1) or the cavern (0); a snap goes there at once. */
    public static float stepFade(float fade, boolean surface, boolean snap)
    {
        float target = surface ? 1F : 0F, step = 1F / FADE_TICKS;
        if (snap) return target;
        // (Within an eighth of a step counts as there, so float sums of fortieths still take exactly 40 ticks.)
        if (fade < target) return fade + step >= target - step / 8 ? target : fade + step;
        return fade - step <= target + step / 8 ? target : fade - step;
    }

    /** Vanilla's daylight at this angle (ClientLevel.getSkyDarken before rain and its 0.2 floor): 1 by day, 0 at night. */
    public static float daylight(float angle)
    {
        return clamp((float) Math.cos(angle * Math.PI * 2) * 2F + .2F, 0F, 1F);
    }

    /** How dark the open surface is: 0 by day, 1 at full night, smooth through dusk and dawn. */
    public static float darkness(float angle)
    {
        return smooth(1F - daylight(angle));
    }

    /**
     * The light map's night (YashimaBlackoutLightmapR64Mixin) for the surface's angle and the fade: the darkness
     * fades with the lift rather than with the swept angle, so it takes the whole two seconds.
     */
    public static float nightDepth(float surfaceAngle, float fade)
    {
        return darkness(surfaceAngle) * smooth(fade);
    }

    /** The light map's depth: the Yashima blackout's own, or the ordinary night's where that is deeper. */
    public static float lightmapDepth(float blackoutDepth, float night)
    {
        return Math.max(blackoutDepth, night);
    }

    /**
     * The far city lights' level (CityNightLightsR65 window and street points). The Yashima night and its restore
     * keep them as they have always been (full, with the service areas' waves); otherwise the sky says, as for the
     * roof beacons.
     */
    public static float cityLights(boolean yashima, boolean enabled, float skyDarken)
    {
        if (yashima) return 1F;
        return enabled ? CityRoofBeaconsR66.night(skyDarken) : 0F;
    }

    /** The alert's window darkness for the far window points: none during the Yashima night, which keeps its look. */
    public static float windowAlert(boolean yashima, float alertDark)
    {
        return yashima ? 0F : clamp(alertDark, 0F, 1F);
    }

    static float smooth(float t)
    {
        t = clamp(t, 0F, 1F);
        return t * t * (3F - 2F * t);
    }

    private static float clamp(float value, float low, float high)
    {
        return Math.max(low, Math.min(high, value));
    }

    private static double frac(double value)
    {
        return value - Math.floor(value);
    }

    private SurfaceDayNightR66() {}
}
