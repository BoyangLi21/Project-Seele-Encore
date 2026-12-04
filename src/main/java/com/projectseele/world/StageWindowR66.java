package com.projectseele.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * R66: what a prologue stage sends one viewer's client so that it holds the stage's chunks, and has its own back
 * afterwards. PrologueStageR66 does the sending; the decisions are here, away from the server, so that a test can play
 * them against a model of the client's chunk table (StageWindowR66Test).
 *
 * The client keeps its chunks in a table of (2 * window + 1) squared slots, one for each chunk of the window round the
 * centre the server last gave it; a chunk's slot is its coordinates modulo the table's width. What follows from that,
 * and the stage broke the first two until 2026-12-04 (the owner: after the prologue, seen from the command room, the
 * whole map round him stayed unloaded, and he could see through the headquarters' walls into the GeoFront):
 * - A chunk put in a slot throws out the chunk that was there. A stage chunk one table's width from one of the
 *   player's own takes its place, and the command room lies under the city the Angel walks into, so the two windows
 *   overlap and lie a table's width apart at once. That vanilla tracks a chunk for the player therefore does not say
 *   the client still holds it: the stage sends every chunk of its window itself, and at the end every chunk vanilla
 *   tracks goes to the client again, nearest the player first.
 * - The client drops a chunk only while it lies inside its window, and ignores one sent outside it. Stage chunks are
 *   dropped before the window leaves them. Block changes vanilla sent for the player's own chunks while the window
 *   was elsewhere were lost; the resend at the end makes that good as well.
 * - Vanilla puts the window back on the player at every section change, up and down too, and on a change of column
 *   sends the chunks that came into view, each into the slot of some stage chunk.
 */
final class StageWindowR66
{
    /** One viewer's client, as the stage reaches it. */
    interface Wire
    {
        /** Moves the client's chunk window. */
        void centre(ChunkPos at);

        /** Sends the chunk; false while the server does not hold it loaded. */
        boolean chunk(ChunkPos at);

        /** Has the client drop the chunk. */
        void forget(ChunkPos at);

        /** Vanilla tracks this chunk for the player: it sent it, sends its changes, and drops it in its own time. */
        boolean tracked(ChunkPos at);
    }

    static final class Viewer
    {
        /** The player's section when the window was last put on the stage. */
        long section = Long.MIN_VALUE;
        /** The stage moved since. */
        boolean moved;
        /** Stage chunks sent since this client's table was last known: these it holds, inside the stage's window. */
        final LongOpenHashSet sent = new LongOpenHashSet();
        /**
         * Every stage chunk sent to this client and not dropped since, all inside the stage's window: what there may
         * be to drop. More than the stage's chunks now: a window is square, and a moved stage leaves chunks of its
         * last disc in the new window's corners.
         */
        final LongOpenHashSet shown = new LongOpenHashSet();
    }

    private StageWindowR66() {}

    /** The half-width of a client's chunk window, as ClientChunkCache sizes it from the server's view distance. */
    static int radius(int viewDistance)
    {
        return Math.max(2, viewDistance) + 3;
    }

    /** The stage's chunks round a centre: a disc one chunk inside the window, so its rim never falls out of it. */
    static List<ChunkPos> around(ChunkPos c, int window)
    {
        List<ChunkPos> out = new ArrayList<>();
        int r = window - 1;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                if (dx * dx + dz * dz <= r * r) out.add(new ChunkPos(c.x + dx, c.z + dz));
        return out;
    }

    static boolean inside(ChunkPos c, ChunkPos centre, int window)
    {
        return Math.abs(c.x - centre.x) <= window && Math.abs(c.z - centre.z) <= window;
    }

    /** Whether the window has to be put on the stage (again): a new viewer, a moved stage, or vanilla took it back. */
    static boolean lost(Viewer viewer, long section)
    {
        return viewer.moved || viewer.section != section;
    }

    /** Puts the client's window on the stage. */
    static void take(Viewer viewer, Wire wire, ChunkPos centre, long section)
    {
        // On a change of column vanilla sent the player's new chunks into slots the stage's chunks held: which, the
        // stage cannot tell, so all of them go again. Up and down, vanilla moved the window and nothing else.
        if (viewer.section == Long.MIN_VALUE || SectionPos.x(viewer.section) != SectionPos.x(section) || SectionPos.z(viewer.section) != SectionPos.z(section))
            viewer.sent.clear();
        viewer.section = section;
        viewer.moved = false;
        wire.centre(centre);
    }

    /** Sends chunks of the stage the client does not hold yet, in the list's order; returns how many went. */
    static int show(Viewer viewer, Wire wire, List<ChunkPos> chunks, int budget)
    {
        int went = 0;
        for (var c : chunks)
        {
            if (went >= budget) break;
            if (viewer.sent.contains(c.toLong()) || !wire.chunk(c)) continue;
            viewer.sent.add(c.toLong());
            viewer.shown.add(c.toLong());
            went++;
        }
        return went;
    }

    /**
     * The stage is about to move from {@code centre} to {@code next}: the chunks the new window does not reach are
     * dropped while the client still can (the window is put on the old centre first, in case vanilla just took it).
     * The player's own stay: vanilla keeps them, and they come back into reach with the window.
     */
    static void leave(Viewer viewer, Wire wire, ChunkPos centre, ChunkPos next, int window)
    {
        wire.centre(centre);
        for (var it = viewer.shown.iterator(); it.hasNext(); )
        {
            var c = new ChunkPos(it.nextLong());
            if (inside(c, next, window)) continue;
            if (!wire.tracked(c)) wire.forget(c);
            it.remove();
        }
        viewer.sent.removeIf((long packed) -> !inside(new ChunkPos(packed), next, window));
        viewer.moved = true;
    }

    /**
     * The end of the show for one viewer: what the stage showed and vanilla does not track is dropped, the window goes
     * back to the player, and every chunk vanilla tracks is to be sent again; they are returned nearest the player
     * first, for the caller to send over the next ticks.
     */
    static List<ChunkPos> handBack(Viewer viewer, Wire wire, ChunkPos centre, ChunkPos home, int viewDistance)
    {
        wire.centre(centre);
        for (long packed : viewer.shown)
        {
            var c = new ChunkPos(packed);
            if (!wire.tracked(c)) wire.forget(c);
        }
        viewer.shown.clear();
        viewer.sent.clear();
        wire.centre(home);
        List<ChunkPos> resend = new ArrayList<>();
        int reach = viewDistance + 1;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dz = -reach; dz <= reach; dz++)
            {
                var c = new ChunkPos(home.x + dx, home.z + dz);
                if (wire.tracked(c)) resend.add(c);
            }
        resend.sort(Comparator.comparingInt(c -> (c.x - home.x) * (c.x - home.x) + (c.z - home.z) * (c.z - home.z)));
        return resend;
    }
}
