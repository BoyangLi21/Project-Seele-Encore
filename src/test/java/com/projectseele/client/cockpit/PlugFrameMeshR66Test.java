package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * Run with AllChecks (R66): the plug display's frame and panes. No vertex of the frame (beams, plates, struts) ever
 * comes over the crosshair's zone, however the plug turns against the view within its limits; the panes tile the
 * wall (every beam between two panes but the outer rim's, which no picture up to 21:9 ever reaches); the forward
 * pane is the one ahead; the beams are thin near the middle and heavier towards the edges; the frame is a few
 * thousand vertices built once. The aim drawn on the forward pane stays inside the crosshair's zone; the boot's hook
 * is booted unless it is driven, and goes back by itself when it is no longer driven.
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
        check(frame.solidCount > 0 && frame.clearCount > 0 && frame.bandCount > 0, "the frame, the panes' light and the rim's band are built");
        int vertices = (frame.solidCount + frame.clearCount + frame.bandCount) / 7;
        check(vertices < 20000, "the frame is a few thousand vertices, built once: " + vertices);

        // No vertex of the frame over the aim, at any pitch and yaw the plug can take; the quads' edge midpoints too.
        float aimU = (float) Math.tan(Math.toRadians(AIM_HALF_WIDE)), aimV = (float) Math.tan(Math.toRadians(AIM_HALF_HIGH));
        float[] solid = frame.solid;
        for (float pitch = PITCH_LOW; pitch <= PITCH_HIGH + 1e-4F; pitch += .04F)
            for (float yaw = -YAW_MOST; yaw <= YAW_MOST + 1e-3F; yaw += 5F)
            {
                float turn = (float) Math.toRadians(yaw);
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
                                    "a frame vertex comes over the aim at pitch " + pitch + ", yaw " + yaw + ": " + x + " " + y + " " + z);
                        }
                    }
            }

        // The panes tile the wall: every beam is between two panes, but the outer rim's.
        Map<Long, Integer> uses = new HashMap<>();
        for (int[] pane : PlugFrameMeshR66.PANES)
        {
            check(pane.length >= 4 && pane.length <= 8, "a pane has four to eight sides: " + pane.length);
            for (int i = 0; i < pane.length; i++)
            {
                int from = pane[i], to = pane[(i + 1) % pane.length];
                check(from != to, "a pane's corners are distinct");
                uses.merge((long) Math.min(from, to) << 32 | Math.max(from, to), 1, Integer::sum);
            }
        }
        List<int[]> edges = PlugFrameMeshR66.edges();
        check(edges.size() == uses.size(), "every beam is built once");
        int rim = 0;
        for (int[] edge : edges)
        {
            int count = uses.get((long) Math.min(edge[0], edge[1]) << 32 | Math.max(edge[0], edge[1]));
            check(count == 1 || count == 2, "a beam is between one or two panes");
            if (count == 2) continue;
            rim++;
            // The outer rim is never on a picture up to 21:9, however the plug turns.
            Vector3f p0 = PlugFrameMeshR66.direction(PlugFrameMeshR66.NODES[edge[0]][0], PlugFrameMeshR66.NODES[edge[0]][1], new Vector3f());
            Vector3f p1 = PlugFrameMeshR66.direction(PlugFrameMeshR66.NODES[edge[1]][0], PlugFrameMeshR66.NODES[edge[1]][1], new Vector3f());
            for (float t = 0; t <= 1.001F; t += .05F)
            {
                Vector3f p = new Vector3f(p0).lerp(p1, t).normalize();
                float yawOf = (float) Math.toDegrees(Math.atan2(p.x, -p.z)), elevation = (float) Math.toDegrees(Math.asin(p.y));
                for (float pitch = PITCH_LOW; pitch <= PITCH_HIGH + 1e-4F; pitch += .04F)
                    for (float yaw : new float[]{-YAW_MOST, 0, YAW_MOST})
                    {
                        float[] at = seen(yawOf, elevation, pitch, (float) Math.toRadians(yaw));
                        float tanHigh = (float) Math.tan(Math.toRadians(35)), tanWide = tanHigh * 21 / 9F;
                        check(at == null || Math.abs(at[0]) > tanWide || Math.abs(at[1]) > tanHigh, "the outer rim is out of the picture: " + yawOf + ", " + elevation);
                    }
            }
        }
        check(rim >= 6, "the panes have an outer rim: " + rim);

        // The forward pane is the one ahead; the beams are thin there and heavy at the edges.
        Vector3f ahead = PlugFrameMeshR66.paneMiddle(0);
        check(ahead.z < -.9F, "the first pane is the forward one: " + ahead);
        float near = PlugFrameMeshR66.halfWidth(PlugFrameMeshR66.direction(0, 0, new Vector3f()));
        float far = PlugFrameMeshR66.halfWidth(PlugFrameMeshR66.direction(85, 10, new Vector3f()));
        check(far > near * 2.5F, "the beams are heavier towards the edges: " + near + " / " + far);
        for (int pane = 0; pane < PlugFrameMeshR66.PANES.length; pane++)
        {
            float[] fill = PlugFrameMeshR66.paneFill(pane, PlugFrameMeshR66.RADIUS);
            check(fill.length > 0 && fill.length % 9 == 0, "a pane's cover is whole triangles");
            check(Math.abs(PlugDisplayBootR66.paneMiddle(pane).length() - 1) < 1e-4F, "a pane's middle is a direction");
        }
        // The rim's band runs under the seat and to its right, below the aim's reach.
        check(PlugFrameMeshR66.rimElevation(43, 12, 74) < -30 && PlugFrameMeshR66.rimElevation(12, 12, 74) < PlugFrameMeshR66.rimElevation(43, 12, 74), "the band falls away from its middle");

        aim();
        boot();
        System.out.println("PlugFrameMeshR66Test: " + checks + " checks passed.");
    }

    /** The aim stays inside the crosshair's zone at every picture height, and its strokes are at least a pixel wide. */
    private static void aim()
    {
        PlugAimScaleR66 aim = new PlugAimScaleR66();
        float aimU = (float) Math.tan(Math.toRadians(AIM_HALF_WIDE)), aimV = (float) Math.tan(Math.toRadians(AIM_HALF_HIGH));
        for (int high : new int[]{720, 1080, 1440, 2160})
        {
            float pixel = PlugAimScaleR66.DISTANCE * 2 * (float) Math.tan(Math.toRadians(35)) / high;
            aim.build(pixel, Math.max(.7F, Math.min(2.5F, high / 1080F)), 1);
            check(aim.count > 0, "the aim is drawn at " + high);
            for (int at = 0; at < aim.count; at += 7)
            {
                float u = aim.quads[at] / PlugAimScaleR66.DISTANCE, v = aim.quads[at + 1] / PlugAimScaleR66.DISTANCE;
                check(Math.abs(u) < aimU && Math.abs(v) < aimV, "the aim stays in the crosshair's zone at " + high + ": " + u + ", " + v);
            }
        }
        aim.build(.001F, 1, 0);
        check(aim.count == 0, "an aim that does not show draws nothing");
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
