package com.projectseele.cinema;

/**
 * Lockstep film capture, switched on only by -Dprojectseele.cinema=&lt;shot list&gt; (client with integrated server).
 *
 * Util.timeSource drives the client's frame timer and the integrated server's tick clock alike. While the clock runs
 * it is the system clock plus an offset; while it is locked it stands still and the capture moves it on by exactly one
 * frame per captured frame, so the film always plays at its own frame rate however long a frame takes to draw. Locking
 * and unlocking keep it continuous and never let it run backwards.
 */
public final class CinemaClock
{
    public static final String SHOT_LIST = System.getProperty("projectseele.cinema", "").trim();
    public static final boolean ACTIVE = !SHOT_LIST.isEmpty();
    public static final long ORIGIN = System.nanoTime();

    private static volatile boolean locked;
    private static volatile long lockedNanos;
    private static volatile long offset;
    private static boolean installed;

    private CinemaClock() {}

    public static synchronized void install()
    {
        if (!ACTIVE || installed) return;
        installed = true;
        net.minecraft.Util.timeSource = CinemaClock::nanos;
    }

    public static long nanos()
    {
        return locked ? lockedNanos : System.nanoTime() + offset;
    }

    public static boolean locked()
    {
        return locked;
    }

    /** Stops the clock where it is. A thread that read the running clock a moment ago never sees it go back. */
    public static synchronized long lock()
    {
        if (!locked)
        {
            lockedNanos = System.nanoTime() + offset + 1_000_000L;
            locked = true;
        }
        return lockedNanos;
    }

    /** The locked clock moves only forwards. */
    public static synchronized void advanceTo(long nanos)
    {
        if (locked && nanos > lockedNanos) lockedNanos = nanos;
    }

    /** Lets the clock run on from where it stands. */
    public static synchronized void unlock()
    {
        if (!locked) return;
        offset = lockedNanos - System.nanoTime();
        locked = false;
    }
}
