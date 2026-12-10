package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * Run with AllChecks (R66): the plug display's cage and its consoles' casings. The cage is the same left and right
 * (every corner and every beam has its mirror); its panes tile the tube (every beam between two panes but the rear
 * ring's); the first pane is the forward one and every other a hexagon; three beams meet at every corner ahead of
 * the rear ring but the far ring's forward ones; no beam ahead of the second ring lies on the middle line; the beams
 * are slighter far ahead than near the pilot. At a level look nothing that is built (beams, plates, casings, arms)
 * comes into the crosshair's zone, nor into the half of it about the crosshair with the plug turned to its limit. It is a few thousand vertices built once. The boot's hook is
 * booted unless it is driven, and goes back by itself when it is no longer driven.
 */
public final class PlugFrameMeshR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        PlugFrameMeshR66 frame = new PlugFrameMeshR66();
        frame.build();
        check(frame.solidCount > 0 && frame.clearCount > 0 && frame.bandCount > 0, "the cage, the forward pane's light and the rim's band are built");
        int vertices = (frame.solidCount + frame.clearCount + frame.bandCount) / 7;
        check(vertices < 20000, "the cage is a few thousand vertices, built once: " + vertices);
        for (int at = 0; at < frame.solidCount; at++) check(Float.isFinite(frame.solid[at]), "every number of the cage is a number");

        // The same left and right.
        Vector3f[] nodes = PlugFrameMeshR66.NODES;
        int[] mirror = new int[nodes.length];
        for (int i = 0; i < nodes.length; i++)
        {
            mirror[i] = -1;
            for (int k = 0; k < nodes.length; k++)
                if (Math.abs(nodes[i].x + nodes[k].x) < 1e-4F && Math.abs(nodes[i].y - nodes[k].y) < 1e-4F && Math.abs(nodes[i].z - nodes[k].z) < 1e-4F) mirror[i] = k;
            check(mirror[i] >= 0, "corner " + i + " has its mirror");
        }
        List<int[]> edges = PlugFrameMeshR66.edges();
        Map<Long, Integer> uses = new HashMap<>();
        for (int[] pane : PlugFrameMeshR66.PANES)
            for (int i = 0; i < pane.length; i++)
                uses.merge(key(pane[i], pane[(i + 1) % pane.length]), 1, Integer::sum);
        int[] joined = new int[nodes.length];
        int rear = 0;
        for (int[] edge : edges)
        {
            check(uses.containsKey(key(mirror[edge[0]], mirror[edge[1]])), "beam " + edge[0] + "-" + edge[1] + " has its mirror");
            int panes = uses.get(key(edge[0], edge[1]));
            boolean rim = edge[0] >= 2 * PlugFrameMeshR66.ROUND && edge[1] >= 2 * PlugFrameMeshR66.ROUND;
            check(panes == (rim ? 1 : 2), "beam " + edge[0] + "-" + edge[1] + " is between " + (rim ? "one pane and the tube's end" : "two panes") + ": " + panes);
            if (rim) rear++;
            joined[edge[0]]++;
            joined[edge[1]]++;
            // No beam ahead of the second ring on the middle line: looking down, the aim crosses the far ring and no more.
            if (edge[0] < 2 * PlugFrameMeshR66.ROUND && edge[1] < 2 * PlugFrameMeshR66.ROUND)
                check(Math.abs(nodes[edge[0]].x) > 1e-3F || Math.abs(nodes[edge[1]].x) > 1e-3F, "beam " + edge[0] + "-" + edge[1] + " is off the middle line");
        }
        check(rear == PlugFrameMeshR66.ROUND, "the rear ring closes the tube: " + rear);
        // Three beams meet at a corner; the far ring's forward corners, which nothing goes on from, have its two.
        for (int i = 0; i < 2 * PlugFrameMeshR66.ROUND; i++)
        {
            boolean forward = i < PlugFrameMeshR66.ROUND && !PlugFrameMeshR66.near(0, i);
            check(joined[i] == (forward ? 2 : 3), (forward ? "two" : "three") + " beams meet at corner " + i + ": " + joined[i]);
        }

        // The first pane is the forward one, the others hexagons; the beams are slighter far ahead.
        check(PlugFrameMeshR66.PANES.length == 9 && PlugDisplayBootR66.panes() == 9, "nine panes");
        Vector3f ahead = PlugFrameMeshR66.paneMiddle(0);
        check(ahead.z < -.99F && Math.abs(ahead.x) < 1e-4F, "the first pane is the forward one: " + ahead);
        check(PlugFrameMeshR66.PANES[0].length == PlugFrameMeshR66.ROUND, "the forward pane has the far ring for its edge");
        for (int pane = 1; pane < PlugFrameMeshR66.PANES.length; pane++) check(PlugFrameMeshR66.PANES[pane].length == 6, "pane " + pane + " is a hexagon");
        check(PlugFrameMeshR66.halfWidth(nodes[0]) < PlugFrameMeshR66.halfWidth(nodes[2 * PlugFrameMeshR66.ROUND]) * .7F, "the beams are slighter far ahead");
        for (int pane = 0; pane < PlugFrameMeshR66.PANES.length; pane++)
        {
            float[] fill = PlugFrameMeshR66.paneFill(pane, .05F);
            check(fill.length == PlugFrameMeshR66.PANES[pane].length * 9, "a pane's cover is a triangle to each of its edges");
            check(Math.abs(PlugDisplayBootR66.paneMiddle(pane).length() - 1) < 1e-4F, "a pane's middle is a direction");
            check(PlugFrameMeshR66.panePoints(pane).length == PlugDisplayBootR66.paneCorners(pane).length, "a pane's corners, as places and as directions");
        }

        // A level look: nothing built comes into the crosshair's zone with the plug straight, nor into the half of it
        // about the crosshair with the plug turned either way to its limit (edge midpoints too).
        float[] solid = frame.solid;
        float pitch = framePitch(0);
        for (float yaw : new float[]{-YAW_MOST, -YAW_MOST / 2, 0, YAW_MOST / 2, YAW_MOST})
        {
            float turn = (float) Math.toRadians(yaw), zone = yaw == 0 ? 1 : .5F;
            float aimU = (float) Math.tan(Math.toRadians(AIM_HALF_WIDE * zone)), aimV = (float) Math.tan(Math.toRadians(AIM_HALF_HIGH * zone));
            for (int q = 0; q + 28 <= frame.solidCount; q += 28)
                for (int i = 0; i < 4; i++)
                {
                    int a = q + i * 7, b = q + (i + 1) % 4 * 7;
                    for (float share : new float[]{0, .5F})
                    {
                        float x = solid[a] + (solid[b] - solid[a]) * share, y = solid[a + 1] + (solid[b + 1] - solid[a + 1]) * share,
                                z = solid[a + 2] + (solid[b + 2] - solid[a + 2]) * share;
                        float[] at = seen((float) Math.toDegrees(Math.atan2(x, -z)), (float) Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z))), pitch, turn);
                        if (at == null) continue;
                        check(Math.abs(at[0]) > aimU || Math.abs(at[1]) > aimV,
                                "something of the cage comes over the aim at a level look, yaw " + yaw + ": " + x + " " + y + " " + z);
                    }
                }
        }

        boot();
        System.out.println("PlugFrameMeshR66Test: " + checks + " checks passed.");
    }

    private static long key(int from, int to)
    {
        return (long) Math.min(from, to) << 32 | Math.max(from, to);
    }

    private static void boot()
    {
        PlugDisplayBootR66.release();
        check(PlugDisplayBootR66.booted(0), "nobody driving: booted");
        PlugDisplayBootR66.revealAll(0);
        PlugDisplayBootR66.reveal(3, 2);
        check(PlugDisplayBootR66.revealSet(3) == 1 && PlugDisplayBootR66.revealSet(0) == 0, "a pane's reveal is held to 0..1");
        PlugDisplayBootR66.drive(.4F, 1000);
        check(!PlugDisplayBootR66.booted(1000 + PlugDisplayBootR66.HOLD_MILLIS - 1), "driven: not booted");
        check(PlugDisplayBootR66.booted(1000 + PlugDisplayBootR66.HOLD_MILLIS + 1), "a driver that stops calling lets go by itself");
        check(PlugDisplayBootR66.revealSet(0) == 1, "let go, every pane shows the outside again");
        PlugDisplayBootR66.drive(1, 5000);
        check(PlugDisplayBootR66.booted(5001), "progress 1 is booted");
        PlugDisplayBootR66.release();
    }
}
