package com.projectseele.entity;

/**
 * Run with AllChecks: the drawn cable's fixed budget (R66). The ground span comes from the trail now; the hanging
 * and socket spans and the renderer itself are phase D's, which this budget binds.
 */
public final class CableGeometryBudgetR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        // Rough ground: kerbs, a rise, a dip.
        UmbilicalTrailR66.Ground ground = (x, z) -> 64 + Math.floorMod(x * 7 + z * 3, 5) + (x > 100 ? 6 : 0) - (z < -40 ? 3 : 0);
        var trail = new UmbilicalTrailR66();
        trail.reset(0, 64, 0);
        // A 256-block walk that turns at every point, so the trail fills its 48 points.
        double x = 0, z = 0;
        for (int i = 1; trail.size() < UmbilicalTrailR66.CAP; i++)
        {
            x += 5;
            z += (i % 2 == 0 ? 3.5 : -3.5);
            trail.offer(x, 64, z);
        }
        double unitX = x + 4, unitZ = z;
        double length = trail.length(unitX, 64, unitZ);
        check(trail.size() == UmbilicalTrailR66.CAP, "The trail is full: " + trail.size());
        check(length >= 256 * .9, "The walk is about the cable's length: " + length);

        double[] nodes = new double[UmbilicalTrailR66.GROUND_NODES * 3];
        int count = trail.groundNodes(unitX, 64, unitZ, ground, 6, UmbilicalTrailR66.GROUND_NODES, nodes);
        check(count >= 2 && count <= UmbilicalTrailR66.GROUND_NODES, "At most 40 ground nodes: " + count);
        int total = count + UmbilicalTrailR66.HANGING_NODES + UmbilicalTrailR66.SOCKET_NODES;
        check(total <= 52, "52 nodes or fewer a cable: " + total);
        check(UmbilicalTrailR66.vertices(total) <= 1664, "1,664 vertices or fewer a cable: " + UmbilicalTrailR66.vertices(total));
        for (int i = 0; i < count; i++)
        {
            double top = ground.top((int) Math.floor(nodes[i * 3]), (int) Math.floor(nodes[i * 3 + 2]));
            check(nodes[i * 3 + 1] >= top + .4, "Node " + i + " lies on the ground, not in it");
        }
        for (int i = 1; i < count - 1; i++)
        {
            double dx = nodes[i * 3] - nodes[i * 3 - 3], dz = nodes[i * 3 + 2] - nodes[i * 3 - 1];
            check(Math.sqrt(dx * dx + dz * dz) >= 5.9 * .5, "Nodes are spread along the cable, not bunched");
        }
        check(Math.abs(nodes[0]) < 1e-9 && Math.abs(nodes[2]) < 1e-9, "The ground span starts at the socket");
        check(Math.abs(nodes[(count - 1) * 3] - unitX) < 1e-9 && Math.abs(nodes[(count - 1) * 3 + 2] - unitZ) < 1e-9,
                "and ends under the Unit's plug");

        // A short cable still gets both ends.
        var shortTrail = new UmbilicalTrailR66();
        shortTrail.reset(0, 64, 0);
        int few = shortTrail.groundNodes(3, 64, 0, ground, 6, UmbilicalTrailR66.GROUND_NODES, nodes);
        check(few == 2, "Three blocks of cable: two nodes, " + few);
        System.out.println("CableGeometryBudgetR66Test: " + checks + " checks passed.");
    }
}
