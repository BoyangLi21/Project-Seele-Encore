package com.projectseele.entity;

import java.lang.reflect.Constructor;

import com.projectseele.ProjectSeele;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

/**
 * Misato's Alpine A310 as a Superb Warfare vehicle. The car is Superb Warfare's own data-driven VehicleEntity (as its
 * LAV-150 is), so driving, seats, damage, fuel and the HUD are Superb Warfare's; its numbers are in
 * data/projectseele/sbw/vehicles/misato_alpine.json. Superb Warfare is optional at build time, so the class is reached
 * through reflection and the car exists only when that mod is installed.
 */
public final class MisatoCarR66
{
    public static final String ID = "misato_alpine";
    public static final boolean AVAILABLE = ModList.get() != null && ModList.get().isLoaded("superbwarfare");
    private static final String VEHICLE = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    private static Constructor<?> constructor;

    private MisatoCarR66() {}

    public static Entity create(EntityType<Entity> type, Level level)
    {
        try
        {
            if (constructor == null)
                constructor = Class.forName(VEHICLE, true, MisatoCarR66.class.getClassLoader()).getConstructor(EntityType.class, Level.class);
            return (Entity) constructor.newInstance(type, level);
        }
        catch (ReflectiveOperationException | LinkageError error)
        {
            ProjectSeele.LOGGER.error("Misato's car: Superb Warfare's VehicleEntity could not be made", error);
            return null;
        }
    }

    /** Superb Warfare vehicles start with an empty battery; Misato's car is handed over charged. */
    public static void charge(Entity car)
    {
        try
        {
            int max = (int) car.getClass().getMethod("getMaxEnergy").invoke(car);
            car.getClass().getMethod("setEnergy", int.class).invoke(car, max);
        }
        catch (ReflectiveOperationException | LinkageError error)
        {
            ProjectSeele.LOGGER.warn("Misato's car: could not charge it", error);
        }
    }
}
