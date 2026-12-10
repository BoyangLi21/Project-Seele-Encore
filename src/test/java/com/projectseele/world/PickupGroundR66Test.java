package com.projectseele.world;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/**
 * Run with AllChecks: where an NPC-piloted Unit stands to be taken by its aircraft, and when a held Unit is put back on
 * its frame (R66). The ground is the owner's game of 2026-12-01, read from the save: Unit-00 perched on a 7x7 tower top
 * 22 blocks above the street, a cratered street and a wide roof nearby.
 */
public final class PickupGroundR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** Columns solid from below up to their top; the street's top is 81. */
    private static final class Ground implements PickupGroundR66.Ground
    {
        final Map<Long, Double> tops = new HashMap<>();
        double street = 81;
        double top(int x, int z) { return tops.getOrDefault(((long) x << 32) ^ (z & 0xffffffffL), street); }
        void set(int x, int z, double top) { tops.put(((long) x << 32) ^ (z & 0xffffffffL), top); }
        @Override public double bearing(int x, int z, double y) { double t = top(x, z); return t > y - 1.05 && t <= y + 1.1 ? t : Double.NaN; }
        @Override public double surface(int x, int z) { return top(x, z); }
        /** A body 6 blocks wide finds room where nothing rises more than a block above its soles. */
        boolean room(Vec3 at)
        {
            for (int x = (int) Math.floor(at.x - 3); x <= (int) Math.floor(at.x + 3); x++)
                for (int z = (int) Math.floor(at.z - 3); z <= (int) Math.floor(at.z + 3); z++)
                    if (top(x, z) > at.y + 1.1) return false;
            return true;
        }
    }

    private static Ground ownerGame()
    {
        var g = new Ground();
        // The tower Unit-00 stood on, x 178..185, z 328..335: a west column to 97, a rim to 102, an inner floor to 101
        // and a 3x3 bottom slab in the middle whose top is 103.5.
        for (int x = 178; x <= 185; x++)
            for (int z = 328; z <= 335; z++)
            {
                double top = x == 178 ? 97 : x == 179 || x == 185 || z == 328 || z == 335 ? 102 : 101;
                if (x >= 181 && x <= 183 && z >= 330 && z <= 332) top = 103.5;
                g.set(x, z, top);
            }
        // The street the Angel's blasts holed, around x 198..210, z 346..358: dents one and two blocks deep, as checkered
        // as the save shows them.
        for (int x = 192; x <= 213; x++)
            for (int z = 340; z <= 361; z++)
                if ((x - 204) * (x - 204) + (z - 352) * (z - 352) <= 36) g.set(x, z, (x + z) % 2 == 0 ? 79 : 80);
        // A block of flats east of the tower, its roof at 92, 14 by 10.
        for (int x = 186; x <= 199; x++)
            for (int z = 318; z <= 327; z++) g.set(x, z, 92);
        // A wide roof elsewhere, 30 by 30 at 95.
        for (int x = 100; x <= 129; x++)
            for (int z = 400; z <= 429; z++) g.set(x, z, 95);
        return g;
    }

    public static void main(String[] args)
    {
        var g = ownerGame();
        Vec3 unit00 = new Vec3(183.403935867287, 103.5, 332.1553573314507);

        var perched = PickupGroundR66.assess(g, unit00.x, unit00.y, unit00.z);
        check(!perched.good(), "Unit-00 on the tower top is not on pickup ground");
        check(perched.support() < .1, "Only the 3x3 slab bears its soles: " + perched.describe());
        check(perched.raised(), "The tower top stands raised above the street around it");

        Vec3 spot = PickupGroundR66.find(g, g::room, unit00.x, unit00.y, unit00.z);
        check(spot != null, "There is street to walk to near the tower");
        check(spot.y == 81, "The spot is on the street, not on a roof or in the tower: " + spot);
        check(PickupGroundR66.assess(g, spot.x, spot.y, spot.z).good(), "The spot has full level support: " + spot);
        check(g.room(spot), "The body has room at the spot");
        check(spot.subtract(unit00).horizontalDistance() <= 16, "The spot is the nearest clear street, not across town: " + spot);
        int off = 0;
        for (int x = (int) Math.floor(spot.x) - PickupGroundR66.FOOT_REACH; x <= (int) Math.floor(spot.x) + PickupGroundR66.FOOT_REACH; x++)
            for (int z = (int) Math.floor(spot.z) - PickupGroundR66.FOOT_REACH; z <= (int) Math.floor(spot.z) + PickupGroundR66.FOOT_REACH; z++)
            {
                check(g.top(x, z) != 79, "No blast hole under the soles at " + x + "," + z);
                if (g.top(x, z) != 81) off++;
            }
        check(off <= 9, "At most the edge of a sole grazes the tower: " + off + " columns off the street");

        check(PickupGroundR66.assess(g, 150.5, 81, 300.5).good(), "A plain street needs no walk");
        var curb = ownerGame();
        for (int x = 140; x <= 160; x++) curb.set(x, 300, 82);
        check(PickupGroundR66.assess(curb, 150.5, 81, 300.5).good(), "A one-block curb across the feet still bears them");
        check(!PickupGroundR66.assess(g, 204.5, 81, 352.5).good(), "The holed street is not pickup ground");
        var dented = PickupGroundR66.assess(g, 204.5, 80, 351.5);
        check(dented.spread() > PickupGroundR66.LEVEL && !dented.good(), "Standing in a dent, the holes and the street around read as uneven: " + dented.describe());
        Vec3 nearCrater = PickupGroundR66.find(g, g::room, 204.5, 81, 352.5);
        check(nearCrater != null && nearCrater.y == 81 && PickupGroundR66.assess(g, nearCrater.x, nearCrater.y, nearCrater.z).good(),
                "From the holed street the walk goes to whole street: " + nearCrater);
        var roof = PickupGroundR66.assess(g, 114.5, 95, 414.5);
        check(roof.support() == 1 && roof.raised() && !roof.good(), "A wide roof bears the soles but stands raised: " + roof.describe());
        Vec3 down = PickupGroundR66.find(g, g::room, 114.5, 95, 414.5);
        check(down != null && down.y == 81, "From the wide roof the walk goes down to the street: " + down);

        var unloaded = new Ground();
        unloaded.street = Double.NaN;
        for (int x = 178; x <= 185; x++) for (int z = 328; z <= 335; z++) unloaded.set(x, z, 103.5);
        check(PickupGroundR66.find(unloaded, unloaded::room, unit00.x, unit00.y, unit00.z) == null, "With nothing loaded around, no spot is made up");

        // The held frame and the body as the save of 2026-12-01 has them: the body had wandered 5.1 mm off the frame.
        Vec3 frame = new Vec3(183.40371394699875, 103.5, 332.1502565654518);
        double drift = unit00.distanceTo(frame);
        check(drift > .005 && drift < .006, "The saved drift is 5.1 mm: " + drift);
        check(!PickupGroundR66.heldDriftSettles(drift, PickupGroundR66.HELD_DRIFT_WAIT - 10), "The pickup waits first");
        check(PickupGroundR66.heldDriftSettles(drift, PickupGroundR66.HELD_DRIFT_WAIT), "Then the body is put back on its frame");
        check(!PickupGroundR66.heldDriftSettles(0, 10_000), "A body on its frame is not moved: the hold is something else");
        check(!PickupGroundR66.heldDriftSettles(3, 10_000), "A body blocks away is not pulled back");
        check(!PickupGroundR66.heldDriftSettles(Double.NaN, 10_000), "An unloaded body is not moved");
        System.out.println("PickupGroundR66Test: " + checks + " checks passed.");
    }
}
