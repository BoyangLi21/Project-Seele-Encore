package com.projectseele.world;

import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.util.*;

/**
 * Explicit install receipt authorizes initial aircraft creation only once. R66 (owner 2026-12-04): a recorded aircraft
 * that is gone from the world is commissioned again at its pad; one that is merely parked out of the loaded area is not.
 */
@Mod.EventBusSubscriber(modid=ProjectSeele.MODID)
public final class NervAirportR21
{
    public static final class State extends SavedData
    {
        /** Not a UUID tag, so saves read by builds before R66 skip it. */
        static final String SEEN="seele_r66_seen";
        final Map<String,UUID> aircraft=new LinkedHashMap<>();
        final Map<String,Sighting> seen=new HashMap<>();

        static State load(CompoundTag tag)
        {
            var s=new State();
            for(String k:tag.getAllKeys())if(tag.hasUUID(k))s.aircraft.put(k,tag.getUUID(k));
            CompoundTag rows=tag.getCompound(SEEN);
            for(String k:rows.getAllKeys())
            {
                CompoundTag row=rows.getCompound(k);
                ResourceLocation dimension=ResourceLocation.tryParse(row.getString("Dim"));
                if(dimension==null)continue;
                String left=row.getString("Left");
                s.seen.put(k,new Sighting(ResourceKey.create(Registries.DIMENSION,dimension),
                        new BlockPos(row.getInt("X"),row.getInt("Y"),row.getInt("Z")),left.isEmpty()?null:left));
            }
            return s;
        }

        @Override public CompoundTag save(CompoundTag tag)
        {
            aircraft.forEach(tag::putUUID);
            var rows=new CompoundTag();
            seen.forEach((k,sighting)->
            {
                var row=new CompoundTag();
                row.putString("Dim",sighting.dimension().location().toString());
                row.putInt("X",sighting.at().getX());
                row.putInt("Y",sighting.at().getY());
                row.putInt("Z",sighting.at().getZ());
                if(sighting.left()!=null)row.putString("Left",sighting.left());
                rows.put(k,row);
            });
            if(!rows.isEmpty())tag.put(SEEN,rows);
            return tag;
        }

        String keyOf(UUID id)
        {
            for(var entry:aircraft.entrySet())if(entry.getValue().equals(id))return entry.getKey();
            return null;
        }

        void see(String key,ResourceKey<Level> dimension,BlockPos at,String left)
        {
            var sighting=new Sighting(dimension,at.immutable(),left);
            if(!sighting.equals(seen.put(key,sighting)))setDirty();
        }
    }

    /** Where a recorded aircraft was last seen loaded, and how it left the world if it did not just unload there. */
    record Sighting(ResourceKey<Level> dimension,BlockPos at,String left)
    {
        static final String DESTROYED="destroyed",WITH_PLAYER="with_player";
    }

    private static final String AIRPORT_TAG="seele_r21_nerv_aircraft";
    /**
     * A same-type aircraft this close to a pad keeps the pad from restoring. The closest two pads of one type are 26
     * blocks apart, so a neighbour on its own pad never counts.
     */
    static final double PAD_STAND=16;
    /** Consecutive 40-tick checks an aircraft must be gone before it is restored, so a passing state never counts. */
    static final int GONE_CHECKS=6;
    /** Game ticks before the same pad restores again, in case something at the pad keeps destroying its aircraft. */
    static final long RESTORE_COOLDOWN=6000;
    private static final Map<String,Integer> goneChecks=new HashMap<>();
    private static final Map<String,Long> restoredAt=new HashMap<>();
    private static final Set<String> restoreWarned=new HashSet<>();
    private static final String FIGHTER_TAG = "projectseele_nerv16";
    private static final Set<Entity> pendingFighters = Collections.newSetFromMap(new WeakHashMap<>());

    public static CompoundTag commissioningData(Entity aircraft) throws ReflectiveOperationException {
        var tag = aircraft.saveWithoutId(new CompoundTag());
        tag.putBoolean("GearUp", false);
        tag.putInt("Energy", ((Number)aircraft.getClass().getMethod("getMaxEnergy").invoke(aircraft)).intValue());
        // Missing health fields tell Superb Warfare to take each component's initial health from its definition.
        for (String part : new String[]{"Health", "TurretHealth", "LeftWheelHealth", "RightWheelHealth", "MainEngineHealth", "SubEngineHealth"})
            tag.remove(part);
        return tag;
    }

    public static void identifyFighter(Entity aircraft) {
        if (!com.projectseele.item.Nerv16BoxItem.AIRFRAME.equals(BuiltInRegistries.ENTITY_TYPE.getKey(aircraft.getType()))) return;
        if (!aircraft.getTags().contains(FIGHTER_TAG)) {
            if (!aircraft.hasCustomName()) aircraft.setCustomName(net.minecraft.network.chat.Component.translatable("entity.projectseele.nerv_16"));
            aircraft.addTag(FIGHTER_TAG);
        }
    }

    @SubscribeEvent public static void onAircraftLoaded(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        var entity = event.getEntity();
        if (!event.getLevel().isClientSide() && entity.getTags().contains(FIGHTER_TAG)
                && com.projectseele.item.Nerv16BoxItem.AIRFRAME.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())))
            pendingFighters.add(entity);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END || !net.minecraftforge.fml.ModList.get().isLoaded("superbwarfare"))return;
        pendingFighters.removeIf(aircraft -> {
            if (aircraft.isRemoved()) return true;
            if (aircraft.tickCount < 5) return false;
            tuneEngine(aircraft);
            if (!aircraft.getTags().contains(AMMUNITION_TAG)) stockAmmunition(aircraft);
            return true;
        });
        if(event.getServer().getTickCount()%40!=0)return;
        ServerLevel level=event.getServer().getLevel(FacilitySchemaV2.DIMENSION);if(level==null)return;
        var file=event.getServer().getWorldPath(LevelResource.ROOT).resolve("nerv_airport_r21.json");if(!Files.isRegularFile(file))return;
        State state=state(level);
        // R65 (owner's feedback 2, items 46 and 45): aircraft already standing in the world get their ammunition once,
        // when loaded; the J-16s get their engine every time they are loaded.
        Set<String> present=new HashSet<>();
        for(var placed:state.aircraft.entrySet())
        {
            Entity existing=find(event.getServer(),placed.getValue());
            if(existing==null)continue;
            present.add(placed.getKey());
            state.see(placed.getKey(),existing.level().dimension(),existing.blockPosition(),null);
            identifyFighter(existing);
            if(!existing.getTags().contains(AMMUNITION_TAG)&&stockAmmunition(existing))
                ProjectSeele.LOGGER.info("R65 NERV aircraft {} ammunition stocked",placed.getKey());
            tuneEngine(existing);
        }
        try
        {
            var plan=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for(var element:plan.getAsJsonArray("vehicles"))
            {
                var spec=element.getAsJsonObject();String key=spec.get("key").getAsString();var pos=spec.getAsJsonArray("position");
                BlockPos pad=BlockPos.containing(pos.get(0).getAsDouble(),pos.get(1).getAsDouble(),pos.get(2).getAsDouble());
                if(state.aircraft.containsKey(key))
                {
                    if(present.contains(key))goneChecks.remove(key);
                    else watchPad(level,state,spec,key,pad);
                    continue;
                }
                level.getChunk(pad);if(level.getBlockState(pad.below()).isAir())throw new IllegalStateException("Missing airport apron "+pad);
                Entity aircraft=commission(level,spec);
                state.aircraft.put(key,aircraft.getUUID());state.setDirty();ProjectSeele.LOGGER.info("R21 NERV AIRPORT aircraft {} {} {}",key,aircraft.getUUID(),aircraft.position());
            }
        }
        catch(Exception e){throw new IllegalStateException("R21 aircraft commissioning",e);}
    }

    static State state(ServerLevel level)
    {
        return level.getDataStorage().computeIfAbsent(State::load,State::new,"projectseele_nerv_airport_r21");
    }

    /** The same airframe as the first install: commissioning data, yaw, tags, name and ammunition. */
    private static Entity commission(ServerLevel level,com.google.gson.JsonObject spec) throws ReflectiveOperationException
    {
        var pos=spec.getAsJsonArray("position");
        var type=BuiltInRegistries.ENTITY_TYPE.get(new ResourceLocation(spec.get("id").getAsString()));Entity aircraft=type.create(level);
        if(aircraft==null)throw new IllegalStateException("Unavailable installed aircraft "+spec);
        CompoundTag tag=commissioningData(aircraft);
        tag.putFloat("ServerYaw",spec.get("yaw").getAsFloat());
        aircraft.load(tag);aircraft.moveTo(pos.get(0).getAsDouble(),pos.get(1).getAsDouble(),pos.get(2).getAsDouble(),spec.get("yaw").getAsFloat(),0);aircraft.addTag(AIRPORT_TAG);
        identifyFighter(aircraft);
        stockAmmunition(aircraft);
        if(!level.addFreshEntity(aircraft))throw new IllegalStateException("Aircraft creation rejected "+spec.get("key").getAsString());
        return aircraft;
    }

    /** A recorded aircraft can be in any dimension it was flown to. */
    private static Entity find(MinecraftServer server,UUID id)
    {
        for(ServerLevel level:server.getAllLevels())
        {
            Entity found=level.getEntity(id);
            if(found!=null)return found;
        }
        return null;
    }

    /**
     * R66: the pad of a recorded aircraft that is not loaded anywhere. The aircraft is restored once the pad has been
     * watched empty for GONE_CHECKS checks in a row and the aircraft cannot be standing unloaded somewhere: it was
     * destroyed, or last seen at this pad, or last seen at a place whose entities are loaded now. One that left with a
     * player who logged out waits for that player. Saves from before R66 have no sightings: an absent aircraft whose
     * pad is watched empty is taken as gone.
     */
    private static void watchPad(ServerLevel level,State state,com.google.gson.JsonObject spec,String key,BlockPos pad)
    {
        if(!gone(level,state,spec,key,pad))
        {
            goneChecks.remove(key);
            return;
        }
        if(goneChecks.merge(key,1,Integer::sum)<GONE_CHECKS)return;
        Long last=restoredAt.get(key);
        long now=level.getGameTime();
        if(last!=null&&now>=last&&now-last<RESTORE_COOLDOWN)return;
        goneChecks.remove(key);
        try
        {
            if(level.getBlockState(pad.below()).isAir())throw new IllegalStateException("Missing airport apron "+pad.toShortString());
            Entity aircraft=commission(level,spec);
            UUID lost=state.aircraft.put(key,aircraft.getUUID());
            String lastSeen=describe(state.seen.get(key));
            state.see(key,level.dimension(),aircraft.blockPosition(),null);
            state.setDirty();
            restoredAt.put(key,now);
            ProjectSeele.LOGGER.info("R66 NERV aircraft {} restored at {} as {} (lost {}, last seen {})",key,
                    aircraft.blockPosition().toShortString(),aircraft.getUUID(),lost,lastSeen);
        }
        catch(Exception failed)
        {
            restoredAt.put(key,now);
            if(restoreWarned.add(key))ProjectSeele.LOGGER.warn("R66 NERV aircraft {} could not be restored at {} ({}); retried every {} ticks",
                    key,pad.toShortString(),failed.toString(),RESTORE_COOLDOWN);
        }
    }

    private static boolean gone(ServerLevel level,State state,com.google.gson.JsonObject spec,String key,BlockPos pad)
    {
        AABB stand=new AABB(pad).inflate(PAD_STAND);
        if(!watched(level,stand))return false;
        var type=BuiltInRegistries.ENTITY_TYPE.get(new ResourceLocation(spec.get("id").getAsString()));
        if(!level.getEntities((Entity)null,stand,other->other.getType()==type).isEmpty())return false;
        Sighting last=state.seen.get(key);
        if(last==null||Sighting.DESTROYED.equals(last.left()))return true;
        if(Sighting.WITH_PLAYER.equals(last.left()))return false;
        if(last.dimension().equals(level.dimension())&&stand.contains(Vec3.atCenterOf(last.at())))return true;
        ServerLevel there=level.getServer().getLevel(last.dimension());
        return there!=null&&watched(there,new AABB(last.at()));
    }

    /** Every chunk the box touches has its entities loaded and ticking, so an aircraft standing in it would be found. */
    private static boolean watched(ServerLevel level,AABB box)
    {
        for(int x=Mth.floor(box.minX)>>4;x<=Mth.floor(box.maxX)>>4;x++)
            for(int z=Mth.floor(box.minZ)>>4;z<=Mth.floor(box.maxZ)>>4;z++)
                if(!level.areEntitiesLoaded(ChunkPos.asLong(x,z))||!level.isPositionEntityTicking(new BlockPos(x<<4,0,z<<4)))return false;
        return true;
    }

    private static String describe(Sighting sighting)
    {
        if(sighting==null)return "never (save from before R66)";
        return sighting.dimension().location()+" "+sighting.at().toShortString()+(sighting.left()==null?"":" "+sighting.left());
    }

    /** R66: how a recorded aircraft left the world; unloading with its chunk only moves its last sighting. */
    @SubscribeEvent public static void onAircraftLeft(EntityLeaveLevelEvent event)
    {
        Entity entity=event.getEntity();
        if(!(event.getLevel() instanceof ServerLevel left)||!entity.getTags().contains(AIRPORT_TAG))return;
        Entity.RemovalReason reason=entity.getRemovalReason();
        if(reason==null||reason==Entity.RemovalReason.CHANGED_DIMENSION)return;
        ServerLevel home=left.getServer().getLevel(FacilitySchemaV2.DIMENSION);
        if(home==null)return;
        State state=state(home);
        String key=state.keyOf(entity.getUUID());
        if(key==null)return;
        String how=reason.shouldDestroy()?Sighting.DESTROYED:reason==Entity.RemovalReason.UNLOADED_WITH_PLAYER?Sighting.WITH_PLAYER:null;
        state.see(key,left.dimension(),entity.blockPosition(),how);
        if(how!=null)ProjectSeele.LOGGER.info("R66 NERV aircraft {} left the world ({}) at {} {}",key,reason,
                left.dimension().location(),entity.blockPosition().toShortString());
    }

    @SubscribeEvent public static void onServerStopped(ServerStoppedEvent event)
    {
        goneChecks.clear();
        restoredAt.clear();
        restoreWarned.clear();
    }
    /**
     * R65 (owner's feedback 2, item 45): the NERV J-16s' own engine, through superbwarfare's per-vehicle override, so
     * one takes off within the GeoFront apron (27 blocks of roll instead of 108) and climbs the transport shaft even
     * without boost (thrust 0.047 x 1.5 against gravity 0.06). Against the mod's J-16: Increment 1 -> 2.5,
     * SpeedRate 1 -> 1.5, LiftSpeed 1 -> 1.5. The override replaces the whole block, so the rest is the mod's own.
     * J-16s elsewhere keep the mod's data.
     */
    static final String J16_ENGINE="{\"EngineInfo\":{\"EnergyCostRate\":256,\"Increment\":2.5,\"Decrement\":1,\"PitchSpeed\":1,\"YawSpeed\":1,"
        +"\"RollSpeed\":1,\"LiftSpeed\":1.5,\"SpeedRate\":1.5,\"GearRotateAngle\":85,\"EngineStartSound\":\"superbwarfare:a_10a_engine_start\",\"EngineSoundVolume\":0.8}}";
    private static final java.util.Set<Entity> TUNED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * superbwarfare reads a vehicle's engine block on its first move and keeps it, and applies the override only once
     * the vehicle is initialised; so the block is cleared, to be read again, once the J-16 has ticked, once a session.
     */
    static void tuneEngine(Entity aircraft)
    {
        if(aircraft.tickCount<5||TUNED.contains(aircraft)||!"superbwarfare:j_16".equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(aircraft.getType()))))return;
        try
        {
            if(!J16_ENGINE.equals(aircraft.getClass().getMethod("getOverride").invoke(aircraft)))
                aircraft.getClass().getMethod("setOverride",String.class).invoke(aircraft,J16_ENGINE);
            for(var method:aircraft.getClass().getMethods())
                if(method.getName().equals("setEngineInfo")&&method.getParameterCount()==1){method.invoke(aircraft,(Object)null);TUNED.add(aircraft);break;}
        }
        catch(ReflectiveOperationException|RuntimeException failed)
        {
            ProjectSeele.LOGGER.warn("R65 NERV J-16 {}: engine left as the mod has it ({})",aircraft.getUUID(),failed.toString());
        }
    }

    /** Marks an aircraft whose ammunition was stocked, so a box taken out of it is not put back again. */
    static final String AMMUNITION_TAG="seele_r65_ammunition";

    /**
     * One creative ammunition box in the aircraft's own hold: superbwarfare then counts every weapon's reserve as
     * endless (shells, rockets, missiles, flares), and magazines reload from it. The box was written into the save as
     * "Items", but a vehicle that already carries an "Inventory" (every saved one does) reads only that, so it was
     * never there. The hold is the vehicle's item handler; a full hold is left alone. The magazines are then loaded
     * from it, so the first sortie does not open with a reload (the J-16's missiles take 10 s).
     */
    private static final java.util.Set<java.util.UUID> HOLD_FULL_WARNED=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static boolean stockAmmunition(Entity aircraft)
    {
        var box=BuiltInRegistries.ITEM.get(new ResourceLocation("superbwarfare:creative_ammo_box"));
        var handler=aircraft.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        if(handler==null||box==net.minecraft.world.item.Items.AIR)return false;
        boolean held=false;
        for(int slot=0;!held&&slot<handler.getSlots();slot++)held=handler.getStackInSlot(slot).is(box);
        for(int slot=0;!held&&slot<handler.getSlots();slot++)
            held=handler.getStackInSlot(slot).isEmpty()&&handler.insertItem(slot,new ItemStack(box),false).isEmpty();
        if(!held){if(HOLD_FULL_WARNED.add(aircraft.getUUID()))ProjectSeele.LOGGER.warn("R65 NERV aircraft {} hold is full; no ammunition box added (retried quietly)",aircraft.getUUID());return false;}
        loadMagazines(aircraft);
        aircraft.addTag(AMMUNITION_TAG);
        return true;
    }

    /** superbwarfare is not on the compile path: its own (unobfuscated) methods are reached by name. */
    static void loadMagazines(Entity aircraft)
    {
        try
        {
            var guns=(java.util.Map<?,?>)aircraft.getClass().getMethod("getGunDataMap").invoke(aircraft);
            var modify=aircraft.getClass().getMethod("modifyGunData",String.class,java.util.function.Consumer.class);
            for(Object name:guns.keySet())
                modify.invoke(aircraft,name,(java.util.function.Consumer<Object>)gun->
                {
                    try{gun.getClass().getMethod("reloadAmmo",Entity.class,boolean.class).invoke(gun,aircraft,false);}
                    catch(ReflectiveOperationException failed){throw new IllegalStateException(failed);}
                });
        }
        catch(ReflectiveOperationException|RuntimeException failed)
        {
            ProjectSeele.LOGGER.warn("R65 NERV aircraft {}: magazines left as they were ({})",aircraft.getUUID(),failed.toString());
        }
    }

    private NervAirportR21(){}
}
