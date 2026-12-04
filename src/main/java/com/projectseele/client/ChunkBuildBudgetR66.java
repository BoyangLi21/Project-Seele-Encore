package com.projectseele.client;

import com.projectseele.ProjectSeele;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Embeddium 0.3.31 tops its build queue up once a frame, to two sections for each build thread, and a section is
 * meshed in a few milliseconds. At the frame rates of an arrival the threads have nothing to do for most of every
 * frame while the sections in view wait their turn (rig, 12-04, city arrival with the owner's 2 threads: 128 sections
 * waiting for 20 s, and at every sample the queue empty and no thread at work). A deeper queue keeps the threads at
 * work through a slow frame. At a high frame rate it changes little: the threads cannot finish more than they did.
 * Only the budget for builds is deepened. Embeddium asks for a second one in the same update, for translucency
 * sorts, and that one stays as it was.
 */
public final class ChunkBuildBudgetR66
{
    /** Embeddium's own depth; -Dprojectseele.chunkBuildQueue=2 gives it back without a new jar. */
    private static final int STOCK = 2;
    public static volatile int perThread = Math.max(STOCK, Integer.getInteger("projectseele.chunkBuildQueue", 16));

    private static MethodHandle threads, queued;
    private static boolean failed, builds;

    /** Embeddium's section manager is about to hand out this update's work: the next budget asked for is the builds'. */
    public static void update()
    {
        builds = true;
    }

    /**
     * @param builder Embeddium's ChunkBuilder
     * @param stock   the sections it would hand out this frame
     */
    public static int budget(Object builder, int stock)
    {
        int each = perThread;
        if (!builds) return stock;
        builds = false;
        if (each <= STOCK || failed) return stock;
        try
        {
            if (threads == null)
            {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                MethodType count = MethodType.methodType(int.class);
                queued = lookup.findVirtual(builder.getClass(), "getScheduledJobCount", count);
                threads = lookup.findVirtual(builder.getClass(), "getTotalThreadCount", count);
            }
            return Math.max(stock, (int) threads.invoke(builder) * each - (int) queued.invoke(builder));
        }
        catch (Throwable error)
        {
            failed = true;
            ProjectSeele.LOGGER.warn("Chunk build queue: Embeddium keeps its own depth", error);
            return stock;
        }
    }

    private ChunkBuildBudgetR66() {}
}
