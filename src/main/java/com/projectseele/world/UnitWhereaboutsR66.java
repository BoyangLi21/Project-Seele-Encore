package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.TrainingPilotEntity;
import com.projectseele.entity.UNTransportEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/**
 * R66 (owner 2026-12-02): where the Units, their entry plugs, their pilots and the transports were last saved away
 * with a chunk. After the Yashima operation the player left the summit, the Units unloaded there, and the maintenance
 * reset could only answer "not loaded". The reset now loads these places for a while and tries again.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class UnitWhereaboutsR66 extends SavedData
{
    static final String NAME = "projectseele_unit_whereabouts_r66";
    /** Three Units with a plug and a pilot each, and the transports: a few dozen at most. */
    static final int MAX = 32;
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("seele_unit_whereabouts_r66", Comparator.comparingLong(ChunkPos::toLong), 600);

    private final LinkedHashMap<UUID, BlockPos> places = new LinkedHashMap<>();

    public static UnitWhereaboutsR66 get(ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(UnitWhereaboutsR66::load, UnitWhereaboutsR66::new, NAME);
    }

    static boolean tracked(Entity entity)
    {
        return entity instanceof EvaUnit01Entity || entity instanceof EntryPlugCarrierEntity
                || entity instanceof TrainingPilotEntity || entity instanceof UNTransportEntity;
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event)
    {
        if (!(event.getLevel() instanceof ServerLevel level) || !tracked(event.getEntity())) return;
        Entity entity = event.getEntity();
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) get(level).remember(entity.getUUID(), entity.blockPosition());
        else if (reason != null && reason.shouldDestroy()) get(level).forget(entity.getUUID());
    }

    void remember(UUID id, BlockPos at)
    {
        places.remove(id);
        places.put(id, at.immutable());
        while (places.size() > MAX) places.remove(places.keySet().iterator().next());
        setDirty();
    }

    void forget(UUID id)
    {
        if (places.remove(id) != null) setDirty();
    }

    Map<UUID, BlockPos> places()
    {
        return Collections.unmodifiableMap(places);
    }

    /**
     * Loads, for about thirty seconds, the chunks where remembered Units and their kit were saved away and are not
     * loaded now. Returns where it asked.
     */
    public static List<BlockPos> loadMissing(ServerLevel level)
    {
        List<BlockPos> asked = new ArrayList<>();
        for (var entry : get(level).places.entrySet())
        {
            if (level.getEntity(entry.getKey()) != null) continue;
            ChunkPos chunk = new ChunkPos(entry.getValue());
            level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk);
            asked.add(entry.getValue());
        }
        return asked;
    }

    /** The reset's own refusals that mean an original actor is not loaded (and loading it may let the reset through). */
    public static boolean notLoaded(String refusal)
    {
        return refusal != null && refusal.contains("加载") && !refusal.contains("正在加载");
    }

    public static UnitWhereaboutsR66 load(CompoundTag tag)
    {
        var data = new UnitWhereaboutsR66();
        for (Tag raw : tag.getList("Places", Tag.TAG_COMPOUND))
        {
            var row = (CompoundTag) raw;
            if (row.hasUUID("Id")) data.places.put(row.getUUID("Id"), new BlockPos(row.getInt("X"), row.getInt("Y"), row.getInt("Z")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag)
    {
        tag.putInt("Version", 66);
        var rows = new ListTag();
        for (var entry : places.entrySet())
        {
            var row = new CompoundTag();
            row.putUUID("Id", entry.getKey());
            row.putInt("X", entry.getValue().getX());
            row.putInt("Y", entry.getValue().getY());
            row.putInt("Z", entry.getValue().getZ());
            rows.add(row);
        }
        tag.put("Places", rows);
        return tag;
    }
}
