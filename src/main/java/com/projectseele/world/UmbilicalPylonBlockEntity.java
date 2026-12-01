package com.projectseele.world;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import com.projectseele.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Loaded-pylon index. EVA connection checks iterate this bounded set instead
 * of scanning hundreds of thousands of blocks around every active unit.
 * R66: also which Unit's cable is in each socket, one cable a socket. A Unit
 * whose chunk is unloaded keeps its socket, as its cable physically does.
 */
public final class UmbilicalPylonBlockEntity extends BlockEntity
{
    private static final Map<ResourceKey<Level>, Set<BlockPos>> LOADED =
            new ConcurrentHashMap<>();
    /** Per world instance, so a socket taken in one save is free in the next one opened. Server thread only. */
    private static final Map<ServerLevel, Map<BlockPos, UUID>> OCCUPANTS = new WeakHashMap<>();

    /** The Unit whose cable is in the socket, after dropping a record the loaded Unit itself no longer agrees with. */
    @Nullable
    public static UUID occupant(ServerLevel level, BlockPos socket)
    {
        var sockets = OCCUPANTS.get(level);
        UUID id = sockets == null ? null : sockets.get(socket);
        if (id != null && level.getEntity(id) instanceof com.projectseele.entity.EvaUnit01Entity eva
                && !socket.equals(eva.getUmbilicalAnchor()))
        {
            sockets.remove(socket);
            return null;
        }
        return id;
    }

    /** Free for this Unit: nobody's cable is in it, or this Unit's own. */
    public static boolean freeFor(ServerLevel level, BlockPos socket, UUID unit)
    {
        UUID id = occupant(level, socket);
        return id == null || id.equals(unit);
    }

    /** Puts the Unit's cable in the socket; false when another Unit's cable is there. */
    public static boolean claim(ServerLevel level, BlockPos socket, UUID unit)
    {
        if (!freeFor(level, socket, unit)) return false;
        OCCUPANTS.computeIfAbsent(level, key -> new HashMap<>()).put(socket.immutable(), unit);
        return true;
    }

    /** Takes the Unit's cable out of the socket; another Unit's record is left alone. */
    public static void release(ServerLevel level, @Nullable BlockPos socket, UUID unit)
    {
        var sockets = OCCUPANTS.get(level);
        if (sockets != null && socket != null) sockets.remove(socket, unit);
    }

    public UmbilicalPylonBlockEntity(BlockPos pos, BlockState state)
    {
        super(ModBlockEntities.UMBILICAL_PYLON.get(), pos, state);
    }

    @Override
    public void onLoad()
    {
        super.onLoad();
        if (this.level instanceof ServerLevel server)
        {
            LOADED.computeIfAbsent(server.dimension(), key ->
                    ConcurrentHashMap.newKeySet()).add(this.worldPosition.immutable());
        }
    }

    @Override
    public void setRemoved()
    {
        if (this.level instanceof ServerLevel server)
        {
            Set<BlockPos> positions = LOADED.get(server.dimension());
            if (positions != null)
            {
                positions.remove(this.worldPosition);
                if (positions.isEmpty())
                {
                    LOADED.remove(server.dimension(), positions);
                }
            }
        }
        super.setRemoved();
    }

    /**
     * R66 (12-02): a socket whose chunk is not full just now is passed over but kept. A chunk that drops below full
     * and comes back without being unloaded does not load its block entities again, so a socket dropped here then
     * (the cockpit's socket hint asks every 2 s, out to 512 blocks) never came back until its chunk was unloaded.
     * Its own {@link #setRemoved} takes it off when the chunk does unload; a cell without the block entity is dropped.
     */
    private static boolean present(ServerLevel level, Set<BlockPos> positions, BlockPos position)
    {
        if (!level.hasChunkAt(position)) return false;
        if (level.getBlockEntity(position) instanceof UmbilicalPylonBlockEntity) return true;
        positions.remove(position);
        return false;
    }

    /** Loaded sockets within a horizontal distance of the centre. */
    public static java.util.List<BlockPos> loaded(ServerLevel level, Vec3 centre, double range)
    {
        Set<BlockPos> positions = LOADED.get(level.dimension());
        if (positions == null || positions.isEmpty()) return java.util.List.of();
        var result = new java.util.ArrayList<BlockPos>();
        for (BlockPos position : Set.copyOf(positions))
        {
            double dx = position.getX() + .5 - centre.x, dz = position.getZ() + .5 - centre.z;
            if (dx * dx + dz * dz > range * range) continue;
            if (present(level, positions, position)) result.add(position.immutable());
        }
        return result;
    }

    @Nullable
    public static BlockPos findNearest(ServerLevel level, Vec3 centre, int range)
    {
        return findNearest(level,centre,range,Integer.MIN_VALUE);
    }

    @Nullable
    public static BlockPos findNearest(ServerLevel level, Vec3 centre, int range, int minimumY)
    {
        return findNearest(level,centre,range,minimumY,position->true);
    }

    @Nullable
    public static BlockPos findNearest(ServerLevel level, Vec3 centre, int range, int minimumY,
            java.util.function.Predicate<BlockPos> allowed)
    {
        Set<BlockPos> positions = LOADED.get(level.dimension());
        if (positions == null || positions.isEmpty())
        {
            return null;
        }

        double maximumDistanceSqr = (double) range * range;
        double bestDistanceSqr = maximumDistanceSqr;
        BlockPos nearest = null;
        for (BlockPos position : Set.copyOf(positions))
        {
            if(position.getY()<minimumY||!allowed.test(position))continue;
            if (!present(level, positions, position)) continue;
            double distanceSqr = centre.distanceToSqr(Vec3.atCenterOf(position));
            if (distanceSqr <= bestDistanceSqr)
            {
                bestDistanceSqr = distanceSqr;
                nearest = position;
            }
        }
        return nearest == null ? null : nearest.immutable();
    }
}
