package com.projectseele.client.render;

import java.util.function.BooleanSupplier;

/**
 * R66: whether a travelling tower's blocks are in the world where its contraption rests. Before it leaves and after it
 * arrives both are there for seconds, and two walls in one place flicker; then only the blocks are drawn. Blocks that
 * go are noticed at once. Blocks that come back first need their chunk meshes, so they count after SETTLE ticks; a
 * contraption that has only just appeared was put into a standing tower.
 */
final class StandingBlocks
{
    static final int SETTLE = 20;
    private static final int NEW = 40;
    private long looked = Long.MIN_VALUE, since = Long.MIN_VALUE;
    private boolean stand, first = true;

    /** Looks at the world once a game tick. */
    void look(long tick, int age, BooleanSupplier world)
    {
        if (tick == looked) return;
        looked = tick;
        if (!world.getAsBoolean())
        {
            stand = first = false;
            since = Long.MIN_VALUE;
            return;
        }
        if (since == Long.MIN_VALUE) since = tick;
        if (first && age < NEW || tick - since >= SETTLE) stand = true;
        first = false;
    }

    boolean stand() { return stand; }
}
