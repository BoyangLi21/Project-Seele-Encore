package com.projectseele.world;

import net.minecraft.network.chat.Component;
import com.projectseele.entity.*;
import com.projectseele.event.TvCampaignDirector;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Tactical intent only: native travel, the real capsule and the same contact/ballistics code as a human pilot. */
@Mod.EventBusSubscriber(modid="projectseele")
public final class NervPilotCombatR30
{
    private static final TicketType<ChunkPos> TICKET=TicketType.create("nerv_pilot_combat_r30",Comparator.comparingLong(ChunkPos::toLong),100);
    private static final Map<EvaUnit01Entity,Brain> BRAINS=new WeakHashMap<>();
    private static final class Brain
    {
        int age,retreat,gunTicks,stuck;long nextOrder,nextSteer,nextRadio;float health=-1;
        Vec3 steer=Vec3.ZERO;String tactic="",spokenTopic="",held="";UUID station;
    }
    public static boolean controls(EvaUnit01Entity e)
    {
        if(e.level() instanceof ServerLevel level&&StaffRecoveryR47.pending(level,e.getUnitVariant()))return false;
        if(PilotReturnR39.controls(e))return true;
        if(!(e.level() instanceof ServerLevel l)||e.isExperimentalUnit())return false;var d=TvCampaignSavedData.get(l);
        var sortie=d.sorties.get(e.getUnitVariant());
        return sortie!=null&&sortie.npc&&!AutoSortieR32.missionToken(l).isEmpty()
                &&e==TvSortiesR32.assignedUnit(l,sortie)&&e.getPilotEntity() instanceof TrainingPilotEntity pilot
                &&sortie.pilotR45!=null&&sortie.pilotR45.equals(pilot.getUUID())&&pilot.getAssignedVariant()==sortie.unit;
    }
    private static void retain(ServerLevel l,BlockPos p)
    {
        var c=new ChunkPos(p);
        // The ticket loads asynchronously; callers already wait for the original actor.
        l.getChunkSource().addRegionTicket(TICKET,c,3,c);
    }
    private static NervStaffEntity officer(ServerLevel l,String skin)
    {
        var post=NervStaffDirector.roster(l).stream().filter(p->p.skin().equals(skin)).findFirst().orElse(null);if(post==null)return null;
        retain(l,post.feet());var id=NervStaffSavedData.get(l).identity(post.id());return id!=null&&l.getEntity(id) instanceof NervStaffEntity npc?npc:null;
    }
    private static void say(ServerPlayer commander,TrainingPilotEntity pilot,Brain b,String topic)
    {
        if(!topic.equals(b.tactic))com.projectseele.ProjectSeele.LOGGER.debug("NERV NPC {} tactic {}",pilot.getName().getString(),topic);
        b.tactic=topic;
        var d=TvCampaignSavedData.get((ServerLevel)pilot.level());
        String tacticKey=switch(topic)
        {
            case "weapon_approach" -> "ops.projectseele.pilot.en_route_to_the_weapons_silo";
            case "weapon_acquired" -> "ops.projectseele.pilot.equipment_received";
            case "enroute" -> "ops.projectseele.pilot.en_route_to_the_interception_zone";
            case "evade" -> "ops.projectseele.pilot.evading_the_angel_s_attack";
            case "ranged" -> "ops.projectseele.pilot.firing_from_range";
            case "close_in" -> "ops.projectseele.pilot.closing_on_the_target";
            case "melee" -> "ops.projectseele.pilot.engaged_at_close_range";
            case "finale_spacing" -> "ops.projectseele.pilot.steady_the_unit_and_keep_the_target_ahead";
            default -> "ops.projectseele.pilot.maintain_contact";
        };
        String status=OperationText.format("ops.projectseele.un.unit_reply",
                StaffDialogueCatalogR24.speaker(pilot.getName().getString()), Component.translatable(tacticKey));
        if(!status.equals(d.notice)){d.notice=status;d.setDirty();}
        if(commander==null||commander.level().getGameTime()<b.nextRadio||b.spokenTopic.equals(topic))return;
        b.nextRadio=commander.level().getGameTime()+160;b.spokenTopic=topic;
        NervStaffDialogue.say(commander,pilot.getName().getString()+" · 驾驶员通信",StaffDialogueCatalogR24.next(commander,PilotRadioR28.profile(pilot.getAssignedVariant()),"technician",topic));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.START)return;var l=event.getServer().getLevel(FacilitySchemaV2.DIMENSION);if(l==null)return;
        var d=TvCampaignSavedData.get(l);
        for(var entry:new ArrayList<>(BRAINS.entrySet()))if(entry.getKey().isRemoved()||AutoSortieR32.missionToken(l).isEmpty()||!d.sorties.containsKey(entry.getKey().getUnitVariant())||!d.sorties.get(entry.getKey().getUnitVariant()).npc)
        {entry.getKey().stopAutonomousR30();BRAINS.remove(entry.getKey());}
        if(d.active.isEmpty()||Set.of("cancel","failure","alert","combat_victory","episode_archived").contains(d.phase)||d.targetDeathConfirmedR45)return;
        for(var sortie:List.copyOf(d.sorties.values()))if(sortie.npc)tickUnit(l,d,sortie);
    }
    /** R66: why each NPC unit is standing still, logged when it changes (Rei and Shinji stood silent at the exits). */
    private static final java.util.Map<Integer,String> WHY_R66=new java.util.HashMap<>();
    private static void whyR66(TvCampaignSavedData.Sortie sortie,String reason)
    {if(!reason.equals(WHY_R66.put(sortie.unit,reason)))com.projectseele.ProjectSeele.LOGGER.info("NERV NPC unit {} {}",sortie.unit,reason);}
    private static void tickUnit(ServerLevel l,TvCampaignSavedData d,TvCampaignSavedData.Sortie sortie)
    {
        var owner=l.getServer().getPlayerList().getPlayer(sortie.commander);
        var eva=TvSortiesR32.assignedUnit(l,sortie);
        if(eva==null){whyR66(sortie,"unit not loaded");EvaLogisticsDirector.loadControlTarget(l,sortie.unit);return;}
        if(owner==null||owner.level()!=l){whyR66(sortie,"commander offline or elsewhere");eva.stopAutonomousR30();return;}
        if(StaffRecoveryR47.pending(l,sortie.unit)){whyR66(sortie,"staff recovery pending");eva.stopAutonomousR30();return;}
        if(d.phase.equals("failure")){TvEncounterRulesR45.stopEquipment(l,d);eva.stopAutonomousR30();return;}
        retain(l,eva.blockPosition());var b=BRAINS.computeIfAbsent(eva,key->new Brain());b.age++;
        String phase=EvaLogisticsDirector.status(l,sortie.unit).phase();
        if(!phase.equals("DEPLOYED"))
        {
            whyR66(sortie,"logistics phase "+phase);eva.stopAutonomousR30();if(l.getGameTime()<b.nextOrder)return;b.nextOrder=l.getGameTime()+100;
            // Its parked readback gave up before the bay had loaded: read it again, or the pilot is never sent (R64).
            if(phase.equals("SERVICE_HOLD"))NervRouteRuntimeR52.retryParkedReadbackR64(l,sortie.unit);
            if(phase.equals("PARKED"))
            {
                if(d.active.equals("ramiel"))TvYashimaArrivalR50.recovered(eva);
                TrainingPilotDirector.retainOriginalPilotR47(l,sortie.unit);
                var pilot=TrainingPilotDirector.existingPilotR45(l,sortie.unit);
                if(pilot==null){d.notice="正在接收原驾驶员的待命信号，机体保持原位。";return;}
                if(sortie.pilotR45==null){sortie.pilotR45=pilot.getUUID();d.setDirty();}
                if(!sortie.pilotR45.equals(pilot.getUUID())){d.notice="驾驶员身份与本次编成不符，未重新派遣。";return;}
                if(EvaShutdownR30.wreck(eva)||eva.getHealth()<=0||EvaBayRepairR33.active(eva))
                {d.notice="原机体仍有损毁或检修，驾驶员保持待命，等待真实整备完成。";return;}
                var tag=eva.getPersistentData();
                // A parked unit has no live lease; the accepted sortie's
                // commander replaces any stamp from an earlier session.
                if(!NervStaffDialogue.authorized(owner)
                        ||AutoSortieR32.cancellationCurrentR45(tag.getBoolean("R32AutoCancelled"),tag.getString("R43AutoMission"),AutoSortieR32.missionToken(l)))
                {d.notice="原机体出击许可已取消或指挥权已变化，未追加登机指令。";return;}
                // dispatchRequested is an accepted-order receipt, not a permanent
                // ban on restoring this original walking route after a reload/hold.
                var result=TrainingPilotDirector.start(l,sortie.unit);
                if(result.accepted())AutoSortieR32.assignCommander(eva,owner);
                sortie.dispatchRequested=result.accepted();d.notice=result.message();d.setDirty();
            }
            return;
        }
        if(EvaShutdownR30.disabled(eva)){eva.stopAutonomousR30();d.notice="机体已关机。司令，可以通过运输部门请求回收。";return;}
        if(!(eva.getPilotEntity() instanceof TrainingPilotEntity pilot)||sortie.pilotR45==null||!sortie.pilotR45.equals(pilot.getUUID()))
        {whyR66(sortie,"pilot "+(eva.getPilotEntity()==null?"none":eva.getPilotEntity().getClass().getSimpleName()+" "+eva.getPilotEntity().getUUID())+" is not the sortie pilot "+sortie.pilotR45);eva.stopAutonomousR30();return;}
        if(eva.isFirstBattleActive()||eva.isLaunchSequenceActive()||eva.isNervLogisticsLocked())
        {whyR66(sortie,"held: firstBattle="+eva.isFirstBattleActive()+" launch="+eva.isLaunchSequenceActive()+" logistics="+eva.isNervLogisticsLocked());eva.stopAutonomousR30();return;}
        whyR66(sortie,"active");
        eva.autonomousGuardR30(pilot);
        String city=TvEncounterRulesR45.obstruction(l,d);
        if(!city.isEmpty())
        {
            eva.stopAutonomousR30();d.notice=city;
            if(!city.equals(b.held))
            {b.held=city;com.projectseele.ProjectSeele.LOGGER.info("NERV NPC battlefield hold unit={} chapter={} reason={}",sortie.unit,d.active,city);}
            if(l.getGameTime()>=b.nextOrder&&!CityBattlefieldR29.loweringRequested(l)
                    &&(!TvEncounterRulesR45.handles(d.active)||TvEncounterSitesR45.site(l,d.active).map(TvEncounterSitesR45.Site::cityInterlock).orElse(false)))
            {
                var winter=officer(l,"fuyutsuki");
                // Retry while the async entity section is still retained; a ten-second
                // retry after a five-second ticket kept unloading the operator forever.
                b.nextOrder=l.getGameTime()+(winter==null?10:winter.busy()?20:200);
                if(winter!=null&&!winter.busy())NervStaffDialogue.converse(owner,winter,"城市降下");
            }
            return;
        }
        if(!b.held.isEmpty()){b.held="";com.projectseele.ProjectSeele.LOGGER.info("NERV NPC battlefield clear unit={} chapter={}",sortie.unit,d.active);}
        var selectedEquipment=StaffOperationsR48.npcSelection(l,eva,pilot);
        if(selectedEquipment!=null)
        {
            String blocker=StaffOperationsR48.acquisitionBlocker(l,selectedEquipment,eva,pilot);
            if(!blocker.isEmpty()){eva.stopAutonomousR30();d.notice=blocker;return;}
            var station=StaffOperationsR48.selectedWell(l,selectedEquipment);
            if(station==null){eva.stopAutonomousR30();d.notice="原专用武器井信号尚未接通，未选择替代武器井。";return;}
            retain(l,station.blockPosition());
            if(!EquipmentVaultsR47.physicalHandoffFloorR49(station,eva))
            {
                eva.stopAutonomousR30();
                d.notice="原专用武器井与机体不在同一实际作业层，领用任务保留；请完成地表出击后到原井接应。";
                return;
            }
            if(StaffOperationsR48.acquired(l,selectedEquipment,eva,station))
            {eva.autonomousWeaponR30(pilot,selectedEquipment.payload());say(owner,pilot,b,"weapon_acquired");return;}
            if(!station.isStocked()){eva.stopAutonomousR30();d.notice="原专用武器井空载，等待原装备归还。";return;}
            if(!station.isReadyAndStocked())station.deploy();
            if(eva.position().subtract(station.position()).horizontalDistance()>21)
            {move(l,eva,pilot,b,station.position(),null,false);say(owner,pilot,b,"weapon_approach");return;}
            eva.autonomousDriveR30(pilot,Vec3.ZERO,station.position().add(0,35,0),false);
            if(station.issueToAssignedPilotR30(pilot,eva)&&StaffOperationsR48.acquired(l,selectedEquipment,eva,station))
            {eva.autonomousWeaponR30(pilot,selectedEquipment.payload());say(owner,pilot,b,"weapon_acquired");}
            else
            {
                eva.stopAutonomousR30();
                d.notice="原专用武器井的实体交接尚未通过，驾驶员保持接应位置，原库存与原UUID未替换。";
            }
            return;
        }
        int selectedPayloadR48=StaffOperationsR48.carriesSelectedR48(l,eva,pilot)
                ?ArmedSortieSavedDataR48.get(l).selection(sortie.unit).payload():-1;
        if(selectedPayloadR48>=0)eva.autonomousWeaponR30(pilot,selectedPayloadR48);
        LivingEntity angel=d.angel!=null&&l.getEntity(d.angel) instanceof LivingEntity target?target:null;
        // R66: after Israfel divides, each unit takes its own half (by its rank in the sortie).
        if(angel instanceof IsrafelEntity israfel)angel=israfel.pairTargetR66(d.sorties.keySet().stream().sorted().toList().indexOf(sortie.unit));
        Vec3 goal=TvEncounterRulesR45.handles(d.active)?TvEncounterRulesR45.unitApproach(l,d,sortie.unit):TvCampaignDirector.approachPointR30(l);
        if(goal==null){eva.stopAutonomousR30();return;}
        if(d.active.equals("ramiel")&&(sortie.unit==0||sortie.unit==1))
        {
            boolean equipped=sortie.unit==0?TvMissionEquipmentR45.shieldAuthorized(eva)||StaffOperationsR48.carriesSelectedR48(l,eva,pilot):TvMissionEquipmentR45.cannonAuthorized(eva);
            var route=TvYashimaArrivalR50.next(l,d,eva,owner,equipped);
            if(route.hold()){eva.stopAutonomousR30();return;}
            if(route.point()!=null){movePrecisionR50(l,eva,pilot,b,route.point());return;}
        }
        if(d.active.equals("gaghiel"))
        {
            if(TvMarineArrivalR50.holdForDelivery(l,d,eva,pilot,owner,goal))return;
            TvEncounterRulesR45.npcTactic(l,d,eva,pilot);return;
        }
        if(d.active.equals("ramiel"))
        {
            boolean held=sortie.unit==0?TvMissionEquipmentR45.shieldAuthorized(eva)||StaffOperationsR48.carriesSelectedR48(l,eva,pilot):sortie.unit==1?TvMissionEquipmentR45.cannonAuthorized(eva):true;
            if(!held)
            {
                var depot=TvMissionEquipmentR45.nearestPhysicalCargo(l,eva);
                boolean physicalShield=false;
                if(depot==null)
                {
                    var known=TvMissionEquipmentR45.knownCargoForUnitR47(l,sortie.unit)
                            .filter(position->position.getY()>=eva.getBoundingBox().minY-4&&position.getY()<=eva.getBoundingBox().maxY+4);
                    if(known.isEmpty()&&sortie.unit==0)
                    {known=EquipmentVaultsR47.knownVaultPositionR47(l,EvaUnit01Entity.WEAPON_SHIELD_R45);physicalShield=known.isPresent();}
                    if(known.isPresent())
                    {
                        var position=known.get();retain(l,position);
                        if(eva.position().subtract(Vec3.atCenterOf(position)).horizontalDistance()>21)
                        {move(l,eva,pilot,b,Vec3.atCenterOf(position),null,false);say(owner,pilot,b,"weapon_approach");return;}
                        if(physicalShield)depot=l.getEntitiesOfClass(NervArmamentStationEntity.class,new AABB(position).inflate(4),
                                station->station.payloadR47()==EvaUnit01Entity.WEAPON_SHIELD_R45&&station.isStocked()).stream().findFirst().orElse(null);
                    }
                }
                if(depot==null){eva.stopAutonomousR30();d.notice=sortie.unit==0?"等待运输部门送达防护盾。":"等待运输部门送达阳离子炮。";return;}
                retain(l,depot.blockPosition());if(!depot.isReadyAndStocked())depot.deploy();
                double missionPickup=com.projectseele.world.TvMissionEquipmentR45.surfaceSupplyRackR50(depot)?NervArmamentStationEntity.EVA_PICKUP_RANGE:21;
                if(eva.position().subtract(depot.position()).horizontalDistance()>missionPickup)
                {
                    if(com.projectseele.world.TvMissionEquipmentR45.surfaceSupplyRackR50(depot))
                    {
                        Vec3 near=depot.position().subtract(eva.position()).multiply(1,0,1).normalize();
                        boolean clear=l.noCollision(eva,eva.getBoundingBox().deflate(.12).move(near.scale(.1)));
                        eva.autonomousDriveR30(pilot,clear?near.scale(.1):Vec3.ZERO,depot.position().add(0,35,0),false);
                    }
                    else move(l,eva,pilot,b,depot.position(),null,false);
                    say(owner,pilot,b,"weapon_approach");return;
                }
                eva.autonomousDriveR30(pilot,Vec3.ZERO,depot.position().add(0,35,0),false);
                boolean issued=physicalShield?depot.issueToAssignedPilotR30(pilot,eva):TvEncounterRulesR45.issueMissionAtStation(depot,eva,pilot);
                if(issued){if(sortie.unit==0)eva.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_SHIELD_R45);say(owner,pilot,b,"weapon_acquired");}
                return;
            }
            // Preserve collision-aware travel; never chase the distant boss or
            // fall through to the old rifle/melee AI.
            if(!TvEncounterRulesR45.npcTactic(l,d,eva,pilot))
            {movePrecisionR50(l,eva,pilot,b,goal);say(owner,pilot,b,"enroute");}
            else {b.tactic=sortie.unit==0?"shield_station":"cannon_station";}
            return;
        }
        if(sortie.rifle&&(eva.getArmamentMask()&(1<<EvaUnit01Entity.WEAPON_RIFLE))==0&&angel==null)
        {
            // With spare-weapon towers armed the pilot goes to the nearest one; a tower restocks each time it comes in.
            var station=b.station!=null&&l.getEntity(b.station) instanceof NervArmamentStationEntity n?n
                    :ArmamentTowersR64.active(l)?ArmamentTowersR64.nearest(l,eva.position()):NervArmamentStationEntity.commandStation(l);
            if(station!=null)
            {
                b.station=station.getUUID();retain(l,station.blockPosition());if(!station.isReadyAndStocked())station.deploy();
                double distance=eva.position().subtract(station.position()).horizontalDistance();
                if(distance>21){move(l,eva,pilot,b,station.position(),null,true);say(owner,pilot,b,"weapon_approach");return;}
                eva.autonomousDriveR30(pilot,Vec3.ZERO,station.position().add(0,35,0),false);
                if(station.issueToAssignedPilotR30(pilot,eva)){say(owner,pilot,b,"weapon_acquired");sortie.rifle=false;d.setDirty();}return;
            }
        }
        if(angel==null||!angel.isAlive())
        {move(l,eva,pilot,b,goal,null,true);say(owner,pilot,b,"enroute");return;}
        if(angel instanceof FirstBattleSignals.Actor actor&&actor.firstBattleSignals().active(angel))
        {eva.stopAutonomousR30();return;}
        retain(l,angel.blockPosition());double range=eva.position().subtract(angel.position()).horizontalDistance();
        if(b.health>=0&&eva.getHealth()<b.health-.01)b.retreat=26;b.health=eva.getHealth();
        boolean telegraph=angel instanceof SachielEntity sachiel&&sachiel.isStrikeActive()&&sachiel.strikeAge(1)<13||angel instanceof ShamshelEntity shamshel&&shamshel.isSweeping()&&shamshel.sweepAge(1)<12;
        Vec3 toward=angel.position().subtract(eva.position()).multiply(1,0,1).normalize();
        Vec3 aim=com.projectseele.physics.CombatBodyContacts.strikeAim(eva,angel);
        if(angel instanceof SachielEntity sachiel&&sortie.unit==1&&sachiel.getHealth()<=sachiel.getMaxHealth()*.32F&&!sachiel.hasUsedFirstBattle())
        {
            // Finish the current swing, then make room with ordinary movement.
            // Never pull either actor into the scripted pose or bypass collision checks.
            eva.settleAutonomousAttackR30(pilot);
            if(com.projectseele.event.FirstBattleDirector.tryStart(sachiel,eva,false))return;
            Vec3 spacing=range<24?toward.scale(-.7):range>37?toward.scale(.65):Vec3.ZERO;
            if(spacing.lengthSqr()<.001&&eva.position().subtract(goal).horizontalDistance()>14)spacing=goal.subtract(eva.position()).multiply(1,0,1).normalize().scale(.5);
            eva.autonomousDriveR30(pilot,steer(l,eva,b,spacing),aim,false);say(owner,pilot,b,"finale_spacing");return;
        }
        // R66: Sahaquiel (episode 12): every unit runs for the landing point, each to its own side of it, and stays under
        // the body; once it is caught they strike up at the core.
        if(angel instanceof SahaquielEntity sky&&sky.landingR66()!=null)
        {
            int rank=d.sorties.keySet().stream().sorted().toList().indexOf(sortie.unit);
            Vec3 spot=sky.landingR66().add(new Vec3(5,0,0).yRot(rank*2.0944F)),to=spot.subtract(eva.position()).multiply(1,0,1);
            boolean there=to.length()<4;
            eva.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_KNIFE);b.retreat=0;
            eva.autonomousDriveR30(pilot,steer(l,eva,b,there?Vec3.ZERO:to.normalize()),sky.caughtR66()?sky.coreWorldR66():spot.add(0,60,0),!there&&to.length()>20);
            if(sky.caughtR66()&&to.length()<14&&b.age%12==0)eva.autonomousAttackR30(pilot,0);
            say(owner,pilot,b,there?"melee":"close_in");return;
        }
        // R66: Matarael is reached only from underneath (episode 11): the pilot goes right under the body and fires up.
        if(angel instanceof MataraelEntity spider)
        {
            Vec3 core=spider.coreWorldR66(),under=core.subtract(eva.position()).multiply(1,0,1);
            // the body box keeps a unit (half-width about 8.5) some 16.5 out from the centre: still under the legs (22)
            boolean gun=(eva.getArmamentMask()&(1<<EvaUnit01Entity.WEAPON_RIFLE))!=0,beneath=under.length()<18;
            eva.autonomousWeaponR30(pilot,gun?EvaUnit01Entity.WEAPON_RIFLE:EvaUnit01Entity.WEAPON_KNIFE);b.retreat=0;
            // close in straight: the obstacle steering turns away from the body box and circles it
            Vec3 drive=beneath?Vec3.ZERO:under.length()<30?under.normalize():steer(l,eva,b,under.normalize());
            eva.autonomousDriveR30(pilot,drive,core,!beneath&&under.length()>40);
            if(beneath&&b.age%(gun?8:12)==0)eva.autonomousAttackR30(pilot,gun?3:0);
            say(owner,pilot,b,gun?"ranged":"melee");return;
        }
        // R66: Israfel's halves must fall together (episode 9). Once a half is split and bare, the pilot counts the knife
        // blows still needed on each half: ahead, it waits; behind, it catches up; level, it strikes on the beat both
        // pilots share (the game clock), so the last blows land within the window.
        if(angel instanceof IsrafelEntity half&&half.splitR66()&&half.getAtField()<=0&&half.twinR66()!=null&&half.twinR66().isAlive())
        {
            var other=half.twinR66();
            int mine=israfelBlowsLeft(half),theirs=other.downedR66()?0:other.getAtField()>0?99:israfelBlowsLeft(other);
            eva.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_KNIFE);b.retreat=0;
            Vec3 to=half.position().subtract(eva.position()).multiply(1,0,1);
            boolean reach=range<22;
            eva.autonomousDriveR30(pilot,steer(l,eva,b,reach?Vec3.ZERO:to.normalize()),aim,!reach&&range>40);
            // R66 fix: a downed twin opens the window (20 ticks by default); a blow every 12 ticks plus the swing could
            // miss it, so the pilot presses every 4. Level counts wait for the partner to stand in reach of its own
            // half before the shared beat, or one last blow lands alone and the window closes unanswered.
            boolean partnerInReach=other.downedR66()||!l.getEntitiesOfClass(EvaUnit01Entity.class,other.getBoundingBox().inflate(22),
                    e->e!=eva&&e.isAlive()&&e.getPilotEntity() instanceof TrainingPilotEntity).isEmpty();
            boolean strike=half.downedR66()?false:theirs==0?b.age%4==0:mine>theirs?b.age%12==0:mine==theirs&&partnerInReach&&l.getGameTime()%40==0;
            if(reach&&strike)eva.autonomousAttackR30(pilot,0);
            say(owner,pilot,b,"melee");return;
        }
        // R66: Shamshel brought low falls only to a knife held on its core; the pilot closes in and stays, as in episode 3.
        if(angel instanceof ShamshelEntity shamshel&&shamshel.coreFinishReadyR66())
        {
            eva.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_KNIFE);
            Vec3 core=shamshel.coreWorldR66(1),to=core.subtract(eva.position()).multiply(1,0,1);
            b.retreat=0;
            eva.autonomousDriveR30(pilot,steer(l,eva,b,to.length()>8?to.normalize():Vec3.ZERO),core,false);
            if(b.age%12==0)eva.autonomousAttackR30(pilot,0);
            say(owner,pilot,b,"melee");return;
        }
        if(b.retreat>0||telegraph&&range<55)
        {
            if(b.retreat>0)b.retreat--;Vec3 dodge=toward.yRot((b.age/120%2==0?1:-1)*(float)Math.PI*.5F).add(toward.scale(-.65)).normalize();
            eva.autonomousDriveR30(pilot,steer(l,eva,b,dodge),aim,true);say(owner,pilot,b,"evade");return;
        }
        boolean rifle=(eva.getArmamentMask()&(1<<EvaUnit01Entity.WEAPON_RIFLE))!=0;
        boolean shield=angel instanceof Angel a&&a.getAtField()>0;
        if(selectedPayloadR48<0&&rifle&&range>48&&(!shield||b.gunTicks<90))
        {
            eva.autonomousWeaponR30(pilot,EvaUnit01Entity.WEAPON_RIFLE);b.gunTicks++;
            Vec3 direction=range>145?toward:toward.yRot((b.age/100%2==0?1:-1)*(float)Math.PI*.5F).scale(.38);
            eva.autonomousDriveR30(pilot,steer(l,eva,b,direction),aim,false);eva.autonomousAttackR30(pilot,3);say(owner,pilot,b,"ranged");return;
        }
        int cycle=(b.age/180)%3;
        boolean sword=sortie.unit==2&&(eva.getArmamentMask()&(1<<EvaUnit01Entity.WEAPON_SWORD_R45))!=0;
        int weapon=selectedPayloadR48>=0?selectedPayloadR48:sword?EvaUnit01Entity.WEAPON_SWORD_R45:shield||cycle==0?EvaUnit01Entity.WEAPON_KNIFE:EvaUnit01Entity.WEAPON_FISTS;
        eva.autonomousWeaponR30(pilot,weapon);
        if(range>30){Vec3 flank=angel.position();
            var lead=angel instanceof net.minecraft.world.entity.Mob mob?mob.getTarget():null;if(lead!=eva&&lead!=null){Vec3 radial=eva.position().subtract(flank).multiply(1,0,1).normalize().yRot((sortie.unit%2==0?1:-1)*.6F);flank=flank.add(radial.scale(25));}
            move(l,eva,pilot,b,flank,angel,true);say(owner,pilot,b,"close_in");return;}
        Vec3 circle=range<18?toward.scale(-.6):Vec3.ZERO;
        eva.autonomousDriveR30(pilot,steer(l,eva,b,circle),aim,false);
        if(weapon==EvaUnit01Entity.WEAPON_SHIELD_R45)
        {eva.autonomousShieldBraceR47(pilot,true);say(owner,pilot,b,"melee");return;}
        if(b.age%12==0)eva.autonomousAttackR30(pilot,sword?0:weapon==EvaUnit01Entity.WEAPON_KNIFE?(b.age/48)%2:cycle==1?0:(b.age/48)%2==0?1:2);
        say(owner,pilot,b,"melee");
    }
    private static void move(ServerLevel l,EvaUnit01Entity eva,TrainingPilotEntity pilot,Brain b,Vec3 goal,LivingEntity enemy,boolean run)
    {
        Vec3 delta=goal.subtract(eva.position()).multiply(1,0,1);Vec3 direction=delta.length()>7?delta.normalize():Vec3.ZERO;
        Vec3 aim=enemy==null?eva.position().add(direction.scale(30)).add(0,45,0):com.projectseele.physics.CombatBodyContacts.strikeAim(eva,enemy);
        Vec3 drive=steer(l,eva,b,direction);
        // R66: a unit whose straight line runs into a static building corner stood there for the rest of the battle.
        // After two seconds with nowhere to step it follows Tokyo-3's street grid instead: onto the nearest avenue
        // (every 40 blocks, between the lot columns), along it, then across to the goal.
        b.stuck=direction.lengthSqr()>0&&drive.lengthSqr()<.001?b.stuck+1:Math.max(0,b.stuck-1);
        if(b.stuck>40)
        {
            Vec3 street=streetLegR66(eva.position(),goal);
            if(street.lengthSqr()>0){b.nextSteer=0;Vec3 around=steer(l,eva,b,street);if(around.lengthSqr()>0)drive=around;}
            if(b.stuck==41)com.projectseele.ProjectSeele.LOGGER.info("NERV NPC unit at {} follows the streets to {}",eva.blockPosition().toShortString(),BlockPos.containing(goal).toShortString());
        }
        eva.autonomousDriveR30(pilot,drive,aim,run&&delta.length()>45);
    }
    /** The next street leg from here toward a goal: onto the nearest avenue, along it, then across. */
    static Vec3 streetLegR66(Vec3 at,Vec3 goal)
    {
        double avenue=10+40*Math.round((at.x-10)/40.0),dz=goal.z-at.z,dx=goal.x-at.x;
        if(Math.abs(dz)>12&&Math.abs(at.x-avenue)>3)return new Vec3(Math.signum(avenue-at.x),0,0);
        if(Math.abs(dz)>12)return new Vec3(0,0,Math.signum(dz));
        return Math.abs(dx)>7?new Vec3(Math.signum(dx),0,0):Vec3.ZERO;
    }
    private static void movePrecisionR50(ServerLevel level,EvaUnit01Entity eva,TrainingPilotEntity pilot,Brain brain,Vec3 point)
    {movePrecisionR50(level,eva,pilot,brain,point,null);}
    public static void tacticalMoveR50(EvaUnit01Entity eva,TrainingPilotEntity pilot,Vec3 point,Vec3 aim)
    {tacticalMoveR50(eva,pilot,point,aim,false);}
    /** The real incoming charge gives the defender only the original beam wind-up to cross its side lane. */
    public static void tacticalMoveR50(EvaUnit01Entity eva,TrainingPilotEntity pilot,Vec3 point,Vec3 aim,boolean run)
    {
        if(!(eva.level() instanceof ServerLevel level)||eva.getPilotEntity()!=pilot)return;
        movePrecisionR50(level,eva,pilot,BRAINS.computeIfAbsent(eva,key->new Brain()),point,aim,run);
    }
    private static void movePrecisionR50(ServerLevel level,EvaUnit01Entity eva,TrainingPilotEntity pilot,Brain brain,Vec3 point,Vec3 aim)
    {movePrecisionR50(level,eva,pilot,brain,point,aim,false);}
    private static void movePrecisionR50(ServerLevel level,EvaUnit01Entity eva,TrainingPilotEntity pilot,Brain brain,Vec3 point,Vec3 aim,boolean run)
    {
        Vec3 delta=point.subtract(eva.position()).multiply(1,0,1);
        if(delta.length()<.6){eva.autonomousDriveR30(pilot,Vec3.ZERO,aim==null?point.add(0,45,0):aim,false);return;}
        Vec3 direction=delta.normalize();Vec3 step=direction.scale(Math.min(1,delta.length()));
        var hull=eva.getBoundingBox().deflate(.12).move(step);
        boolean flatClear=level.noCollision(eva,hull),raised=level.noCollision(eva,hull.move(0,1.6,0));
        Vec3 next=eva.position().add(step);
        boolean support=level.getBlockCollisions(eva,new AABB(hull.minX,hull.minY-4,hull.minZ,hull.maxX,hull.minY+1.65,hull.maxZ)).iterator().hasNext();
        Vec3 steer=flatClear||raised&&point.y>=eva.getY()&&point.y-eva.getY()<=1.6?direction:steer(level,eva,brain,direction);
        if(!support)steer=Vec3.ZERO;
        eva.autonomousDriveR30(pilot,steer.scale(run?1:Math.min(1,delta.length()/2)),aim==null?point.add(0,45,0):aim,run);
    }
    /** Knife blows a bare Israfel half still needs: about 55 a blow after its armour of 9 (knife 60). */
    private static int israfelBlowsLeft(IsrafelEntity half){return Math.max(1,(int)Math.ceil(half.getHealth()/55F));}
    static final double STEP_DOWN_R66=30;
    private static Vec3 steer(ServerLevel l,EvaUnit01Entity eva,Brain b,Vec3 desired)
    {
        if(desired.lengthSqr()<.001)return Vec3.ZERO;
        if(l.getGameTime()<b.nextSteer)return b.steer;b.nextSteer=l.getGameTime()+5;
        for(int angle:new int[]{0,25,-25,50,-50,85,-85,115,-115})
        {
            Vec3 direction=desired.yRot((float)Math.toRadians(angle));Vec3 step=direction.normalize().scale(3);
            if(CombatSpacingR32.clip(eva,step).horizontalDistanceSqr()<step.horizontalDistanceSqr()*.9)continue;
            AABB hull=eva.getBoundingBox().deflate(.12).move(step);
            if(!l.noCollision(eva,hull)&&!l.noCollision(eva,hull.move(0,1,0)))continue;
            // R66: a unit surfaces on its launch carriage, an entity about 22 blocks above the street. Looking only
            // 2 blocks down for ground, every step off the carriage read as a cliff and the unit never moved. A
            // 60-block Unit steps down 30; open shafts and holes deeper than that still count as no ground.
            Vec3 next=eva.position().add(step);boolean ground=l.getBlockCollisions(eva,new AABB(next.x-3,next.y-STEP_DOWN_R66,next.z-3,next.x+3,next.y+.05,next.z+3)).iterator().hasNext();
            if(!ground)continue;b.steer=direction;return direction;
        }
        b.steer=Vec3.ZERO;return Vec3.ZERO;
    }
    private NervPilotCombatR30(){}
}
