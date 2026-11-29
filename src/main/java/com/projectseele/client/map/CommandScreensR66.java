package com.projectseele.client.map;

/**
 * What each of the command room's three video screens shows (R66).
 *
 * <p>With the battle screens on, the S20 main screen's upper two slots join into one tall panel carrying the
 * wireframe battle map (each slot's own power switch still opens and closes its half) and the third slot carries
 * the live broadcast of the Angel. The smaller rooms (reserve hall and the older layouts) show the map, the
 * broadcast and a plan map side by side. A broadcast that stops arriving gives its screen back to the plan map.
 * With the battle screens off every screen carries its pilot's first-person feed as before.</p>
 */
public final class CommandScreensR66
{
    public static final int PILOT_FEED = 0, MAP_UPPER = 1, MAP_LOWER = 2, BROADCAST = 3, MAP_PLAN = 4, MAP_CROP = 5;
    public static final int LAYOUT_S20 = 0, LAYOUT_SMALL = 1;
    /** A broadcast frame older than this no longer counts as live. */
    public static final long BROADCAST_STALE_NANOS = 2_500_000_000L;

    private CommandScreensR66() {}

    public static int content(int layout, int slot, boolean battleScreens, boolean broadcastLive)
    {
        if (!battleScreens) return PILOT_FEED;
        int broadcast = broadcastLive ? BROADCAST : MAP_PLAN;
        if (layout == LAYOUT_S20) return slot == 0 ? MAP_UPPER : slot == 1 ? MAP_LOWER : broadcast;
        return slot == 0 ? MAP_CROP : slot == 1 ? broadcast : MAP_PLAN;
    }

    public static boolean live(boolean hasTexture, long lastFrameNanos, long nowNanos)
    {
        return hasTexture && lastFrameNanos != 0L && nowNanos - lastFrameNanos <= BROADCAST_STALE_NANOS;
    }

    /**
     * The texture rows a screen shows: the joined panel's halves split the tall map at its middle, and a small
     * 16:9 screen shows the middle band of it.
     */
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
