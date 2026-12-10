package com.projectseele.client.render;

import java.lang.management.ManagementFactory;

import com.projectseele.entity.UmbilicalTrailR66;

/**
 * Run with AllChecks: the drawn umbilical's fixed budget and shape (R66 phase D, audit 4.11 test 6). A full 256-block
 * trail stays within 52 nodes and 1,664 vertices; the hanging span is pinned at the plug's tail and tangent; nothing
 * lies in the ground; the same inputs give the same nodes and nothing is allocated per build; a dead cable falls flat
 * and a cut opens a gap.
 */
public final class CableGeometryBudgetR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** Rough ground: kerbs, a plateau, a dip. */
    private static final UmbilicalTrailR66.Ground ROUGH =
            (x, z) -> 64 + Math.floorMod(x * 7 + z * 3, 3) + (x > 100 ? 6 : 0) - (z < -40 ? 3 : 0);
    private static final double HALF_WIDTH = 8.5, PLUG_HEIGHT = 47.2, PLUG_BACK = 7.9;

    public static void main(String[] args)
    {
        // A 256-block walk that turns at every point, dropping the ground under the plug as the server does.
        var trail = new UmbilicalTrailR66();
        trail.reset(.5, ROUGH.top(0, 0), .5);
        double x = 0, z = 0;
        for (int i = 1; trail.size() < UmbilicalTrailR66.CAP; i++)
        {
            x += 5;
            z += i % 2 == 0 ? 3.5 : -3.5;
            trail.offer(x, ROUGH.top((int) Math.floor(x), (int) Math.floor(z)), z);
        }
        check(trail.size() == UmbilicalTrailR66.CAP, "The trail is full: " + trail.size());
        // The Unit walked on along +x: its back faces -x and the plug's ground is just behind the last point.
        double unitX = x + 4 + PLUG_BACK, unitZ = z;
        double length = trail.length(unitX - PLUG_BACK, 64, unitZ);
        check(length >= 256 * .9, "The walk is about the cable's length: " + length);

        var shape = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0);
        long tick = 1000;
        shape.build(trail, ROUGH, tick, .5F);
        check(shape.count() <= UmbilicalCableGeometryR66.LIVE_NODES, "A live cable has 50 nodes or fewer: " + shape.count());
        check(shape.count() <= 52, "52 nodes or fewer a cable");
        check(shape.vertices() <= UmbilicalCableGeometryR66.VERTEX_BUDGET, "1,664 vertices or fewer: " + shape.vertices());
        System.out.println("CableGeometryBudgetR66Test: full 256-block trail -> " + shape.count() + " nodes, "
                + shape.vertices() + " vertices");
        int last = shape.count() - 1;
        double tailX = unitX - PLUG_BACK, tailY = groundAt(unitX, unitZ) + PLUG_HEIGHT;
        check(near(shape, last, tailX, tailY, unitZ), "The cable ends at the plug's tail");
        double[] dir = direction();
        check(near(shape, last - 1, tailX + dir[0] * 2.2, tailY + dir[1] * 2.2, unitZ + dir[2] * 2.2),
                "and leaves it along the measured tangent for 2.2 blocks");
        check(near(shape, 0, .5, ROUGH.top(0, 0) + 1.15, .5), "It starts at the socket's outlet");
        for (int i = last - 6; i <= last - 2; i++)
            check(shape.x(i) <= unitX - PLUG_BACK - UmbilicalCableGeometryR66.RADIUS + 1e-9,
                    "Hanging node " + i + " stays behind the Unit's back, not through its legs: " + shape.x(i));
        int touch = last - UmbilicalCableGeometryR66.HANGING_NODES + 1;
        check(unitX - PLUG_BACK - shape.x(touch) > 10, "The cable touches down well behind the plug: " + (unitX - PLUG_BACK - shape.x(touch)));
        for (int i = 0; i < shape.count(); i++)
        {
            double top = ROUGH.top((int) Math.floor(shape.x(i)), (int) Math.floor(shape.z(i)));
            check(shape.y(i) >= top + .4 - 1e-9, "Node " + i + " lies on the ground, not in it: " + shape.y(i) + " over " + top);
            check(!Double.isNaN(shape.x(i) + shape.y(i) + shape.z(i)), "Node " + i + " is a number");
        }
        for (int i = 1; i < shape.count(); i++)
        {
            double d = Math.sqrt(sq(shape.x(i) - shape.x(i - 1), shape.y(i) - shape.y(i - 1), shape.z(i) - shape.z(i - 1)));
            check(d <= 16, "No segment longer than 16 blocks on a full trail: " + d + " at " + i);
        }

        // The same inputs, the same nodes: a second builder driven over the same ticks.
        var a = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0);
        var b = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0);
        for (int t = 0; t < 40; t++)
        {
            double walk = t * .8;
            unitShape(a, unitX + walk, unitZ, -1, 0).build(trail, ROUGH, 2000 + t, .25F);
            unitShape(b, unitX + walk, unitZ, -1, 0).build(trail, ROUGH, 2000 + t, .25F);
        }
        boolean same = a.count() == b.count();
        for (int i = 0; same && i < a.count(); i++) same = a.x(i) == b.x(i) && a.y(i) == b.y(i) && a.z(i) == b.z(i);
        check(same, "Two builders fed alike agree node for node");

        // Nothing allocated per build once warm.
        for (int t = 0; t < 3000; t++) unitShape(a, unitX + (t % 7) * .3, unitZ, -1, 0).build(trail, ROUGH, 3000 + t, (t % 4) * .25F);
        long before = allocated();
        for (int t = 0; t < 5000; t++) unitShape(a, unitX + (t % 7) * .3, unitZ, -1, 0).build(trail, ROUGH, 6000 + t, (t % 4) * .25F);
        long bytes = allocated() - before;
        check(bytes < 64 * 1024, "No allocation per build: " + bytes + " bytes over 5,000 builds");

        // The hanging chain settles with its pins still, above the ground, about its rest length.
        var still = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0);
        for (int t = 0; t < 200; t++) still.build(trail, ROUGH, 10_000 + t, 1);
        double[] before3 = {still.x(last - 4), still.y(last - 4), still.z(last - 4)};
        still.build(trail, ROUGH, 10_200, 1);
        check(Math.abs(still.x(last - 4) - before3[0]) + Math.abs(still.y(last - 4) - before3[1]) + Math.abs(still.z(last - 4) - before3[2]) < 1e-3,
                "At rest the hanging span stops moving");
        int touchdown = still.count() - UmbilicalCableGeometryR66.HANGING_NODES;
        double hung = 0;
        for (int i = touchdown + 1; i <= last - 1; i++)
            hung += Math.sqrt(sq(still.x(i) - still.x(i - 1), still.y(i) - still.y(i - 1), still.z(i) - still.z(i - 1)));
        double chord = Math.sqrt(sq(still.x(last - 1) - still.x(touchdown), still.y(last - 1) - still.y(touchdown), still.z(last - 1) - still.z(touchdown)));
        check(hung >= chord && hung <= chord * 1.2, "It hangs slack, about a tenth longer than the straight line: " + hung + " / " + chord);
        // A sudden step of the Unit: the free nodes swing after it instead of jumping with it.
        double middleBefore = still.x(last - 4);
        unitShape(still, unitX + 3, unitZ, -1, 0).build(trail, ROUGH, 10_201, 1);
        double middleShift = still.x(last - 4) - middleBefore;
        check(Math.abs(middleShift) < 1.5, "The hanging span lags a step at first: " + middleShift);
        for (int t = 2; t < 80; t++) unitShape(still, unitX + 3, unitZ, -1, 0).build(trail, ROUGH, 10_200 + t, 1);
        middleShift = still.x(last - 4) - middleBefore;
        check(Math.abs(middleShift - 3) < .5, "and has caught up four seconds later: " + middleShift);

        // Facing the socket: the cable runs round the Unit's feet, not through them.
        var home = new UmbilicalTrailR66();
        home.reset(.5, 64, .5);
        UmbilicalTrailR66.Ground flat = (gx, gz) -> 64;
        var facing = unitShape(new UmbilicalCableGeometryR66(), 30, 0, 1, 0, flat);
        facing.build(home, flat, 1, 1);
        int groundEnd = facing.count() - UmbilicalCableGeometryR66.HANGING_NODES;
        for (int i = 3; i < groundEnd; i++)
            check(!UmbilicalCableGeometryR66.segmentNearCircle(facing.x(i), facing.z(i), facing.x(i + 1), facing.z(i + 1), 30, 0, HALF_WIDTH),
                    "Ground segment " + i + " keeps clear of the feet");

        // A short cable still has every span, and an unknown ground (chunks not loaded) keeps the trail's height.
        var shortTrail = new UmbilicalTrailR66();
        shortTrail.reset(.5, 64, .5);
        var close = unitShape(new UmbilicalCableGeometryR66(), 3 + PLUG_BACK, .5, -1, 0, flat);
        close.build(shortTrail, flat, 1, 1);
        check(close.count() >= 10 && close.vertices() <= UmbilicalCableGeometryR66.VERTEX_BUDGET, "Three blocks of cable: " + close.count() + " nodes");
        UmbilicalTrailR66.Ground unknown = (gx, gz) -> Double.NaN;
        var blind = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0, unknown);
        blind.build(trail, unknown, 1, 1);
        boolean numbers = true;
        for (int i = 0; i < blind.count(); i++) numbers &= !Double.isNaN(blind.x(i) + blind.y(i) + blind.z(i));
        check(numbers, "Unknown ground leaves no NaN in the cable");

        // A body without the supplied plug mesh: a collar costs ground nodes, not budget.
        var collared = unitShape(new UmbilicalCableGeometryR66(), unitX, unitZ, -1, 0);
        collared.collar(true, tailX + 2, tailY, unitZ);
        collared.build(trail, ROUGH, 1, 1);
        check(collared.count() <= UmbilicalCableGeometryR66.LIVE_NODES && collared.vertices() <= UmbilicalCableGeometryR66.VERTEX_BUDGET,
                "With a collar: " + collared.count() + " nodes, " + collared.vertices() + " vertices");

        // Purged: the hanging span falls flat behind the Unit within a second; the ground span stays put.
        var purged = new UmbilicalCableGeometryR66();
        purged.copyFrom(still);
        double groundNodeY = purged.y(10);
        purged.kill(Double.NaN, 0, 0, ROUGH);
        check(purged.cutNode() < 0 && purged.gap < 0, "A purge opens no gap");
        purged.fall(UmbilicalCableGeometryR66.FALL_TICKS / 2F);
        check(purged.y(purged.count() - 1) > ROUGH.top((int) Math.floor(purged.x(purged.count() - 1)), (int) Math.floor(purged.z(purged.count() - 1))) + 1,
                "Half way through the fall the plug end is still in the air");
        purged.fall(UmbilicalCableGeometryR66.FALL_TICKS);
        for (int i = 0; i < purged.count(); i++)
        {
            double top = ROUGH.top((int) Math.floor(purged.x(i)), (int) Math.floor(purged.z(i)));
            check(purged.y(i) >= top + .4 - 1e-9 && (i < purged.count() - UmbilicalCableGeometryR66.HANGING_NODES || purged.y(i) <= top + 1),
                    "After a second node " + i + " lies on the ground: " + purged.y(i) + " over " + top);
        }
        check(purged.y(10) == groundNodeY, "The ground span does not move");
        check(purged.vertices() <= UmbilicalCableGeometryR66.VERTEX_BUDGET, "A dead cable keeps the budget");

        // Cut across the street: a gap where it parted, two more caps, still within budget.
        var cut = new UmbilicalCableGeometryR66();
        cut.copyFrom(still);
        double cx = cut.x(20), cy = cut.y(20), cz = cut.z(20);
        cut.kill(cx, cy, cz, ROUGH);
        check(cut.gap >= 0 && cut.cutNode() == cut.gap, "A cut opens a gap");
        double gapLength = Math.sqrt(sq(cut.x(cut.gap + 1) - cut.x(cut.gap), cut.y(cut.gap + 1) - cut.y(cut.gap), cut.z(cut.gap + 1) - cut.z(cut.gap)));
        check(gapLength > 1 && gapLength < 2, "The gap is about 1.6 blocks: " + gapLength);
        check(Math.sqrt(sq((cut.x(cut.gap) + cut.x(cut.gap + 1)) / 2 - cx, (cut.y(cut.gap) + cut.y(cut.gap + 1)) / 2 - cy,
                (cut.z(cut.gap) + cut.z(cut.gap + 1)) / 2 - cz)) < 1, "where the cut was");
        check(cut.count() <= UmbilicalCableGeometryR66.MAX_NODES && cut.vertices() <= UmbilicalCableGeometryR66.VERTEX_BUDGET,
                "A cut cable keeps the budget: " + cut.count() + " nodes, " + cut.vertices() + " vertices");
        // Cut at the plug by a heavy hit: the cable just ends short of it.
        var atPlug = new UmbilicalCableGeometryR66();
        atPlug.copyFrom(still);
        int before4 = atPlug.count();
        atPlug.kill(atPlug.x(before4 - 1), atPlug.y(before4 - 1), atPlug.z(before4 - 1), ROUGH);
        check(atPlug.gap < 0 && atPlug.cutNode() == atPlug.count() - 1 && atPlug.count() <= before4, "Parted at the plug, no gap");

        // The carrier rack's lead: two spans, its sag never below the lower end by more than .55.
        var rack = unitShape(new UmbilicalCableGeometryR66(), 0, 0, -1, 0, flat);
        rack.buildRack(-30, 90, 0);
        double floor = Math.min(90, 64 + PLUG_HEIGHT - 2.2 * .8) - .55;
        boolean above = true;
        for (int i = 0; i < rack.count(); i++) above &= rack.y(i) >= floor - 1e-9;
        check(rack.count() == 12 && above && rack.vertices() <= 400, "The rack lead: " + rack.count() + " nodes, " + rack.vertices() + " vertices");
        System.out.println("CableGeometryBudgetR66Test: " + checks + " checks passed.");
    }

    private static UmbilicalCableGeometryR66 unitShape(UmbilicalCableGeometryR66 shape, double unitX, double unitZ, double rearX, double rearZ)
    {
        return unitShape(shape, unitX, unitZ, rearX, rearZ, ROUGH);
    }

    /** The Unit at (unitX, ground, unitZ), its back towards (rearX, rearZ): the plug behind and high, pointing back and down. */
    private static UmbilicalCableGeometryR66 unitShape(UmbilicalCableGeometryR66 shape, double unitX, double unitZ, double rearX, double rearZ,
            UmbilicalTrailR66.Ground ground)
    {
        double feet = top(ground, unitX, unitZ, 64);
        double gx = unitX + rearX * PLUG_BACK, gz = unitZ + rearZ * PLUG_BACK;
        double plugGround = Math.min(feet, top(ground, gx, gz, feet));
        return shape.plug(gx, feet + PLUG_HEIGHT, gz, rearX * .6, -.8, rearZ * .6)
                .body(gx, plugGround, gz, rearX, rearZ, unitX, unitZ, HALF_WIDTH)
                .outlet(.5, top(ground, .5, .5, 64) + 1.15, .5);
    }

    private static double top(UmbilicalTrailR66.Ground ground, double x, double z, double fallback)
    {
        double top = ground.top((int) Math.floor(x), (int) Math.floor(z));
        return Double.isNaN(top) ? fallback : top;
    }

    private static double groundAt(double x, double z) { return top(ROUGH, x, z, 64); }

    private static double[] direction()
    {
        double l = Math.sqrt(.6 * .6 + .8 * .8);
        return new double[] {-.6 / l, -.8 / l, 0};
    }

    private static boolean near(UmbilicalCableGeometryR66 shape, int i, double x, double y, double z)
    {
        return Math.abs(shape.x(i) - x) < 1e-6 && Math.abs(shape.y(i) - y) < 1e-6 && Math.abs(shape.z(i) - z) < 1e-6;
    }

    private static double sq(double x, double y, double z) { return x * x + y * y + z * z; }

    private static long allocated()
    {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        return bean.getThreadAllocatedBytes(Thread.currentThread().getId());
    }
}
