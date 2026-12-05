package com.projectseele.client.map;

import java.util.Locale;

/**
 * What the command room's broadcast passes cost over a stretch of play, logged per window of passes and whenever
 * the broadcast switches change, so the review rig can compare the switches in one run (R66). Frames are timed from
 * one render tick's start to the next: the frame that drew a pass, the frame after it (where a frame read back later
 * is collected) and the others.
 */
public final class BroadcastCostR66
{
    public static final int WINDOW_PASSES = 40;
    /** A gap this long between render ticks is a pause or a loading screen, not a frame. */
    static final long PAUSE_NANOS = 1_000_000_000L;
    static final int PASS_FRAME = 0, NEXT_FRAME = 1, OTHER_FRAME = 2;

    private int passes, collects;
    private long passNanos, worldNanos, readNanos, collectNanos;
    private final int[] frames = new int[3];
    private final long[] frameNanos = new long[3], frameMax = new long[3];
    private long lastFrameStart;
    private int sincePass = OTHER_FRAME;
    private String switches = "";

    /** At the start of each render tick, before any pass in it. */
    public void frameStart(long nanos)
    {
        long frame = nanos - lastFrameStart;
        if (lastFrameStart != 0L && frame < PAUSE_NANOS)
        {
            frames[sincePass]++;
            frameNanos[sincePass] += frame;
            frameMax[sincePass] = Math.max(frameMax[sincePass], frame);
        }
        lastFrameStart = nanos;
        if (sincePass < OTHER_FRAME) sincePass++;
    }

    public void pass(long total, long world, long read)
    {
        passes++;
        passNanos += total;
        worldNanos += world;
        readNanos += read;
        sincePass = PASS_FRAME;
    }

    public void collect(long nanos)
    {
        collects++;
        collectNanos += nanos;
    }

    /** The line closing a full window, or null. */
    public String afterPass()
    {
        if (passes < WINDOW_PASSES) return null;
        String line = line();
        clear();
        return line;
    }

    /** With new switches: the line closing the window drawn under the old ones (null if it drew nothing). */
    public String switches(String now)
    {
        if (now.equals(switches)) return null;
        String line = passes == 0 ? null : line();
        clear();
        switches = now;
        return line;
    }

    String line()
    {
        return String.format(Locale.ROOT, "NERV broadcast cost [%s]: %d passes, pass %.1f ms (world %.1f, readback %.1f), "
                        + "collected %d at %.1f ms; frames with a pass %.1f ms (max %.1f), next %.1f ms (max %.1f), "
                        + "others %.1f ms (max %.1f) over %d frames",
                switches, passes, mean(passNanos, passes), mean(worldNanos, passes), mean(readNanos, passes), collects,
                mean(collectNanos, collects), mean(frameNanos[PASS_FRAME], frames[PASS_FRAME]), frameMax[PASS_FRAME] / 1e6,
                mean(frameNanos[NEXT_FRAME], frames[NEXT_FRAME]), frameMax[NEXT_FRAME] / 1e6,
                mean(frameNanos[OTHER_FRAME], frames[OTHER_FRAME]), frameMax[OTHER_FRAME] / 1e6, frames[OTHER_FRAME]);
    }

    private static double mean(long nanos, int count)
    {
        return count == 0 ? 0.0D : nanos / 1e6 / count;
    }

    private void clear()
    {
        passes = collects = 0;
        passNanos = worldNanos = readNanos = collectNanos = 0L;
        for (int bucket = 0; bucket < frames.length; bucket++)
        {
            frames[bucket] = 0;
            frameNanos[bucket] = frameMax[bucket] = 0L;
        }
    }
}
