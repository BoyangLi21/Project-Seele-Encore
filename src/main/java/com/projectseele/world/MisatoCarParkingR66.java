package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.MisatoCarR66;
import com.projectseele.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Owner 12-09: Misato's Alpine stands in the car park under Comfort 17. It is put there once per world, the first
 * time the bay's chunk is loaded with its entities; after that it is the player's to drive (or wreck) like any
 * Superb Warfare vehicle. Nothing happens without Superb Warfare.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class MisatoCarParkingR66
{
    /**
     * The bay's middle on its asphalt (batch 810: bay lines x -11 and -7, z 771..778, floor y 136), and the way the
     * car faces: reversed in, nose to the north and the lot's lane (Minecraft yaw 180).
     */
    static final double BAY_X = -8.5D, BAY_Y = 137.0D, BAY_Z = 775.0D;
    static final float BAY_YAW = 180.0F;
    private static final String DATA = "projectseele_misato_car_r66";
    private static boolean blockedLogged;

    private MisatoCarParkingR66() {}

    public static final class State extends SavedData
    {
        boolean parked;

        static State load(CompoundTag tag)
        {
            State state = new State();
            state.parked = tag.getBoolean("Parked");
            return state;
        }

        @Override
        public CompoundTag save(CompoundTag tag)
        {
            tag.putBoolean("Parked", parked);
            return tag;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || ModEntities.MISATO_CAR_R66 == null || event.getServer().getTickCount() % 40 != 0) return;
        ServerLevel level = event.getServer().getLevel(FacilitySchemaV2.DIMENSION);
        if (level == null) return;
        State state = level.getDataStorage().computeIfAbsent(State::load, State::new, DATA);
        if (state.parked) return;
        BlockPos bay = BlockPos.containing(BAY_X, BAY_Y, BAY_Z);
        if (!level.isLoaded(bay) || !level.areEntitiesLoaded(ChunkPos.asLong(bay))) return;
        AABB around = new AABB(bay).inflate(6);
        if (!level.getEntities(ModEntities.MISATO_CAR_R66.get(), around, e -> true).isEmpty())
        {
            ProjectSeele.LOGGER.info("Misato's car: one already stands under Comfort 17");
            state.parked = true;
            state.setDirty();
            return;
        }
        Entity car = ModEntities.MISATO_CAR_R66.get().create(level);
        if (car == null) return;
        car.moveTo(BAY_X, BAY_Y, BAY_Z, BAY_YAW, 0);
        // The car park is being rebuilt (Codex, 12-09); until a world has a clear bay the car waits instead of
        // standing in trees or a wall.
        if (!level.noCollision(car))
        {
            if (!blockedLogged) ProjectSeele.LOGGER.info("Misato's car: the bay under Comfort 17 is not clear; it is not parked yet");
            blockedLogged = true;
            return;
        }
        state.parked = true;
        state.setDirty();
        MisatoCarR66.charge(car);
        level.addFreshEntity(car);
        ProjectSeele.LOGGER.info("Misato's car parked under Comfort 17 at {} {} {}", BAY_X, BAY_Y, BAY_Z);
    }
}
