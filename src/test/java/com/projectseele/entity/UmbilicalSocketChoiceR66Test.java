package com.projectseele.entity;

import java.util.List;
import java.util.Set;

/** Run with AllChecks: which socket the plug key takes (R66). Yashima's stations are in TvYashimaSocketsR65Test. */
public final class UmbilicalSocketChoiceR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private record Socket(String name, double x, double z, double y) {}

    private static Socket choose(List<Socket> sockets, Set<String> occupied, Set<String> hidden)
    {
        return UmbilicalRulesR66.nearestFree(sockets, s -> Math.hypot(s.x, s.z), s -> s.x * s.x + s.y * s.y + s.z * s.z,
                s -> !occupied.contains(s.name), s -> !hidden.contains(s.name), UmbilicalRulesR66.PLUG_REACH);
    }

    public static void main(String[] args)
    {
        var near = new Socket("near", 10, 0, 0);
        var mid = new Socket("mid", 0, -18, 0);
        var edge = new Socket("edge", 24, 0, 0);
        var out = new Socket("out", 25, 0, 0);
        var high = new Socket("high", 3, 3, 90);
        var all = List.of(out, edge, mid, near);

        check(choose(all, Set.of(), Set.of()) == near, "The nearest free socket in reach");
        check(choose(List.of(out), Set.of(), Set.of()) == null, "25 blocks away is out of the 24-block reach");
        check(choose(List.of(edge), Set.of(), Set.of()) == edge, "24 blocks is in reach");
        check(choose(all, Set.of("near"), Set.of()) == mid, "One cable a socket: an occupied one is passed over");
        check(choose(all, Set.of(), Set.of("near")) == mid, "A socket the Unit cannot see is passed over");
        check(choose(all, Set.of("near", "mid"), Set.of("edge")) == null, "Nothing free and seen: no plug");
        check(choose(List.of(high, near), Set.of(), Set.of()) == near, "Reach is horizontal, nearest is by true distance");
        check(choose(List.of(), Set.of(), Set.of()) == null, "No sockets, no plug");

        // The sight ray is the dearest test: it is only cast for sockets in reach and free.
        int[] rays = {0};
        UmbilicalRulesR66.nearestFree(all, s -> Math.hypot(s.x, s.z), s -> s.x * s.x + s.z * s.z, s -> !s.name.equals("mid"),
                s -> { rays[0]++; return true; }, UmbilicalRulesR66.PLUG_REACH);
        check(rays[0] <= 2, "Out-of-reach and occupied sockets cost no ray: " + rays[0]);

        // Bearings read as the cockpit heading: north 0, east 90, south 180, west 270.
        check(UmbilicalRulesR66.bearing(0, 0, 0, -10) == 0, "North");
        check(UmbilicalRulesR66.bearing(0, 0, 10, 0) == 90, "East");
        check(UmbilicalRulesR66.bearing(0, 0, 0, 10) == 180, "South");
        check(UmbilicalRulesR66.bearing(0, 0, -10, 0) == 270, "West");
        System.out.println("UmbilicalSocketChoiceR66Test: " + checks + " checks passed.");
    }
}
