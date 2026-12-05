package com.projectseele.client.cockpit;

import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Place;
import org.joml.Vector3f;

/**
 * R66: where the launch board (PlugLaunchBoardR66) stands in the cabin, and where things are on its screen.
 * <p>
 * The board is an upright console on the right, under the comms console and over the right yoke, turned to the
 * pilot like the others (PlugConsolesR66), in the plug's space (the eye at the origin, -Z ahead, +Y up). Its screen
 * is so many interface units wide and high (a row of text is ten): the title at the top; the surface's ground line;
 * the three Units' lines side by side, each from the cage at its foot up through the transfer and the launch bank
 * to the outlet, the stretches named at the right; the three Units' states in rows at the bottom.
 * <p>
 * Pure numbers: PlugLaunchBoardLayoutR66Test holds the console on the picture, off the aim and clear of the comms
 * console, and the lines' places in order.
 */
public final class PlugLaunchBoardLayoutR66
{
    public static final int WIDE = 84, HIGH = 126;
    /** Each Unit's line, EVA-00 first, and the stretches' names to their right. */
    public static final int[] LINE_X = {13, 27, 41};
    public static final int LABEL_X = 56;
    public static final int TITLE_Y = 3, TITLE_RULE_Y = 13;
    /** The surface's ground line, and where a Unit out on the surface stands over it. */
    public static final int GROUND_Y = 25, SURFACE_DOT_Y = 19;
    /** The line's nodes: the outlet, the launch bank, where the transfer leaves the cage, the cage. */
    public static final int OUTLET_Y = 29, BANK_Y = 50, TRANSFER_Y = 70, CAGE_Y = 88;
    public static final int ROWS_RULE_Y = 92, ROW_Y = 95, ROW_HIGH = 10;
    /** A Unit out on the surface, in the line's numbers (LaunchBoardR66: 0 the cage .. 3 the outlet). */
    public static final float SURFACE = 3.5F;

    /** The console: yaw to the right and elevation (degrees in the plug), distance and width (blocks), its lean. */
    public static final float YAW = 38, ELEVATION = -4.5F, DISTANCE = .80F, WIDTH = .21F, LEAN_X = -.08F, LEAN_Y = .05F;
    public static final Vector3f CENTRE, RIGHT, UP, NORMAL;
    public static final float HEIGHT = WIDTH * HIGH / WIDE;

    static
    {
        CENTRE = PlugFrameMeshR66.direction(YAW, ELEVATION, new Vector3f()).mul(DISTANCE);
        NORMAL = new Vector3f(CENTRE).normalize().negate().add(LEAN_X, LEAN_Y, 0).normalize();
        RIGHT = new Vector3f(0, 1, 0).cross(NORMAL).normalize();
        UP = new Vector3f(NORMAL).cross(RIGHT).normalize();
    }

    private PlugLaunchBoardLayoutR66() {}

    /** The height on the screen of a place on a line (0 the cage .. 3 the outlet, SURFACE over the ground line). */
    public static float lineY(float position)
    {
        float p = Math.max(0, Math.min(SURFACE, position));
        if (p <= 1) return CAGE_Y + (TRANSFER_Y - CAGE_Y) * p;
        if (p <= 2) return TRANSFER_Y + (BANK_Y - TRANSFER_Y) * (p - 1);
        if (p <= 3) return BANK_Y + (OUTLET_Y - BANK_Y) * (p - 2);
        return OUTLET_Y + (SURFACE_DOT_Y - OUTLET_Y) * (p - 3) / (SURFACE - 3);
    }

    /** A point of the screen: s across (0 its left), t down (0 its top), so far towards the pilot. */
    public static Vector3f point(float s, float t, float nearer, Vector3f out)
    {
        return out.set(CENTRE).fma((s - .5F) * WIDTH, RIGHT).fma((.5F - t) * HEIGHT, UP).fma(nearer, NORMAL);
    }

    /** A point of the casing: so far right and up of the screen's middle (blocks), so far out towards the pilot. */
    public static Vector3f casingPoint(float x, float y, float towards, Vector3f out)
    {
        return out.set(CENTRE).fma(x, RIGHT).fma(y, UP).fma(towards, NORMAL);
    }

    /** The plug's degrees the screen lies within, as the layout's rules take a console (PlugConsolesR66.places). */
    public static Place place()
    {
        float left = 999, right = -999, low = 999, high = -999;
        Vector3f p = new Vector3f();
        for (int corner = 0; corner < 4; corner++)
        {
            point(corner == 0 || corner == 3 ? 0 : 1, corner < 2 ? 0 : 1, 0, p);
            float yaw = (float) Math.toDegrees(Math.atan2(p.x, -p.z));
            float elevation = (float) Math.toDegrees(Math.atan2(p.y, Math.sqrt(p.x * p.x + p.z * p.z)));
            left = Math.min(left, yaw);
            right = Math.max(right, yaw);
            low = Math.min(low, elevation);
            high = Math.max(high, elevation);
        }
        return new Place(-1, left, low, right, high, false);
    }
}
