package com.projectseele.world;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.List;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * The prologue stage's chunk bookkeeping, played against a model of the client's chunk table (ClientChunkCache: one
 * slot for each chunk of the window, a chunk's slot its coordinates modulo the table's width) and of vanilla's
 * tracking of one player. The owner, 2026-12-04: after the UN prologue, seen from the command room, the map round him
 * stayed unloaded. The command room lies under the city the Angel walks into, so the stage's window and his own
 * overlap; the stage skipped chunks vanilla tracks, whose slots its own earlier chunks had taken, and at the end sent
 * back only what lay outside its last window.
 */
public final class StageWindowR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Client implements StageWindowR66.Wire
    {
        final int viewDistance, radius, width;
        final long[] slots;
        final boolean[] full;
        ChunkPos centre, player;
        int outside, sentTracked;

        Client(int viewDistance, ChunkPos player)
        {
            this.viewDistance = viewDistance;
            this.radius = StageWindowR66.radius(viewDistance);
            this.width = radius * 2 + 1;
            this.slots = new long[width * width];
            this.full = new boolean[width * width];
            this.player = this.centre = player;
            for (var c : near(player)) if (tracked(c)) put(c);
        }

        List<ChunkPos> near(ChunkPos at)
        {
            List<ChunkPos> out = new java.util.ArrayList<>();
            for (int dx = -viewDistance - 3; dx <= viewDistance + 3; dx++)
                for (int dz = -viewDistance - 3; dz <= viewDistance + 3; dz++) out.add(new ChunkPos(at.x + dx, at.z + dz));
            return out;
        }

        int slot(ChunkPos c)
        {
            return Math.floorMod(c.z, width) * width + Math.floorMod(c.x, width);
        }

        boolean reaches(ChunkPos c)
        {
            return Math.abs(c.x - centre.x) <= radius && Math.abs(c.z - centre.z) <= radius;
        }

        /** The client can use this chunk now: inside its window and still in its slot. */
        boolean holds(ChunkPos c)
        {
            return reaches(c) && full[slot(c)] && slots[slot(c)] == c.toLong();
        }

        void put(ChunkPos c)
        {
            if (!reaches(c)) { outside++; return; }
            slots[slot(c)] = c.toLong();
            full[slot(c)] = true;
        }

        @Override public void centre(ChunkPos at) { centre = at; }

        @Override public boolean chunk(ChunkPos at)
        {
            if (tracked(at)) sentTracked++;
            put(at);
            return true;
        }

        @Override public void forget(ChunkPos at)
        {
            if (holds(at)) full[slot(at)] = false;
        }

        /** ChunkMap.isChunkInRange. */
        @Override public boolean tracked(ChunkPos at)
        {
            return tracked(at, player);
        }

        boolean tracked(ChunkPos at, ChunkPos from)
        {
            int i = Math.max(0, Math.abs(at.x - from.x) - 1), j = Math.max(0, Math.abs(at.z - from.z) - 1);
            long k = Math.max(0, Math.max(i, j) - 1), l = Math.min(i, j);
            return l * l + k * k < (long) viewDistance * viewDistance;
        }

        /** The player walks to another column: vanilla moves the window, sends what came into view, drops what left it. */
        void walk(ChunkPos to)
        {
            var from = player;
            player = centre = to;
            var seen = new java.util.LinkedHashSet<>(near(from));
            seen.addAll(near(to));
            for (var c : seen)
            {
                boolean was = tracked(c, from), is = tracked(c, to);
                if (is && !was) put(c);
                if (was && !is) forget(c);
            }
        }

        /** Chunks in the table, wherever the window is, that vanilla does not track. */
        int strays()
        {
            int strays = 0;
            for (int i = 0; i < slots.length; i++) if (full[i] && !tracked(new ChunkPos(slots[i]))) strays++;
            return strays;
        }

        int missingOwn()
        {
            int missing = 0;
            for (var c : near(player)) if (tracked(c) && !holds(c)) missing++;
            return missing;
        }
    }

    /** One prologue for one viewer, as PrologueStageR66 runs it; the player may walk a column at some shots. */
    private static void play(String name, int viewDistance, ChunkPos home, List<ChunkPos> centres, int walkEvery)
    {
        var client = new Client(viewDistance, home);
        var viewer = new StageWindowR66.Viewer();
        int window = StageWindowR66.radius(viewDistance), y = -33;
        ChunkPos centre = centres.get(0);
        List<ChunkPos> chunks = StageWindowR66.around(centre, window);
        for (int shot = 0; shot < centres.size(); shot++)
        {
            var next = centres.get(shot);
            if (!next.equals(centre))
            {
                StageWindowR66.leave(viewer, client, centre, next, window);
                centre = next;
                chunks = StageWindowR66.around(centre, window);
            }
            if (walkEvery > 0 && shot % walkEvery == walkEvery - 1) client.walk(new ChunkPos(client.player.x + 1, client.player.z));
            // A lift ride: vanilla puts the window back on the player and sends nothing.
            if (shot == 2) { y++; client.centre(client.player); }
            for (int tick = 0; tick < 100; tick++)
            {
                long section = SectionPos.asLong(client.player.x, y, client.player.z);
                if (StageWindowR66.lost(viewer, section)) StageWindowR66.take(viewer, client, centre, section);
                StageWindowR66.show(viewer, client, chunks, 48);
            }
            int missing = 0;
            for (var c : chunks) if (!client.holds(c)) missing++;
            check(missing == 0, name + ": shot " + shot + " is shown with " + missing + " of " + chunks.size() + " chunks missing");
            for (var c : chunks) check(viewer.sent.contains(c.toLong()), name + ": the stage knows what it showed");
        }
        var resend = new ArrayDeque<>(StageWindowR66.handBack(viewer, client, centre, client.player, viewDistance));
        check(client.centre.equals(client.player), name + ": the window is back on the player");
        ChunkPos first = resend.peek();
        check(first != null && first.equals(client.player), name + ": the player's own chunk is sent back first");
        while (!resend.isEmpty()) client.chunk(resend.poll());
        check(client.missingOwn() == 0, name + ": " + client.missingOwn() + " of the player's own chunks are missing after the prologue");
        check(client.strays() == 0, name + ": " + client.strays() + " stage chunks are left in the client's table");
        check(client.outside == 0, name + ": " + client.outside + " chunks were sent outside the client's window (it ignores them)");
    }

    public static void main(String[] args)
    {
        Route route = Route.forSpawn(VALLEY_SPAWN, new net.minecraft.world.phys.Vec3(0, 0, 1));
        List<ChunkPos> shots = new java.util.ArrayList<>();
        for (int shot = 0; shot < CUTS.length; shot++) shots.add(new ChunkPos(net.minecraft.core.BlockPos.containing(stageCentre(route, shot))));
        List<ChunkPos> whole = List.of(new ChunkPos(net.minecraft.core.BlockPos.containing(stageCentre(route, -1))));
        // The command room, where the owner stood (27, -517, 299); a pilot's cage; the far side of the map; the hills the Angel comes over.
        ChunkPos[] homes = {new ChunkPos(1, 18), new ChunkPos(-70, -46), new ChunkPos(300, -200), shots.get(0), new ChunkPos(shots.get(0).x + 30, shots.get(0).z - 9)};
        int plays = 0;
        for (int viewDistance : new int[] {2, 6, 8, 12, 16, 18, 24, 32})
            for (var home : homes)
                for (int walkEvery : new int[] {0, 1, 4})
                {
                    play("view " + viewDistance + " home " + home + " walking " + walkEvery, viewDistance, home, shots, walkEvery);
                    play("one window, view " + viewDistance + " home " + home + " walking " + walkEvery, viewDistance, home, whole, walkEvery);
                    plays += 2;
                }
        // The rule the stage used until 2026-12-04 must fail here, or this test proves nothing about the owner's case:
        // with his view distance and place, chunks of the first window take the slots of his own, which later
        // windows then cover.
        var client = new Client(18, new ChunkPos(1, 18));
        int window = StageWindowR66.radius(18), taken = 0;
        var later = new java.util.HashSet<ChunkPos>();
        for (int shot = 1; shot < shots.size(); shot++) later.addAll(StageWindowR66.around(shots.get(shot), window));
        for (var c : StageWindowR66.around(shots.get(0), window))
            for (var own : client.near(client.player))
                if (client.tracked(own) && !own.equals(c) && client.slot(own) == client.slot(c) && later.contains(own)) taken++;
        check(taken > 0, "The owner's case is in the test: the first window takes slots of his own chunks that later windows cover");
        System.out.println("Prologue stage window: " + plays + " prologues played against the client's chunk table; in the owner's case the first window takes "
                + taken + " of his own chunks' slots");
    }
}
