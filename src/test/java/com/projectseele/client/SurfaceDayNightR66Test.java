package com.projectseele.client;

/** Run with AllChecks: the surface's day and night, the lift fade at y -128, the night's depth and the city lights (R66). */
public final class SurfaceDayNightR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(double a, double b, double tolerance)
    {
        return Math.abs(a - b) <= tolerance;
    }

    /** Distance between two angles round the day, 0 to 0.5. */
    private static double apart(double a, double b)
    {
        double d = Math.abs(a - b) % 1;
        return Math.min(d, 1 - d);
    }

    /** DimensionType.timeOfDay of 1.20.1, written out again with Mth.frac as vanilla has it. */
    private static float vanilla(long dayTime)
    {
        double x = dayTime / 24000.0D - 0.25D;
        double d0 = x - Math.floor(x);
        double d1 = 0.5D - Math.cos(d0 * Math.PI) / 2.0D;
        return (float) (d0 * 2.0D + d1) / 3.0F;
    }

    /** ClientLevel.getSkyDarken of 1.20.1 without rain or thunder. */
    private static float skyDarken(float angle)
    {
        float f = 1.0F - ((float) Math.cos(angle * ((float) Math.PI * 2F)) * 2.0F + 0.2F);
        f = 1.0F - Math.max(0F, Math.min(1F, f));
        return f * 0.8F + 0.2F;
    }

    public static void main(String[] args)
    {
        timeOfDay();
        liftFade();
        nightDepth();
        cityLights();
        System.out.println("SurfaceDayNightR66Test: " + checks + " checks passed.");
    }

    private static void timeOfDay()
    {
        // The real clock gives vanilla's own angles; the cavern keeps the fixed 6000's.
        check(SurfaceDayNightR66.timeOfDay(6000) == SurfaceDayNightR66.NOON, "6000 is noon, the cavern's angle");
        check(vanilla(6000) == SurfaceDayNightR66.NOON, "The fixed time's angle is 0 exactly");
        check(near(SurfaceDayNightR66.timeOfDay(18000), .5, 1e-6), "18000 is midnight");
        for (long t = -48000; t <= 96000; t += 97)
            check(SurfaceDayNightR66.timeOfDay(t) == vanilla(t), "The vanilla formula at " + t);
        check(SurfaceDayNightR66.timeOfDay(13000) == SurfaceDayNightR66.timeOfDay(13000 + 24000 * 41L), "Every day is the same day");
        float last = SurfaceDayNightR66.timeOfDay(6000);
        for (long t = 6001; t < 30000; t++)
        {
            float now = SurfaceDayNightR66.timeOfDay(t);
            check(now > last, "The angle keeps rising from noon to noon, at " + t);
            last = now;
        }
        // The shader pack's worldTime for an angle is the day time that gives it.
        for (int t = 0; t < 24000; t += 37)
        {
            int back = SurfaceDayNightR66.dayTimeOf(SurfaceDayNightR66.timeOfDay(t));
            check(Math.min(Math.abs(back - t), 24000 - Math.abs(back - t)) <= 1, "worldTime of the angle of " + t + " is " + back);
        }
        check(SurfaceDayNightR66.dayTimeOf(SurfaceDayNightR66.NOON) == 6000, "Noon's worldTime is 6000");
        check(SurfaceDayNightR66.dayTimeOf(SurfaceDayNightR66.MIDNIGHT) == 18000, "Midnight's worldTime is 18000");
        check(SurfaceDayNightR66.dayTimeOf(1F) == 6000, "A whole turn is noon again");
    }

    private static void liftFade()
    {
        // The surface begins where TvGeoFrontEffects stops drawing the cavern's haze.
        check(SurfaceDayNightR66.surface(-128), "y -128 is the surface");
        check(!SurfaceDayNightR66.surface(-128.01), "Just below it is the cavern");
        check(SurfaceDayNightR66.surface(80) && !SurfaceDayNightR66.surface(-400), "The city and the cavern floor");

        // Two seconds each way, in even steps; a snap goes at once.
        float fade = 0;
        int ticks = 0;
        while (fade < 1)
        {
            float next = SurfaceDayNightR66.stepFade(fade, true, false);
            check(next - fade <= 1F / SurfaceDayNightR66.FADE_TICKS + 1e-6F, "No step over a fortieth");
            fade = next;
            ticks++;
        }
        check(ticks == SurfaceDayNightR66.FADE_TICKS, "Up the shaft takes 40 ticks, took " + ticks);
        check(SurfaceDayNightR66.stepFade(1, true, false) == 1, "It stays on the surface");
        check(SurfaceDayNightR66.stepFade(.5F, false, true) == 0 && SurfaceDayNightR66.stepFade(.5F, true, true) == 1, "A snap goes straight there");
        check(SurfaceDayNightR66.teleported(0, 64, 0) && SurfaceDayNightR66.teleported(40, 40, 40), "64 blocks in a tick is a teleport");
        check(!SurfaceDayNightR66.teleported(0, 12, 0) && !SurfaceDayNightR66.teleported(3, 8, 3), "A fast lift is not");

        // The angle: noon underground, the surface's own on the surface, the short way round between.
        check(SurfaceDayNightR66.angle(.37F, 0) == SurfaceDayNightR66.NOON, "Fade 0 is the cavern's noon");
        check(SurfaceDayNightR66.angle(.37F, 1) == .37F, "Fade 1 is the surface's angle itself");
        check(near(SurfaceDayNightR66.blendAngle(0, .9F, .5F), .95, 1e-6), "Noon to a morning angle goes back through dawn");
        check(near(SurfaceDayNightR66.blendAngle(0, .2F, .5F), .1, 1e-6), "Noon to an evening angle goes forward");
        check(near(SurfaceDayNightR66.blendAngle(.9F, .1F, .5F), 0, 1e-6) || near(SurfaceDayNightR66.blendAngle(.9F, .1F, .5F), 1, 1e-6), "Across the turn of the day");
        for (float a = 0; a < 1; a += .013F)
            for (float t = 0; t <= 1; t += .1F)
            {
                float b = SurfaceDayNightR66.blendAngle(.3F, a, t);
                check(b >= 0 && b < 1, "A blended angle stays within the day");
            }

        // A lift up the shaft at night, a block a tick from the cavern to the city: the sky sweeps over two seconds,
        // never more than a few degrees a tick, and the light map's night comes on just as gradually.
        float midnight = SurfaceDayNightR66.timeOfDay(18000);
        fade = 0;
        float lastAngle = SurfaceDayNightR66.angle(midnight, 0), lastNight = SurfaceDayNightR66.nightDepth(midnight, 0);
        double widest = 0, steepest = 0;
        boolean crossed = false;
        for (double y = -260; y <= 80; y += 1)
        {
            fade = SurfaceDayNightR66.stepFade(fade, SurfaceDayNightR66.surface(y), SurfaceDayNightR66.teleported(0, 1, 0));
            float angle = SurfaceDayNightR66.angle(midnight, fade), night = SurfaceDayNightR66.nightDepth(midnight, fade);
            widest = Math.max(widest, apart(angle, lastAngle));
            steepest = Math.max(steepest, Math.abs(night - lastNight));
            if (y < -128) check(angle == SurfaceDayNightR66.NOON && night == 0, "Below -128 the cavern is as it was, at " + y);
            crossed |= fade > 0 && fade < 1;
            lastAngle = angle; lastNight = night;
        }
        check(crossed, "The ride passed through the fade");
        check(lastAngle == midnight && lastNight == 1, "On the surface it is midnight and full night");
        check(widest < .021, "The sky never jumps: widest step " + widest);
        check(steepest < .04, "The light never jumps: steepest step " + steepest);

        // Down again: the same two seconds back to the cavern's noon.
        int down = 0;
        while (fade > 0) { fade = SurfaceDayNightR66.stepFade(fade, SurfaceDayNightR66.surface(-200), false); down++; }
        check(down == SurfaceDayNightR66.FADE_TICKS && SurfaceDayNightR66.angle(midnight, fade) == SurfaceDayNightR66.NOON, "Down the shaft takes 40 ticks");
    }

    private static void nightDepth()
    {
        // The daylight follows vanilla's sky darkening (before rain): getSkyDarken = 0.2 + 0.8 daylight.
        for (long t = 0; t < 24000; t += 50)
        {
            float angle = SurfaceDayNightR66.timeOfDay(t);
            check(near(.2F + .8F * SurfaceDayNightR66.daylight(angle), skyDarken(angle), 1e-5), "Daylight is vanilla's at " + t);
        }
        float noon = SurfaceDayNightR66.timeOfDay(6000), midnight = SurfaceDayNightR66.timeOfDay(18000);
        check(SurfaceDayNightR66.darkness(noon) == 0, "No night at noon");
        check(SurfaceDayNightR66.darkness(midnight) == 1, "Full night at midnight");
        check(SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(11000)) == 0, "Still day at 11000");
        check(SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(14500)) == 1, "Full night by 14500");
        check(SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(23000)) > .5F, "Dawn has begun but not ended at 23000");
        check(SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(1000)) == 0, "Day again by 1000 (vanilla's dawn)");
        float last = 0;
        boolean between = false;
        for (long t = 11000; t <= 15000; t += 10)
        {
            float d = SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(t));
            check(d >= last, "Dusk only darkens, at " + t);
            check(d - last < .02F, "Dusk has no jump at " + t);
            between |= d > .1F && d < .9F;
            last = d;
        }
        check(between, "Dusk passes through half light");
        last = 1;
        for (long t = 21000; t <= 25000; t += 10)
        {
            float d = SurfaceDayNightR66.darkness(SurfaceDayNightR66.timeOfDay(t));
            check(d <= last && last - d < .02F, "Dawn only lightens, smoothly, at " + t);
            last = d;
        }

        // Underground nothing, on the surface the sky's darkness, halfway up the shaft half of it.
        check(SurfaceDayNightR66.nightDepth(midnight, 0) == 0, "The cavern is never darkened");
        check(SurfaceDayNightR66.nightDepth(midnight, 1) == 1, "A surface midnight is full night");
        check(SurfaceDayNightR66.nightDepth(noon, 1) == 0, "A surface noon is not darkened");
        check(near(SurfaceDayNightR66.nightDepth(midnight, .5F), .5, 1e-6), "Halfway through the fade, half the night");
        check(SurfaceDayNightR66.nightDepth(SurfaceDayNightR66.MIDNIGHT, 1) == 1, "The Yashima night's midnight is full night");

        // The Yashima blackout's depth wins where it is deeper, so the blackout is drawn as it was.
        check(SurfaceDayNightR66.lightmapDepth(.3F, 0) == .3F, "By day the blackout alone");
        check(SurfaceDayNightR66.lightmapDepth(1, .4F) == 1, "A full blackout stays full");
        check(SurfaceDayNightR66.lightmapDepth(0, 0) == 0, "Day and no blackout: the light map untouched");
        check(SurfaceDayNightR66.lightmapDepth(.25F, 1) == 1, "A night already as deep as the blackout's");
    }

    private static void cityLights()
    {
        float night = skyDarken(SurfaceDayNightR66.timeOfDay(18000)), day = skyDarken(SurfaceDayNightR66.timeOfDay(6000));
        check(SurfaceDayNightR66.cityLights(false, true, night) == 1, "Every surface night has the city's lights");
        check(SurfaceDayNightR66.cityLights(false, true, day) == 0, "None by day");
        check(SurfaceDayNightR66.cityLights(false, false, night) == 0, "Switched off: only the Yashima night, as before");
        check(SurfaceDayNightR66.cityLights(true, false, day) == 1 && SurfaceDayNightR66.cityLights(true, true, day) == 1, "The Yashima night always full");
        float last = 0;
        for (long t = 11000; t <= 15000; t += 10)
        {
            float level = SurfaceDayNightR66.cityLights(false, true, skyDarken(SurfaceDayNightR66.timeOfDay(t)));
            check(level >= last && level - last < .03F, "The lights come on gradually at dusk, at " + t);
            last = level;
        }
        check(last == 1, "All on after dusk");
        // The beacons use the same curve (CitySkylineR66), so both come on together.
        for (long t = 11000; t <= 15000; t += 250)
        {
            float darken = skyDarken(SurfaceDayNightR66.timeOfDay(t));
            check(SurfaceDayNightR66.cityLights(false, true, darken) == CityRoofBeaconsR66.night(darken), "Lights and beacons together at " + t);
        }

        // Alert: the window points go out as the shells' windows do; none of that in the Yashima night.
        check(SurfaceDayNightR66.windowAlert(false, .6F) == .6F, "An alert at night darkens the windows");
        check(SurfaceDayNightR66.windowAlert(true, 1) == 0, "The Yashima night keeps its windows");
        check(SurfaceDayNightR66.windowAlert(false, 0) == 0, "No alert, no darkness");
        float[] windows = new float[CityRoofBeaconsR66.TOWERS];
        CityRoofBeaconsR66.windowLevels(windows, SurfaceDayNightR66.windowAlert(true, 1));
        for (float w : windows) check(w == 1, "With no alert darkness every tower's windows are fully lit");
        CityRoofBeaconsR66.windowLevels(windows, SurfaceDayNightR66.windowAlert(false, 1));
        for (float w : windows) check(w == 0, "At full alert darkness every tower's windows are out");
        // From the alarm's start: out within a second, back within two after it ends (the shells' own steps).
        int dark = 0, ticks = 0;
        while (dark < CityRoofBeaconsR66.DARK_STEPS) { dark = CityRoofBeaconsR66.stepDark(dark, true); ticks++; }
        check(ticks == 20, "The windows go out within a second");
        ticks = 0;
        while (dark > 0) { dark = CityRoofBeaconsR66.stepDark(dark, false); ticks++; }
        check(ticks == 40, "And come back within two");
    }
}
