package com.projectseele.world;

import java.util.List;

import com.projectseele.world.BattleBroadcastR66.Candidate;
import com.projectseele.world.BattleBroadcastR66.Contact;
import com.projectseele.world.BattleBroadcastR66.Shot;

/** Run with AllChecks: the command room's broadcast camera, its renderer choice and the battle terrain (R66). */
public final class BattleBroadcastR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static Contact angel(double x, double y, double z)
    {
        return new Contact(BattleBroadcastR66.KIND_ANGEL, 0, x, y, z, 60F, 1F, 0, "SACHIEL", "HP 100%");
    }

    private static Contact unit(int variant, double x, double y, double z)
    {
        return new Contact(BattleBroadcastR66.KIND_UNIT, variant, x, y, z, 48F, 1F, 0, "EVA-0" + variant, "DEPLOYED");
    }

    public static void main(String[] args)
    {
        BattleBroadcastR66.HeightField flat = (x, z) -> 80.0D;
        Contact sachiel = angel(0, 80, 0);
        Contact unit01 = unit(1, 0, 80, 120);

        // The pose looks at the look point from the shot's distance.
        Shot still = new Shot(0, 0, 200, 30, 90, 0, 30, 0);
        BattleBroadcastR66.Pose pose = still.pose(10, 110, -5, 0);
        double d = Math.sqrt(Math.pow(pose.x() - 10, 2) + Math.pow(pose.y() - 110, 2) + Math.pow(pose.z() + 5, 2));
        check(Math.abs(d - 200) < 1e-6, "The camera stands at the shot's distance: " + d);
        check(pose.x() > 10 && Math.abs(pose.z() + 5) < 1e-6, "Azimuth 90 puts the camera east of the look point");
        check(Math.abs(pose.yaw() - 90) < 1e-3, "Looking west is yaw 90: " + pose.yaw());
        check(Math.abs(pose.pitch() - 30) < 1e-3, "An elevated camera looks down by its elevation: " + pose.pitch());
        Shot drifting = new Shot(0, 0, 200, 30, 0, 0.05, 30, 100);
        check(Math.abs(drifting.azimuthAt(400) - 15) < 1e-9, "Drift turns the camera 0.05 degrees a tick");

        // The look point moves a third of the way to the Units beside the Angel, and ignores the rest.
        double[] look = BattleBroadcastR66.lookPoint(sachiel, List.of(unit01));
        check(Math.abs(look[2] - 120 * 0.33) < 1e-9, "Look point a third of the way to the Unit: " + look[2]);
        double[] alone = BattleBroadcastR66.lookPoint(sachiel, List.of(unit(0, 0, 80, 900), unit(2, 0, -450, 0)));
        check(alone[0] == 0 && alone[2] == 0, "A far Unit and an underground Unit do not pull the camera");

        // The wide shot stands behind the Units, looking at the Angel; it is clear over flat ground.
        Shot wide = BattleBroadcastR66.choose(0, 1000, sachiel, List.of(sachiel, unit01), flat);
        check(wide.kind() == BattleBroadcastR66.HELI_WIDE, "Shot 0 is the helicopter wide shot");
        check(Math.abs(wide.azimuth()) < 1e-6 || Math.abs(wide.azimuth() - 360) < 1e-6,
                "The wide shot stands on the Units' side (south): " + wide.azimuth());
        check(wide.distance() >= BattleBroadcastR66.MIN_DISTANCE && wide.distance() <= BattleBroadcastR66.MAX_DISTANCE,
                "Distance within 150-300: " + wide.distance());
        check(wide.fov() >= 16 && wide.fov() <= 60, "Field of view within 16-60: " + wide.fov());
        check(wide.equals(BattleBroadcastR66.choose(0, 1000, sachiel, List.of(sachiel, unit01), flat)),
                "The same battle gives the same shot on every client");
        for (int n = 0; n < 8; n++)
        {
            Shot shot = BattleBroadcastR66.choose(n, 0, sachiel, List.of(unit01), flat);
            check(shot.kind() == n % 4, "Shots cycle through the four cameras");
            check(BattleBroadcastR66.clearThroughout(shot, BattleBroadcastR66.lookPoint(sachiel, List.of(unit01)), flat),
                    "Every chosen shot is clear over flat ground");
        }
        Shot lone = BattleBroadcastR66.choose(0, 0, sachiel, List.of(), flat);
        check(lone.fov() < wide.fov(), "A lone Angel gets a longer lens than an Angel with a Unit beside it");

        // A ridge south of the Angel blocks the wide shot's first vantage: the camera turns or climbs past it.
        BattleBroadcastR66.HeightField ridge = (x, z) -> z > 100 && z < 140 ? 260.0D : 80.0D;
        Shot turned = BattleBroadcastR66.choose(0, 0, sachiel, List.of(unit01), ridge);
        double[] lookRidge = BattleBroadcastR66.lookPoint(sachiel, List.of(unit01));
        check(!BattleBroadcastR66.clear(new Shot(0, 0, turned.distance(), 32, 0, 0.05, 30, 0), lookRidge, ridge, 0),
                "The ridge does block the first vantage");
        check(BattleBroadcastR66.clearThroughout(turned, lookRidge, ridge), "The chosen shot sees over or round the ridge");
        // Mountains all round leave only the high fallback.
        BattleBroadcastR66.HeightField bowl = (x, z) -> Math.hypot(x, z) > 60 ? 600.0D : 80.0D;
        Shot high = BattleBroadcastR66.choose(1, 0, sachiel, List.of(), bowl);
        check(high.elevation() == 62.0D, "Boxed in, the camera looks down from high above: " + high.elevation());
        // Underground the survey says nothing about the cavern; the camera ignores it.
        Contact zeruel = angel(30, -460, 300);
        Shot cavern = BattleBroadcastR66.choose(1, 0, zeruel, List.of(), bowl);
        check(cavern.elevation() == 12.0D, "A GeoFront shot keeps its own elevation: " + cavern.elevation());
        // The camera stays inside the world a drawing client has loaded: with only the north held, every shot stands
        // north for its whole length and is still clear; with nothing held, the ordinary choice.
        BattleBroadcastR66.CameraRange north = (x, z) -> z < -60;
        double[] lookHeld = BattleBroadcastR66.lookPoint(sachiel, List.of(unit01));
        for (int n = 0; n < 4; n++)
        {
            Shot held = BattleBroadcastR66.choose(n, 0, sachiel, List.of(unit01), flat, north);
            check(BattleBroadcastR66.heldThroughout(held, lookHeld, north), "Shot " + n + " stays in the loaded north");
            check(BattleBroadcastR66.clearThroughout(held, lookHeld, flat), "Shot " + n + " in the north is still clear");
        }
        check(!BattleBroadcastR66.heldThroughout(wide, lookHeld, north), "The ordinary wide shot stands south");
        check(BattleBroadcastR66.choose(0, 1000, sachiel, List.of(sachiel, unit01), flat, (x, z) -> false).equals(wide),
                "Nothing held anywhere: the ordinary shot");
        // The camera itself must stand clear of the ground.
        check(!BattleBroadcastR66.clear(new Shot(0, 1, 200, 2, 0, 0, 30, 0), new double[] {0, 85, 0}, flat, 0),
                "A camera two degrees up at ground level is rejected");

        // The broadcast follows the Angel nearest a Unit.
        Contact far = new Contact(BattleBroadcastR66.KIND_ANGEL, 1, 2000, 80, 2000, 30F, 1F, 0, "RAMIEL", "");
        check(BattleBroadcastR66.primary(List.of(far, sachiel, unit01)) == sachiel, "The Angel being fought is primary");
        check(BattleBroadcastR66.primary(List.of(far)) == far, "A lone Angel is primary");
        check(BattleBroadcastR66.primary(List.of(unit01)) == null, "No Angel, no primary");

        // Renderer choice: an operator first, a pilot last, the current one kept within its rank.
        Candidate viewer = new Candidate("viewer", true, false, 180);
        Candidate walker = new Candidate("walker", false, false, 40);
        Candidate pilot = new Candidate("pilot", false, true, 10);
        check(BattleBroadcastR66.pick(List.of(pilot, walker, viewer), null) == viewer, "The command-room operator draws first");
        check(BattleBroadcastR66.pick(List.of(pilot, walker), null) == walker, "A bystander before a pilot");
        check(BattleBroadcastR66.pick(List.of(pilot), null) == pilot, "A pilot when nobody else can");
        Candidate walker2 = new Candidate("walker2", false, false, 20);
        check(BattleBroadcastR66.pick(List.of(walker2, walker), "walker") == walker, "The current renderer keeps the job");
        check(BattleBroadcastR66.pick(List.of(walker2, walker), null) == walker2, "Otherwise the nearest to the Angel");
        check(BattleBroadcastR66.pick(List.of(), null) == null, "Nobody near: no broadcast, the map stays");
        check(!BattleBroadcastR66.timedOut(1000, Long.MIN_VALUE / 2, 1100), "Five seconds of grace after the ask");
        check(BattleBroadcastR66.timedOut(1000, Long.MIN_VALUE / 2, 1101), "Nothing after five seconds: passed over");
        check(!BattleBroadcastR66.timedOut(1000, 1900, 1950), "Frames arriving keep the renderer");

        // The baked terrain covers Tokyo-3 and Yashima and nothing beyond its edge.
        BattleTerrainR66 terrain = BattleTerrainR66.get();
        check(terrain.covers(30, 220) && terrain.covers(-1268, -1435), "The survey covers Tokyo-3 and Yashima");
        check(Math.abs(terrain.height(30, 220) - 80) < 8, "Tokyo-3 stands near y 80: " + terrain.height(30, 220));
        check(Math.abs(terrain.height(-1268, -1435) - 172) < 10, "Yashima's summit near y 172: " + terrain.height(-1268, -1435));
        check(Double.isNaN(terrain.height(-2400, 7536)), "Off the survey (the UN base) is unknown, not a cliff");
        System.out.println("BattleBroadcastR66Test: " + checks + " checks passed.");
    }
}
