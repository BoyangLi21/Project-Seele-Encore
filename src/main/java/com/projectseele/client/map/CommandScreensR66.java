package com.projectseele.client.map;

/**
 * What each command-room screen shows, and where the S20 room puts them (R66).
 *
 * <p>With the battle screens on, the S20 room follows the owner's layout of 2026-11-30: the live broadcast hangs
 * at the top of the main screen, 16:9 and larger than the old slots; the long pilot-status board lies flat; the
 * MAGI tactical map stands over it as a hologram. The three video power buttons become: screen 0 the broadcast,
 * screen 1 the hologram, screen 2 the hologram's names and captions. The smaller rooms (reserve hall and the older
 * layouts) keep three 16:9 screens: broadcast, map, plan. A broadcast that stops arriving gives its screen to the
 * plan map. With the battle screens off every screen carries its pilot's first-person feed as before.</p>
 */
public final class CommandScreensR66
{
    public static final int PILOT_FEED = 0, MAP_UPPER = 1, MAP_LOWER = 2, BROADCAST = 3, MAP_PLAN = 4, MAP_CROP = 5,
            HOLOGRAM = 6, HOLOGRAM_TAGS = 7;
    public static final int LAYOUT_S20 = 0, LAYOUT_SMALL = 1;
    /** A broadcast frame older than this no longer counts as live. */
    public static final long BROADCAST_STALE_NANOS = 2_500_000_000L;

    /*
     * S20 positions, in the S20 frame before the headquarters offset (this save adds (0,-93,0)). The main screen's
     * slope turns about one line across the hall, the broadcast's lower edge (y -413.0, z 324.23): the broadcast,
     * 30 blocks wide (24 until R66's alert panels), grows up the slope from it, so the hologram's captions below
     * keep their view; the alert panels (CommandAlarmR66) stand on the same slope 0.75 blocks off either side, and
     * with the battle screens off the pilot feeds (EvaCommandFeedClient) lie on it too, so the slope does not move
     * when the screens change. The hall is open from x 7 to 49 at that height and from the screen back to the glass
     * at z 362; the ceiling is at y -390. The board keeps its centre column and lies flat a fifth of a block over
     * the lit glass floor of the well (whose top is at y -437), a table for the hologram above it.
     */
    public static final double SLOPE_FOOT_Y = -413.0D, SLOPE_FOOT_Z = 324.23D;
    /**
     * Degrees back from upright. 27.3 until 2026-12-06 (the old slots' slope); the owner asked for the screen a little
     * more upright. From -18 to -27.3 nothing in the hall touches the screen, its frame or the panels.
     */
    public static final float SLOPE_PITCH = -20.0F;
    public static final float BROADCAST_WIDTH = 30.0F, BROADCAST_HEIGHT = BROADCAST_WIDTH * 9.0F / 16.0F;
    public static final double BROADCAST_X = 28.0D, BROADCAST_Y = slopeY(BROADCAST_HEIGHT / 2.0D),
            BROADCAST_Z = slopeZ(BROADCAST_HEIGHT / 2.0D);
    public static final double TABLE_X = 28.0D, TABLE_Y = -436.8D, TABLE_Z = 331.623D;
    public static final float TABLE_WIDTH = 15.0F, TABLE_LENGTH = 40.5F;

    private CommandScreensR66() {}

    /** Height of the point this far up the slope from its foot (negative: below the foot). */
    public static double slopeY(double along)
    {
        return SLOPE_FOOT_Y + along * Math.cos(Math.toRadians(SLOPE_PITCH));
    }

    /** Depth (z) of the point this far up the slope from its foot. */
    public static double slopeZ(double along)
    {
        return SLOPE_FOOT_Z - along * Math.sin(Math.toRadians(SLOPE_PITCH));
    }

    public static int content(int layout, int slot, boolean battleScreens, boolean broadcastLive)
    {
        if (!battleScreens) return PILOT_FEED;
        int broadcast = broadcastLive ? BROADCAST : MAP_PLAN;
        if (layout == LAYOUT_S20) return slot == 0 ? broadcast : slot == 1 ? HOLOGRAM : HOLOGRAM_TAGS;
        return slot == 0 ? broadcast : slot == 1 ? MAP_CROP : MAP_PLAN;
    }

    public static boolean live(boolean hasTexture, long lastFrameNanos, long nowNanos)
    {
        return hasTexture && lastFrameNanos != 0L && nowNanos - lastFrameNanos <= BROADCAST_STALE_NANOS;
    }

    /** The texture rows a screen shows: a small 16:9 screen shows the middle band of the tall map. */
    public static float[] rows(int content, float panelAspect)
    {
        return switch (content)
        {
            case MAP_UPPER -> new float[] {0.0F, 0.5F};
            case MAP_LOWER -> new float[] {0.5F, 1.0F};
            case MAP_CROP ->
            {
                float band = Math.min(1.0F, panelAspect * 9.0F / 16.0F);
                yield new float[] {0.5F - band / 2, 0.5F + band / 2};
            }
            default -> new float[] {0.0F, 1.0F};
        };
    }
}
