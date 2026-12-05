package com.projectseele.client.map;

/** Run with AllChecks: the broadcast cost windows the review rig reads (R66). */
public final class BroadcastCostR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        BroadcastCostR66 cost = new BroadcastCostR66();
        check(cost.switches("a") == null, "No line for a window that drew nothing");
        long now = 1_000L;
        String line = null;
        for (int pass = 0; pass < BroadcastCostR66.WINDOW_PASSES; pass++)
        {
            // Each pass frame takes 40 ms, the next 20 ms, then two frames of 10 ms.
            cost.frameStart(now);
            cost.pass(30_000_000L, 25_000_000L, 5_000_000L);
            check(line == null, "No line before the window is full");
            line = cost.afterPass();
            now += 40_000_000L;
            cost.frameStart(now);
            cost.collect(1_000_000L);
            now += 20_000_000L;
            cost.frameStart(now);
            now += 10_000_000L;
            cost.frameStart(now);
            now += 10_000_000L;
        }
        check(line != null && line.contains("[a]: 40 passes, pass 30.0 ms (world 25.0, readback 5.0)"),
                "A full window gives the passes' means: " + line);
        check(line.contains("collected 39 at 1.0 ms") && line.contains("frames with a pass 40.0 ms")
                        && line.contains("next 20.0 ms") && line.contains("others 10.0 ms (max 10.0) over 78 frames"),
                "Frames are split into the pass frame, the next and the others: " + line);

        cost.frameStart(now);
        cost.pass(10_000_000L, 8_000_000L, 2_000_000L);
        String closed = cost.switches("b");
        check(closed != null && closed.startsWith("NERV broadcast cost [a]: 1 passes"),
                "Changing the switches closes the window under the old ones: " + closed);
        check(cost.switches("b") == null, "The same switches change nothing");
        now += 5_000_000_000L;
        cost.frameStart(now);
        cost.frameStart(now + 16_000_000L);
        cost.pass(1, 1, 0);
        check(cost.switches("c").contains("next 16.0 ms (max 16.0), others 0.0 ms"),
                "A pause is not counted as a frame");
        System.out.println("BroadcastCostR66Test: " + checks + " checks passed.");
    }
}
