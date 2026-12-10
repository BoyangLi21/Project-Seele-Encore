package com.projectseele.client.map;

/**
 * The S20 command room under an Angel alert (R66, owner 2026-12-05): two large alert panels on the main screen's
 * slope either side of the screen, the light bands along both hall walls going red and flashing, and four rotating
 * beacons on the walls above them. Where they stand and how they move; {@code CommandAlarmClientR66} draws them.
 *
 * <p>Positions are in the S20 frame before the headquarters offset (this save adds (0,-93,0)), measured in the
 * reference save: the hall is open from x 7 to 50 (wall faces) and z 268 to 362 above the side galleries; the light
 * bands are light grey glass in front of pearlescent froglight, block rows y -410 to -406 in the x 6 and x 50 walls,
 * z 265 to 356.</p>
 */
public final class CommandAlarmR66
{
    public static final double HALL_WEST = 7.0D, HALL_EAST = 50.0D, HALL_NORTH = 268.0D, HALL_SOUTH = 362.0D;

    /*
     * The panels lie on the main screen's slope, as tall as a 30-wide 16:9 screen whose lower edge stays on the
     * broadcast's: centre x 10 and 46 leave 0.75 to the west wall and 1.75 to the east one (the screens are centred
     * on x 28, the hall on 28.5), and 0.75 to such a screen.
     */
    public static final double[] PANEL_X = {10.0D, 46.0D};
    public static final double PANEL_Y = CommandScreensR66.BROADCAST_Y, PANEL_Z = CommandScreensR66.BROADCAST_Z;
    public static final float PANEL_WIDTH = 4.5F, PANEL_HEIGHT = 16.875F;

    public static final int BAND_WEST_WALL = 6, BAND_EAST_WALL = 50, BAND_BOTTOM = -410, BAND_TOP = -406;
    /** Rows probed for the band glass, and the hall's z range a run may cover (the glass reaches into the north wall). */
    public static final int BAND_PROBE_Y = -408, BAND_Z0 = 268, BAND_Z1 = 361;

    /** Beacons: on each side wall at these z, the bracket's top this high, the dome's axis this far out from the wall. */
    public static final double[] BEACON_Z = {312.0D, 350.0D};
    public static final double BEACON_BASE_Y = -401.0D, BEACON_REACH = 1.1D;
    public static final float DOME_RADIUS = 0.42F, DOME_HEIGHT = 0.7F, BEAM_LENGTH = 9.0F, BEAM_START = 0.25F,
            BEAM_END = 1.9F;

    /** One flash of the panels and bands, and its lit share; one beacon turn. */
    public static final long BLINK_MS = 1000L, BEACON_TURN_MS = 860L;
    public static final float BLINK_LIT = 0.55F;
    /** Panel and band glow while the flash is down, as a share of full. */
    public static final float PANEL_LOW = 0.22F, BAND_LOW = 0.08F;
    /** The band's red filter flashes too: its shade while the flash is down (the rig saw a steady filter as no flash). */
    public static final float BAND_COVER_LOW = 0.3F;
    /** Seconds the whole alert takes to come up and to go out. */
    public static final float RISE_SECONDS = 0.35F, FALL_SECONDS = 1.2F;

    private CommandAlarmR66() {}

    /** Alert level eased one frame toward on or off. */
    public static float ease(float level, boolean on, float seconds)
    {
        float step = Math.max(0.0F, seconds) / (on ? RISE_SECONDS : FALL_SECONDS);
        return on ? Math.min(1.0F, level + step) : Math.max(0.0F, level - step);
    }

    /** Flash brightness 0..1 at a moment: a quick rise, lit for {@link #BLINK_LIT} of the cycle, a slightly slower fall. */
    public static float blink(long millis)
    {
        float c = Math.floorMod(millis, BLINK_MS) / (float) BLINK_MS;
        return smooth(c / 0.05F) * (1.0F - smooth((c - BLINK_LIT) / 0.08F));
    }

    /** Shade of a flashing layer at a flash brightness: {@code low} while the flash is down, full while it is up. */
    public static float shade(float low, float blink)
    {
        return low + (1.0F - low) * blink;
    }

    /** Beacon {@code index}'s reflector heading in radians at a moment; the four start a quarter turn apart. */
    public static double beaconAngle(long millis, int index)
    {
        double turn = Math.floorMod(millis, BEACON_TURN_MS) / (double) BEACON_TURN_MS;
        return 2.0D * Math.PI * (turn + index * 0.25D);
    }

    /** Beacon {@code index} (0..3): west wall then east, north then south. Returns {x of the dome axis, z, wall normal x}. */
    public static double[] beacon(int index)
    {
        boolean east = index >= BEACON_Z.length;
        double normal = east ? -1.0D : 1.0D;
        double wall = east ? HALL_EAST : HALL_WEST;
        return new double[] {wall + normal * BEACON_REACH, BEACON_Z[index % BEACON_Z.length], normal};
    }

    public static int beacons()
    {
        return 2 * BEACON_Z.length;
    }

    /**
     * How much of a beam pointing along (dx, dz) is shown from a beacon on a wall with normal x {@code normal}:
     * nothing while it points into the wall it hangs on, full once it points well into the room.
     */
    public static float beamShown(double dx, double normal)
    {
        return smooth((float) ((dx * normal + 0.15D) / 0.45D));
    }

    /** Dome face brightness 0..1 for a face whose outward heading is {@code face} radians, reflector at {@code beam}. */
    public static float domeFace(double face, double beam)
    {
        double c = Math.abs(Math.cos(face - beam));
        return (float) (0.3D + 0.7D * c * c * c);
    }

    /** Flare seen from a direction: strongest when a beam points at the viewer. {@code facing} is the cosine to the nearer beam. */
    public static float flare(double facing)
    {
        double f = Math.max(0.0D, facing);
        return (float) (0.18D + 0.82D * Math.pow(f, 10.0D));
    }

    static float smooth(float x)
    {
        float t = Math.max(0.0F, Math.min(1.0F, x));
        return t * t * (3.0F - 2.0F * t);
    }
}
