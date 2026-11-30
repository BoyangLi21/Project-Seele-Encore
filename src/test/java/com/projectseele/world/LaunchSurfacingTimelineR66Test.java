package com.projectseele.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Run with AllChecks: street-exit surfacing timing, the harder ascent stop and the heavy rail section (R66). */
public final class LaunchSurfacingTimelineR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception
    {
        exits();
        rails();
        settle();
        plates();
        arrival();
        ascent();
        heavyRail();
        System.out.println("LaunchSurfacingTimelineR66Test: " + checks + " checks passed.");
    }

    private static void exits()
    {
        // The table is the exit2 ports of r53_outlet_frames.json.
        var json = com.google.gson.JsonParser.parseString(readResource("/assets/projectseele/facility/r53_outlet_frames.json")).getAsJsonObject();
        int found = 0;
        for (var value : json.getAsJsonArray("outlets"))
        {
            var o = value.getAsJsonObject();var p = o.getAsJsonArray("position");
            int index = LaunchSurfacingTimelineR66.streetExit(p.get(0).getAsDouble(), p.get(2).getAsDouble());
            boolean street = o.get("port").getAsString().contains("/exit2/");
            check(street == (index >= 0 && Math.abs(p.get(1).getAsDouble() - 84) < 1e-6), "Street exit table matches the outlet frames: " + o);
            if (street) found++;
        }
        check(found == 3, "Three street exits");
        check(LaunchSurfacingTimelineR66.streetHatch(30.5, 80.02, -35.5), "The lane 1 surface leaf is a street hatch");
        check(!LaunchSurfacingTimelineR66.streetHatch(30.5, -51.98, -35.5), "A retained leaf deeper in the shaft is not");
        check(!LaunchSurfacingTimelineR66.streetHatch(30.5, -466.98, 124.5), "The GeoFront exit is not");
    }

    private static String readResource(String path)
    {
        try (var in = LaunchSurfacingTimelineR66Test.class.getResourceAsStream(path))
        {
            if (in == null) throw new IllegalStateException("Missing " + path);
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    private static void rails()
    {
        check(LaunchSurfacingTimelineR66.railExtension(-200) == 0 && LaunchSurfacingTimelineR66.railExtension(LaunchSurfacingTimelineR66.RAIL_START) == 0,
                "Rails stay down before their start");
        double previous = 0;
        for (int t = LaunchSurfacingTimelineR66.RAIL_START; t <= LaunchSurfacingTimelineR66.RAIL_END; t++)
        {
            double e = LaunchSurfacingTimelineR66.railExtension(t);
            check(e >= previous - 1e-12 && e <= 1, "Rails rise monotonically to the head");previous = e;
        }
        check(Math.abs(LaunchSurfacingTimelineR66.railExtension(LaunchSurfacingTimelineR66.RAIL_END) - 1) < 1e-9, "Fully up at the end of stroke");
        check(LaunchSurfacingTimelineR66.RAIL_END < LaunchSurfacingTimelineR66.RUSH && LaunchSurfacingTimelineR66.RUSH < 0,
                "Rails are up before the rack rushes out, and that before the stop");
        for (int t = 0; t < 400; t++) check(LaunchSurfacingTimelineR66.railExtension(t) <= 1.016, "End-of-stroke overrun is small");
        check(LaunchSurfacingTimelineR66.railExtension(10) == 1, "Locked after the overrun");
        check(LaunchSurfacingTimelineR66.railRetraction(0) == 1 && LaunchSurfacingTimelineR66.railRetraction(LaunchSurfacingTimelineR66.RAIL_RETRACT_TICKS) == 0,
                "Retraction runs 1 to 0");
        check(LaunchSurfacingTimelineR66.EXPIRE_AFTER > LaunchSurfacingTimelineR66.RAIL_HOLD_TICKS + LaunchSurfacingTimelineR66.RAIL_RETRACT_TICKS,
                "A surfacing outlives its rails");
    }

    private static void settle()
    {
        check(LaunchSurfacingTimelineR66.settle(-3) == 0 && LaunchSurfacingTimelineR66.settle(0) == 0, "No give before the stop");
        double deepest = 0;int at = -1;boolean back = false;
        for (double t = 0; t <= LaunchSurfacingTimelineR66.SETTLE_TICKS; t += .25)
        {
            double d = LaunchSurfacingTimelineR66.settle(t);
            check(Math.abs(d) <= LaunchSurfacingTimelineR66.SETTLE_DEPTH, "Settle stays within its depth");
            if (d > deepest) { deepest = d; at = (int) t; }
            if (d < -1e-4) back = true;
        }
        check(deepest > .01 && at >= 1 && at <= 5, "The knees give within the first quarter second: depth " + deepest + " at " + at);
        check(back, "It springs back past level once");
        check(LaunchSurfacingTimelineR66.settle(LaunchSurfacingTimelineR66.SETTLE_TICKS) == 0, "At rest afterwards");
        check(LaunchSurfacingTimelineR66.stopShake(0) == 1 && LaunchSurfacingTimelineR66.stopShake(100) == 0, "Stop shake decays");
        check(LaunchSurfacingTimelineR66.launchShake(0) == 0 && LaunchSurfacingTimelineR66.launchShake(3) > .5, "Catapult push builds at once");
        check(LaunchSurfacingTimelineR66.shakeFalloff(10) == 1 && LaunchSurfacingTimelineR66.shakeFalloff(250) == 0
                && LaunchSurfacingTimelineR66.shakeFalloff(100) < 1, "Observers far away feel less");
    }

    private static void plates()
    {
        double width = LaunchSurfacingTimelineR66.HALF_OPENING / LaunchSurfacingTimelineR66.STRIPS;
        for (int i = 0; i < LaunchSurfacingTimelineR66.STRIPS; i++)
        {
            double[] closed = LaunchSurfacingTimelineR66.strip(i, 0);
            check(Math.abs(closed[0] - i * width) < 1e-9 && closed[2] == 0, "Closed plates tile the half flush");
            double[] open = LaunchSurfacingTimelineR66.strip(i, 1);
            check(Math.abs(open[0] - LaunchSurfacingTimelineR66.POCKET) < 1e-9, "Open plates rest in the pocket beside the opening");
            check(Math.abs(LaunchSurfacingTimelineR66.strip(i, LaunchSurfacingTimelineR66.SLIDE_TO)[0] - LaunchSurfacingTimelineR66.POCKET) < 1e-9,
                    "Clear of the opening before the rails rise");
        }
        check(LaunchSurfacingTimelineR66.tierDrop(0) - LaunchSurfacingTimelineR66.tierDrop(1) > LaunchSurfacingTimelineR66.STRIP_THICKNESS,
                "Tiers are further apart than a plate is thick");
        // No two plates of a half ever overlap: either side by side, or on separate tiers.
        for (float p = 0; p <= 1.0001F; p += .01F)
        {
            float open = Math.min(1, p);
            for (int a = 0; a < LaunchSurfacingTimelineR66.STRIPS; a++)
                for (int b = a + 1; b < LaunchSurfacingTimelineR66.STRIPS; b++)
                {
                    double[] s = LaunchSurfacingTimelineR66.strip(a, open), t = LaunchSurfacingTimelineR66.strip(b, open);
                    boolean apart = s[1] <= t[0] + 1e-9 || t[1] <= s[0] + 1e-9;
                    boolean tiers = Math.abs(s[2] - t[2]) >= LaunchSurfacingTimelineR66.STRIP_THICKNESS - 1e-9;
                    check(apart || tiers, "Plates " + a + " and " + b + " collide at " + open);
                }
        }
        // The rails rise at 14.6 m from the centre; the seam plate must be clear of them by then.
        check(LaunchSurfacingTimelineR66.strip(0, LaunchSurfacingTimelineR66.SLIDE_TO)[0] > 15.4, "Rail slots are clear when the plates have slid");
        check(LaunchSurfacingTimelineR66.glow(0) == 0 && LaunchSurfacingTimelineR66.glow(1) == 1, "Light only from an open shaft");
    }

    private static void arrival()
    {
        check(LaunchSurfacingTimelineR66.arrivalTick(1000, 7.5, 0) == 1150, "A 7.5 s run stops 150 ticks on");
        check(LaunchSurfacingTimelineR66.arrivalTick(1000, 7.5, 140) == 1010, "Ten ticks left");
        check(LaunchSurfacingTimelineR66.arrivalTick(1000, 7.5, 200) == 1000, "Never in the past");
        var profile = new NervMechanicalTravelR52.ContinuousProfile(0, 1114, 180, 120, 240);
        long end = LaunchSurfacingTimelineR66.arrivalTick(0, profile.durationSeconds(), 0);
        check(profile.distanceAt(end) == 1114 && profile.distanceAt(end - 1) < 1114, "The predicted tick is the first at the exit");
    }

    private static void ascent()
    {
        check(LaunchSurfacingTimelineR66.ascentDeceleration(120) == 240, "The ascent brakes twice as hard");
        var soft = new NervMechanicalTravelR52.ContinuousProfile(0, 1114, 180, 120, 120);
        var hard = new NervMechanicalTravelR52.ContinuousProfile(0, 1114, 180, 120, LaunchSurfacingTimelineR66.ascentDeceleration(120));
        check(hard.durationSeconds() < soft.durationSeconds() && hard.peakMps() == soft.peakMps(), "Same top speed, arrives sooner");
        // Above the street (the last 60 m) the Unit is still nearly at full speed and stops short.
        double softAt = timeToGo(soft, 60), hardAt = timeToGo(hard, 60);
        check(hardAt < softAt && hardAt < .8, "The last 60 m take under 0.8 s: " + hardAt);
        check(hard.speedAt(hard.durationSeconds() * 20) == 0, "Stopped at the end");
        // An ascent saved before the update continues from where and how fast it was.
        for (long tick : new long[] {0, 20, 100, 140, 150})
        {
            var old = new NervMechanicalTravelR52.ContinuousClock(soft, tick);
            var data = new CompoundTag();NervMechanicalTravelR52.rememberContinuous(data, "unit1/departure/2", "fp", 1114, old);
            var updated = NervMechanicalTravelR52.continuousClock(data, "unit1/departure/2", "fp", old.distance(), 1114, 1114, 180, 120, 240);
            check(Math.abs(updated.distance() - old.distance()) < 1e-9 && Math.abs(updated.speed() - old.speed()) < 1e-9, "Saved ascent keeps position and speed");
            var again = NervMechanicalTravelR52.continuousClock(data.copy(), "unit1/departure/2", "fp", updated.distance(), 1114, 1114, 180, 120, 240);
            check(again.equals(updated), "The migrated ascent is stable on reload");
            if (!old.complete()) check(updated.next().distance() > updated.distance(), "It keeps moving");
        }
    }

    private static double timeToGo(NervMechanicalTravelR52.ContinuousProfile p, double metres)
    {
        double total = p.durationSeconds() * 20, lo = 0, hi = total;
        for (int i = 0; i < 60; i++) { double mid = (lo + hi) / 2; if (p.distanceAt(mid) < p.toMetres() - metres) lo = mid; else hi = mid; }
        return (total - hi) / 20;
    }

    private static void heavyRail()
    {
        // A vertical section as declared: head 0.6 x 0.12 on the +z side, web 0.2 x 0.35 behind it towards -z.
        var headFrame = RigidTransform.of(new Vec3(15.5, 10, -21.21), new org.joml.Quaternionf());
        var webFrame = RigidTransform.of(new Vec3(15.5, 10, -21.445), new org.joml.Quaternionf());
        double[] head = box(.3, 3.7, .06), web = box(.1, 3.7, .175);
        double[] section = HeavyGuideRailProfileR66.section(head, headFrame, web, webFrame);
        check(section != null && section.length == 2 * 12 * 18, "Declared pair becomes web and back flange");
        double minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
        for (int i = 0; i < section.length; i += 6)
        {
            double x = section[i], z = section[i + 2];
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            check(section[i + 3] >= 0 && section[i + 5] <= 1, "Colours in range");
            // Behind the head's back face only: the guide shoe wraps the head and its lips reach 4 cm behind it.
            check(z <= -21.27 + 1e-9, "Nothing drawn on the head's running side");
            boolean lips = z > -21.31;
            if (lips) check(Math.abs(x - 15.5) <= HeavyGuideRailProfileR66.WEB_HALF + 1e-9 && HeavyGuideRailProfileR66.WEB_HALF < .21, "Inside the shoe's lips");
        }
        check(Math.abs(minX - (15.5 - HeavyGuideRailProfileR66.FLANGE_HALF)) < 1e-9 && Math.abs(maxX - (15.5 + HeavyGuideRailProfileR66.FLANGE_HALF)) < 1e-9,
                "Flange width");
        check(Math.abs(minZ - (-21.15 - .12 - .35 - HeavyGuideRailProfileR66.FLANGE_DEPTH)) < 1e-9, "Flange depth behind the web");
        // At the street exits the nearest wall is 0.5 m beside the rail centre and 1.29 m behind the running face.
        check(HeavyGuideRailProfileR66.FLANGE_HALF < .5 && .12 + .35 + HeavyGuideRailProfileR66.FLANGE_DEPTH < 1.29, "Clear of the shaft walls");
        // Every outward normal points away from its box centre.
        for (int i = 0; i < section.length; i += 18)
        {
            var a = new Vec3(section[i], section[i + 1], section[i + 2]);var b = new Vec3(section[i + 6], section[i + 7], section[i + 8]);
            var c = new Vec3(section[i + 12], section[i + 13], section[i + 14]);
            var normal = b.subtract(a).cross(c.subtract(a));var mid = a.add(b).add(c).scale(1 / 3D);
            boolean flange = i >= 12 * 18;
            var centre = new Vec3(15.5, 10, flange ? -21.27 - .35 - .165 : -21.27 - .175);
            check(normal.dot(mid.subtract(centre)) > 0, "Faces wound outwards");
        }
        check(HeavyGuideRailProfileR66.section(box(.3, 3.7, .06), headFrame, box(.4, 3.7, .175), webFrame) == null, "An unknown section is left alone");
        check(HeavyGuideRailProfileR66.section(head, headFrame, web, RigidTransform.of(new Vec3(15.5, 10, -23.5), new org.joml.Quaternionf())) == null,
                "A web far from its head is left alone");
        // A web a little along the rail from its head (twisting runs) still gives the head's own section.
        double[] shifted = HeavyGuideRailProfileR66.section(head, headFrame, web, RigidTransform.of(new Vec3(15.55, 10.35, -21.43), new org.joml.Quaternionf()));
        check(shifted != null && java.util.Arrays.equals(shifted, section), "The section follows the head, not the web");
        double[] recoloured = HeavyGuideRailProfileR66.recolour(head, HeavyGuideRailProfileR66.HEAD_RGB);
        check(recoloured != head && recoloured[0] == head[0] && recoloured[3] == HeavyGuideRailProfileR66.HEAD_RGB[0] && head[3] == .36,
                "The head keeps its facets in a new colour; the declared array is untouched");
    }

    /** A centred box, half extents x/y/z, as 18-stride triangles with the declared dark colour. */
    private static double[] box(double hx, double hy, double hz)
    {
        var out = new java.util.ArrayList<Double>();
        HeavyGuideRailProfileR66.addBox(out, Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), hx, hy, hz, new double[] {.36, .43, .48});
        double[] r = new double[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }
}
