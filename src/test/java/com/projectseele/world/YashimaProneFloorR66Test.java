package com.projectseele.world;

import net.minecraft.world.phys.Vec3;

/** Run with AllChecks: the Yashima prone position sits on the summit floor, not a hair inside it (R66). */
public final class YashimaProneFloorR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        Vec3 shipped = new Vec3(-1268.8632560735268, 174.9999942779541, -1435.6528979346324);
        Vec3 placed = TvYashimaStationR52.onFloorR66(shipped);
        check(placed.y == 175.0, "The shipped 174.99999 is the floor top 175");
        check(placed.x == shipped.x && placed.z == shipped.z, "Only the height moves");
        check(TvYashimaStationR52.onFloorR66(new Vec3(0, 175.0, 0)).y == 175.0, "A height on a block top stays");
        check(TvYashimaStationR52.onFloorR66(new Vec3(0, 174.5, 0)).y == 174.5, "A half-block height (a slab) stays");
        check(TvYashimaStationR52.onFloorR66(new Vec3(0, 175.002, 0)).y == 175.002, "A height above a top stays");
        check(TvYashimaStationR52.onFloorR66(new Vec3(0, -466.0000004, 0)).y == -466.0, "Below zero it rounds up to the top too");
        System.out.println("YashimaProneFloorR66Test: " + checks + " checks passed.");
    }
}
