package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.TrainingPilotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * R66 (owner 2026-12-02): the original Units and pilots that are gone from the world. After the Yashima operation of
 * 12-01 Unit-00, Unit-01, Rei and Unit-00's entry plug had no entity left anywhere in the save, and the maintenance
 * reset could only answer "not loaded". A loss written here lets the reset bring back that same original (same UUID,
 * in its bay or at its standby); an actor that is merely unloaded is never written here, so it is never replaced.
 *
 * Losses are written when a canonical Unit, plug or pilot leaves the world killed or discarded (with the call path in
 * the log), or by tools/seed_destroyed_originals_r66.py for a save whose originals were lost before this ledger. Entry
 * plugs go to their own ledger, EntryPlugDisposalR31, which the plug machinery already reads.
 */
public final class DestroyedOriginalsR66 extends SavedData
{
    static final String NAME = "projectseele_destroyed_originals_r66";
    public static final String EVA = "eva", PILOT = "pilot", PLUG = "plug";
    /** The reset's refusal while a destroyed original waits for its bay, standby or carrier frame to load. */
    public static final String LOADING_REFUSAL = "原机库、待命区或原架体区块未加载，已请求载入，载入后重建原机体";
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("seele_destroyed_originals_r66", Comparator.comparingLong(ChunkPos::toLong), 600);

    public record Loss(String kind, int variant, BlockPos at, long time, String reason) { }

    private final LinkedHashMap<UUID, Loss> losses = new LinkedHashMap<>();

    public static DestroyedOriginalsR66 get(ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(DestroyedOriginalsR66::load, DestroyedOriginalsR66::new, NAME);
    }

    public static boolean destroyed(ServerLevel level, UUID id)
    {
        return id != null && get(level).losses.containsKey(id);
    }

    public static void record(ServerLevel level, UUID id, String kind, int variant, BlockPos at, String reason)
    {
        get(level).put(id, new Loss(kind, variant, at.immutable(), level.getGameTime(), reason));
    }

    /** The original stands in the world again. */
    public static void restored(ServerLevel level, UUID id)
    {
        get(level).remove(id);
    }

    /** Keeps the chunk loaded for half a minute; true once its entities are in, so an original made there is tracked. */
    static boolean retain(ServerLevel level, ChunkPos chunk)
    {
        level.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
        return level.areEntitiesLoaded(chunk.toLong());
    }

    /** The refusal says a destroyed original is waiting for its chunks; the reset asks again instead of failing. */
    public static boolean loading(String refusal)
    {
        return refusal != null && refusal.startsWith(LOADING_REFUSAL);
    }

    void put(UUID id, Loss loss)
    {
        losses.put(id, loss);
        setDirty();
    }

    void remove(UUID id)
    {
        if (losses.remove(id) != null) setDirty();
    }

    Map<UUID, Loss> losses()
    {
        return Collections.unmodifiableMap(losses);
    }

    /** A canonical Unit: one of the three NERV airframes the fleet names, not a UN or laboratory airframe. */
    public static boolean canonicalUnit(EvaUnit01Entity eva)
    {
        if (eva.isExperimentalUnit() || !(eva.level() instanceof ServerLevel level)) return false;
        int variant = eva.getUnitVariant();
        return variant >= 0 && variant <= 2
                && EvaFleetSavedData.get(level.getServer()).canonicalId(variant).filter(eva.getUUID()::equals).isPresent();
    }

    /**
     * A canonical Unit, plug or pilot leaves the world killed or discarded: write the loss so the maintenance reset can
     * bring it back, and log who removed it (on 12-01 Unit-00 left the world without a line in the log).
     */
    public static void removed(Entity entity, Entity.RemovalReason reason)
    {
        if (reason == null || !reason.shouldDestroy() || !(entity.level() instanceof ServerLevel level)) return;
        String kind = null;
        int variant = -1;
        if (entity instanceof EvaUnit01Entity eva && canonicalUnit(eva))
        {
            kind = EVA;
            variant = eva.getUnitVariant();
        }
        else if (entity instanceof TrainingPilotEntity || entity instanceof EntryPlugCarrierEntity)
        {
            if (NervRouteRuntimeR52.originalActorAccess(level) instanceof NervAssemblyOwnerR52 owner)
            {
                var original = owner.originalIdentityR66(entity.getUUID());
                if (original != null)
                {
                    kind = original.kind();
                    variant = original.variant();
                }
            }
        }
        if (kind == null) return;
        BlockPos at = entity.blockPosition();
        if (kind.equals(PLUG))
        {
            // The scrap tool and the plug's own clean-up after it already hold their receipt.
            if (EntryPlugDisposalR31.destroyed(level, entity.getUUID())) return;
            EntryPlugDisposalR31.recordOriginalLossR66(level, entity.getUUID(), variant, at);
        }
        else record(level, entity.getUUID(), kind, variant, at, reason.name());
        ProjectSeele.LOGGER.warn("R66 original {} {} of unit {} left the world ({}) at {}; recorded for the maintenance reset",
                kind, entity.getUUID(), variant, reason, at.toShortString(), new Throwable("removal path"));
    }

    public static DestroyedOriginalsR66 load(CompoundTag tag)
    {
        var data = new DestroyedOriginalsR66();
        for (Tag raw : tag.getList("Losses", Tag.TAG_COMPOUND))
        {
            var row = (CompoundTag) raw;
            if (!row.hasUUID("Id")) continue;
            data.losses.put(row.getUUID("Id"), new Loss(row.getString("Kind"), row.getInt("Variant"),
                    new BlockPos(row.getInt("X"), row.getInt("Y"), row.getInt("Z")), row.getLong("Time"), row.getString("Reason")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag)
    {
        tag.putInt("Version", 66);
        var rows = new ListTag();
        for (var entry : losses.entrySet())
        {
            var loss = entry.getValue();
            var row = new CompoundTag();
            row.putUUID("Id", entry.getKey());
            row.putString("Kind", loss.kind());
            row.putInt("Variant", loss.variant());
            row.putInt("X", loss.at().getX());
            row.putInt("Y", loss.at().getY());
            row.putInt("Z", loss.at().getZ());
            row.putLong("Time", loss.time());
            row.putString("Reason", loss.reason());
            rows.add(row);
        }
        tag.put("Losses", rows);
        return tag;
    }
}
