package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import org.joml.Vector3f;

/**
 * R66: the plug's consoles: where each readout of the display is, as a thing in the cabin.
 * <p>
 * A readout is a screen in a casing, an arm's length from the pilot, held on the cage by its own arm
 * (PlugFrameMeshR66 builds the casings and the arms): the Unit's state at the lower left, over the left yoke; what
 * is said at the upper right; the map at the upper left (PlugMapR66); the power overhead, hung from the cage's top; the warnings low between the knees (low
 * enough that the cabin, turned up against a look straight down, does not bring them onto the aim). Each
 * is a flat rectangle in the plug's space (the eye at the origin, -Z ahead, +Y up), turned to the pilot and leant a
 * little the way a console is: the lower ones face up, the upper ones down. They are part of the cabin: they turn
 * with it against the view exactly as the cage does, and stand nearer the eye than the cage, so that the two move
 * against each other as the seat sways.
 * <p>
 * The eject question and the cabin sequence's line are not consoles: they stand in the air ahead of the pilot.
 * Pure numbers: PlugDisplayLayoutR66Test holds them on the picture and off the aim.
 */
public final class PlugConsolesR66
{
    /** A console: its screen's middle, its right, up and facing (unit), its width and height (blocks), whether it has a casing. */
    public static final class Console
    {
        public final int id;
        public final Vector3f centre, right, up, normal;
        public final float wide, high;
        public final boolean cased;

        Console(int id, float yaw, float elevation, float distance, float wide, float leanX, float leanY, boolean cased)
        {
            this.id = id;
            this.centre = PlugFrameMeshR66.direction(yaw, elevation, new Vector3f()).mul(distance);
            // Turned to the eye, then leant.
            this.normal = new Vector3f(centre).normalize().negate().add(leanX, leanY, 0).normalize();
            this.right = new Vector3f(0, 1, 0).cross(normal).normalize();
            this.up = new Vector3f(normal).cross(right).normalize();
            this.wide = wide;
            this.high = wide * HIGH[id] / WIDE[id];
            this.cased = cased;
        }

        /** A point of the screen: s across (0 its left), t down (0 its top), so far towards the pilot. */
        public Vector3f point(float s, float t, float nearer, Vector3f out)
        {
            return out.set(centre).fma((s - .5F) * wide, right).fma((.5F - t) * high, up).fma(nearer, normal);
        }
    }

    private static final Console[] ALL = new Console[COUNT];

    static
    {
        // (yaw to the right and elevation, degrees in the plug; distance from the eye and width, blocks; the lean)
        ALL[POWER] = new Console(POWER, 0, 20, .85F, .34F, 0, -.32F, true);
        // The Unit's console smaller (owner 2026-11-30: "这个再小一点"), its outer corner about where it was.
        ALL[UNIT] = new Console(UNIT, -35.5F, -19.5F, .80F, .28F, .08F, .30F, true);
        ALL[COMMS] = new Console(COMMS, 32, 15, .85F, .38F, -.08F, -.28F, true);
        ALL[ALERTS] = new Console(ALERTS, 0, -37, .80F, .34F, 0, .36F, true);
        ALL[EJECT] = new Console(EJECT, 0, -4, .78F, .44F, 0, 0, false);
        ALL[SEQUENCE] = new Console(SEQUENCE, 0, 6, .88F, .42F, 0, 0, false);
        // The map: the comms console's fellow at the upper left, its top edge level with that one's.
        ALL[MAP] = new Console(MAP, -38, 12, .85F, .20F, .08F, -.28F, true);
    }

    private PlugConsolesR66() {}

    public static Console console(int id)
    {
        return ALL[id];
    }

    /** A point of a readout's screen, in the plug's space. */
    public static Vector3f point(int id, float s, float t, float nearer, Vector3f out)
    {
        return ALL[id].point(s, t, nearer, out);
    }

    /**
     * Each readout's place as the layout's rules take it: the plug's degrees its screen lies within (left, lower,
     * right, upper), for keeping it whole off the aim and for fading it where it comes over the aim.
     */
    public static Place[] places()
    {
        Place[] places = new Place[COUNT];
        Vector3f p = new Vector3f();
        for (int id = 0; id < COUNT; id++)
        {
            float left = 999, right = -999, low = 999, high = -999;
            for (int corner = 0; corner < 4; corner++)
            {
                ALL[id].point(corner == 0 || corner == 3 ? 0 : 1, corner < 2 ? 0 : 1, 0, p);
                float yaw = (float) Math.toDegrees(Math.atan2(p.x, -p.z));
                float elevation = (float) Math.toDegrees(Math.atan2(p.y, Math.sqrt(p.x * p.x + p.z * p.z)));
                left = Math.min(left, yaw);
                right = Math.max(right, yaw);
                low = Math.min(low, elevation);
                high = Math.max(high, elevation);
            }
            places[id] = new Place(id, left, low, right, high, false);
        }
        return places;
    }
}
