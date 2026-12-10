package com.projectseele.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import com.projectseele.entity.SbwStaticShapesR24;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;

/** Avoid reloading identical, unticked remote copies of SBW vehicles (the over-range sync sends them every tick). */
public final class SbwPhantomLoadR24
{
    private static final boolean DISABLED=Boolean.getBoolean("projectseele.vanillaPhantomLoads");
    private record Entry(CompoundTag tag,int tick,long expires){}
    private static final WeakHashMap<Entity,Entry> previous=new WeakHashMap<>();
    /** The remote copy whose identical state was just left as it was (render thread only). */
    private static Entity unchanged;
    private static final MethodHandle GUN_DATA;

    static
    {
        MethodHandle gunData=null;
        try
        {
            gunData=MethodHandles.publicLookup().findVirtual(Class.forName("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity"),
                    "getGunDataMap",MethodType.methodType(Map.class));
        }
        catch(ReflectiveOperationException|LinkageError absent){gunData=null;}
        GUN_DATA=gunData;
    }

    public static void load(Entity entity,CompoundTag tag)
    {
        unchanged=null;
        if(DISABLED||!SbwStaticShapesR24.vehicle(entity)||!entity.level().isClientSide||entity.level().getEntity(entity.getId())==entity)
        {entity.load(tag);return;}
        Entry old=previous.get(entity);boolean equal=old!=null&&tag.equals(old.tag);
        long now=System.nanoTime();
        // R66: any unticked remote copy, not only the UN fleet's: in Tokyo-3 the copies SBW keeps synchronising are
        // other vehicles. Reloading an identical tag changes nothing, and SBW sets the copy's place and turn from the
        // message itself after the load.
        if(equal&&entity.tickCount==old.tick&&now<old.expires&&entity.isAlive()&&!entity.isVehicle()&&!entity.isPassenger())
        {unchanged=entity;return;}
        entity.load(tag);
        previous.put(entity,new Entry(tag.copy(),entity.tickCount,now+1_000_000_000L));
    }

    /**
     * R66: SBW then copies each gun's ammunition out of the same message into the copy, asking the vehicle for its
     * gun table once per gun; the table is rebuilt from the vehicle's JSON data on every call. Over-range copies are
     * synchronised every tick, and that rebuilding took about a ninth of the render thread whatever the view distance.
     * For a copy whose state was identical (and so left as it was) the ammunition is identical too: an empty table
     * makes SBW skip it.
     */
    public static Map<?,?> gunData(Object vehicle)
    {
        if(vehicle==unchanged&&vehicle!=null)return Map.of();
        try{return (Map<?,?>)GUN_DATA.invoke(vehicle);}
        catch(RuntimeException|Error failure){throw failure;}
        catch(Throwable failure){throw new IllegalStateException("SBW gun table",failure);}
    }
    private SbwPhantomLoadR24(){}
}
