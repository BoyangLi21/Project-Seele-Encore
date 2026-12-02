package com.projectseele.entity;

import net.minecraft.util.Mth;

/**
 * Client: a Unit whose ground movement the server owns (the pilot's own Unit included, EvaGameplayMotionR32
 * SERVER_MOVEMENT) is played back one server tick per client tick, two ticks behind the newest position (as far behind
 * as vanilla's interpolation runs).
 *
 * Vanilla moves such an entity a third of the way to the newest packet each client tick. The two 20 Hz clocks are not
 * locked together, so a client tick now and then sees no packet and the next sees two: the body then makes two thirds
 * of a step and then about one and a tenth. A sixty-metre body running 5 to 9 blocks a tick shows that as a hitch of
 * one to three blocks, and the camera riding it shakes the whole picture. Here every packet counts as the next server
 * tick, so the steps stay even however the packets fall between client ticks; a server that falls behind or races
 * ahead is followed by shortening the step a little (at most 15 %) or lengthening it (at most 30 %).
 */
public final class EvaPacketPlaybackR66
{
    /** Review only: -Dprojectseele.evaPacketPlaybackR66=false keeps vanilla's interpolation. */
    public static final boolean ENABLED = !"false".equals(System.getProperty("projectseele.evaPacketPlaybackR66"));
    private static final int SIZE = 32, MASK = SIZE - 1;
    /** Ticks behind the newest packet the playback aims for, how fast it trims towards that, and the most it trims each way. */
    private static final double TARGET = 2.0, GAIN = .03, MAX_SLOW = .15, MAX_FAST = .3;
    /** Further behind than this (a burst after a stall) it jumps forward rather than racing. */
    private static final double MAX_LAG = 6.0;
    /** A packet this far from the last one, or after this long a silence, starts over (teleport, standing still). */
    private static final double RESTART_BLOCKS = 32;
    private static final long GAP_NANOS = 250_000_000L;

    private final double[] xs = new double[SIZE], ys = new double[SIZE], zs = new double[SIZE];
    private final float[] yaws = new float[SIZE];
    private long newest = -1, lastArrival;
    private double cursor;

    /** A position packet. from* is where this client has the body now: a restart glides from there. */
    public void accept(double x, double y, double z, float yaw, double fromX, double fromY, double fromZ, float fromYaw, long now)
    {
        boolean restart = newest < 0 || now - lastArrival > GAP_NANOS;
        if (!restart)
        {
            int at = (int) (newest & MASK);
            double dx = x - xs[at], dy = y - ys[at], dz = z - zs[at];
            restart = dx * dx + dy * dy + dz * dz > RESTART_BLOCKS * RESTART_BLOCKS;
        }
        if (restart)
        {
            // Start as far behind as the playback runs: the body waits where it is until the buffer holds that much.
            newest = 0;
            cursor = 1 - TARGET;
            smoothYaw = meanLag = Double.NaN;
            put(0, fromX, fromY, fromZ, fromYaw);
        }
        newest++;
        put(newest, x, y, z, yaw);
        lastArrival = now;
    }

    private void put(long sequence, double x, double y, double z, float yaw)
    {
        int at = (int) (sequence & MASK);
        xs[at] = x; ys[at] = y; zs[at] = z; yaws[at] = yaw;
    }

    public void reset() { newest = -1; }

    public boolean active() { return newest >= 0; }

    /** One client tick: writes x, y, z and yaw of the point to stand on this tick into out. */
    public void step(double[] out)
    {
        double lag = newest - cursor;
        // Whether this tick's packet is in yet swings the lag by a whole tick from one tick to the next; trimming on
        // that would put the jitter back into the steps. Trim on its running mean.
        meanLag = Double.isNaN(meanLag) ? lag : meanLag + (lag - meanLag) * .05;
        if (lag > MAX_LAG) { cursor = newest - TARGET; meanLag = TARGET; }
        else
        {
            // Well past the jitter (a burst after a stall) it catches up on the lag itself, and faster.
            double trim = lag > TARGET + 1.5 ? .1 * (lag - TARGET) : GAIN * (meanLag - TARGET);
            cursor += 1 + Mth.clamp(trim, -MAX_SLOW, MAX_FAST);
        }
        // Never ahead of the newest packet (no guessing) and never behind what the ring still holds.
        cursor = Math.max(newest - (SIZE - 2), Math.min(cursor, newest));
        long i = (long) Math.floor(cursor);
        double f = cursor - i;
        if (i < 0) { i = 0; f = 0; }
        int a = (int) (i & MASK), b = (int) (Math.min(i + 1, newest) & MASK);
        out[0] = Mth.lerp(f, xs[a], xs[b]);
        out[1] = Mth.lerp(f, ys[a], ys[b]);
        out[2] = Mth.lerp(f, zs[a], zs[b]);
        // Packets carry the yaw in 256ths of a turn: a slow turn arrives as steps of 1.4 degrees and nothing between,
        // which the hull would show tick by tick. Half of each step is taken per tick, as vanilla smooths it too.
        double yaw = yaws[a] + f * Mth.wrapDegrees(yaws[b] - yaws[a]);
        double turn = Mth.wrapDegrees(yaw - smoothYaw);
        smoothYaw = Double.isNaN(smoothYaw) || Math.abs(turn) > 20 ? yaw : smoothYaw + turn * .5;
        out[3] = smoothYaw;
    }

    private double smoothYaw = Double.NaN, meanLag = Double.NaN;

    /** Ticks the playback stands behind the newest packet (for the regression check). */
    double lag() { return newest - cursor; }
}
