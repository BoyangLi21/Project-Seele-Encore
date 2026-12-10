package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Return orders outlive the battle record, disconnection and a server restart. */
@Mod.EventBusSubscriber(modid="projectseele")
public final class PilotReturnR39
{
    private static final TicketType<ChunkPos> TICKET=TicketType.create("seele_pilot_return_r39",Comparator.comparingLong(ChunkPos::toLong),100);
    private static final class Order
    {
        int variant,stalled;UUID unit,commander,pilot;BlockPos position;String stage="WALK";
        double closest=Double.MAX_VALUE;boolean requested,walkAfterBlockedPrepare;long nextAttempt;
        /** R66: the clear ground walked to before the aircraft is called (groundWalkR66), and whether that was decided. */
        Vec3 groundR66;boolean groundCheckedR66;long groundSinceR66;
    }
    public static final class State extends SavedData
    {
        final Map<Integer,Order> orders=new LinkedHashMap<>();
        static State load(CompoundTag tag)
        {
            State state=new State();
            for(var raw:tag.getList("Orders",Tag.TAG_COMPOUND))
            {
                var n=(CompoundTag)raw;if(!n.hasUUID("Unit")||!n.hasUUID("Commander"))continue;
                var o=new Order();o.variant=n.getInt("Variant");o.unit=n.getUUID("Unit");o.commander=n.getUUID("Commander");
                if(n.hasUUID("ActualPilotR45"))o.pilot=n.getUUID("ActualPilotR45");
                o.position=BlockPos.of(n.getLong("Position"));o.stage=n.getString("Stage");o.requested=n.getBoolean("Requested");
                o.stalled=n.getInt("Stalled");o.closest=n.contains("Closest")?n.getDouble("Closest"):Double.MAX_VALUE;
                o.walkAfterBlockedPrepare=n.getBoolean("R50WalkAfterBlockedPrepare");
                o.groundCheckedR66=n.getBoolean("R66GroundChecked");o.groundSinceR66=n.getLong("R66GroundSince");
                if(n.contains("R66GroundX"))o.groundR66=new Vec3(n.getDouble("R66GroundX"),n.getDouble("R66GroundY"),n.getDouble("R66GroundZ"));
                state.orders.put(o.variant,o);
            }
            return state;
        }
        @Override public CompoundTag save(CompoundTag tag)
        {
            var list=new ListTag();for(var o:orders.values())
            {
                var n=new CompoundTag();n.putInt("Variant",o.variant);n.putUUID("Unit",o.unit);n.putUUID("Commander",o.commander);
                n.putLong("Position",o.position.asLong());n.putString("Stage",o.stage);n.putBoolean("Requested",o.requested);
                n.putInt("Stalled",o.stalled);n.putDouble("Closest",o.closest);list.add(n);
                n.putBoolean("R50WalkAfterBlockedPrepare",o.walkAfterBlockedPrepare);
                n.putBoolean("R66GroundChecked",o.groundCheckedR66);n.putLong("R66GroundSince",o.groundSinceR66);
                if(o.groundR66!=null){n.putDouble("R66GroundX",o.groundR66.x);n.putDouble("R66GroundY",o.groundR66.y);n.putDouble("R66GroundZ",o.groundR66.z);}
                if(o.pilot!=null)n.putUUID("ActualPilotR45",o.pilot);
            }
            tag.put("Orders",list);return tag;
        }
    }
    public static State state(ServerLevel level)
    {return level.getDataStorage().computeIfAbsent(State::load,State::new,"projectseele_pilot_return_r39");}
    public static boolean controls(EvaUnit01Entity unit)
    {
        if(!(unit.level() instanceof ServerLevel level)||unit.isExperimentalUnit())return false;
        var o=state(level).orders.get(unit.getUnitVariant());
        return o!=null&&o.unit.equals(unit.getUUID())&&o.pilot!=null
                &&unit.getPilotEntity() instanceof TrainingPilotEntity pilot&&o.pilot.equals(pilot.getUUID());
    }
    public static boolean pending(ServerLevel level,int unit)
    {return state(level).orders.containsKey(unit);}
    /** A live original return order owns mechanical handoff after the battle record closes. */
    public static boolean ownsRecoveryR50(ServerLevel level,EvaUnit01Entity unit,UUID commander)
    {
        if(unit==null||commander==null||unit.level()!=level||!unit.isAlive()||unit.isExperimentalUnit()
                ||unit.getUnitVariant()<0||unit.getUnitVariant()>2)return false;
        int variant=unit.getUnitVariant();var order=state(level).orders.get(variant);
        var fleet=EvaFleetSavedData.get(level.getServer()).entry(variant).orElse(null);
        if(order==null||order.variant!=variant||!unit.getUUID().equals(order.unit)||!commander.equals(order.commander)
                ||order.pilot==null||!Set.of("WALK","AIR","DOCK","R52_ACTUAL_RECOVERY",GROUND_WALK_R66).contains(order.stage)
                ||fleet==null||!unit.getUUID().equals(fleet.canonicalId())||fleet.phase()!=EvaFleetSavedData.Phase.DEPLOYED)return false;
        if(!(unit.getPilotEntity() instanceof TrainingPilotEntity pilot)||!pilot.isAlive()||pilot.level()!=level
                ||pilot.getAssignedVariant()!=variant||!order.pilot.equals(pilot.getUUID())
                ||!(pilot.getVehicle() instanceof EntryPlugCarrierEntity plug)||!plug.isAlive()
                ||!plug.getUUID().equals(fleet.entryPlugId())||plug.getLinkedEva()!=unit||plug.getFirstPassenger()!=pilot)return false;
        var campaign=TvCampaignSavedData.get(level);
        return campaign.active.isEmpty()||!campaign.sorties.containsKey(variant)
                ||Set.of("combat_victory","failure","cancel").contains(campaign.phase);
    }
    public static void enqueue(ServerLevel level,Collection<TvCampaignSavedData.Sortie> sorties)
    {
        var state=state(level);
        // R66: called back from a fight that was not won, an NPC pilot answers with its own retreat line.
        var campaign=TvCampaignSavedData.get(level);
        boolean retreat=!campaign.targetDeathConfirmedR45&&Set.of("approach","combat","failure").contains(campaign.phase);
        for(var sortie:sorties)
        {
            if(!sortie.npc||sortie.unit>2)continue;
            var entry=EvaFleetSavedData.get(level.getServer()).entry(sortie.unit).orElse(null);
            if(entry==null||sortie.eva==null||!entry.canonicalId().equals(sortie.eva)||sortie.pilotR45==null)continue;
            var o=new Order();o.variant=sortie.unit;o.unit=entry.canonicalId();o.commander=sortie.commander;o.pilot=sortie.pilotR45;
            var unit=ServiceAircraftR32.payload(level,o.unit);
            if(NervRouteRuntimeR52.claimed(level)&&unit==null&&sortie.position==null)continue;
            o.position=unit!=null?unit.blockPosition():sortie.position!=null?sortie.position:BlockPos.containing(NervAirLiftR30.head(level,o.variant));
            state.orders.put(o.variant,o);
            if(!retreat||!CombatVoiceR66.pilotRetreat(level,o.commander,o.variant))radio(level,o,"mission_return");
        }
        state.setDirty();
    }
    private static void radio(ServerLevel level,Order order,String topic)
    {
        var owner=level.getServer().getPlayerList().getPlayer(order.commander);
        if(owner!=null)NervStaffDialogue.say(owner,TrainingPilotEntity.pilotName(order.variant)+" · 驾驶员通信",StaffDialogueCatalogR24.next(owner,PilotRadioR28.profile(order.variant),"technician",topic));
    }
    private static void retain(ServerLevel level,BlockPos point)
    {var c=new ChunkPos(point);level.getChunkSource().addRegionTicket(TICKET,c,3,c);}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END)return;
        var level=event.getServer().getLevel(FacilitySchemaV2.DIMENSION);if(level==null)return;
        var state=state(level);if(state.orders.isEmpty())return;level.resetEmptyTime();
        for(var order:List.copyOf(state.orders.values()))tickOrder(level,state,order);
    }
    private static void tickOrder(ServerLevel level,State state,Order order)
    {
        var receipt=EvaFleetSavedData.get(level.getServer()).entry(order.variant).orElse(null);
        if(receipt==null||!receipt.canonicalId().equals(order.unit))
        {state.orders.remove(order.variant);state.setDirty();return;}
        if(StaffRecoveryR47.pending(level,order.variant))return;
        retain(level,order.position);EvaLogisticsDirector.loadControlTarget(level,order.variant);
        var unit=ServiceAircraftR32.payload(level,order.unit);if(unit==null)return;
        var campaign=TvCampaignSavedData.get(level);
        if(!campaign.active.isEmpty()&&campaign.sorties.containsKey(order.variant)
                &&!Set.of("combat_victory","failure","cancel").contains(campaign.phase))
        {unit.stopAutonomousR30();state.orders.remove(order.variant);state.setDirty();return;}
        order.position=unit.blockPosition();state.setDirty();
        if(receipt.phase()==EvaFleetSavedData.Phase.PARKED)
        {
            unit.stopAutonomousR30();
            if(level.getGameTime()<order.nextAttempt)return;
            order.nextAttempt=level.getGameTime()+20;
            if(TrainingPilotDirector.stop(level,order.variant)<=0)
            {
                if(!order.stage.equals("PILOT_EXIT_WAIT")){order.stage="PILOT_EXIT_WAIT";state.setDirty();}
                return;
            }
            var originalPilot=TrainingPilotDirector.existingPilotR45(level,order.variant);
            if(originalPilot==null||order.pilot==null||!order.pilot.equals(originalPilot.getUUID())
                    ||!TrainingPilotDirector.atOriginalStandbyR47(level,order.variant))
            {
                if(!order.stage.equals("PILOT_RETURN_WALK")){order.stage="PILOT_RETURN_WALK";state.setDirty();}
                return;
            }
            radio(level,order,"back_in_bay");state.orders.remove(order.variant);state.setDirty();return;
        }
        if(receipt.phase()!=EvaFleetSavedData.Phase.DEPLOYED||unit.isFirstBattleActive()||unit.isLaunchSequenceActive()||unit.isBerserk())
        {unit.stopAutonomousR30();return;}
        if(!(unit.getPilotEntity() instanceof TrainingPilotEntity pilot))
        {unit.stopAutonomousR30();state.orders.remove(order.variant);return;}
        if(order.pilot==null||!order.pilot.equals(pilot.getUUID()))
        {unit.stopAutonomousR30();if(!order.stage.equals("IDENTITY_HOLD")){order.stage="IDENTITY_HOLD";state.setDirty();}return;}
        if(NervAirLiftR30.ownsMotion(unit)){unit.stopAutonomousR30();return;}
        String yielded=NervAirLiftR30.yieldBlockedPrepareToGroundR50(level,unit,order.commander,true);
        // A real return order also supersedes its own old unstarted sortie
        // request. The helper still checks its exact false-returning identity.
        if(yielded.isEmpty())yielded=NervAirLiftR30.yieldBlockedPrepareToGroundR50(level,unit,order.commander,false);
        if(!yielded.isEmpty())
        {
            order.stage="WALK";order.walkAfterBlockedPrepare=true;order.stalled=0;order.closest=Double.MAX_VALUE;
            order.nextAttempt=level.getGameTime()+100;state.setDirty();
        }
        if(order.walkAfterBlockedPrepare&&level.getGameTime()>=order.nextAttempt)
        {
            order.nextAttempt=level.getGameTime()+100;
            if(TransportClearanceR30.pickupProblem(level,unit).isEmpty())
            {order.walkAfterBlockedPrepare=false;order.stage="WALK";order.stalled=0;state.setDirty();}
        }
        if(NervRouteRuntimeR52.claimed(level))
        {
            if(groundWalkR66(level,state,order,unit,pilot))return;
            unit.stopAutonomousR30();if(level.getGameTime()<order.nextAttempt)return;order.nextAttempt=level.getGameTime()+20;
            if(!NervAirTransportRuntimeR52.pending(level,unit)){var ground=NervRouteRuntimeR52.recover(level,order.variant);if(!ground.accepted())NervAirTransportRuntimeR52.requestPilotReturn(level,unit,order.commander);}
            order.stage="R52_ACTUAL_RECOVERY";state.setDirty();return;
        }
        Vec3 head=NervAirLiftR30.head(level,order.variant),delta=head.subtract(unit.position());
        double distance=delta.horizontalDistance();
        if((distance<1.5&&Math.abs(delta.y)<8)||NervAirLiftR30.waitingAtHead(unit))
        {
            unit.stopAutonomousR30();
            if(level.getGameTime()<order.nextAttempt)return;order.nextAttempt=level.getGameTime()+20;
            var result=EvaLogisticsDirector.requestRecovery(level,order.variant);
            if(result.accepted()){order.stage="DOCK";ProjectSeele.LOGGER.info("R39 NPC recovery accepted variant={} unit={}",order.variant,order.unit);}
            return;
        }
        if(distance<order.closest-1){order.closest=distance;order.stalled=0;}else order.stalled++;
        boolean air=EvaShutdownR30.disabled(unit)||unit.isPowerDepleted()
                ||!order.walkAfterBlockedPrepare&&(order.stage.equals("AIR")||distance>640||Math.abs(delta.y)>16||order.stalled>240);
        if(air)
        {
            unit.stopAutonomousR30();order.stage="AIR";
            if(!order.requested)
            {
                radio(level,order,"pickup_request");
                order.requested=true;
            }
            if(level.getGameTime()>=order.nextAttempt)
            {order.nextAttempt=level.getGameTime()+100;NervAirLiftR30.requestPilotReturnR39(level,unit,order.commander);}
            return;
        }
        unit.settleAutonomousAttackR30(pilot);unit.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_FISTS);
        Vec3 desired=delta.multiply(1,0,1).normalize(),steer=Vec3.ZERO;
        for(int angle:new int[]{0,20,-20,45,-45,70,-70})
        {
            Vec3 candidate=desired.yRot((float)Math.toRadians(angle)),step=candidate.scale(Math.min(3,distance));
            retain(level,BlockPos.containing(unit.position().add(step.scale(8))));
            if(CombatSpacingR32.clip(unit,step).horizontalDistanceSqr()<step.horizontalDistanceSqr()*.9)continue;
            if(!level.noCollision(unit,unit.getBoundingBox().deflate(.12).move(step).move(0,.5,0)))continue;
            Vec3 next=unit.position().add(step);
            if(!level.getBlockCollisions(unit,new AABB(next.x-3,next.y-3,next.z-3,next.x+3,next.y+.05,next.z+3)).iterator().hasNext())continue;
            steer=candidate.scale(Math.min(1,distance/8));break;
        }
        unit.autonomousDriveR30(pilot,steer,unit.position().add(desired.scale(30)).add(0,45,0),distance>45);
    }
    private static final String GROUND_WALK_R66="R66_GROUND_WALK";
    /**
     * R66: before an NPC-piloted Unit calls its aircraft, it walks off a tower top, a roof or holed ground to the nearest
     * spot where its soles bear on level ground (PickupGroundR66). The aircraft takes a Unit where it stands: Unit-00 was
     * taken perched on a 7x7 tower top 22 blocks above the street. True while the walk drives the Unit; bounded to 30 s, or
     * 10 s without getting closer, after which the Unit is taken where it stands. Decided once per order.
     */
    private static boolean groundWalkR66(ServerLevel level,State state,Order order,EvaUnit01Entity unit,TrainingPilotEntity pilot)
    {
        if(order.groundCheckedR66||order.stage.equals("R52_ACTUAL_RECOVERY")||NervAirTransportRuntimeR52.pending(level,unit))return false;
        long now=level.getGameTime();
        if(order.groundR66==null)
        {
            if(order.groundSinceR66==0){order.groundSinceR66=now;state.setDirty();}
            // A Unit still coming down from a blow or a jump is judged where it lands.
            if(!unit.onGround()&&now-order.groundSinceR66<40)return true;
            order.groundCheckedR66=true;state.setDirty();
            if(!unit.onGround()||!unit.isPoweredOn()||unit.isPowerDepleted()||unit.isNervLogisticsLocked()
                    ||NervRouteRuntimeR52.atRecoveryPortR54(level,order.variant))return false;
            var ground=groundR66(level);var here=PickupGroundR66.assess(ground,unit.getX(),unit.getY(),unit.getZ());
            if(here.good())return false;
            var spot=PickupGroundR66.find(ground,at->level.noCollision(unit,unit.getBoundingBox().move(at.subtract(unit.position()))),unit.getX(),unit.getY(),unit.getZ());
            if(spot==null)
            {
                ProjectSeele.LOGGER.info("R66 recovery walk: unit {} at {} has {}; no clear level ground within {} blocks, taken where it stands",
                        order.variant,unit.blockPosition().toShortString(),here.describe(),PickupGroundR66.SEARCH_MOST);
                return false;
            }
            order.groundR66=spot;order.groundCheckedR66=false;order.groundSinceR66=now;order.stage=GROUND_WALK_R66;
            order.closest=Double.MAX_VALUE;order.stalled=0;state.setDirty();
            ProjectSeele.LOGGER.info("R66 recovery walk: unit {} at {} has {}; walks to {} before its aircraft is called",
                    order.variant,unit.blockPosition().toShortString(),here.describe(),BlockPos.containing(spot).toShortString());
        }
        double distance=order.groundR66.subtract(unit.position()).horizontalDistance();
        if(distance<order.closest-1){order.closest=distance;order.stalled=0;}else order.stalled++;
        boolean arrived=distance<=1.5&&unit.onGround(),gaveUp=now-order.groundSinceR66>600||order.stalled>200;
        if(arrived||gaveUp||!unit.isPoweredOn()||unit.isNervLogisticsLocked())
        {
            unit.stopAutonomousR30();
            ProjectSeele.LOGGER.info("R66 recovery walk: unit {} {} at {} ({}); its aircraft is called",order.variant,arrived?"arrived":"stopped short",
                    unit.blockPosition().toShortString(),PickupGroundR66.assess(groundR66(level),unit.getX(),unit.getY(),unit.getZ()).describe());
            // The gait settles before the pickup captures the standing pose.
            order.groundR66=null;order.groundCheckedR66=true;order.stage="WALK";order.nextAttempt=now+30;state.setDirty();return false;
        }
        unit.settleAutonomousAttackR30(pilot);unit.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_FISTS);
        NervPilotCombatR30.walkToR66(unit,pilot,order.groundR66);
        return true;
    }
    private record ColumnR66(int x,int z,double y){}
    /**
     * R66: the loaded world as PickupGroundR66 reads it; unloaded columns bear nothing and have no surface. One reading per
     * column and height: the search's squares overlap, and it runs once in a tick.
     */
    static PickupGroundR66.Ground groundR66(ServerLevel level)
    {
        var read=new HashMap<ColumnR66,Double>();
        return new PickupGroundR66.Ground()
        {
            @Override public double bearing(int x,int z,double y)
            {return read.computeIfAbsent(new ColumnR66(x,z,y),c->measure(x,z,y));}
            private double measure(int x,int z,double y)
            {
                if(level.getChunkSource().getChunkNow(x>>4,z>>4)==null
                        ||level.getBlockCollisions(null,new AABB(x+.05,y+1.1,z+.05,x+.95,y+3,z+.95)).iterator().hasNext())return Double.NaN;
                double top=Double.NaN;
                for(var shape:level.getBlockCollisions(null,new AABB(x+.05,y-1.05,z+.05,x+.95,y+.05,z+.95)))
                    if(!shape.isEmpty())top=Double.isNaN(top)?shape.max(net.minecraft.core.Direction.Axis.Y):Math.max(top,shape.max(net.minecraft.core.Direction.Axis.Y));
                return top;
            }
            @Override public double surface(int x,int z)
            {
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);if(chunk==null)return Double.NaN;
                int top=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
                var pos=new BlockPos(x,top,z);var shape=chunk.getBlockState(pos).getCollisionShape(level,pos);
                return shape.isEmpty()?top+1:top+shape.max(net.minecraft.core.Direction.Axis.Y);
            }
        };
    }
    private PilotReturnR39() {}
}
