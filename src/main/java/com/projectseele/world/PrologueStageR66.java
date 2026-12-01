package com.projectseele.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.*;

/**
 * R66: lets mission participants watch a directed scene wherever they are in the dimension, without moving them.
 * A client only keeps chunks inside a window round the centre the server last gave it, and vanilla sends chunks and
 * entities by the player's own position, so a commander deep in the GeoFront sees an empty sky. For each viewer this
 * moves the client's window onto the stage, sends the stage's chunks nearest the focus first, and pairs the scenery
 * entities by hand; at the end it moves the window back and resends the chunks the client let go of.
 *
 * Scenery entities refuse vanilla tracking (broadcastToPlayer is false for the prologue tag): vanilla's own
 * ServerEntity shares the entity's position codec and clears its dirty data, so a second stream's relative moves would
 * go wrong. Every player who sees the scenery, viewer or bystander, gets absolute positions and full data from here.
 */
final class PrologueStageR66
{
    private static final TicketType<ChunkPos> TICKET = TicketType.create("seele_prologue_stage_r66", Comparator.comparingLong(ChunkPos::toLong), 300);
    private static final int SEND_PER_TICK = 48, RESTORE_PER_TICK = 96;
    private static final List<Restore> RESTORING = new ArrayList<>();

    private record Restore(ServerLevel level, UUID player, Deque<ChunkPos> chunks) {}

    private static final class Viewer
    {
        long section;
        final LongOpenHashSet sent = new LongOpenHashSet();
    }

    private static final class Scenery
    {
        final Entity entity;
        final ServerEntity pairing;
        final Set<UUID> seen = new HashSet<>();

        Scenery(ServerLevel level, Entity entity)
        {
            this.entity = entity;
            this.pairing = new ServerEntity(level, entity, 1, false, packet -> {});
        }
    }

    private final ServerLevel level;
    private final ChunkPos centre;
    private final int window;
    private final List<ChunkPos> chunks = new ArrayList<>();
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Map<Integer, Scenery> scenery = new LinkedHashMap<>();
    private long ticketsRefreshed = Long.MIN_VALUE;

    PrologueStageR66(ServerLevel level, Vec3 centre, Vec3 focus)
    {
        this.level = level;
        this.centre = new ChunkPos(net.minecraft.core.BlockPos.containing(centre));
        this.window = windowRadius(level.getServer());
        int r = window - 1;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                if (dx * dx + dz * dz <= r * r) chunks.add(new ChunkPos(this.centre.x + dx, this.centre.z + dz));
        focus(focus);
    }

    /** The half-width of a client's chunk window, as ClientChunkCache sizes it from the server's view distance. */
    private static int windowRadius(MinecraftServer server)
    {
        return Math.max(2, server.getPlayerList().getViewDistance()) + 3;
    }

    /** Stage chunks nearest this point go first. */
    void focus(Vec3 at)
    {
        double fx = at.x / 16 - .5, fz = at.z / 16 - .5;
        chunks.sort(Comparator.comparingDouble(c -> (c.x - fx) * (c.x - fx) + (c.z - fz) * (c.z - fz)));
    }

    /** R66 broadcast: this player's client holds this stage chunk (sent, and its window still on the stage). */
    boolean holds(ServerPlayer player, ChunkPos chunk)
    {
        var viewer = viewers.get(player.getUUID());
        return viewer != null && viewer.sent.contains(chunk.toLong());
    }

    /** Whether this player's client window is on the stage. */
    boolean watches(ServerPlayer player)
    {
        return viewers.containsKey(player.getUUID());
    }

    /** Block x and z of the stage's centre, and how far round it a camera stands over ground every viewer holds. */
    double[] cameraReach()
    {
        return new double[] {centre.getMiddleBlockX(), centre.getMiddleBlockZ(), Math.max(1, window - 2) * 16.0D};
    }

    void pair(Entity entity)
    {
        scenery.putIfAbsent(entity.getId(), new Scenery(level, entity));
    }

    /** Tells every player who sees it that the entity is gone; the caller then discards it. */
    void unpair(Entity entity)
    {
        var s = scenery.remove(entity.getId());
        if (s != null) for (UUID id : s.seen) unpairPlayer(s, id);
    }

    void tick(Collection<ServerPlayer> watching)
    {
        long now = level.getGameTime();
        if (!watching.isEmpty() && now - ticketsRefreshed >= 100)
        {
            ticketsRefreshed = now;
            for (var c : chunks) level.getChunkSource().addRegionTicket(TICKET, c, 0, c);
        }
        Set<UUID> keep = new HashSet<>();
        for (var player : watching) keep.add(player.getUUID());
        for (var it = viewers.entrySet().iterator(); it.hasNext(); )
        {
            var entry = it.next();
            if (keep.contains(entry.getKey())) continue;
            var player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null && player.level() == level) restore(player, entry.getValue());
            it.remove();
        }
        for (var player : watching)
        {
            var viewer = viewers.get(player.getUUID());
            long section = player.getLastSectionPos().asLong();
            if (viewer == null)
            {
                viewer = new Viewer();
                viewers.put(player.getUUID(), viewer);
            }
            else if (viewer.section == section)
            {
                sendChunks(player, viewer);
                continue;
            }
            // New, or vanilla re-centred the window on the player (it does on every section change): take it back.
            viewer.section = section;
            viewer.sent.clear();
            player.connection.send(new ClientboundSetChunkCacheCenterPacket(centre.x, centre.z));
            sendChunks(player, viewer);
        }
        tickScenery(keep);
    }

    private void sendChunks(ServerPlayer player, Viewer viewer)
    {
        int budget = SEND_PER_TICK;
        for (var c : chunks)
        {
            if (budget <= 0) break;
            if (viewer.sent.contains(c.toLong())) continue;
            var chunk = level.getChunkSource().getChunkNow(c.x, c.z);
            if (chunk == null) continue;
            viewer.sent.add(c.toLong());
            // Vanilla already sent it, and it lies inside the stage window too.
            if (tracked(c, player)) continue;
            player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
            budget--;
        }
    }

    private boolean tracked(ChunkPos c, ServerPlayer player)
    {
        return level.getChunkSource().chunkMap.getPlayers(c, false).contains(player);
    }

    private void tickScenery(Set<UUID> viewing)
    {
        int range = level.getServer().getPlayerList().getViewDistance() * 16;
        for (var s : scenery.values())
        {
            if (s.entity.isRemoved()) continue;
            int reach = Math.min(range, s.entity.getType().clientTrackingRange() * 16);
            for (var player : level.players())
            {
                boolean wanted = viewing.contains(player.getUUID())
                        || player.position().subtract(s.entity.position()).horizontalDistanceSqr() <= (double) reach * reach;
                if (wanted && s.seen.add(player.getUUID()))
                {
                    s.pairing.addPairing(player);
                    ForgeEventFactory.onStartEntityTracking(s.entity, player);
                }
                else if (!wanted && s.seen.contains(player.getUUID())) { s.seen.remove(player.getUUID()); unpairPlayer(s, player.getUUID()); }
            }
            s.seen.removeIf(id -> { var p = level.getServer().getPlayerList().getPlayer(id); return p == null || p.level() != level; });
            var data = s.entity.getEntityData().getNonDefaultValues();
            for (UUID id : s.seen)
            {
                var player = level.getServer().getPlayerList().getPlayer(id);
                if (player == null) continue;
                player.connection.send(new ClientboundTeleportEntityPacket(s.entity));
                player.connection.send(new ClientboundRotateHeadPacket(s.entity, (byte) Mth.floor(s.entity.getYHeadRot() * 256 / 360)));
                if (data != null) player.connection.send(new ClientboundSetEntityDataPacket(s.entity.getId(), data));
            }
        }
    }

    private void unpairPlayer(Scenery s, UUID id)
    {
        var player = level.getServer().getPlayerList().getPlayer(id);
        if (player == null || player.level() != level) return;
        s.pairing.removePairing(player);
        ForgeEventFactory.onStopEntityTracking(s.entity, player);
    }

    /** Unpairs the scenery and gives every viewer its own window back. */
    void close()
    {
        for (var s : List.copyOf(scenery.values())) unpair(s.entity);
        for (var entry : viewers.entrySet())
        {
            var player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null && player.level() == level) restore(player, entry.getValue());
        }
        viewers.clear();
        for (var c : chunks) level.getChunkSource().removeRegionTicket(TICKET, c, 0, c);
    }

    private void restore(ServerPlayer player, Viewer viewer)
    {
        var home = player.getLastSectionPos();
        player.connection.send(new ClientboundSetChunkCacheCenterPacket(home.x(), home.z()));
        // Stage chunks inside the home window that vanilla never sent would sit there stale.
        for (long packed : viewer.sent)
        {
            var c = new ChunkPos(packed);
            if (Math.abs(c.x - home.x()) <= window && Math.abs(c.z - home.z()) <= window && !tracked(c, player))
                player.connection.send(new ClientboundForgetLevelChunkPacket(c.x, c.z));
        }
        // The client let go of everything outside the stage window, including chunks vanilla sent meanwhile.
        List<ChunkPos> resend = new ArrayList<>();
        int reach = level.getServer().getPlayerList().getViewDistance() + 1;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dz = -reach; dz <= reach; dz++)
            {
                var c = new ChunkPos(home.x() + dx, home.z() + dz);
                if ((Math.abs(c.x - centre.x) > window || Math.abs(c.z - centre.z) > window) && tracked(c, player)) resend.add(c);
            }
        resend.sort(Comparator.comparingInt(c -> (c.x - home.x()) * (c.x - home.x()) + (c.z - home.z()) * (c.z - home.z())));
        RESTORING.removeIf(r -> r.player().equals(player.getUUID()));
        if (!resend.isEmpty()) RESTORING.add(new Restore(level, player.getUUID(), new ArrayDeque<>(resend)));
    }

    /** Runs every server tick, with or without a scene, until every viewer has its chunks back. */
    static void tickRestores(MinecraftServer server)
    {
        for (var it = RESTORING.iterator(); it.hasNext(); )
        {
            var r = it.next();
            var player = server.getPlayerList().getPlayer(r.player());
            if (player == null || player.level() != r.level()) { it.remove(); continue; }
            var map = r.level().getChunkSource().chunkMap;
            for (int n = 0; n < RESTORE_PER_TICK && !r.chunks().isEmpty(); )
            {
                var c = r.chunks().poll();
                if (!map.getPlayers(c, false).contains(player)) continue;
                var chunk = r.level().getChunkSource().getChunkNow(c.x, c.z);
                if (chunk == null) continue;
                player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, r.level().getLightEngine(), null, null));
                n++;
            }
            if (r.chunks().isEmpty()) it.remove();
        }
    }
}
