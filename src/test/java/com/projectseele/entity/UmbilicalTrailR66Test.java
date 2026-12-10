package com.projectseele.entity;

import java.util.Arrays;

/** Run with AllChecks: the umbilical's path, its length, pulling taut, the cap and the cut box (R66). */
public final class UmbilicalTrailR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static final UmbilicalTrailR66.Ground FLAT = (x, z) -> 64;
    /** A building 36 blocks tall on x 5..15, z -5..15. */
    private static final UmbilicalTrailR66.Ground BUILDING = (x, z) -> x >= 5 && x <= 15 && z >= -5 && z <= 15 ? 100 : 64;

    public static void main(String[] args)
    {
        var trail = new UmbilicalTrailR66();
        trail.reset(0, 64, 0);
        check(!trail.offer(3, 64, 0), "A point closer than six blocks is not dropped");
        check(trail.offer(7, 64, 0) && trail.size() == 2, "A point past six blocks is");
        check(Math.abs(trail.length(7, 64, 10) - 17) < 1e-9, "Length runs socket, point, Unit: 7 + 10");

        // Walking out and back along an open street: pulled taut, the cable shortens again.
        trail.reset(0, 64, 0);
        for (int x = 7; x <= 70; x += 7) trail.offer(x, 64, 0);
        check(trail.size() == 11, "Ten points dropped walking out 70 blocks");
        for (int pass = 0; pass < 40 && trail.size() > 1; pass++) trail.pull(21, 64, 0, FLAT);
        check(trail.size() == 1, "Back at 21 blocks on open ground every point is pulled out");
        check(Math.abs(trail.length(21, 64, 0) - 21) < 1e-9, "The cable is as long as the straight way back");

        // Around a building: the corner points hold, because the straight ways cross it.
        trail.reset(0, 64, 0);
        trail.offer(0, 64, 20);
        trail.offer(20, 64, 20);
        for (int pass = 0; pass < 10; pass++) trail.pull(20, 64, 0, BUILDING);
        check(trail.size() == 3, "Both corners round the building stay");
        check(Math.abs(trail.length(20, 64, 0) - 60) < 1e-9, "The length goes round the building: 20 + 20 + 20");
        check(trail.pull(20, 64, 0, FLAT) > 0, "With the building gone the same cable is pulled taut");

        // A low kerb is no obstacle; only ground rising more than four blocks above the line holds the cable.
        UmbilicalTrailR66.Ground kerb = (x, z) -> x == 10 ? 67 : 64;
        trail.reset(0, 64, 0);
        trail.offer(10, 64, 8);
        trail.pull(20, 64, 0, kerb);
        check(trail.size() == 1, "A three-block kerb does not hold the cable");
        check(!UmbilicalTrailR66.clear(0, 64, 0, 20, 64, 0, (x, z) -> x == 10 ? 69 : 64), "A five-block wall does");

        // The budget: one call reads the ground at most sixteen times.
        int[] reads = {0};
        UmbilicalTrailR66.Ground counting = (x, z) -> { reads[0]++; return 64; };
        trail.reset(0, 64, 0);
        for (int x = 6; x <= 6 * 30; x += 6) trail.offer(x + .5, 64, x % 12 == 0 ? 3 : -3);
        trail.pull(181, 64, 0, counting);
        check(reads[0] <= UmbilicalTrailR66.READS, "At most 16 ground reads a call: " + reads[0]);

        // The cap: 48 points; at the cap the straightest point goes and the socket's never does.
        trail.reset(0, 64, 0);
        for (int i = 1; i <= 80; i++) trail.offer(i * 7, 64, (i % 2) * 30);
        check(trail.size() == UmbilicalTrailR66.CAP, "No more than 48 points: " + trail.size());
        check(trail.x(0) == 0 && trail.z(0) == 0, "The socket's point is kept");
        check(trail.x(trail.size() - 1) == 80 * 7, "The newest point is kept");
        trail.reset(0, 64, 0);
        // A zigzag, except that point 20 lies on the straight line from point 19 to point 21.
        for (int i = 1; i < UmbilicalTrailR66.CAP; i++) trail.offer(i * 7, 64, i == 20 ? 20 : (i % 2) * 40 - 20);
        trail.offer(UmbilicalTrailR66.CAP * 7, 64, -20);
        boolean straightGone = trail.size() == UmbilicalTrailR66.CAP;
        for (int i = 0; i < trail.size(); i++) if (trail.x(i) == 20 * 7) straightGone = false;
        check(straightGone, "At the cap the point on the straightest line is the one merged");

        // The length rule: a warning at 85 %, the plug pulled at 100 %.
        check(UmbilicalRulesR66.lengthState(200, 256) == 0, "200 of 256 is fine");
        check(UmbilicalRulesR66.lengthState(256 * .85, 256) == 1, "85 % warns");
        check(UmbilicalRulesR66.lengthState(255.9, 256) == 1, "Just short of the end still warns");
        check(UmbilicalRulesR66.lengthState(256, 256) == 2, "At 100 % the plug pulls out");
        check(UmbilicalRulesR66.permille(128, 256) == 500, "Half the cable reads 500");

        // The cut box: across a stretch on the ground, or through the hanging part up to the plug.
        trail.reset(0, 64, 0);
        trail.offer(40, 64, 0);
        check(trail.crosses(18, 60, -3, 22, 70, 3, 40, 64, 30, 40, 111, 30), "A blade across the street cuts the stretch it crosses");
        check(!trail.crosses(18, 60, 10, 22, 70, 14, 40, 64, 30, 40, 111, 30), "A blade beside it does not");
        check(trail.crosses(38, 90, 28, 42, 95, 32, 40, 64, 30, 40, 111, 30), "A sweep through the hanging part cuts it");
        check(!trail.crosses(18, 90, -3, 22, 95, 3, 40, 64, 30, 40, 111, 30), "A sweep high over a stretch on the ground does not");

        // Saved and read back: half-block offsets from the socket.
        trail.reset(10.5, 70, -4.5);
        trail.offer(20.5, 71, -4.5);
        trail.offer(30, 72.5, 3);
        var copy = new UmbilicalTrailR66();
        copy.unpack(10.5, 70, -4.5, trail.pack());
        check(copy.size() == 3 && copy.x(2) == 30 && copy.y(2) == 72.5 && copy.z(2) == 3, "The trail survives a save");

        // Phase D: the server sends the trail again only when a point came or went.
        trail.reset(0, 64, 0);
        int revision = trail.revision();
        trail.offer(2, 64, 0);
        check(trail.revision() == revision, "A point not dropped changes nothing to send");
        trail.offer(8, 64, 0);
        check(trail.revision() != revision, "A dropped point is sent");
        revision = trail.revision();
        trail.pull(9, 64, 0, BUILDING);
        trail.pull(30, 64, 30, (x, z) -> 200);
        check(trail.revision() == revision, "A pull that removes nothing changes nothing to send");
        trail.pull(9, 64, 0, FLAT);
        check(trail.revision() != revision && trail.size() == 1, "A pull that removes a point is sent");

        // Ground in chunks the server has not loaded is unknown: the cable is held, never pulled through it.
        UmbilicalTrailR66.Ground unloaded = (x, z) -> x > 20 && x < 40 ? Double.NaN : 64;
        trail.reset(0, 64, 0);
        trail.offer(30, 64, 10);
        for (int pass = 0; pass < 5; pass++) trail.pull(60, 64, 0, unloaded);
        check(trail.size() == 2, "A point across unloaded ground stays");
        check(!UmbilicalTrailR66.clear(0, 64, 0, 60, 64, 0, unloaded), "Unknown ground is never clear");

        // Where an attack box cuts the cable: on the stretch it crosses, inside the box.
        trail.reset(0, 64, 0);
        trail.offer(40, 64, 0);
        double[] at = new double[3];
        check(trail.crossing(18, 60, -3, 22, 70, 3, 40, 64, 30, 40, 111, 30, at), "The blade across the street cuts");
        check(at[0] >= 18 && at[0] <= 22 && Math.abs(at[1] - 64) < 1e-9 && Math.abs(at[2]) < 1e-9, "at the street: " + Arrays.toString(at));
        check(trail.crossing(38, 90, 28, 42, 95, 32, 40, 64, 30, 40, 111, 30, at) && at[1] >= 90 && at[1] <= 95,
                "A sweep through the hanging part cuts it where it passes: " + Arrays.toString(at));
        System.out.println("UmbilicalTrailR66Test: " + checks + " checks passed.");
    }
}
