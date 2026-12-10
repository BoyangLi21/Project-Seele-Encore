package com.projectseele.world;

import net.minecraft.network.chat.Component;
import com.google.gson.*;
import com.projectseele.entity.*;
import com.projectseele.world.NervRouteReservationsR52.*;
import com.projectseele.world.NervAirTransportStateR52.*;
import com.projectseele.world.NervAirTransportManifestR52.*;
import com.projectseele.world.TransportMembershipR52.Kind;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One real task per Root aircraft, sharing the mechanical runtime's sole
 * actor/SPACE broker. No spawn, backup restoration, heightmap or teleport. */
@Mod.EventBusSubscriber(modid="projectseele")
public final class NervAirTransportRuntimeR52
{
    private static final Map<ServerLevel,Controller> LIVE=new WeakHashMap<>();
    private static final TicketType<ChunkPos> TICKET=TicketType.create("nerv_air_transport_r52",Comparator.comparingLong(ChunkPos::toLong),100);
    public static NervAirTransportStateR52 state(ServerLevel l){return l.getDataStorage().computeIfAbsent(NervAirTransportStateR52::load,NervAirTransportStateR52::new,NervAirTransportStateR52.NAME);}
    static boolean reservePoseSpacesR53(ServerLevel level,Job job,Set<String> poseSpaces)
    {
        var controller=LIVE.get(level);if(controller==null||job==null||!job.carrying())return false;
        var preview=controller.ground().owner().previewFlight(level,job.original(),job.kind(),job.ownerData());
        if(preview==null||!(level.getEntity(job.aircraft()) instanceof UNTransportEntity plane))return false;
        var frame=NervAircraftFrameR52.frame(plane,1);double rotor=NervAircraftFrameR52.rotorClock(plane);
        var prepared=NervFlightProofR52.prepareSourceSweepR52(level,controller.geometry,preview,frame,frame,rotor,rotor+1,true);
        var spaces=new HashSet<>(controller.sourceSpaces(prepared,job.spaces()));spaces.addAll(poseSpaces);
        var proof=NervFlightProofR52.checkStep(level,controller.manifest,controller.geometry,job.aircraft(),preview,
                frame,frame,spaces,controller.ground().bindings(),rotor,rotor+1,true,prepared);
        return proof!=null&&controller.ground().pool().retargetFlightSpaces(job.task(),spaces,job.mechanisms(),
                controller.access(job.original(),job.kind(),job.aircraft(),proof,false));
    }
    public static boolean compatibleGroundInstall(ServerLevel level,NervRouteDirectoryR52 directory)
    {
        var saved=level.getDataStorage().get(NervAirTransportStateR52::load,NervAirTransportStateR52.NAME);if(saved==null)return true;if(!saved.fault().isEmpty())return false;
        boolean active=saved.jobs().stream().anyMatch(Job::active);return !active||!LIVE.containsKey(level)&&saved.epoch()==directory.epoch();
    }
    public static boolean quarantineSavedLeases(ServerLevel level,NervRouteDirectoryR52 directory,NervRouteReservationsR52 pool)
    {
        if(!compatibleGroundInstall(level,directory))return false;var saved=level.getDataStorage().get(NervAirTransportStateR52::load,NervAirTransportStateR52.NAME);if(saved==null)return true;
        for(var j:saved.jobs())if(j.active()&&!pool.quarantineFlight(new FlightLease(j.task(),j.original(),directory.fingerprint(),j.spaces(),j.aircraft(),j.kind(),j.payloadTransferred(),j.mechanisms())))return false;return true;
    }
    public static boolean install(ServerLevel l,JsonObject root)throws java.io.IOException
    {
        if(LIVE.containsKey(l)&&state(l).jobs().stream().anyMatch(Job::active))return false;
        var ground=NervRouteRuntimeR52.flightContext(l);if(ground==null)return false;var manifest=NervAirTransportManifestR52.parse(root,ground.directory());if(!manifest.installed()||!l.dimension().location().toString().equals(manifest.dimension()))return false;
        var geometry=NervAirframeGeometryR52.loadClasspath(manifest.meshSources());NervFlightProofR52.installCapsules();var saved=state(l);saved.bind(manifest.directory().epoch(),manifest.directory().fingerprint(),manifest.fingerprint());
        LIVE.put(l,new Controller(l,manifest,geometry,saved));return true;
    }
    public static boolean ready(ServerLevel l){return LIVE.containsKey(l)&&NervRouteRuntimeR52.flightContext(l)!=null;}
    public static boolean sameOperatingRegion(ServerLevel level,Vec3 body,Vec3 socket)
    {
        var controller=LIVE.get(level);
        if(controller==null)return body.y>=64&&socket.y>=32;
        var region=controller.manifest.region(body);
        return region!=null&&region==controller.manifest.region(socket);
    }
    public static boolean pending(ServerLevel l,EvaUnit01Entity eva){return eva!=null&&state(l).payload(eva.getUUID())!=null;}
    public static boolean ownsMotion(EvaUnit01Entity e){if(!(e.level() instanceof ServerLevel l))return false;var job=state(l).payload(e.getUUID());return job!=null&&job.carrying();}
    public static boolean busy(ServerLevel l){var c=LIVE.get(l);return c==null||c.manifest.aircraft().values().stream().allMatch(a->state(l).aircraft(a.entity())!=null);}
    public static boolean registeredPickup(ServerLevel l,EvaUnit01Entity e)
    {
        var c=LIVE.get(l);if(c==null||e==null)return false;
        var o=c.original(e.getUnitVariant(),e.getPersistentData().hasUUID("R49RecoveryOwner")?e.getPersistentData().getUUID("R49RecoveryOwner"):e.getPersistentData().hasUUID("R32SortieCommander")?e.getPersistentData().getUUID("R32SortieCommander"):e.getPilotEntity()==null?new UUID(0,0):e.getPilotEntity().getUUID());if(o==null)return false;
        var p=c.ground().owner().previewFlight(l,o,EntryPlugEjectionR48.originalFieldEjection(l,o.variant(),e,o.pilot())?Kind.HULL_ONLY_RECOVERY:Kind.OCCUPIED,new CompoundTag());if(p==null)return false;
        var foot=p.root().transformPoint(p.binding().contactCentre());var region=c.manifest.region(foot);
        for(var m:c.manifest.missions().values())if(m.variants().contains(o.variant())&&m.region()==region)return true;
        return false;
    }

    public static int ownedCancelVariant(ServerPlayer p){var jobs=state(p.serverLevel()).jobs().stream().filter(j->j.active()&&j.original().owner().equals(p.getUUID())).toList();return jobs.size()==1?jobs.get(0).original().variant():-1;}
    public static boolean deliveryPending(ServerLevel l,EvaUnit01Entity e,UUID owner){var j=e==null?null:state(l).payload(e.getUUID());return j!=null&&j.original().owner().equals(owner)&&!j.ownerData().getString("Intent").equals(Intent.RECOVER.name());}
    public static boolean atReceiver(ServerLevel l,EvaUnit01Entity e){return e!=null&&e.getPersistentData().getBoolean("R52AirGroundHandoff")&&NervRouteRuntimeR52.pending(l,e.getUnitVariant());}
    public static String status(ServerLevel l)
    {
        if(!ready(l))return "运输机尚未完成航路准备，请稍后再试。";
        var controller = LIVE.get(l);
        var jobs = state(l).jobs().stream().filter(Job::active).toList();
        if (jobs.isEmpty()) return "ops.projectseele.airroutes.transport_aircraft_are_standing_by_at_their";
        var message = Component.empty();
        for (var job : jobs)
        {
            var aircraft = controller.manifest.aircraft().values().stream()
                    .filter(a -> a.entity().equals(job.aircraft())).findFirst().orElse(null);
            if (!message.getSiblings().isEmpty()) message.append(" | ");
            message.append(Component.translatable("ops.projectseele.airroutes.status",
                    aircraft == null ? "" : String.valueOf(aircraft.serial()), OperationText.unit(job.original().variant()),
                    OperationText.read(phaseLabelR52(job.phase())), OperationText.read(humanWaitingR52(job.waiting()))));
        }
        return OperationText.encode(message);
    }
    static String phaseLabelR52(Phase phase){return switch(phase){case PREPARE->"准备中";case TAKEOFF,FERRY->"前往接载点";case APPROACH,CLAMP->"接载中";case ASCEND,STOW,CRUISE->"运输中";case UNSTOW,DESCEND,HANDOFF,RELEASE->"交接中";case RETREAT->"退出接应点";case RETURN,LAND->"返场中";case HOLD->"等待";case COMPLETE->"已完成";case CANCELLED->"已取消";};}
    // Hold reasons stay precise in the job record and debug log. One that uses
    // internal wording reaches players only as a plain line; first key wins.
    private static final java.util.regex.Pattern INTERNAL_WAIT_R54=java.util.regex.Pattern.compile(
            "[A-Za-z]|原(?![位地路有])|实际|真实|样本|时钟|占域|租约|资源域|整组|来源|几何|帧|包络|链|目录|版本|索引|线程|皮肤|双鞋|栓座");
    private static final String[][] PLAIN_WAIT_R54={
            {"旋翼实际停止","正在确认旋翼安全间隔，原位等待。"},{"扶正","正在扶正机体，请保持周围净空。"},
            {"缓慢下降","夹具正承托机体缓慢下降。"},{"链","返场航路尚未准备完成，原位等待。"},
            {"Root","返场航路尚未准备完成，原位等待。"},{"逆向时钟","返场航路尚未准备完成，原位等待。"},
            {"解锁","运输机已返场，等待机体解锁。"},{"收尾","运输机正在泊位收尾。"},
            {"未在实际原泊位","运输机正在返回泊位。"},{"取消于","已在泊位取消，运输机未起飞。"},
            {"绕行","正在规划绕行航路，原位等待。"},{"避让","正在规划绕行航路，原位等待。"},
            {"退出","运输机正在退出接应区，等待航路净空。"},{"离开接应","运输机正在退出接应区，等待航路净空。"},
            {"返场","运输机沿来路返场。"},{"受阻/未加载","运输机周围受阻或尚未加载，原位等待。"},
            {"sweep",""},{"受阻",""},{"接应","等待接收架承托机体。"},{"转移架","等待接收架承托机体。"},
            {"停稳原姿势","正在确认机体姿势与承托，原位等待。"},{"停稳","等待机体站稳后再接载。"},
            {"fraction","正在确认运输机位置，原位等待。"},{"租约","航路被其他任务占用，原位等待。"},
            {"UUID","等待运输机、机体与沿途区域就绪。"},{"加载","等待运输机、机体与沿途区域就绪。"},
            {"载入","等待运输机、机体与沿途区域就绪。"},{"就绪","等待运输机、机体与沿途区域就绪。"},
            {"邻近停机体","夹具碰到相邻机体，正在收回并重新选择夹持点。"},{"已重选","已重新选择夹持点，夹具重新伸出。"},
            {"夹具收回中","夹具收回中，机体保持原位。"},{"夹具","正在调整夹具。"},{"夹爪","正在调整夹具。"},
            {"接点","正在调整夹具。"},{"姿","正在确认机体姿势与承托，原位等待。"},
            {"来源","正在确认机体姿势与承托，原位等待。"},{"几何","正在确认机体姿势与承托，原位等待。"}};
    static String humanWaitingR52(String reason){
        if(reason==null||reason.isBlank())return "";
        if(!INTERNAL_WAIT_R54.matcher(reason).find())return reason;
        for(String[] rule:PLAIN_WAIT_R54)if(reason.contains(rule[0]))
            return !rule[1].isEmpty()?rule[1]:reason.contains("夹具")||reason.contains("夹爪")||reason.contains("撤爪")?"夹具附近受阻，等待净空。":"航路受阻，等待净空。";
        return "正在核对运输状态，原位等待。";
    }
    public static String request(ServerPlayer caller,int variant,boolean returning,int x,int z)
    {
        if(variant<0||variant>2||!NervStaffDialogue.authorized(caller)||!StaffConversationR24.radioAllowed(caller))return "需要 NERV 指挥通信权限。";
        return request(caller.serverLevel(),variant,caller.getUUID(),returning?Intent.RECOVER:Intent.DELIVER,x,z);
    }
    /** R65: the phone's order to hold the shaft between the surface and the GeoFront open ("open"), to let it close ("close"), or to say how it stands. */
    public static String shaft(ServerPlayer caller,String action)
    {
        if(!NervStaffDialogue.authorized(caller)||!StaffConversationR24.radioAllowed(caller))return "需要 NERV 指挥通信权限。";
        var c=LIVE.get(caller.serverLevel());
        if(c==null||!ready(caller.serverLevel()))return "运输机尚未完成航路准备，请稍后再试。";
        return switch(action){case "open"->c.shaftOrderR65(true);case "close"->c.shaftOrderR65(false);case "status"->c.shaftStatusR65();default->throw new IllegalArgumentException("Unknown shaft order");};
    }
    /** R65: one line on the shaft for the transport status reply; empty where the map has no such shaft. */
    public static String shaftStatus(ServerLevel l)
    {var c=LIVE.get(l);return c==null||!ready(l)||!AirshaftHoldR65.GATES.stream().allMatch(id->c.manifest.directory().declaredResources().containsKey(id))?"":c.shaftStatusR65();}
    public static String requestXYZ(ServerPlayer caller,int variant,int x,int y,int z)
    {
        if(variant<0||variant>2||!NervStaffDialogue.authorized(caller)||!StaffConversationR24.radioAllowed(caller))return "需要 NERV 指挥通信权限。";
        var l=caller.serverLevel();var c=LIVE.get(l);if(c==null)return status(l);
        if(y<l.getMinBuildHeight()||y>=l.getMaxBuildHeight()||!l.getWorldBorder().isWithinBounds(new BlockPos(x,y,z)))return "目的地超出世界范围。";
        try{return c.request(variant,caller.getUUID(),Intent.DELIVER,x,z,null,y);}
        catch(IllegalArgumentException|IllegalStateException denied){return "该坐标尚无可落脚的投放面或连通航路。";}
    }
    public static boolean requestPilotReturn(ServerLevel l,EvaUnit01Entity e,UUID commander){if(e==null)return false;
        // A waiting explicit recovery gets the next free aircraft before an
        // automatic retry can recreate the flight that was just cancelled.
        for(int variant=0;variant<3;variant++)if(variant!=e.getUnitVariant()&&StaffRecoveryR47.pending(l,variant)
                &&EvaLogisticsDirector.status(l,variant).phase().equals("DEPLOYED"))return false;
        request(l,e.getUnitVariant(),commander,Intent.RECOVER,0,0);var c=LIVE.get(l);var job=state(l).payload(e.getUUID());return c!=null&&state(l).fault().isEmpty()&&job!=null&&job.active()&&job.original().owner().equals(commander)&&job.ownerData().getBoolean("Returning");}
    public static String request(ServerLevel l,int variant,UUID commander,Intent intent,int x,int z)
    {var c=LIVE.get(l);if(c==null)return status(l);try{return c.request(variant,commander,intent,x,z);}catch(IllegalArgumentException|IllegalStateException denied){com.projectseele.ProjectSeele.LOGGER.debug("R52 flight request rejected variant={} intent={}: {}",variant,intent,denied.toString());return "当前位置或接载路径尚未满足运输条件，机体保持原位。";}}
    /** Named actual far receiver; no shoe/body-root conversion or integer coordinate guess. */
    public static String requestReceiver(ServerLevel l,int variant,UUID commander,String receiverId)
    {var c=LIVE.get(l);if(c==null)return status(l);try{return c.request(variant,commander,Intent.FAR_MOUNTAIN,0,0,receiverId);}catch(IllegalArgumentException|IllegalStateException denied){com.projectseele.ProjectSeele.LOGGER.debug("R52 flight receiver request rejected variant={} receiver={}: {}",variant,receiverId,denied.toString());return "当前位置或接载路径尚未满足运输条件，机体保持原位。";}}
    public static String requestRecoveryReceiver(ServerPlayer caller,int variant,String receiverId)
    {
        if(variant<0||variant>2||!NervStaffDialogue.authorized(caller)||!StaffConversationR24.radioAllowed(caller))return "需要 NERV 指挥通信权限。";
        var l=caller.serverLevel();var c=LIVE.get(l);if(c==null)return status(l);
        if(receiverId==null||receiverId.isBlank())return "请选择已登记的本机回库接收口。";
        try{return c.request(variant,caller.getUUID(),Intent.RECOVER,0,0,receiverId);}
        catch(IllegalArgumentException|IllegalStateException denied){com.projectseele.ProjectSeele.LOGGER.debug("R53 selected recovery rejected variant={} receiver={}: {}",variant,receiverId,denied.toString());return "所选接收口或接载路径尚未满足运输条件，机体保持原位。";}
    }
    /** Ground recovery keeps its selected original port while the aircraft
     * bears the payload until that port's actual rack has risen underneath. */
    public static EvaLogisticsDirector.ActionResult requestRecoveryReceiver(ServerLevel level,int variant,UUID commander,String receiverId)
    {
        var controller=LIVE.get(level);
        if(controller==null)return new EvaLogisticsDirector.ActionResult(false,status(level));
        if(variant<0||variant>2||commander==null||receiverId==null||receiverId.isBlank())
            return new EvaLogisticsDirector.ActionResult(false,"回库机体或所选接收口信息不完整。");
        var original=NervRouteRuntimeR52.originalForFlight(level,variant,commander);
        if(original==null)return new EvaLogisticsDirector.ActionResult(false,"这台机体的出击记录尚未满足空运接应条件。");
        if(controller.saved.payload(original.eva())!=null)
            return new EvaLogisticsDirector.ActionResult(false,"这台机体已有空运任务，现有任务和接收口保持不变。");
        String reply;
        try{reply=controller.request(variant,commander,Intent.RECOVER,0,0,receiverId);}
        catch(IllegalArgumentException|IllegalStateException denied)
        {
            com.projectseele.ProjectSeele.LOGGER.debug("R53 ground receiver pickup rejected variant={} receiver={}: {}",variant,receiverId,denied.toString());
            return new EvaLogisticsDirector.ActionResult(false,"所选接收口或接载路径尚未满足运输条件，机体保持原位。");
        }
        var accepted=controller.saved.payload(original.eva());
        boolean queued=controller.saved.fault().isEmpty()&&accepted!=null&&accepted.active()
                &&accepted.original().equals(original)&&accepted.receiver().equals(receiverId)
                &&accepted.ownerData().getBoolean("Returning")
                &&accepted.ownerData().getString("Intent").equals(Intent.RECOVER.name());
        return new EvaLogisticsDirector.ActionResult(queued,queued
                ?"已安排运输机把机体送往同一回收口；回收架升起并承托机体后再交接回库。":reply);
    }
    public static String cancel(ServerPlayer p,int variant)
    {
        var s=state(p.serverLevel());var j=s.jobs().stream().filter(x->x.active()&&(variant<0||x.original().variant()==variant)&&x.original().owner().equals(p.getUUID())).findFirst().orElse(null);
        if(j==null)return "没有由你下达的运输任务。";s.put(j.requestCancel());return j.carrying()?"运输机正载着机体，取消会在机体交给接收架后生效，随后返场。":"运输机将沿来路返场。";
    }
    public static boolean abortForMaintenance(ServerLevel l,int variant,UUID eva)
    {
        var j=eva==null?null:state(l).payload(eva);if(j==null)return true;
        var c=LIVE.get(l);if(c==null||j.original().variant()!=variant)return false;
        NervAirTransportManifestR52.Aircraft aircraft=null;
        for(var originalPlane:c.manifest.aircraft().values())if(originalPlane.entity().equals(j.aircraft())){aircraft=originalPlane;break;}
        if(aircraft==null||!(l.getEntity(aircraft.entity()) instanceof UNTransportEntity plane))return false;
        // An explicit operator reset resets the same aircraft and releases its
        // old task. Ordinary recovery and cancellation still fly their route.
        var stand=c.manifest.node(aircraft.stand()).frame();plane.cargo(-1,false,0);
        NervAircraftFrameR52.load(plane,new CompoundTag());plane.setPos(stand.plane().translation());
        var forward=stand.plane().transformVector(new Vec3(0,0,1));plane.setYRot((float)-Math.toDegrees(Math.atan2(forward.x,forward.z)));plane.setXRot(0);plane.setDeltaMovement(Vec3.ZERO);plane.setHoistDistance(stand.rig().hoist());
        if(!NervAircraftFrameR52.bind(plane,c.manifest,aircraft))return false;
        c.ground().pool().clearOriginalMaintenanceR53(eva);
        c.saved.put(j.update(0,0,Phase.CANCELLED,false,false,Set.of(),Set.of(),new CompoundTag(),"管理员复位"));
        c.previews.remove(j.task());c.hullPlans.remove(eva);return true;
    }
    public static String forceRecover(ServerLevel l){return "当前地图不支持强制回收：运输机不会被传送或重建。"+status(l);}
    public static String phaseName(ServerLevel l){var jobs=state(l).jobs().stream().filter(Job::active).toList();return jobs.isEmpty()?"IDLE":String.join(",",jobs.stream().map(j->j.aircraft()+"/"+j.phase()).toList());}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {if(event.phase!=TickEvent.Phase.END)return;for(var level:event.getServer().getAllLevels()){var c=LIVE.get(level);if(c!=null)c.tick();}}
    private static final class Controller
    {
        final ServerLevel level;final NervAirTransportManifestR52 manifest;final NervAirframeGeometryR52 geometry;final NervAirTransportStateR52 saved;
        final Map<UUID,NervFlightProofR52.FlightPickupPreview> previews=new HashMap<>();
        private final Map<UUID,Long> emptyTicketedR66=new HashMap<>();
        private final Map<UUID,TransportReportR66.Memory> reportMemoryR66=new HashMap<>();
        /** Tickets last 100 ticks; renew them at most once a second per job. */
        boolean emptyTicketDueR66(UUID task)
        {long now=level.getGameTime();Long last=emptyTicketedR66.get(task);if(last!=null&&now-last<20&&now>=last)return false;emptyTicketedR66.put(task,now);return true;}
        final Map<UUID,java.util.concurrent.CompletableFuture<NervFlightProofR52.ClampContactSelectionR53>> clampSelectionsR53=new HashMap<>();
        /** R66: when each job's pickup support capture first refused, and the last reason logged for it. */
        final Map<UUID,Long> pickupSupportSinceR66=new HashMap<>();
        final Map<UUID,String> pickupSupportNoteR66=new HashMap<>();
        final Map<UUID,NervHullGroundRecoveryR52.Plan> hullPlans=new HashMap<>();
        final Set<UUID> flightProofAttemptsR53=new HashSet<>();
        final Map<UUID,Long> heldRetryAtR53=new HashMap<>();
        final AirshaftGateClosingR64 closingGatesR64=new AirshaftGateClosingR64();boolean closingGatesSeededR64;
        final AirshaftHoldR65 shaftHoldR65=new AirshaftHoldR65();
        /** R65: the order from the phone. The gates follow it in tick(); a passage in the shaft finishes first. */
        String shaftOrderR65(boolean open)
        {
            boolean declared=AirshaftHoldR65.GATES.stream().allMatch(id->{var r=manifest.directory().declaredResources().get(id);return r!=null&&r.kind()==NervRouteDirectoryR52.ResourceKind.DOOR;});
            if(!declared||ground()==null)return "ops.projectseele.airroutes.shaft_not_registered";
            if(!saved.fault().isEmpty())return "ops.projectseele.airroutes.the_transport_aircraft_has_not_finished_route";
            if(saved.shaftHeldOpenR65()==open)return open?"ops.projectseele.airroutes.shaft_already_held_open":"ops.projectseele.airroutes.shaft_already_closed";
            saved.shaftHeldOpenR65(open);shaftHoldR65.ordered();
            // The closing stroke needs its chunks for as long as the opening did.
            if(!open)for(String id:AirshaftHoldR65.GATES)closingGatesR64.noted(id,level.getGameTime());
            boolean passage=saved.jobs().stream().anyMatch(j->j.active()&&j.mechanisms().stream().anyMatch(AirshaftHoldR65::shaftGate));
            com.projectseele.ProjectSeele.LOGGER.info("R65 transport shaft: ordered {}",open?"open":"closed");
            return open?"ops.projectseele.airroutes.shaft_opening":passage?"ops.projectseele.airroutes.shaft_closing_after_passage":"ops.projectseele.airroutes.shaft_closing";
        }
        String shaftStatusR65()
        {
            if(ground()==null)return "";
            boolean held=saved.shaftHeldOpenR65();float least=1,most=0;boolean seen=false;
            for(String id:AirshaftHoldR65.GATES){float p=ground().owner().airshaftGateProgressR65(level,id);if(p<0)continue;seen=true;least=Math.min(least,p);most=Math.max(most,p);}
            if(held)return !seen||least==1?"ops.projectseele.airroutes.shaft_status_held_open":"ops.projectseele.airroutes.shaft_status_opening";
            return !seen||most==0?"ops.projectseele.airroutes.shaft_status_closed":"ops.projectseele.airroutes.shaft_status_closing";
        }
        Controller(ServerLevel l,NervAirTransportManifestR52 m,NervAirframeGeometryR52 g,NervAirTransportStateR52 s){level=l;manifest=m;geometry=g;saved=s;}
        NervRouteRuntimeR52.FlightContext ground(){return NervRouteRuntimeR52.flightContext(level);}
        Original original(int variant,UUID commander)
        {
            var unit=manifest.directory().unit(variant);if(unit==null||!(level.getEntity(unit.eva()) instanceof EvaUnit01Entity eva))return null;UUID pilot=null;
            if(level.getEntity(unit.plug()) instanceof EntryPlugCarrierEntity plug&&plug.getFirstPassenger()!=null)pilot=plug.getFirstPassenger().getUUID();
            else if(eva.getPersistentData().hasUUID("R49EjectedPilot"))pilot=eva.getPersistentData().getUUID("R49EjectedPilot");if(pilot==null)return null;
            var deployed=NervRouteRuntimeR52.originalForFlight(level,variant,commander);if(deployed!=null&&!deployed.pilot().equals(pilot))return null;var o=deployed!=null?deployed:new Original(manifest.directory().epoch(),variant,unit.eva(),unit.plug(),pilot,commander,AutoSortieR32.missionToken(level,variant),manifest.dimension());var tag=eva.getPersistentData();var assignment=TvCampaignSavedData.get(level).sorties.get(variant);
            boolean owns=pilot.equals(commander)&&level.getEntity(pilot) instanceof ServerPlayer player&&!player.isSpectator()&&NervStaffDialogue.authorized(player)||tag.hasUUID("R32SortieCommander")&&tag.getUUID("R32SortieCommander").equals(commander)||assignment!=null&&commander.equals(assignment.commander)||tag.hasUUID("R49RecoveryOwner")&&tag.getUUID("R49RecoveryOwner").equals(commander);return owns?o:null;
        }
        String request(int variant,UUID commander,Intent intent,int x,int z)
        {return request(variant,commander,intent,x,z,null);}
        String request(int variant,UUID commander,Intent intent,int x,int z,String receiverId)
        {return request(variant,commander,intent,x,z,receiverId,null);}
        String request(int variant,UUID commander,Intent intent,int x,int z,String receiverId,Integer y)
        {
            if(receiverId!=null)
            {
                var selected=manifest.receiver(receiverId);
                if(intent==Intent.RECOVER)
                {
                    if(selected==null||selected.delivery()||!selected.reverseRoutes().containsKey(variant))return "所选接收口没有登记本机的回库路线。";
                    var route=manifest.directory().route(selected.reverseRoutes().get(variant));
                    var port=manifest.directory().ports().get(receiverId);
                    if(route==null||!route.recovery()||route.variant()!=variant||!receiverId.equals(route.port())
                            ||port==null||!Objects.equals(port.reverseRoutes().get(variant),route.id()))return "所选接收口的回库路线尚未就绪。";
                }
                else if(selected==null||!selected.delivery())return "远山运输接应口尚未登记。";
            }
            var ground=ground();if(ground==null||!saved.fault().isEmpty())return status(level);var original=original(variant,commander);if(original==null)return "机体、插入栓、驾驶员或任务归属尚未就绪。";
            if(intent==Intent.RECOVER&&NervRouteRuntimeR52.originalForFlight(level,variant,commander)==null)return "机体的出击记录与回库接应尚未接通，机体保持原位。";
            if(saved.payload(original.eva())!=null)return "这台机体已有运输任务。";
            // R65: a Unit lying prone or crouching is stood up first; the request is made again once it stands.
            String rising=TransportStandUpR65.standFirst(level,level.getEntity(original.eva()) instanceof EvaUnit01Entity unit?unit:null,commander,
                    ()->request(variant,commander,intent,x,z,receiverId,y));
            if(rising!=null)return rising;
            if(intent==Intent.RECOVER&&receiverId==null&&NervRouteRuntimeR52.atRecoveryPortR54(level,variant))
                return NervRouteRuntimeR52.recover(level,variant).message();
            var eva=(EvaUnit01Entity)level.getEntity(original.eva());Kind kind=EntryPlugEjectionR48.originalFieldEjection(level,variant,eva,original.pilot())?Kind.HULL_ONLY_RECOVERY:Kind.OCCUPIED;
            var data=new CompoundTag();data.putString("AssemblyKindR52",kind.name());data.putBoolean("Returning",intent==Intent.RECOVER);data.putString("Intent",intent.name());var preview=ground.owner().previewFlight(level,original,kind,data);if(preview==null)return "机体须先在地面上站稳，才能安排空运。";
            Vec3 actualFoot=preview.root().transformPoint(preview.binding().contactCentre());var region=manifest.region(actualFoot);if(region==null)return "当前位置尚未开放空运接载。";
            var candidates=manifest.missions().values().stream().filter(m->(m.intent()==intent||intent==Intent.DELIVER&&m.intent()==Intent.FAR_MOUNTAIN)&&m.variants().contains(variant)&&m.region()==region)
                    .filter(m->!manifest.missions().containsKey(m.id()+NervSurfaceFlightsR64.SUFFIX))
                    .filter(m->receiverId!=null?m.receiver().equals(receiverId):intent==Intent.RECOVER||NervAirDeliveryTargetR53.selected(m)||nearDestination(m,x,z))
                    .toList();
            var plans=new HashMap<Mission,CompoundTag>();var costs=new HashMap<Mission,Long>();
            for(var m:candidates)
            {
                var plan=data.copy();plan.putString("Intent",m.intent().name());plan.put("PickupRoot",NervAircraftFrameR52.encodeRigid(preview.root()));
                if(y!=null)plan.putInt("DeliveryYR53",y);
                if(NervAirDeliveryTargetR53.selected(m)&&(!NervAirDeliveryTargetR53.prepare(level,preview,manifest.receiver(m.receiver()),x,z,plan)
                        ||manifest.region(NervAirDeliveryTargetR53.receiver(manifest.receiver(m.receiver()),plan).stopped().translation())!=manifest.receiver(m.receiver()).region()))continue;
                var clocks=new CompoundTag();var doors=new HashSet<String>();long cost=0;
                for(var chain:List.of(m.outbound(),m.loaded(),m.retreat()))for(String id:chain)
                {
                    var c=manifest.corridor(id);boolean loaded=chain==m.loaded();
                    int ticks=NervAirTravelR53.ticks(c,startFrame(m,c,preview,plan,loaded),endFrame(m,c,preview,plan,loaded));clocks.putInt(id,ticks);
                    var reverse=manifest.reverse(c);if(reverse!=null)clocks.putInt(reverse.id(),ticks);
                    if(chain!=m.retreat()){cost+=ticks;doors.addAll(c.gates());}
                }
                // Receiver delivery waits for this same unit's empty rack.
                // Include its real rail journey or a slightly shorter flight
                // can send a city recovery to Hakone and wait minutes there.
                if(intent==Intent.RECOVER)
                    cost+=NervEmptyCarrierTransferR52.arrivalTicks(level,original,m.receiver());
                cost+=160L*doors.size();plan.put("AirCorridorTicksR53",clocks);plans.put(m,plan);costs.put(m,cost);
            }
            candidates=candidates.stream().filter(plans::containsKey).sorted(Comparator.<Mission,Boolean>comparing(m->region==NervRouteDirectoryR52.Region.SURFACE
                    &&manifest.receiver(m.receiver()).region()==region&&manifest.node(manifest.aircraft().get(m.aircraft()).stand()).region()!=region)
                    .thenComparingLong(costs::get)
                    .thenComparing(m->manifest.node(manifest.aircraft().get(m.aircraft()).stand()).region()!=region)
                    .thenComparing(Mission::id)).toList();
            String blocked=receiverId!=null&&intent==Intent.RECOVER?"当前位置尚无通往所选接收口的已登记回收航路。":"当前位置尚未配置空运接载区。";
            for(var m:candidates)
            {
                if(manifest.receiver(m.receiver()).delivery()&&kind!=Kind.OCCUPIED)continue;data=plans.get(m);var aircraft=manifest.aircraft().get(m.aircraft());
                if(saved.aircraft(aircraft.entity())!=null||!(level.getEntity(aircraft.entity()) instanceof UNTransportEntity plane)||plane.carrying())
                {blocked="运输机正在执行其他接载任务。";continue;}
                if(!aircraftSupported(aircraft)||!NervAirTransportManifestR52.same(NervAircraftFrameR52.actual(plane),manifest.node(aircraft.stand()).frame().plane()))
                {blocked="运输机的停机位或支承尚未就绪。";continue;}
                data.put("PickupRoot",NervAircraftFrameR52.encodeRigid(preview.root()));
                var pickupCells=pickupSpaces(m,preview);data.put("PickupHeldSpaces",writeList(pickupCells));var standFrame=frameAt(m,aircraft.stand(),preview,data,false);var initialClock=NervAircraftFrameR52.rotorClock(plane);var required=new HashSet<>(sourceSpaces(preview,standFrame,standFrame,false,initialClock,initialClock+1,manifest.node(aircraft.stand()).spaces()));required.addAll(pickupCells);
                if(!ground.pool().resourcesAvailable(null,required)){blocked="接载区或航路正在被其他编队占用。";continue;}
                if(!NervAircraftFrameR52.bind(plane,manifest,aircraft)){blocked="运输机不在停机位上。";continue;}
                var stand=manifest.node(aircraft.stand());var heldSpaces=new HashSet<>(stand.spaces());heldSpaces.addAll(pickupCells);var frame=frameAt(m,aircraft.stand(),preview,data,false);
                // Region tickets complete asynchronously. Before a job exists,
                // only this candidate's stopped source needs a synchronous read.
                // The unchanged proof still decides every collision and SPACE.
                var stoppedSource=NervFlightProofR52.prepareSourceSweepR52(level,geometry,preview,frame,frame,initialClock,initialClock+1,false);
                var stoppedChunks=new HashSet<ChunkPos>();
                for(var box:stoppedSource.envelopes())for(int cx=(int)Math.floor(box.minX)>>4;cx<=(int)Math.floor(box.maxX)>>4;cx++)for(int cz=(int)Math.floor(box.minZ)>>4;cz<=(int)Math.floor(box.maxZ)>>4;cz++)stoppedChunks.add(new ChunkPos(cx,cz));
                for(var at:stoppedChunks)if(level.getChunkSource().getChunkNow(at.x,at.z)==null)level.getChunk(at.x,at.z);
                var stationary=proof(aircraft.entity(),preview,frame,frame,heldSpaces,false);
                if(stationary==null){blocked="正在确认停机位和待接载机体的状态。";continue;}
                UUID task=UUID.randomUUID();var access=access(original,kind,aircraft.entity(),stationary,false);
                if(!ground.pool().reserveFlight(task,original,aircraft.entity(),kind,heldSpaces,Set.of(),access)){blocked="机体或运输机的上一次任务尚未交接完成。";continue;}
                data.putString("FlightStage","PREFLIGHT");NervAircraftFrameR52.putFrame(data,"Frame",frame);data.putInt("PassedOutbound",0);var j=new Job(task,aircraft.entity(),original,kind,manifest.fingerprint(),m.id(),m.receiver(),0,0,Phase.PREPARE,Phase.PREPARE,false,false,false,heldSpaces,Set.of(),data,"");save(j);previews.put(task,preview);return "已安排运输机，正在准备接载。";
            }
            return blocked;
        }
        boolean nearDestination(Mission m,int x,int z){var p=manifest.receiver(m.receiver()).stopped().translation();return Math.abs(p.x-x)<=.5&&Math.abs(p.z-z)<=.5;}
        boolean cells(List<Cell> cells){for(var c:cells)if(!level.hasChunkAt(c.position())||NervTraversalPolicyR53.strict(level)&&!BlockStateParser.serialize(level.getBlockState(c.position())).equals(c.state()))return false;return true;}
        boolean aircraftSupported(Aircraft aircraft)
        {
            if(!NervTraversalPolicyR53.strict(level))
                return level.getEntity(aircraft.entity()) instanceof UNTransportEntity plane
                        &&plane.isNerv()&&!plane.groundCart()&&plane.serial()==aircraft.serial()
                        &&EntryPlugEjectionR48.loaded(level,plane.getBoundingBox());
            if(!cells(aircraft.support()))return false;var plane=manifest.node(aircraft.stand()).frame().plane();for(var local:geometry.bearingPatches()){var patch=NervRigidMeshSweepR52.transformed(local,plane);var surface=new net.minecraft.world.phys.AABB(patch.minX,patch.minY-.001,patch.minZ,patch.maxX,patch.minY,patch.maxZ);var supports=new ArrayList<net.minecraft.world.phys.AABB>();for(var cell:aircraft.support())for(var shape:level.getBlockState(cell.position()).getCollisionShape(level,cell.position()).toAabbs()){var actual=shape.move(cell.position());if(Math.abs(actual.maxY-patch.minY)<=.002)supports.add(new net.minecraft.world.phys.AABB(actual.minX,patch.minY-.001,actual.minZ,actual.maxX,patch.minY,actual.maxZ));}if(!NervAirspaceCoverageR52.covered(surface,supports))return false;}return true;
        }
        boolean gates(Corridor c){for(String id:c.gates())if(!ground().nativeAccess().resourceReady(id,true))return false;return cells(manifest.node(c.to()).cells());}
        boolean gates(Corridor c,Mission m,CompoundTag data)
        {
            if(!NervAirDeliveryTargetR53.selected(m)||!data.contains("DeliveryTargetR53"))return gates(c);
            for(String id:c.gates())if(!ground().nativeAccess().resourceReady(id,true))return false;
            var r=manifest.receiver(m.receiver());
            if(c.to().equals(r.node()))return cells(NervAirDeliveryTargetR53.receiver(r,data).supports());
            if(c.to().startsWith(r.node()+"/")&&!c.to().startsWith(m.pickupNode()))return true;
            return cells(manifest.node(c.to()).cells());
        }
        Set<String> receiverDoors(Mission m){var receiver=manifest.receiver(m.receiver());var doors=new HashSet<>(receiver.gates());if(!receiver.delivery())doors.addAll(ground().owner().flightReceiverGates(level,receiver.port()));return Set.copyOf(doors);}
        private record GatePreparation(Job job,boolean ready){}
        GatePreparation prepareDoors(Job j,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data,Set<String> needed)
        {
            if(!j.mechanisms().containsAll(needed))
            {
                var union=new HashSet<>(j.mechanisms());union.addAll(needed);var stationary=proof(j.aircraft(),p,current,current,j.spaces(),j.carrying()||!j.payloadTransferred()&&(data.getBoolean("FlightWaitingR52")||data.getString("FlightStage").equals("TRANSFER")));
                if(stationary==null||!ground().pool().retargetFlightSpaces(j.task(),j.spaces(),union,access(j.original(),j.kind(),j.aircraft(),stationary,j.payloadTransferred()))){hold(j,"等待舱门可用");return new GatePreparation(j,false);}
                j=j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),j.spaces(),union,data,"");save(j);
            }
            boolean ready=needed.stream().allMatch(id->ground().nativeAccess().resourceReady(id,true));
            if(!ready)ready=ground().owner().prepareFlightGates(level,j.original(),j.kind(),needed,data)&&needed.stream().allMatch(id->ground().nativeAccess().resourceReady(id,true));
            // Door actuators advance once per call. HOLD retries only every
            // ten ticks and would stretch a normal opening tenfold.
            if(!ready){save(j.update(j.leg(),j.age(),Phase.PREPARE,j.carrying(),j.payloadTransferred(),j.spaces(),j.mechanisms(),data,"舱门正在开启"));}
            return new GatePreparation(j,ready);
        }
        Set<String> pickupSpaces(Mission m,NervFlightProofR52.FlightPickupPreview p){return !NervTraversalPolicyR53.strict(level)||manifest.directory().dynamicSpacesR52().domains().isEmpty()?manifest.node(m.pickupNode()).spaces():manifest.directory().dynamicSpacesR52().required(manifest.dimension(),p.cargoEnvelopes(p.root(),p.root()),ground().bindings());}
        Frame startFrame(Mission m,Corridor c,NervFlightProofR52.FlightPickupPreview p,CompoundTag data,boolean loaded)
        {return frameAt(m,c.from(),p,data,loaded);}
        Frame endFrame(Mission m,Corridor c,NervFlightProofR52.FlightPickupPreview p,CompoundTag data,boolean loaded)
        {return frameAt(m,c.to(),p,data,loaded);}
        Frame frameAt(Mission m,String node,NervFlightProofR52.FlightPickupPreview p,CompoundTag data,boolean loaded)
        {
            var declared=manifest.node(node).frame();var pickup=NervAircraftFrameR52.decodeRigid(data.getCompound("PickupRoot"));var actual=NervAirDeliveryTargetR53.frame(m,node,manifest.receiver(m.receiver()),NervActualPickupFramesR52.at(manifest,m,node,pickup,loaded),data);var cargo=actual.cargo();var plane=actual.plane();
            // Legacy prone targets applied pitch before heading, turning the
            // face upward. Restore heading * local pitch for every such target;
            // the captured pickup pose and the supported receiver stay untouched.
            if(loaded&&cargo!=null&&!node.equals(m.pickupNode())&&declared.cargo()!=null)
            {
                double half=Math.sqrt(.5);
                double legacyDot=(declared.cargo().qy()-declared.cargo().qz())*half;
                if(Math.abs(legacyDot)>1-1e-6)
                {
                    cargo=new RigidTransform(cargo.translation(),0,(float)half,(float)half,0);
                    if(p!=null&&data.getBoolean("CompactFlightR54"))
                    {
                        double keel=NervRigidMeshSweepR52.transformed(geometry.bodyMesh().bounds(),plane).minY;
                        double top=p.cargoEnvelopes(cargo,cargo).stream().mapToDouble(box->box.maxY).max().orElse(cargo.translation().y);
                        cargo=RigidTransform.of(cargo.translation().add(0,Math.max(0,keel-4-top),0),cargo.rotation());
                    }
                }
            }
            var receiver=manifest.receiver(m.receiver());if(loaded&&node.equals(receiver.node())&&!receiver.delivery()){if(p!=null&&p.kind()==Kind.HULL_ONLY_RECOVERY){var plan=recoveryPlan(m,p,data);if(plan==null)throw new IllegalStateException("Actual original hull source cannot plan this declared receiver");cargo=plan.waitingRoot();}else{var resolved=resolvedReceiver(m,p,data);if(resolved==null)throw new IllegalStateException("Actual original binding cannot resolve this typed receiver");cargo=resolved.stopped();}plane=RigidTransform.of(plane.translation().add(cargo.translation().subtract(receiver.stopped().translation())),plane.rotation());}
            float hoist=loaded&&cargo!=null&&data.getBoolean("CompactFlightR54")?(float)Math.max(24,plane.translation().y-cargo.translation().y):declared.rig().hoist();
            return NervAirRescueApproachR53.frame(m,node,new Frame(plane,cargo,new Rig(hoist,loaded?1:0,loaded?0:1)),data);
        }
        Receiver resolvedReceiver(Mission m,NervFlightProofR52.FlightPickupPreview p,CompoundTag data)
        {var r=manifest.receiver(m.receiver());if(r.delivery())return NervAirDeliveryTargetR53.receiver(r,data);if(p==null)return null;RigidTransform root;if(p.kind()==Kind.HULL_ONLY_RECOVERY){var plan=recoveryPlan(m,p,data);root=plan==null?null:plan.stoppedRoot();}else root=ground().owner().resolveFlightReceiverCargoRootR52(level,p.original(),p.kind(),r.port(),data);return root==null?null:new Receiver(r.port(),r.region(),r.node(),root,r.reverseRoutes(),false,r.supports(),r.gates());}
        NervHullGroundRecoveryR52.Plan recoveryPlan(Mission m,NervFlightProofR52.FlightPickupPreview p,CompoundTag data)
        {
            if(p==null||p.kind()!=Kind.HULL_ONLY_RECOVERY)return null;var prior=hullPlans.get(p.original().eva());if(prior!=null&&prior.port().equals(m.receiver())&&!data.getCompound("HullGroundRecoveryR52").isEmpty())return prior;
            if(!data.getCompound("HullGroundRecoveryR52").isEmpty()&&!data.getCompound("HullGroundRecoveryR52").getString("Port").equals(m.receiver())){data.remove("HullGroundRecoveryR52");data.remove("HullRecoveryAgeR52");}
            try{var next=NervHullGroundRecoveryR52.plan(level,p,manifest.receiver(m.receiver()),data);if(next!=null)hullPlans.put(p.original().eva(),next);return next;}catch(java.io.IOException|IllegalArgumentException|IllegalStateException missing){return null;}
        }
        Set<String> sourceSpaces(NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to,boolean movingCargo,double rotorFrom,double rotorTo,Set<String> fallback){if(!NervTraversalPolicyR53.strict(level)||manifest.directory().dynamicSpacesR52().domains().isEmpty())return fallback;return sourceSpaces(NervFlightProofR52.prepareSourceSweepR52(level,geometry,p,from,to,rotorFrom,rotorTo,movingCargo),fallback);}
        Set<String> sourceSpaces(NervFlightProofR52.PreparedSourceSweepR52 prepared,Set<String> fallback){if(!NervTraversalPolicyR53.strict(level)||manifest.directory().dynamicSpacesR52().domains().isEmpty())return fallback;return manifest.directory().dynamicSpacesR52().required(manifest.dimension(),prepared.envelopes(),ground().bindings());}
        NervFlightProofR52.CheckedFlightStep proof(UUID plane,NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to,Set<String> spaces,boolean movingCargo)
        {return proof(plane,p,from,to,spaces,movingCargo,false,false);}
        NervFlightProofR52.CheckedFlightStep towProof(UUID plane,NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to,Set<String> spaces)
        {return proof(plane,p,from,to,spaces,true,true,false);}
        NervFlightProofR52.CheckedFlightStep corridorProof(Corridor corridor,UUID plane,NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to,Set<String> spaces,boolean movingCargo)
        {return proof(plane,p,from,to,spaces,movingCargo,false,corridor.id().startsWith(NervSurfaceFlightsR64.CORRIDOR));}
        NervFlightProofR52.CheckedFlightStep proof(UUID plane,NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to,Set<String> spaces,boolean movingCargo,boolean compressCanopy,boolean direct)
        {
            flightProofAttemptsR53.add(plane);
            // A waiting ground payload is reserved, not carried by the distant
            // empty aircraft. Clamp deployment and actual cargo steps stay exact.
            var activeJob=saved.aircraft(plane);
            if(!NervTraversalPolicyR53.strict(level)&&activeJob!=null&&!activeJob.carrying()
                    &&level.getEntity(plane) instanceof UNTransportEntity activePlane&&!activePlane.carrying()
                    &&from.cargo()==null&&to.cargo()==null&&from.rig().deployment()==0&&to.rig().deployment()==0)
                movingCargo=false;
            if(!flightEntityChunksReadyR53(p,from,to,movingCargo))return null;
            double clock=level.getEntity(plane) instanceof UNTransportEntity entity?NervAircraftFrameR52.rotorClock(entity):0;
            // Keep the waiting EVA's space from the initial reservation until
            // pickup; the hold flag is set only after that reservation is used.
            try{var job=saved.aircraft(plane);var prepared=NervFlightProofR52.prepareSourceSweepR52(level,geometry,p,from,to,clock,clock+1,movingCargo);
                var actual=direct?manifest.directory().dynamicSpacesR52().required(manifest.dimension(),prepared.envelopes(),ground().bindings()):sourceSpaces(prepared,spaces);
                if((direct||NervTraversalPolicyR53.strict(level))&&!manifest.directory().dynamicSpacesR52().domains().isEmpty()&&!movingCargo&&p!=null&&from.cargo()==null&&to.cargo()==null&&(job==null||!job.payloadTransferred()&&!job.carrying())){var union=new HashSet<>(actual);union.addAll(manifest.directory().dynamicSpacesR52().required(manifest.dimension(),p.cargoEnvelopes(p.root(),p.root()),ground().bindings()));actual=Set.copyOf(union);}
                tickets(actual);
                if(p==null&&job!=null&&job.payloadTransferred())return NervFlightProofR52.checkAircraftStep(level,manifest,geometry,plane,job.original(),job.kind(),from,to,actual,ground().bindings(),clock,clock+1,prepared);
                var checked=NervFlightProofR52.checkStep(level,manifest,geometry,plane,p,from,to,actual,ground().bindings(),clock,clock+1,movingCargo,prepared);
                if(checked==null&&movingCargo)checked=NervFlightProofR52.staticCanopyHoldR53(level,manifest,geometry,plane,p,from,to,actual,ground().bindings(),clock,clock+1,prepared);
                if(checked!=null||!compressCanopy||!NervFlightProofR52.recoveryCanopyR53(level,manifest,geometry,plane,p,from,to,actual,ground().bindings(),prepared,true))return checked;
                return NervFlightProofR52.checkStep(level,manifest,geometry,plane,p,from,to,actual,ground().bindings(),clock,clock+1,movingCargo,prepared);
            }catch(IllegalArgumentException|IllegalStateException invalid){com.projectseele.ProjectSeele.LOGGER.debug("R52 actual flight SPACE rejected plane={} from={} to={}: {}",plane,from,to,invalid.toString());return null;}
        }
        boolean flightEntityChunksReadyR53(NervFlightProofR52.FlightPickupPreview preview,Frame from,Frame to,boolean cargo)
        {
            var points=new ArrayList<Vec3>();
            for(var frame:List.of(from,to))
            {
                points.add(frame.plane().translation());
                if(cargo&&preview!=null){var root=frame.cargo()==null?preview.root():frame.cargo();points.add(root.translation());
                    if(preview.kind()==Kind.OCCUPIED){var plug=preview.sample(root).plugWorld();points.add(plug.translation());points.add(plug.transformPoint(EntryPlugKinematics.PILOT_SEAT_P));}}
            }
            // FULL block data alone does not retain UUID tracking across setPos.
            // Both ends of every original actor must be entity-ticking first.
            for(var point:points)ticketAt(point);
            for(var point:points){var pos=BlockPos.containing(point);if(!level.areEntitiesLoaded(new ChunkPos(pos).toLong())||!level.isPositionEntityTicking(pos))return false;}
            return true;
        }
        FlightAccess access(Original o,Kind kind,UUID plane,NervFlightProofR52.CheckedFlightStep proof,boolean transferred)
        {return access(o,kind,plane,proof,transferred,null,null);}
        FlightAccess access(Original o,Kind kind,UUID plane,NervFlightProofR52.CheckedFlightStep proof,boolean transferred,NervFlightProofR52.CheckedAirDelivery delivery,CompoundTag data)
        {
            return new FlightAccess()
            {
                public Set<String> checkedSourceSpacesR52(){return manifest.directory().dynamicSpacesR52().domains().isEmpty()?null:proof!=null&&proof.current(level)?proof.spaces():Set.of();}
                private boolean resourceProof(Set<NervRouteDirectoryR52.Resource> declared){var spaces=new HashSet<String>();for(var r:declared){if(r.kind()==NervRouteDirectoryR52.ResourceKind.SPACE)spaces.add(r.id());else if(r.kind()!=NervRouteDirectoryR52.ResourceKind.DOOR||!(ground().nativeAccess().resourceReady(r.id(),true)||canPrepareClosed(proof)&&(ground().nativeAccess().resourceReady(r.id(),false)||alreadyOwnsActualGate(r.id()))))return false;}return proof.spaces().equals(spaces);}
                private boolean alreadyOwnsActualGate(String id){var job=saved.aircraft(plane);var lease=job==null?null:ground().pool().queryFlight(job.task());return lease!=null&&lease.aircraft().equals(plane)&&lease.original().equals(o)&&lease.mechanisms().contains(id)&&ground().owner().flightGateSampleCurrent(level,id);}
                private boolean canPrepareClosed(NervFlightProofR52.CheckedFlightStep checked){return checked.from().rig().equals(checked.to().rig())&&NervAirTransportManifestR52.same(checked.from().plane(),checked.to().plane())&&(checked.from().cargo()==null?checked.to().cargo()==null:NervAirTransportManifestR52.same(checked.from().cargo(),checked.to().cargo()));}
                public boolean sameOriginalAssembly(Original x){return sameMovingAssembly(x,Kind.OCCUPIED);}
                public boolean sameMovingAssembly(Original x,Kind k){var transport=new CompoundTag();transport.putBoolean("FlightTransportR53",true);transport.putString("AssemblyKindR52",k.name());ground().nativeAccess().ownerData(transport);return x.equals(o)&&k==kind&&ground().nativeAccess().sameAssembly(x,k);}
                public boolean checkedSupportedDelivery(Original x,Kind k){return delivery!=null&&delivery.current(level)&&x.equals(o)&&k==kind&&ground().owner().acceptAirDelivery(level,delivery,data);}
                public boolean originalAircraft(UUID id){return id.equals(plane)&&level.getEntity(id) instanceof UNTransportEntity p&&p.isNerv()&&!p.groundCart()&&manifest.aircraft().values().stream().anyMatch(a->a.entity().equals(id)&&a.serial()==p.serial());}
                public boolean checkedFlightGeometry(Original x,Set<NervRouteDirectoryR52.Resource> spaces,boolean restoring){return proof!=null&&proof.current(level)&&x.equals(o)&&!transferred&&resourceProof(spaces);}
                public boolean checkedAircraftOnlyGeometry(UUID id,Set<NervRouteDirectoryR52.Resource> spaces,boolean restoring){return proof!=null&&proof.current(level)&&id.equals(plane)&&resourceProof(spaces);}
            };
        }
        void save(Job j){var lease=ground()==null?null:ground().pool().queryFlight(j.task());if(lease!=null)j=j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),lease.spaces(),lease.mechanisms(),j.ownerData(),j.waiting());saved.put(j);}
        void hold(Job j,String reason){com.projectseele.ProjectSeele.LOGGER.debug("R52 flight hold task={} reason={}",j.task(),reason);save(j.hold(reason));}
        /** R66: the rack's leg stays open from the rack's READY to the ground lease (RecoveryHandoverDoorsR66). */
        Set<String> handoverDoorsR66(Job j)
        {
            var receiver=manifest.receiver(j.receiver());var data=j.ownerData();
            if(receiver==null||!RecoveryHandoverDoorsR66.holdsOpen(receiver.delivery(),data.getString("FlightStage"),data.getCompound("EmptyCarrierTransferR52").getString("Stage")))return Set.of();
            var directory=ground().directory();String id=receiver.reverseRoutes().get(j.original().variant());var route=id==null?null:directory.route(id);
            var leg=route==null||route.legs().isEmpty()?null:directory.leg(route.legs().get(0));
            return leg==null?Set.of():Set.copyOf(leg.doors());
        }
        void tick()
        {
            if(ground()==null||!saved.fault().isEmpty())return;flightProofAttemptsR53.clear();for(var j:saved.jobs())if(j.active())
            {
                // A blocked, stationary flight must not repeat the same mesh
                // sweep twenty times a second and starve unrelated machinery.
                if(j.phase()==Phase.HOLD&&level.getGameTime()<heldRetryAtR53.getOrDefault(j.task(),0L))continue;
                try{tick(j);}catch(IllegalArgumentException|IllegalStateException invalid){com.projectseele.ProjectSeele.LOGGER.warn("R52 air job {} rejected",j.task(),invalid);hold(j,"当前状态正在核对，机体保持原位");}
                var after=saved.job(j.task());
                if(after!=null&&after.phase()==Phase.HOLD)heldRetryAtR53.put(j.task(),level.getGameTime()+10);
                else heldRetryAtR53.remove(j.task());
            }
            for(var aircraft:manifest.aircraft().values())try{pulseStoppedRotors(aircraft);}catch(IllegalArgumentException|IllegalStateException invalid){var j=saved.aircraft(aircraft.entity());if(j!=null)hold(j,"原旋翼实际停止样本验证失败："+invalid.getMessage());}
            // Retain only gates leased by the current passage. A distant held pickup must not leave the entire shaft open.
            var used=new HashSet<String>();for(var j:saved.jobs())if(j.active()){used.addAll(j.mechanisms());used.addAll(handoverDoorsR66(j));}
            long gateTime=level.getGameTime();
            for(var resource:manifest.directory().declaredResources().values())
            {
                String id=resource.id();
                if(resource.kind()!=NervRouteDirectoryR52.ResourceKind.DOOR
                        ||!(id.startsWith("bank_")||id.startsWith("remote_airshaft_")))continue;
                // The remote shaft's two doors are also looked at once after loading, for a session
                // that stopped mid-stroke and left them ajar.
                if(used.contains(id)||!closingGatesSeededR64&&id.startsWith("remote_airshaft_"))closingGatesR64.noted(id,gateTime);
                // R65: the shaft held open on an order from the phone is opened here and is not closed again.
                var step=shaftHoldR65.step(id,saved.shaftHeldOpenR65(),used.contains(id),ground().pool().resourcesAvailable(null,Set.of(id)),gateTime);
                if(step==AirshaftHoldR65.Step.OPEN){tickets(Set.of(id));if(ground().owner().openIdleAirshaftGateR65(level,id))shaftHoldR65.opened(id);}
                if(step!=AirshaftHoldR65.Step.CLOSE)continue;
                // The closing stroke outlasts the passage's own chunk tickets.
                if(closingGatesR64.keepLoaded(id,gateTime))tickets(Set.of(id));
                if(ground().owner().closeIdleAirshaftGateR53(level,id))closingGatesR64.closed(id);
            }
            closingGatesSeededR64=true;
            NervAirRescueApproachR53.settleParked(level);
            long now=level.getGameTime();
            for(var j:saved.jobs())
            {
                // R66: four moments of a flight reach the chat, its waits go over the hotbar (TransportReportR66).
                if(!j.active()){reportMemoryR66.remove(j.task());continue;}
                var owner=level.getServer().getPlayerList().getPlayer(j.original().owner());
                if(owner==null||!(level.getEntity(j.aircraft()) instanceof UNTransportEntity aircraft))continue;
                var say=TransportReportR66.step(reportMemoryR66.computeIfAbsent(j.task(),task->new TransportReportR66.Memory()),now,
                        j.phase(),j.carrying(),j.reportMomentR66(),humanWaitingR52(j.waiting()),j::reportSaidR66);
                var unit=OperationText.unit(j.original().variant());
                var receiver=manifest.receiver(j.receiver());
                String to=receiver!=null&&!receiver.delivery()?"rack":"drop";
                switch(say.moment())
                {
                    case DEPART->owner.sendSystemMessage(Component.translatable("ops.projectseele.airroutes.depart",aircraft.serial(),unit));
                    case LIFTED->owner.sendSystemMessage(Component.translatable("ops.projectseele.airroutes.lifted_"+to,unit));
                    case ARRIVED->owner.sendSystemMessage(Component.translatable("ops.projectseele.airroutes.arrived_"+to,aircraft.serial(),unit));
                    case HANDED->owner.sendSystemMessage(Component.translatable("ops.projectseele.airroutes.handed_"+to,unit));
                    case NONE->{}
                }
                if(say.note()!=null)owner.sendSystemMessage(Component.translatable("ops.projectseele.airroutes.wait_note",
                        aircraft.serial(),unit,aircraft.blockPosition().toShortString(),OperationText.read(say.note())));
                if(say.bar()!=null)owner.displayClientMessage(Component.translatable("ops.projectseele.airroutes.wait_bar",
                        aircraft.serial(),unit,OperationText.read(say.bar())),true);
                if(!say.chat())continue;
                var data=j.ownerData();
                if(say.moment()!=TransportReportR66.Moment.NONE)data.putInt("ReportMomentR66",say.moment().ordinal());
                if(say.note()!=null){var said=data.getList("ReportSaidR66",Tag.TAG_STRING);said.add(StringTag.valueOf(say.note()));data.put("ReportSaidR66",said);}
                save(j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),j.spaces(),j.mechanisms(),data,j.waiting()));
            }
        }
        /** Advance rotors only for an active flight without a rejected step. */
        void pulseStoppedRotors(Aircraft aircraft)
        {
            // A failed actual step already checked this rotor interval. Keep
            // its clock stopped rather than repeat the same proof after HOLD.
            if(!NervTraversalPolicyR53.strict(level)&&flightProofAttemptsR53.contains(aircraft.entity()))return;
            if(!(level.getEntity(aircraft.entity()) instanceof UNTransportEntity plane)||!NervAircraftFrameR52.contextMatches(plane,manifest)||NervAircraftFrameR52.sampledAt(plane)==level.getGameTime())return;
            var current=NervAircraftFrameR52.frame(plane,1);var j=saved.aircraft(aircraft.entity());NervFlightProofR52.CheckedFlightStep checked;
            // Parked aircraft have stopped engines. Re-proving the full static
            // airframe against the hangar every tick can stall unrelated lifts
            // and sortie timers, even when no transport is being requested.
            if(j==null||!j.active()||j.phase()==Phase.HOLD)return;
            if(!sameFlightFrameR53(NervAircraftFrameR52.decode(j.ownerData().getCompound("Frame")),current))return;
            if(ground().pool().queryFlight(j.task())==null||ground().pool().flightQuarantined(j.task()))return;
            var data=j.ownerData();var preview=j.payloadTransferred()?null:previews.get(j.task());
            if(!j.payloadTransferred()&&(preview==null||!preview.shapeCurrent(level)))
            {preview=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(preview!=null)previews.put(j.task(),preview);}
            if(!j.payloadTransferred()&&preview==null)return;
            checked=proof(j.aircraft(),preview,current,current,j.spaces(),j.carrying()||!j.payloadTransferred()&&(data.getBoolean("FlightWaitingR52")||data.getString("FlightStage").equals("TRANSFER")));
            if(checked!=null&&ground().pool().retargetFlightSpaces(j.task(),j.spaces(),j.mechanisms(),access(j.original(),j.kind(),j.aircraft(),checked,j.payloadTransferred())))NervAircraftFrameR52.apply(plane,checked);
        }
        void tick(Job job)
        {
            var m=manifest.missions().get(job.itinerary());if(m==null){hold(job,"保存目录/任务版本已改变");return;}
            // A held job retries every 10 ticks and never reaches the prestage: keep the rack's legs loaded here too, or
            // its rise reads NaN and the captured shape can never match again.
            if(job.carrying()&&!job.payloadTransferred()&&!manifest.receiver(m.receiver()).delivery()
                    &&Set.of("EXTRACT","ALIGN","LOADED").contains(job.ownerData().getString("FlightStage"))&&emptyTicketDueR66(job.task()))
                emptyCarrierTicketsR66(job,m,job.ownerData());
            var hint=job.ownerData();var savedFrame=NervAircraftFrameR52.decode(hint.getCompound("Frame"));ticketAt(savedFrame.plane().translation());if(savedFrame.cargo()!=null)ticketAt(savedFrame.cargo().translation());if(hint.contains("PickupRoot"))ticketAt(NervAircraftFrameR52.decodeRigid(hint.getCompound("PickupRoot")).translation());
            if(!(level.getEntity(job.aircraft()) instanceof UNTransportEntity plane)||!NervAircraftFrameR52.active(plane)){hold(job,"等待同 UUID 原飞机加载；不重造、不复制备份");return;}
            var actualFrame=NervAircraftFrameR52.frame(plane,1);ticketAt(actualFrame.plane().translation());if(actualFrame.cargo()!=null)ticketAt(actualFrame.cargo().translation());
            var data=job.ownerData();releaseIncompleteHullCapture(job,data);var p=previews.get(job.task());if(p==null&&!job.payloadTransferred()){p=ground().owner().previewFlight(level,job.original(),job.kind(),data);if(p==null){hold(job,"重载等待原载荷实际姿势/乘员图恢复");return;}previews.put(job.task(),p);}
            // Shape identity can remain unchanged after a flight, while the
            // captured root still names the pickup point. Delivery admission
            // requires evidence at the actual stopped destination.
            if(!job.payloadTransferred()&&(p==null||!p.current(level))&&Set.of("UNCLAMP","TRANSFER").contains(data.getString("FlightStage"))){var actual=ground().owner().previewFlight(level,job.original(),job.kind(),data);if(actual!=null){p=actual;previews.put(job.task(),p);}}
            var current=NervAircraftFrameR52.decode(data.getCompound("Frame"));if(!sameFlightFrameR53(current,actualFrame)){if(!resumeCommittedFlightStepR53(job,m,p,plane,current,actualFrame,data))hold(job,"原飞机保存 fraction 与实际同步帧不同");return;}
            // R65: the Unit is taken standing (EvaUnit01Entity.standForTransportR65). Before the aircraft leaves its
            // stand a pilot's prone or crouch is ended and the flight waits until the Unit is up; the pose the pickup
            // captures is then an upright one, and nothing is left to right under the aircraft.
            if(!job.carrying()&&!job.payloadTransferred()&&!data.getBoolean("FlightWaitingR52")
                    &&data.getString("FlightStage").equals("PREFLIGHT")
                    &&level.getEntity(job.original().eva()) instanceof EvaUnit01Entity rising
                    &&!rising.isNervLogisticsLocked()&&!EvaMechanicalFrameR52.active(rising))
            {
                String up=rising.standForTransportR65();
                if(!up.isEmpty()){hold(job,up);return;}
            }
            // Before pickup custody exists, an occupied EVA still owns its
            // ordinary idle pose. Refresh that observation before testing the
            // captured source; otherwise the old pose blocks entry into the
            // preflight code that was meant to refresh and hold it.
            if(!job.carrying()&&!job.payloadTransferred()&&!data.getBoolean("FlightWaitingR52")
                    &&data.getString("FlightStage").equals("PREFLIGHT")&&p!=null&&!p.current(level)
                    &&level.getEntity(job.original().eva()) instanceof EvaUnit01Entity observed
                    &&!observed.isNervLogisticsLocked()&&!EvaMechanicalFrameR52.active(observed))
            {
                p=ground().owner().previewFlight(level,job.original(),job.kind(),data);
                if(p==null){hold(job,"等待原机体在真实支撑上停稳，原飞机保持原泊位");return;}
                previews.put(job.task(),p);
            }
            var lease=ground().pool().queryFlight(job.task());
            if(!NervAircraftFrameR52.contextMatches(plane,manifest)||!job.payloadTransferred()
                    &&(p==null||!p.shapeCurrent(level)||!access(job.original(),job.kind(),job.aircraft(),null,false).sameMovingAssembly(job.original(),job.kind())))
            {hold(job,"原飞机或载荷身份/姿势来源已改变");return;}
            var held=new HashSet<>(job.spaces());held.addAll(job.mechanisms());
            boolean restore=lease==null||ground().pool().flightQuarantined(job.task())
                    ||!lease.original().equals(job.original())||!lease.aircraft().equals(job.aircraft())||lease.kind()!=job.kind()
                    ||lease.payloadTransferred()!=job.payloadTransferred()
                    ||!lease.spaces().equals(job.spaces())||!lease.mechanisms().equals(job.mechanisms())||!ground().pool().resourcesHeldR52(job.task(),held);
            if(data.getString("FlightStage").equals("RESELECT_RETRACT")&&!p.prepareClampRetractionR53(level,geometry,data))
            {hold(job,"等待原接触夹爪及同一停机体的有限退爪路径");return;}
            // Only uncertain saved claims need stationary readmission. Normal
            // active leases proceed to their actual step/contact proof below.
            if(NervTraversalPolicyR53.strict(level)||restore)
            {
                var stationary=proof(job.aircraft(),p,current,current,job.spaces(),job.carrying()||!job.payloadTransferred()&&(data.getString("FlightStage").equals("TRANSFER")||data.getBoolean("FlightWaitingR52")));if(stationary==null){
                    if(!job.carrying()&&!job.payloadTransferred()&&data.getString("FlightStage").equals("CLAMP")&&!data.getBoolean("RescueContactsRetriedR53")
                            &&clampRigMatches(job.age(),current)&&p.current(level)&&p.beginClampRetractionR53(level,geometry,current,current,data))
                    {
                        data.putBoolean("RescueContactsRetriedR53",true);data.putString("FlightStage","RESELECT_RETRACT");
                        save(job.update(0,job.age(),Phase.RELEASE,false,false,job.spaces(),job.mechanisms(),data,"恢复原夹具接触，准备沿原路径退爪"));
                    }
                    else hold(job,"当前原机体、旋翼或夹具空间受阻/未加载");return;}

                if(lease==null&&!ground().pool().quarantineFlight(new FlightLease(job.task(),job.original(),manifest.directory().fingerprint(),job.spaces(),job.aircraft(),job.kind(),job.payloadTransferred(),job.mechanisms()))){hold(job,"同机/同 EVA/同航路重载租约被占用");return;}
                if(!ground().pool().retargetFlightSpaces(job.task(),job.spaces(),job.mechanisms(),access(job.original(),job.kind(),job.aircraft(),stationary,job.payloadTransferred()))){hold(job,"保存占域等待同机/同原载荷实际完整帧验证");return;}
            }
            String stage=data.getString("FlightStage");if(job.cancelRequested()&&!job.carrying()&&!job.payloadTransferred()&&stage.equals("OUTBOUND")){cancelUnladen(job,m,p,current,data);return;}
            if(Set.of("EXTRACT","ALIGN","LOADED").contains(stage))
            {
                job=prestageEmptyCarrierR66(job,m,data);
                // The captured shape includes the Unit's own detached rack, which the prestage just moved. Capture it
                // again when that is the only difference; a changed body or hands still holds the job above.
                if(job.carrying()&&!job.payloadTransferred()&&p!=null&&!p.shapeCurrent(level)&&p.shapeExceptDetachedCarrierR66(level))
                {var refreshed=ground().owner().previewFlight(level,job.original(),job.kind(),data);if(refreshed!=null){p=refreshed;previews.put(job.task(),p);}}
            }
            if(stage.equals("PREFLIGHT")){preflight(job,m,p,current,data);return;}
            if((stage.equals("CLAMP")||stage.equals("RESELECT_CONTACT"))&&job.cancelRequested()&&!job.carrying()){data.putString("FlightStage","RETRACT_PICKUP");save(job.update(0,job.age(),Phase.RELEASE,false,false,job.spaces(),job.mechanisms(),data,"原夹具连续收回后沿实际航段返场"));return;}
            if(stage.equals("RETRACT_PICKUP")){retractPickup(job,m,p,current,data);return;}
            if(stage.equals("RESELECT_RETRACT")||stage.equals("RESELECT_CONTACT")){reselectClampR53(job,p,current,data);return;}
            if(stage.equals("ALIGN"))
            {
                boolean done=NervAirRescueApproachR53.posture(level,job.original(),job.aircraft(),data,geometry);
                var refreshed=ground().owner().previewFlight(level,job.original(),job.kind(),data);
                if(refreshed!=null)previews.put(job.task(),refreshed);
                if(done)data.putString("FlightStage","LOADED");
                int resumeLeg=data.getInt("RescueAlignResumeLegR53");
                boolean blocked=data.getBoolean("RescuePoseBlockedR53");
                save(job.update(resumeLeg,0,blocked?Phase.HOLD:done?Phase.CRUISE:Phase.CLAMP,true,false,job.spaces(),job.mechanisms(),data,
                        blocked?"扶正空间受阻，夹具保持承托，等待净空":done?"姿态调整完成，继续运输":"机械夹具正在扶正机体并收拢武器"));return;
            }
            if(stage.equals("EXTRACT"))
            {
                var source=NervAircraftFrameR52.decodeRigid(data.getCompound("PickupRoot"));
                var offset=NervAirRescueApproachR53.offset(data);int duration=Math.max(40,(int)Math.ceil(offset.length()*1.875/.6));
                var target=RigidTransform.of(source.translation().add(offset),source.rotation());
                var next=new Frame(current.plane(),source.interpolate(target,ease((job.age()+1D)/duration)),current.rig());
                var checked=towProof(job.aircraft(),p,current,next,job.spaces());
                if(checked==null||!ground().owner().applyFlightStep(level,checked,data)||!NervAircraftFrameR52.apply(plane,checked)){hold(job,"牵引通道受阻或尚未载入，夹具保持承托，等待净空");return;}
                NervAircraftFrameR52.putFrame(data,"Frame",next);
                if(job.age()+1<duration){save(job.update(0,job.age()+1,Phase.CLAMP,true,false,job.spaces(),job.mechanisms(),data,"夹具正在将机体牵引到无遮挡的起吊位置"));return;}
                data.putBoolean("RescueExtractedR53",true);data.putString("FlightStage",job.kind()==Kind.OCCUPIED&&!data.getBoolean("RescueLiftBeforeAlignR53")?"ALIGN":"LOADED");save(job.update(0,0,Phase.ASCEND,true,false,job.spaces(),job.mechanisms(),data,"牵引完成，保持捕获姿态垂直起吊"));return;
            }
            if(stage.equals("CLAMP")){clamp(job,m,p,current,data);return;}if(stage.equals("UNCLAMP")){unclamp(job,m,p,current,data);return;}
            if(stage.equals("TRANSFER")){transfer(job,m,p,current,data);return;}
            List<String> chain=stage.equals("OUTBOUND")?m.outbound():stage.equals("LOADED")?m.loaded():stage.equals("CANCEL")?readList(data,"CancelChain"):m.retreat();
            if(job.leg()>=chain.size()){hold(job,"真实航段索引损坏");return;}var c=manifest.corridor(chain.get(job.leg()));tickets(c);
            var doorPreparation=prepareDoors(job,p,current,data,c.gates());job=doorPreparation.job();if(!doorPreparation.ready())return;
            if(!gates(c,m,data)){hold(job,"等待真实原门/支撑/已声明航段加载");return;}
            boolean loaded=stage.equals("LOADED");var from=startFrame(m,c,p,data,loaded);var to=endFrame(m,c,p,data,loaded);
            if(c.id().endsWith("/actual_loaded_bridge_r53"))
                c=new Corridor(c.id(),c.from(),c.to(),Math.max(1,(int)Math.ceil(from.plane().translation().distanceTo(to.plane().translation())*1.875/2.8)),c.reverseOf(),c.spaces(),c.gates());
            int plannedTicks=data.getCompound("AirCorridorTicksR53").getInt(c.id());
            if(plannedTicks>0)c=new Corridor(c.id(),c.from(),c.to(),plannedTicks,c.reverseOf(),c.spaces(),c.gates());
            if(stage.equals("RETREAT")||stage.equals("CANCEL")){from=new Frame(from.plane(),current.cargo(),new Rig(from.rig().hoist(),0,1));to=new Frame(to.plane(),current.cargo(),new Rig(to.rig().hoist(),0,1));}
            if(loaded&&data.contains(NervAirClearancePlanR53.KEY)){clearanceStepR53(job,m,c,p,plane,current,data);return;}
            int age=job.age();if(age>c.ticks()||loaded!=job.carrying()||plane.carrying()!=job.carrying()){hold(job,"保存时钟/真实携载状态不一致，原位保持");return;}var expected=from.interpolate(to,ease((double)age/c.ticks()));if(!NervAirTransportManifestR52.same(expected.plane(),current.plane())||!expected.rig().equals(current.rig())||loaded&&!NervAirTransportManifestR52.same(expected.cargo(),current.cargo())){hold(job,"航段同 fraction 与原实体不符；不重定位");return;}
            var next=from.interpolate(to,ease((double)Math.min(c.ticks(),age+1)/c.ticks()));var occupied=new HashSet<>(c.spaces());if(!loaded&&data.getBoolean("FlightWaitingR52"))occupied.addAll(readList(data,"PickupHeldSpaces"));var checked=loaded&&job.leg()==0?towProof(job.aircraft(),p,current,next,occupied):corridorProof(c,job.aircraft(),p,current,next,occupied,loaded||data.getBoolean("FlightWaitingR52"));
            // A body clear of the floor can still sit below a hatch side frame.
            // Search a real lateral-then-upward route instead of allowing the
            // next vertical step to pass through that new obstruction.
            if(checked==null&&loaded&&job.leg()==0&&c.gates().isEmpty()
                    &&current.rig().equals(to.rig())
                    &&NervAirClearancePlanR53.translationOnly(current,to)
                    &&flightEntityChunksReadyR53(p,current,next,true))
            {
                data.put(NervAirClearancePlanR53.KEY,NervAirClearancePlanR53.createPickupExit(c.id(),job.leg(),job.age(),current,to));
                save(job.update(job.leg(),job.age(),Phase.HOLD,true,false,job.spaces(),job.mechanisms(),data,"起吊遇到侧向构件，规划实际载荷避让路径"));return;
            }
            // Coordinate receivers can turn a short approach into a long descent.
            // Preserve the current original fraction while a continuous route is proved.
            if(checked==null&&loaded&&job.leg()>0&&c.gates().isEmpty()&&current.cargo()!=null&&to.cargo()!=null
                    &&current.rig().equals(to.rig())&&NervAirClearancePlanR53.translationOnly(current,to)&&current.plane().translation().distanceTo(to.plane().translation())>=128
                    &&manifest.node(c.from()).region()==NervRouteDirectoryR52.Region.SURFACE
                    &&manifest.node(c.to()).region()==NervRouteDirectoryR52.Region.SURFACE&&nativeBlockHitR53(plane,p,current,next))
            {
                data.put(NervAirClearancePlanR53.KEY,NervAirClearancePlanR53.create(c.id(),job.leg(),job.age(),current,to));
                save(job.update(job.leg(),job.age(),Phase.HOLD,true,false,job.spaces(),job.mechanisms(),data,"实际载荷航路受阻，规划连续抬升绕行"));return;
            }
            if(checked==null||!ground().pool().retargetFlightSpaces(job.task(),occupied,c.gates(),access(job.original(),job.kind(),job.aircraft(),checked,job.payloadTransferred()))){hold(job,"等待沿途区块载入或航路腾空");return;}
            EvaUnit01Entity cargo=null;if(loaded){if(!(level.getEntity(job.original().eva()) instanceof EvaUnit01Entity originalCargo)||!originalCargo.isAlive()||originalCargo.getUnitVariant()!=job.original().variant()){hold(job,"等待同 UUID 原载荷实体完成加载");return;}cargo=originalCargo;}
            if(loaded&&!ground().owner().applyFlightStep(level,checked,data)){hold(job,"原整组运动 Owner 拒绝当前实际样本");return;}if(!NervAircraftFrameR52.apply(plane,checked)){hold(job,"原飞机真实样本提交失败");return;}
            NervAircraftFrameR52.putFrame(data,"Frame",next);int cargoId=cargo==null?-1:cargo.getId();plane.rebindCargo(cargoId);plane.cargo(cargoId,loaded,next.rig().deployment());
            if(age+1<c.ticks()){save(job.update(job.leg(),age+1,phase(stage),loaded,job.payloadTransferred(),occupied,c.gates(),data,""));return;}
            if(stage.equals("OUTBOUND"))data.putInt("PassedOutbound",job.leg()+1);
            if(job.leg()+1<chain.size())
            {
                if(loaded&&job.kind()==Kind.OCCUPIED&&data.getBoolean("RescueLiftBeforeAlignR53")
                        &&c.from().equals(m.pickupNode())&&data.getInt("RescuePoseAgeR53")<60)
                {
                    data.putInt("RescueAlignResumeLegR53",job.leg()+1);data.putString("FlightStage","ALIGN");
                    save(job.update(job.leg()+1,0,Phase.CLAMP,true,false,occupied,c.gates(),data,"已离开地面遮挡，夹具承托下调整运输姿态"));return;
                }
                save(job.update(job.leg()+1,0,phase(stage),loaded,job.payloadTransferred(),occupied,c.gates(),data,""));return;
            }
            if(stage.equals("OUTBOUND")){data.putString("FlightStage","CLAMP");save(job.update(0,0,Phase.CLAMP,false,false,occupied,c.gates(),data,""));}
            else if(stage.equals("LOADED")){data.putString("FlightStage","UNCLAMP");save(job.update(0,0,Phase.RELEASE,true,false,c.spaces(),c.gates(),data,""));}
            else{var stand=manifest.aircraft().get(m.aircraft());if(!aircraftSupported(stand)||!NervAirTransportManifestR52.same(next.plane(),manifest.node(stand.stand()).frame().plane())){hold(job,"原飞机未在实际原泊位支撑上到位");return;}if(data.getBoolean("FlightWaitingR52")){var stationaryHold=proof(job.aircraft(),p,next,next,occupied,false);var wait=NervFlightProofR52.holdPickup(level,ground().pool(),job.task(),stationaryHold,p,Set.copyOf(readList(data,"PickupHeldSpaces")),ground().bindings());if(wait==null||!ground().owner().releaseWaitingPickup(level,wait,data)){NervAircraftFrameR52.putFrame(data,"Frame",next);save(job.update(job.leg(),c.ticks(),Phase.HOLD,false,false,occupied,c.gates(),data,"原机已返场；等待原载荷原位解锁"));return;}}if(!clearStandReference(job,next,data,occupied)){save(job.update(job.leg(),c.ticks(),Phase.HOLD,false,job.payloadTransferred(),occupied,c.gates(),data,"原泊位等待实际空机样本收尾"));return;}ground().pool().cancel(job.task(),job.original().owner());save(job.update(job.leg(),c.ticks(),job.cancelRequested()?Phase.CANCELLED:Phase.COMPLETE,false,job.payloadTransferred(),occupied,c.gates(),data,""));}
        }
        boolean nativeBlockHitR53(UNTransportEntity plane,NervFlightProofR52.FlightPickupPreview p,Frame from,Frame to)
        {
            if(!NervTraversalPolicyR53.strict(level))return false;
            double clock=NervAircraftFrameR52.rotorClock(plane);
            var sweep=geometry.sweep(from,to,p.anchors(),p.jawAxes(),clock,clock+1,.005);
            var boxes=new ArrayList<>(sweep.envelopes());boxes.addAll(p.cargoEnvelopes(from.cargo(),to.cargo()));
            for(var box:boxes)if(!EntryPlugEjectionR48.loaded(level,box))return false;
            var seen=new HashSet<net.minecraft.world.phys.AABB>();
            for(var box:boxes)for(var shape:level.getBlockCollisions(plane,box))for(var obstacle:shape.toAabbs())
                if(seen.add(obstacle)&&(sweep.intersects(obstacle)||p.cargoIntersects(from.cargo(),to.cargo(),obstacle)))return true;
            return false;
        }
        int allRotorPhasesClearR53(NervFlightProofR52.FlightPickupPreview p,UNTransportEntity plane,Frame from,Frame to)
        {
            var boxes=new ArrayList<net.minecraft.world.phys.AABB>();
            for(int rotor=0;rotor<4;rotor++)
            {
                double radius=0,low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
                var vertices=geometry.originalRotor(rotor).xyz();
                for(int i=0;i<vertices.length;i+=3){radius=Math.max(radius,Math.hypot(vertices[i],vertices[i+2]));low=Math.min(low,vertices[i+1]);high=Math.max(high,vertices[i+1]);}
                var offset=geometry.rotorLocalFrame(rotor,0).translation();var a=from.plane().transformPoint(offset);var b=to.plane().transformPoint(offset);
                boxes.add(new net.minecraft.world.phys.AABB(Math.min(a.x,b.x)-radius,Math.min(a.y,b.y)+low,Math.min(a.z,b.z)-radius,
                        Math.max(a.x,b.x)+radius,Math.max(a.y,b.y)+high,Math.max(a.z,b.z)+radius).inflate(.005));
            }
            Set<String> spaces;
            try{spaces=manifest.directory().dynamicSpacesR52().required(manifest.dimension(),boxes,ground().bindings());}
            catch(IllegalArgumentException|IllegalStateException outside){return 2;}
            tickets(spaces);var declared=new ArrayList<net.minecraft.world.phys.AABB>();for(String id:spaces)declared.addAll(ground().bindings().get(id).spaces());
            for(var box:boxes){if(!NervAirspaceCoverageR52.covered(box,declared))return 2;if(!EntryPlugEjectionR48.loaded(level,box))return 0;}
            if(!NervTraversalPolicyR53.strict(level))return 1;
            var fixed=NervFlightProofR52.detachedCarrierObstacles(level);if(fixed==null)return 0;
            for(var box:boxes)
            {
                for(var shape:level.getBlockCollisions(plane,box))for(var obstacle:shape.toAabbs())if(box.intersects(obstacle))return 2;
                for(var mesh:fixed)if(mesh.mesh().intersects(mesh.frame(),mesh.frame(),box,.005))return 2;
                if(!level.getEntities(plane,box,e->!p.members().contains(e.getUUID())&&e.isAlive()&&!e.isSpectator()
                        &&(e instanceof net.minecraft.world.entity.LivingEntity||e.canBeCollidedWith())).isEmpty())return 2;
            }
            return 1;
        }

        void clearanceStepR53(Job job,Mission m,Corridor corridor,NervFlightProofR52.FlightPickupPreview p,UNTransportEntity plane,Frame current,CompoundTag data)
        {
            var plan=data.getCompound(NervAirClearancePlanR53.KEY);
            if(!job.carrying()||!plane.carrying()||job.payloadTransferred()||job.age()<0||job.age()>corridor.ticks()
                    ||!NervAirClearancePlanR53.translationOnly(NervAirClearancePlanR53.point(plan,0),NervAirClearancePlanR53.point(plan,3))
                    ||!plan.getString("Corridor").equals(corridor.id())||plan.getInt("Leg")!=job.leg()||plan.getInt("OriginalAge")!=job.age()
                    ||!sameFlightFrameR53(NervAirClearancePlanR53.point(plan,3),endFrame(m,corridor,p,data,true)))
            {hold(job,"绕行计划与原航段不符，保持原位");return;}
            if(plan.getBoolean("Rejected")&&NervTraversalPolicyR53.strict(level))
            {
                if(!plan.getBoolean("PickupExit")||level.getGameTime()<plan.getLong("RetryAt"))
                {hold(job,"完整载荷绕行等待净空，原位承托");return;}
                // Rebuild only the derived route, never the original assembly
                // or its clock. A temporary actor obstruction must not leave
                // an otherwise recoverable order permanently rejected.
                plan=NervAirClearancePlanR53.createPickupExit(corridor.id(),job.leg(),job.age(),current,
                        endFrame(m,corridor,p,data,true));
            }
            if(!plan.getBoolean("Validated")&&NervTraversalPolicyR53.strict(level))
            {
                if(!sameFlightFrameR53(current,NervAirClearancePlanR53.point(plan,0))){hold(job,"绕行检查起点与原实体不符");return;}
                int segment=plan.getInt("CheckSegment"),slice=plan.getInt("CheckSlice"),count=NervAirClearancePlanR53.slices(plan,segment);
                var a=NervAirClearancePlanR53.point(plan,segment);var b=NervAirClearancePlanR53.point(plan,segment+1);
                var from=a.interpolate(b,slice/(double)count);var to=a.interpolate(b,(slice+1D)/count);
                int ticks=Math.max(1,(int)Math.ceil(NervAirClearancePlanR53.ticks(plan,segment)/(double)count));
                var prepared=NervFlightProofR52.prepareSourceSweepR52(level,geometry,p,from,to,0,ticks,true);
                Set<String> spaces;
                try{spaces=sourceSpaces(prepared,corridor.spaces());}
                catch(IllegalArgumentException|IllegalStateException outside)
                {
                    boolean another=plan.getBoolean("PickupExit")&&NervAirClearancePlanR53.raise(plan);
                    if(!another){plan.putBoolean("Rejected",true);plan.putLong("RetryAt",level.getGameTime()+100);}
                    data.put(NervAirClearancePlanR53.KEY,plan);
                    save(job.update(job.leg(),job.age(),Phase.HOLD,true,false,job.spaces(),job.mechanisms(),data,
                            another?"当前方向超出空域，检查其余实际绕行方向":"绕行超出已授权空域，保持原位"));return;
                }
                tickets(spaces);
                for(var box:prepared.envelopes())if(!EntryPlugEjectionR48.loaded(level,box)){hold(job,"正在载入完整载荷绕行通道");return;}
                // The rig and cargo trace the same translation under any easing.
                // Rotor phase depends on waiting time, so preflight also encloses all phases.
                int rotorClear=allRotorPhasesClearR53(p,plane,from,to);
                if(rotorClear==0){hold(job,"正在载入完整旋翼绕行包络");return;}
                if(rotorClear==2||!NervFlightProofR52.pathClear(level,manifest,geometry,job.aircraft(),p,from,to,spaces,ground().bindings(),true,ticks,null,prepared))
                {if(!NervAirClearancePlanR53.raise(plan)){plan.putBoolean("Rejected",true);plan.putLong("RetryAt",level.getGameTime()+100);}}
                else if(slice+1<count)plan.putInt("CheckSlice",slice+1);
                else if(segment<2){plan.putInt("CheckSegment",segment+1);plan.putInt("CheckSlice",0);}
                else plan.putBoolean("Validated",true);
                data.put(NervAirClearancePlanR53.KEY,plan);
                save(job.update(job.leg(),job.age(),Phase.HOLD,true,false,job.spaces(),job.mechanisms(),data,"正在核对抬升、横移和下降的完整载荷净空"));return;
            }
            int segment=plan.getInt("Segment"),age=plan.getInt("Age"),ticks=NervAirClearancePlanR53.ticks(plan,segment);
            var from=NervAirClearancePlanR53.point(plan,segment);var to=NervAirClearancePlanR53.point(plan,segment+1);
            if(age<0||age>=ticks||!sameFlightFrameR53(current,from.interpolate(to,ease(age/(double)ticks)))){hold(job,"绕行实际样本与持久时钟不符");return;}
            var next=from.interpolate(to,ease((age+1D)/ticks));
            var checked=corridorProof(corridor,job.aircraft(),p,current,next,corridor.spaces(),true);
            if(checked==null||!ground().pool().retargetFlightSpaces(job.task(),corridor.spaces(),corridor.gates(),access(job.original(),job.kind(),job.aircraft(),checked,false)))
            {hold(job,"完整载荷绕行等待实际净空或占域释放");return;}
            if(!(level.getEntity(job.original().eva()) instanceof EvaUnit01Entity cargo)||!cargo.isAlive()||cargo.getUnitVariant()!=job.original().variant())
            {hold(job,"绕行等待同 UUID 原载荷");return;}
            if(!ground().owner().applyFlightStep(level,checked,data)||!NervAircraftFrameR52.apply(plane,checked)){hold(job,"原整组拒绝绕行实际样本");return;}
            NervAircraftFrameR52.putFrame(data,"Frame",next);plane.rebindCargo(cargo.getId());plane.cargo(cargo.getId(),true,next.rig().deployment());
            if(age+1<ticks)plan.putInt("Age",age+1);
            else if(segment<2){plan.putInt("Segment",segment+1);plan.putInt("Age",0);}
            else
            {
                data.remove(NervAirClearancePlanR53.KEY);
                if(job.leg()+1<m.loaded().size()&&job.kind()==Kind.OCCUPIED&&data.getBoolean("RescueLiftBeforeAlignR53")
                        &&corridor.from().equals(m.pickupNode())&&data.getInt("RescuePoseAgeR53")<60)
                {
                    data.putInt("RescueAlignResumeLegR53",job.leg()+1);data.putString("FlightStage","ALIGN");
                    save(job.update(job.leg()+1,0,Phase.CLAMP,true,false,corridor.spaces(),corridor.gates(),data,"已避开地面侧框，夹具承托下调整运输姿态"));return;
                }
                if(job.leg()+1<m.loaded().size())save(job.update(job.leg()+1,0,Phase.CRUISE,true,false,corridor.spaces(),corridor.gates(),data,""));
                else{data.putString("FlightStage","UNCLAMP");save(job.update(0,0,Phase.RELEASE,true,false,corridor.spaces(),corridor.gates(),data,""));}
                return;
            }
            data.put(NervAirClearancePlanR53.KEY,plan);save(job.update(job.leg(),job.age(),Phase.CRUISE,true,false,corridor.spaces(),corridor.gates(),data,"正在按完整载荷净空绕行"));
        }

        private boolean sameFlightFrameR53(Frame a,Frame b)
        {return NervAirTransportManifestR52.same(a.plane(),b.plane())&&a.rig().equals(b.rig())&&(a.cargo()==null?b.cargo()==null:b.cargo()!=null&&NervAirTransportManifestR52.same(a.cargo(),b.cargo()));}
        private boolean resumeCommittedFlightStepR53(Job job,Mission mission,NervFlightProofR52.FlightPickupPreview preview,UNTransportEntity plane,Frame savedFrame,Frame actual,CompoundTag data)
        {
            // A legacy post-commit lookup could throw before saving the clock.
            // Accept only its unique, already-realized interior LOADED step.
            if(data.contains(NervAirClearancePlanR53.KEY)||!job.carrying()||job.payloadTransferred()||!data.getString("FlightStage").equals("LOADED")||preview==null||!preview.current(level)
                    ||job.leg()>=mission.loaded().size()||!NervAircraftFrameR52.contextMatches(plane,manifest)||!plane.carrying()
                    ||!(level.getEntity(job.original().eva()) instanceof EvaUnit01Entity eva)||!EvaMechanicalFrameR52.flightCustody(eva)
                    ||EvaMechanicalFrameR52.epoch(eva)!=job.original().epoch()||!job.aircraft().equals(data.getUUID("FlightAircraftR52"))
                    ||!(ground().owner() instanceof NervRouteNativeR52.AssemblyOwner assemblyOwner))return false;
            var corridor=manifest.corridor(mission.loaded().get(job.leg()));var from=startFrame(mission,corridor,preview,data,true);var to=endFrame(mission,corridor,preview,data,true);
            int ticks=corridor.ticks();if(corridor.id().endsWith("/actual_loaded_bridge_r53"))ticks=Math.max(1,(int)Math.ceil(from.plane().translation().distanceTo(to.plane().translation())*1.875/2.8));
            int planned=data.getCompound("AirCorridorTicksR53").getInt(corridor.id());if(planned>0)ticks=planned;if(job.age()+1>=ticks)return false;
            var expected=from.interpolate(to,ease(job.age()/(double)ticks));var next=from.interpolate(to,ease((job.age()+1D)/ticks));
            if(!sameFlightFrameR53(savedFrame,expected)||!sameFlightFrameR53(actual,next)||!NervAirTransportManifestR52.same(NervAircraftFrameR52.actual(plane),next.plane()))return false;
            var aircraftTag=new CompoundTag();NervAircraftFrameR52.save(plane,aircraftTag);var aircraft=aircraftTag.getCompound("R52AircraftSample");
            var cargoTag=new CompoundTag();EvaMechanicalFrameR52.save(eva,cargoTag);var cargo=cargoTag.getCompound("R52MechanicalSample");
            if(!sameFlightFrameR53(NervAircraftFrameR52.decode(aircraft.getCompound("Previous")),savedFrame)
                    ||!NervAirTransportManifestR52.same(NervAircraftFrameR52.decodeRigid(cargo.getCompound("Previous")),savedFrame.cargo())
                    ||!NervAirTransportManifestR52.same(NervAircraftFrameR52.decodeRigid(cargo.getCompound("Current")),next.cargo())
                    ||aircraft.getLong("At")!=cargo.getLong("AcceptedAt")||aircraft.getDouble("RotorCurrent")!=aircraft.getDouble("RotorPrevious")+1
                    ||!assemblyOwner.actualFrameMatches(level,job.original(),preview.sample(next.cargo()),data))return false;
            var stationary=proof(job.aircraft(),preview,actual,actual,job.spaces(),true);if(stationary==null)return false;
            if(ground().pool().queryFlight(job.task())==null&&!ground().pool().quarantineFlight(new FlightLease(job.task(),job.original(),manifest.directory().fingerprint(),job.spaces(),job.aircraft(),job.kind(),false,job.mechanisms())))return false;
            if(!ground().pool().retargetFlightSpaces(job.task(),job.spaces(),job.mechanisms(),access(job.original(),job.kind(),job.aircraft(),stationary,false)))return false;
            NervAircraftFrameR52.putFrame(data,"Frame",actual);save(job.update(job.leg(),job.age()+1,Phase.CRUISE,true,false,job.spaces(),job.mechanisms(),data,""));return true;
        }
        private void releaseIncompleteHullCapture(Job job,CompoundTag data)
        {
            // Older field capture could throw after setting the logistics lock,
            // before acquiring a mechanical frame. Release only that stranded
            // preflight lock; normal pickup still validates the actual source.
            if(job.kind()!=Kind.HULL_ONLY_RECOVERY||job.carrying()||job.payloadTransferred()
                    ||!data.getString("FlightStage").equals("PREFLIGHT")||data.getBoolean("FlightWaitingR52")
                    ||!(level.getEntity(job.original().eva()) instanceof EvaUnit01Entity eva)
                    ||!eva.isNervLogisticsLocked()||EvaMechanicalFrameR52.active(eva)
                    ||eva.hasActiveCarrierMotion()||eva.isLaunchSequenceActive()||EvaAirTransportR31.active(eva)
                    ||!TransportMembershipR52.hullRecoveryAdmission(job.original(),eva.getPersistentData(),
                            Set.copyOf(eva.getPassengers().stream().map(Entity::getUUID).toList()),eva.isEntryPlugInserted(),EvaShutdownR30.disabled(eva))
                    ||!data.contains("PickupRoot")||eva.position().distanceToSqr(NervAircraftFrameR52.decodeRigid(data.getCompound("PickupRoot")).translation())>1e-10)return;
            eva.setNervLogisticsLocked(false);
        }
        void preflight(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            var stand=manifest.aircraft().get(m.aircraft());if(!aircraftSupported(stand)||!NervAirTransportManifestR52.same(current.plane(),manifest.node(stand.stand()).frame().plane())){hold(j,"原泊位真实支持/机体帧已改变");return;}
            if(NervTraversalPolicyR53.strict(level)&&!j.cancelRequested())
            {
                var junctions=new HashSet<String>();
                for(var chain:List.of(m.outbound(),m.loaded(),m.retreat()))for(String id:chain)
                {var corridor=manifest.corridor(id);junctions.add(corridor.from());junctions.add(corridor.to());}
                for(var other:saved.jobs())
                {
                    if(!other.active()||other.task().equals(j.task()))continue;
                    var otherMission=manifest.missions().get(other.itinerary());if(otherMission==null)continue;
                    boolean sharesJunction=false;
                    for(var chain:List.of(otherMission.outbound(),otherMission.loaded(),otherMission.retreat()))for(String id:chain)
                    {var corridor=manifest.corridor(id);sharesJunction|=junctions.contains(corridor.from())||junctions.contains(corridor.to());}
                    if(sharesJunction&&(!other.ownerData().getString("FlightStage").equals("PREFLIGHT")||other.task().compareTo(j.task())<0))
                    {hold(j,"共用接载航路正在使用，运输机在泊位排队");return;}
                }
            }
            var refreshed=p!=null&&p.current(level)?p:ground().owner().previewFlight(level,j.original(),j.kind(),data);if(refreshed==null){hold(j,"等待原机体在真实支撑上停稳，原飞机保持原泊位");return;}p=refreshed;previews.put(j.task(),p);data.put("PickupRoot",NervAircraftFrameR52.encodeRigid(p.root()));
            if(!data.getBoolean("FlightWaitingR52")&&!j.cancelRequested())
            {
                data.putBoolean("RescueLiftBeforeAlignR53",false);
                data.putBoolean("CompactFlightR54",true);
                String approach=NervAirRescueApproachR53.prepare(level,manifest,m,p,data,geometry);
                if(!approach.isEmpty())
                {
                    if(approach.startsWith("无法回收")){ground().pool().cancel(j.task(),j.original().owner());save(j.update(0,0,Phase.CANCELLED,false,false,Set.of(),Set.of(),data,approach));}
                    else save(j.update(0,0,Phase.PREPARE,false,false,j.spaces(),j.mechanisms(),data,approach));
                    return;
                }
                var clocks=data.getCompound("AirCorridorTicksR53");
                for(var chain:List.of(m.outbound(),m.loaded(),m.retreat()))for(String id:chain)
                {
                    var c=manifest.corridor(id);int ticks=NervAirTravelR53.ticks(c,startFrame(m,c,p,data,chain==m.loaded()),endFrame(m,c,p,data,chain==m.loaded()));
                    clocks.putInt(id,ticks);var reverse=manifest.reverse(c);if(reverse!=null)clocks.putInt(reverse.id(),ticks);
                }
                data.put("AirCorridorTicksR53",clocks);
                j=j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),j.spaces(),j.mechanisms(),data,j.waiting());save(j);
            }
            var aircraftProof=proof(j.aircraft(),p,current,current,j.spaces(),false);var actualPickup=pickupSpaces(m,p);data.put("PickupHeldSpaces",writeList(actualPickup));var wait=NervFlightProofR52.holdPickup(level,ground().pool(),j.task(),aircraftProof,p,actualPickup,ground().bindings());
            if(j.cancelRequested())
            {if(data.getBoolean("FlightWaitingR52")&&(wait==null||!ground().owner().releaseWaitingPickup(level,wait,data))){hold(j,"正在确认机体停稳");return;}ground().pool().cancel(j.task(),j.original().owner());save(j.update(0,0,Phase.CANCELLED,false,false,j.spaces(),j.mechanisms(),data,"取消于原泊位，未起飞"));return;}
            if(wait==null){save(j.update(0,0,Phase.PREPARE,false,false,j.spaces(),j.mechanisms(),data,"等待原机体、运输机与接载区块就绪"));return;}
            if(!ground().owner().holdFlightPickup(level,wait,data)){save(j.update(0,0,Phase.PREPARE,false,false,j.spaces(),j.mechanisms(),data,"正在固定机体，等待起飞"));return;}
            // A stopped payload keeps its mesh acceleration structures while
            // the actual pose, hands, carrier and root still match the capture.
            if(!p.current(level))p=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(p==null){hold(j,"原机体姿势保持后完整来源不可读");return;}previews.put(j.task(),p);
            // The same per-leg gate preparation owns departure and transit;
            // distant receiver/return gates are acquired only when approached.
            var first=manifest.corridor(m.outbound().get(0));tickets(first.gates());var prepared=prepareDoors(j,p,current,data,first.gates());j=prepared.job();if(!prepared.ready())return;
            var spaces=new HashSet<>(first.spaces());spaces.addAll(readList(data,"PickupHeldSpaces"));var checked=proof(j.aircraft(),p,current,current,spaces,false);if(checked==null||!ground().pool().retargetFlightSpaces(j.task(),spaces,first.gates(),access(j.original(),j.kind(),j.aircraft(),checked,false))){hold(j,"起飞航路受阻，等待净空");return;}
            data.putString("FlightStage","OUTBOUND");save(j.update(0,0,Phase.FERRY,false,false,spaces,first.gates(),data,""));
        }
        void clamp(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            if(j.age()==0&&!j.carrying()&&!p.capturePickupSupportR54(level,level.getEntity(j.aircraft()),current)&&!pickupSupportSettledR66(j,p,current))
            {hold(j,"等待原姿态接载点完整支撑接触采样");return;}
            pickupSupportSinceR66.remove(j.task());pickupSupportNoteR66.remove(j.task());
            if(j.age()>20||j.carrying()||!clampRigMatches(j.age(),current)||!p.current(level)&&!backOnHeldFrameR66(j,p)){hold(j,"实际停稳原姿势/原乘员/夹具保存时钟已改变");return;}float t=Math.min(1,(j.age()+1)/20F);var next=new Frame(current.plane(),p.root(),new Rig(current.rig().hoist(),t,1-t));var checked=towProof(j.aircraft(),p,current,next,j.spaces());if(checked==null){
                if(!data.getBoolean("RescueContactsRetriedR53")&&p.beginClampRetractionR53(level,geometry,current,next,data))
                {
                    p.saveContactsR53(data);data.putBoolean("RescueContactsRetriedR53",true);data.putString("FlightStage","RESELECT_RETRACT");
                    save(j.update(0,j.age(),Phase.RELEASE,false,false,j.spaces(),j.mechanisms(),data,"原夹具与邻近停机体接触；沿已走路径收回后重选真实皮肤接点"));
                }
                else hold(j,"夹具附近受阻，等待净空");return;}

            var plane=(UNTransportEntity)level.getEntity(j.aircraft());if(!NervAircraftFrameR52.apply(plane,checked)){hold(j,"原夹具真实通道未提交");return;}NervAircraftFrameR52.putFrame(data,"Frame",next);
            if(t<1){save(j.update(0,j.age()+1,Phase.CLAMP,false,false,j.spaces(),j.mechanisms(),data,""));return;}
            j=j.update(0,20,Phase.CLAMP,false,false,j.spaces(),j.mechanisms(),data,"");save(j);var contact=proof(j.aircraft(),p,next,next,j.spaces(),true);var pickup=NervFlightProofR52.pickup(level,contact);if(pickup==null||!ground().owner().adoptFlight(level,pickup,data)){hold(j,"实际同帧原夹具接触/归属交接尚未完成");return;}
            plane.cargo(level.getEntity(j.original().eva()).getId(),true,1);
            boolean extract=NervAirRescueApproachR53.offset(data).lengthSqr()>.01;
            data.putString("FlightStage",extract?"EXTRACT":j.kind()==Kind.OCCUPIED&&!data.getBoolean("RescueLiftBeforeAlignR53")?"ALIGN":"LOADED");data.putBoolean("RescueExtractedR53",!extract);
            save(j.update(0,0,extract?Phase.CLAMP:Phase.CRUISE,true,false,j.spaces(),j.mechanisms(),data,extract?"夹具接触完成，开始牵引脱离遮挡":"夹具接触完成，开始起吊"));
        }
        /**
         * R66: the pickup's support capture refused. Why is logged once for each reason. After a bounded wait, a held Unit
         * whose body has only wandered off its held frame (PickupGroundR66.heldDriftSettles) is put back on that frame and
         * the clamp goes on; Unit-00 hung over a 7x7 tower top for good, 5 mm off its frame.
         */
        private boolean pickupSupportSettledR66(Job j,NervFlightProofR52.FlightPickupPreview p,Frame current)
        {
            var aircraft=level.getEntity(j.aircraft());String why=p.pickupSupportHoldR66(level,aircraft,current);
            long now=level.getGameTime();long since=pickupSupportSinceR66.computeIfAbsent(j.task(),k->now);
            if(!why.equals(pickupSupportNoteR66.put(j.task(),why)))
                com.projectseele.ProjectSeele.LOGGER.info("R66 pickup support held task={} unit={} after {} ticks: {}",j.task(),j.original().variant(),now-since,why.isEmpty()?"(no named reason)":why);
            double drift=p.heldDriftR66(level);
            if(!PickupGroundR66.heldDriftSettles(drift,now-since)||!p.reseatHeldUnitR66(level,PickupGroundR66.HELD_DRIFT_MOST))return false;
            boolean captured=p.capturePickupSupportR54(level,aircraft,current);
            com.projectseele.ProjectSeele.LOGGER.info("R66 pickup support: unit {} set back on its held frame after {} ticks ({} m off; {}); {}",
                    j.original().variant(),now-since,String.format(java.util.Locale.ROOT,"%.4f",drift),p.feetSupportR66(level),
                    captured?"the clamp goes on":"still held: "+p.pickupSupportHoldR66(level,aircraft,current));
            return captured;
        }
        /** R66: mid-clamp, a held Unit's body that wandered at most a block off its frame goes straight back on it. */
        private boolean backOnHeldFrameR66(Job j,NervFlightProofR52.FlightPickupPreview p)
        {
            double drift=p.heldDriftR66(level);
            if(!(drift*drift>=1e-10&&drift<=PickupGroundR66.HELD_DRIFT_MOST)||!p.reseatHeldUnitR66(level,PickupGroundR66.HELD_DRIFT_MOST)||!p.current(level))return false;
            com.projectseele.ProjectSeele.LOGGER.info("R66 pickup: unit {} set back on its held frame at clamp step {} ({} m off)",
                    j.original().variant(),j.age(),String.format(java.util.Locale.ROOT,"%.4f",drift));
            return true;
        }
        void reselectClampR53(Job j,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            if(j.carrying()||!clampRigMatches(j.age(),current)||!p.current(level))
            {hold(j,"重选接点等待同原载荷、姿势和真实夹具时钟");return;}
            if(j.age()>0)
            {
                int age=j.age()-1;float t=age/20F;var next=new Frame(current.plane(),p.root(),new Rig(current.rig().hoist(),t,1-t));
                var checked=proof(j.aircraft(),p,current,next,j.spaces(),true);
                if(checked==null||!NervAircraftFrameR52.apply((UNTransportEntity)level.getEntity(j.aircraft()),checked))
                {hold(j,"重选接点前真实撤爪路径受阻，保持原接点");return;}
                NervAircraftFrameR52.putFrame(data,"Frame",next);if(age==0)data.putString("FlightStage","RESELECT_CONTACT");
                save(j.update(0,age,Phase.RELEASE,false,false,j.spaces(),j.mechanisms(),data,"夹具沿原路径收回，载荷原位保持"));return;
            }
            if(data.getBoolean("RescueContactSelectionFailedR53"))
            {hold(j,"夹持空间被附近机体占用，请先回收挡住的机体，再重新呼叫运输。");return;}
            var pending=clampSelectionsR53.get(j.task());
            if(pending==null)
            {
                try{pending=p.selectClampContactsR53(level,j.aircraft(),geometry,current);}
                catch(java.util.concurrent.RejectedExecutionException busy){hold(j,"等待几何工作线程重选真实接点");return;}
                if(pending==null){hold(j,"等待当前夹持区实际障碍加载");return;}
                clampSelectionsR53.put(j.task(),pending);
            }
            if(!pending.isDone()){hold(j,"正在核对真实皮肤候选的完整夹具伸展路径");return;}
            NervFlightProofR52.ClampContactSelectionR53 selection;
            try{selection=pending.join();}
            catch(java.util.concurrent.CompletionException|java.util.concurrent.CancellationException invalid)
            {
                data.putBoolean("RescueContactSelectionFailedR53",true);
                save(j.update(0,0,Phase.HOLD,false,false,j.spaces(),j.mechanisms(),data,"真实接点源计算失败："+(invalid.getCause()==null?invalid:invalid.getCause())));return;
            }
            var contacts=selection.contacts();
            if(contacts.isEmpty())
            {
                data.putString("RescueContactSelectionReasonR53",selection.reason());data.putBoolean("RescueContactSelectionFailedR53",true);
                save(j.update(0,0,Phase.HOLD,false,false,j.spaces(),j.mechanisms(),data,"夹持空间被附近机体占用，请先回收挡住的机体，再重新呼叫运输。"));return;
            }
            // No actor or rig moves here. The next checked step starts at zero
            // deployment and installs these validated source contacts normally.
            var selected=p.withContactsR53(contacts);selected.saveContactsR53(data);previews.put(j.task(),selected);
            data.putString("FlightStage","CLAMP");clampSelectionsR53.remove(j.task());
            save(j.update(0,0,Phase.CLAMP,false,false,j.spaces(),j.mechanisms(),data,"真实接点已重选，沿已核对路径重新伸爪"));
        }
        void retractPickup(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            if(j.age()>20||j.carrying()||!clampRigMatches(j.age(),current)||!p.current(level)){hold(j,"收回前原夹具/原位载荷时钟不一致");return;}
            int age=Math.max(0,j.age()-1);float t=age/20F;var next=new Frame(current.plane(),age==0?null:p.root(),new Rig(current.rig().hoist(),t,1-t));
            var checked=proof(j.aircraft(),p,current,next,j.spaces(),true);if(checked==null||!NervAircraftFrameR52.apply((UNTransportEntity)level.getEntity(j.aircraft()),checked)){hold(j,"原夹具连续收回的完整实际 sweep 受阻");return;}
            NervAircraftFrameR52.putFrame(data,"Frame",next);j=j.update(0,age,Phase.RELEASE,false,false,j.spaces(),j.mechanisms(),data,"原载荷原位保持；夹具收回中");save(j);if(age>0)return;
            var chain=new ArrayList<String>();int passed=data.getInt("PassedOutbound");if(passed!=m.outbound().size()){hold(j,"已走出站航段记录不完整；不猜测返场链");return;}
            for(int i=passed-1;i>=0;i--){var reverse=manifest.reverse(manifest.corridor(m.outbound().get(i)));if(reverse==null){hold(j,"已走实际出站航段缺 Root 明确逆向链");return;}chain.add(reverse.id());}
            data.put("CancelChain",writeList(chain));data.putString("FlightStage","CANCEL");save(j.update(0,0,Phase.RETURN,false,false,j.spaces(),j.mechanisms(),data,"原夹具已实际收回；沿已走航段返场"));
        }
        /** Air corridors keep the aircraft loaded, but the receiving carrier also
         * needs the existing ground rail foundations. False when its support
         * scope cannot be read; the reason is left in the flight data. */
        boolean emptyCarrierTicketsR66(Job j,Mission m,CompoundTag data)
        {
            var directory=ground().directory();var port=directory.ports().get(m.receiver());
            var reverse=directory.route(port.reverseRoutes().get(j.original().variant()));
            var required=new HashSet<>(directory.leg(reverse.legs().get(0)).resources());
            var empty=data.getCompound("EmptyCarrierTransferR52");var legs=empty.getList("Legs",Tag.TAG_STRING);
            for(int i=Math.max(0,empty.getInt("Index"));i<Math.min(legs.size(),empty.getInt("Index")+2);i++)required.addAll(directory.leg(legs.getString(i)).resources());
            tickets(required);
            // Rear rail support anchors extend beyond the declared route
            // boxes. Load the same next-step query used by carrier motion.
            int index=empty.getInt("Index"),age=empty.getInt("Age");
            if(index<0||index>=legs.size())return true;
            var leg=directory.leg(legs.getString(index));var carrier=NervOriginalCarrierR52.controller(level,j.original());
            if(carrier==null||leg==null||leg.centreCurve()==null||age<0||age>=leg.ticks())return true;
            try
            {
                var binding=NervOriginalCarrierR52.nominalBinding(j.original().variant());
                int nextAge=Math.min(leg.ticks(),age+1);
                var path=new DirectoryTrajectoryR52(directory,leg,binding,NervMechanicalTravelR52.fraction(age,leg.ticks()),NervMechanicalTravelR52.fraction(nextAge,leg.ticks()));
                var chunks=CarrierRearGuideMotionR53.continuousSupportChunks(List.of(path),CarrierRearGuideR53.actualLift(carrier,1),CarrierMountProfileR53.read(carrier,1));
                long now=level.getGameTime();
                for(var chunk:chunks)if(now-ticketRenewalsR53.getOrDefault(chunk,now-20)>=20)
                {level.getChunkSource().addRegionTicket(TICKET,chunk,1,chunk);ticketRenewalsR53.put(chunk,now);}
                return true;
            }
            catch(java.io.IOException unavailable)
            {data.putString("EmptyCarrierWaitR53","support_scope:"+unavailable.getMessage());return false;}
        }
        /** R66: once the Unit hangs from the aircraft the flight cannot be called
         * off, so its empty rack sets out then rather than at the handover point
         * (the owner waited 53 s there). It runs every leg but the final approach,
         * which still waits for the aircraft. */
        Job prestageEmptyCarrierR66(Job j,Mission m,CompoundTag data)
        {
            if(manifest.receiver(m.receiver()).delivery()||!j.carrying()||j.payloadTransferred())return j;
            var before=data.getCompound("EmptyCarrierTransferR52").copy();
            if(emptyTicketDueR66(j.task()))emptyCarrierTicketsR66(j,m,data);
            NervEmptyCarrierTransferR52.prestageR66(level,j.original(),m.receiver(),j.task(),data);
            if(before.equals(data.getCompound("EmptyCarrierTransferR52")))return j;
            // The rack moved: its saved fraction must reach the job record now,
            // because a later hold() saves the record's own copy of this data.
            j=j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),j.spaces(),j.mechanisms(),data,j.waiting());save(j);return j;
        }
        /** R66: the empty rack's gates open while the receiver hatch does, not after it. */
        void rackGatesAheadR66(Job j,Mission m,CompoundTag data)
        {
            // Only while prepareDoors is driving the hatch (it saved PREPARE); a held lease waits as before.
            var latest=saved.job(j.task());
            if(manifest.receiver(m.receiver()).delivery()||latest==null||latest.phase()!=Phase.PREPARE)return;
            if(emptyTicketDueR66(j.task()))emptyCarrierTicketsR66(latest,m,data);
            NervEmptyCarrierTransferR52.openGatesAheadR66(level,j.original(),m.receiver(),j.task(),data);
            save(latest.update(latest.leg(),latest.age(),latest.phase(),latest.carrying(),latest.payloadTransferred(),latest.spaces(),latest.mechanisms(),data,latest.waiting()));
        }
        void unclamp(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            if(j.age()>20||!j.carrying()||current.rig().deployment()!=1||Math.abs(current.rig().jaws()-j.age()/20F)>1e-6){hold(j,"实际卸载夹具与保存时钟不同，原载荷保持承托");return;}
            var doorPreparation=prepareDoors(j,p,current,data,receiverDoors(m));j=doorPreparation.job();if(!doorPreparation.ready()){rackGatesAheadR66(j,m,data);return;}
            if(!manifest.receiver(m.receiver()).delivery()&&level.getGameTime()%20==0&&!emptyCarrierTicketsR66(j,m,data))
            {save(j.update(0,j.age(),Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,"等待回收架轨道支承载入"));return;}
            if(!manifest.receiver(m.receiver()).delivery()&&!NervEmptyCarrierTransferR52.ensure(level,j.original(),m.receiver(),j.task(),data))
            {save(j.update(0,j.age(),Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,NervEmptyCarrierTransferR52.progressR66(level,j.original(),data)));return;}
            if(j.kind()==Kind.OCCUPIED&&j.age()==0&&data.getInt("RescuePoseAgeR53")<60)
            {
                boolean done=NervAirRescueApproachR53.posture(level,j.original(),j.aircraft(),data,geometry);
                var refreshed=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(refreshed!=null)previews.put(j.task(),refreshed);
                save(j.update(0,0,Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,done?"机体已扶正，准备交给回收架":"机械夹具正在扶正机体，暂不解除承托"));return;
            }
            if(j.kind()==Kind.HULL_ONLY_RECOVERY&&!data.getBoolean("HullRecoveryCompleteR52"))
            {
                var plan=recoveryPlan(m,p,data);int age=data.getInt("HullRecoveryAgeR52");if(plan==null||age<0||age>NervHullGroundRecoveryR52.TICKS){hold(j,"原倒姿来源或接应扶正进度损坏，飞机夹具保持承托");return;}
                if(!plan.done(age))
                {
                    var accepted=NervHullGroundRecoveryR52.check(level,j.task(),j.aircraft(),geometry,plan,age,current,j.spaces(),ground().bindings());
                    if(accepted==null||!ground().owner().acceptHullRecoveryStepR52(level,accepted,data)){save(j.update(0,0,Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,"原飞机夹具承重，等待全身/双手/背部栓座/钢架连续扶正净空"));return;}
                    if(!NervAircraftFrameR52.applyRecoveryStepR52((UNTransportEntity)level.getEntity(j.aircraft()),accepted))throw new IllegalStateException("Checked original hull source committed without its same-tick actual aircraft cradle");
                    NervAircraftFrameR52.putFrame(data,"Frame",accepted.to());data.putInt("HullRecoveryAgeR52",age+1);var refreshed=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(refreshed==null)throw new IllegalStateException("Accepted hull pose cannot re-capture the current original source");previews.put(j.task(),refreshed);
                    save(j.update(0,0,Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,age<NervHullGroundRecoveryR52.POSE_TICKS?"原夹具随真实关节缓慢扶正":"原夹具承重，双鞋上方连续缓慢下降"));return;
                }
                data.putBoolean("HullRecoveryCompleteR52",true);p=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(p==null){hold(j,"原扶正机体当前来源不可读");return;}previews.put(j.task(),p);
            }
            var receiver=resolvedReceiver(m,p,data);
            if(receiver!=null&&receiver.delivery()&&!NervFlightProofR52.deliverySupportReady(level,p,current.cargo(),receiver)
                    &&NervAirDeliveryTargetR53.refreshStoppedSupports(level,p,receiver,data))receiver=resolvedReceiver(m,p,data);
            if(receiver==null||!(receiver.delivery()?NervFlightProofR52.deliverySupportReady(level,p,current.cargo(),receiver)&&receiver.gates().stream().allMatch(g->ground().nativeAccess().resourceReady(g,true)):ground().owner().receiverReady(level,receiver.port(),j.original(),j.kind(),receiver.stopped(),data))){save(j.update(0,j.age(),Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,"等待实际接应夹具/原转移架连续承托到位"));return;}
            if(!data.getBoolean("TouchdownPlayedR54")&&level.getEntity(j.original().eva()) instanceof EvaUnit01Entity eva)
            {
                CombatFoleyR36.airliftTouchdown(eva,receiver.stopped().translation());
                data.putBoolean("TouchdownPlayedR54",true);
                j=j.update(j.leg(),j.age(),j.phase(),j.carrying(),j.payloadTransferred(),j.spaces(),j.mechanisms(),data,j.waiting());save(j);
            }
            p=ground().owner().previewFlight(level,j.original(),j.kind(),data);if(p==null){hold(j,"实际接应架到位后完整原组几何不可读");return;}previews.put(j.task(),p);float t=Math.min(1,(j.age()+1)/20F);var next=new Frame(current.plane(),receiver.stopped(),new Rig(current.rig().hoist(),1,t));var checked=proof(j.aircraft(),p,current,next,j.spaces(),true);if(checked==null||!ground().owner().applyFlightStep(level,checked,data)||!NervAircraftFrameR52.apply((UNTransportEntity)level.getEntity(j.aircraft()),checked)){hold(j,"承托后原夹具连续卸载 sweep 受阻");return;}NervAircraftFrameR52.putFrame(data,"Frame",next);
            if(t<1){save(j.update(0,j.age()+1,Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,""));return;}
            j=j.update(0,20,Phase.RELEASE,true,false,j.spaces(),j.mechanisms(),data,"");save(j);var stopped=proof(j.aircraft(),p,next,next,j.spaces(),true);var receipt=NervFlightProofR52.receiver(level,stopped,receiver,ground().owner(),data);if(!receiver.delivery()&&(receipt==null||!ground().owner().acceptAirReceiver(level,receipt,data))){hold(j,"原接应实际端点接管失败");return;}
            // Keep the payload lease while the plane physically clears the
            // receiver. Ground reservation occurs atomically afterwards.
            ((UNTransportEntity)level.getEntity(j.aircraft())).cargo(-1,false,1);data.put("ReceiverHeldSpaces",writeList(j.spaces()));data.putString("FlightStage","TRANSFER");data.putInt("TransferLeg",0);data.putInt("TransferAge",0);data.putUUID("GroundTask",UUID.randomUUID());save(j.update(0,0,Phase.RETREAT,false,false,j.spaces(),j.mechanisms(),data,""));
        }
        void transfer(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            // Keep the receiving railway loaded until its runtime owns the
            // payload. Unclamping does not complete that ownership handoff.
            if(!manifest.receiver(m.receiver()).delivery()&&level.getGameTime()%20==0)
            {
                var directory=ground().directory();var route=directory.route(manifest.receiver(m.receiver()).reverseRoutes().get(j.original().variant()));
                tickets(directory.leg(route.legs().get(0)).resources());
            }
            int index=data.getInt("TransferLeg"),age=data.getInt("TransferAge");if(index>=m.retreat().size()){hold(j,"原飞机未能离开接应资源域");return;}var c=manifest.corridor(m.retreat().get(index));
            var declaredTo=endFrame(m,c,p,data,false);
            if(data.contains("DeliveryTargetR53")&&!data.getBoolean("CoordinateTransferR53"))
            {
                // Old saves may already be partway toward the unshifted
                // template. Resume from the real aircraft, never reposition it.
                age=0;data.putInt("TransferAge",0);data.remove("TransferStart");
                data.putBoolean("CoordinateTransferR53",true);
                data.getCompound("AirCorridorTicksR53").putInt(c.id(),NervAirTravelR53.ticks(c,current,declaredTo));
            }
            int plannedTicks=data.getCompound("AirCorridorTicksR53").getInt(c.id());if(plannedTicks>0)c=new Corridor(c.id(),c.from(),c.to(),plannedTicks,c.reverseOf(),c.spaces(),c.gates());
            tickets(c);var doorPreparation=prepareDoors(j,p,current,data,c.gates());j=doorPreparation.job();if(!doorPreparation.ready())return;if(!gates(c,m,data)){hold(j,"等待实际接应退出门/空域");return;}
            var start=age==0?current:NervAircraftFrameR52.decode(data.getCompound("TransferStart"));if(age==0)data.put("TransferStart",NervAircraftFrameR52.encode(current));var to=new Frame(declaredTo.plane(),current.cargo(),new Rig(declaredTo.rig().hoist(),0,1));var next=start.interpolate(to,ease((double)Math.min(c.ticks(),age+1)/c.ticks()));var held=new HashSet<>(c.spaces());held.addAll(readList(data,"ReceiverHeldSpaces"));var checked=proof(j.aircraft(),p,current,next,held,true);
            if(checked==null||!ground().pool().retargetFlightSpaces(j.task(),held,c.gates(),access(j.original(),j.kind(),j.aircraft(),checked,false))||!NervAircraftFrameR52.apply((UNTransportEntity)level.getEntity(j.aircraft()),checked)){hold(j,"原飞机连续退出 sweep/共享占域受阻");return;}NervAircraftFrameR52.putFrame(data,"Frame",next);data.putInt("TransferAge",Math.min(c.ticks(),age+1));var spaces=c.spaces();
            if(age+1>=c.ticks())
            {
                spaces=manifest.node(c.to()).spaces();var stationary=proof(j.aircraft(),p,next,next,spaces,false);String route=manifest.receiver(m.receiver()).reverseRoutes().get(j.original().variant());ground().nativeAccess().ownerData(data);
                if(stationary!=null&&!manifest.receiver(m.receiver()).delivery()
                        &&!Collections.disjoint(stationary.spaces(),ground().directory().resources(ground().directory().route(route))))
                {
                    // A short vertical retreat can still share a spatial cell
                    // with the receiving rack. Continue the declared exit path
                    // while the payload stays supported at the receiver.
                    if(index+1>=m.retreat().size()){hold(j,"退出航路终点仍占用回收区域");return;}
                    data.putInt("TransferLeg",index+1);data.putInt("TransferAge",0);data.remove("TransferStart");
                    save(j.update(0,0,Phase.RETREAT,false,false,held,c.gates(),data,"运输机继续沿退出航路离开接应区"));return;
                }
                if(stationary!=null&&manifest.receiver(m.receiver()).delivery())
                {
                    var receipt=NervFlightProofR52.delivery(level,stationary,resolvedReceiver(m,p,data));
                    if(receipt!=null&&ground().pool().handoffFlightToDelivery(j.task(),spaces,Set.of(),access(j.original(),j.kind(),j.aircraft(),stationary,true,receipt,data)))
                    {
                        data.putString("FlightStage","RETREAT");var plane=(UNTransportEntity)level.getEntity(j.aircraft());plane.cargo(-1,false,0);
                        if(index+1>=m.retreat().size()){var delivered=j.update(index,c.ticks(),Phase.RETURN,false,true,spaces,Set.of(),data,"");if(!aircraftSupported(manifest.aircraft().get(m.aircraft()))||!clearStandReference(delivered,next,data,spaces)){save(delivered.hold("原泊位实际空机样本/承托收尾未完成"));return;}ground().pool().cancel(j.task(),j.original().owner());save(delivered.update(index,c.ticks(),Phase.COMPLETE,false,true,spaces,Set.of(),data,""));return;}
                        save(j.update(index+1,0,Phase.RETURN,false,true,spaces,Set.of(),data,""));return;
                    }
                }
                if(stationary!=null&&!manifest.receiver(m.receiver()).delivery()&&NervRouteRuntimeR52.canAcceptFlightGround(level,j.original(),j.kind(),route))
                {
                    var result=ground().pool().handoffFlightToGround(j.task(),data.getUUID("GroundTask"),route,spaces,Set.of(),access(j.original(),j.kind(),j.aircraft(),stationary,true),ground().nativeAccess());
                    if(result.accepted())
                    {
                        if(!NervRouteRuntimeR52.acceptFlightGround(level,result.state(),data))throw new IllegalStateException("Atomic ground lease accepted but mechanical runtime receipt rejected");
                        var plane=(UNTransportEntity)level.getEntity(j.aircraft());plane.cargo(-1,false,0);level.getEntity(j.original().eva()).getPersistentData().putBoolean("R52AirGroundHandoff",true);data.putString("FlightStage","RETREAT");
                        if(index+1>=m.retreat().size()){var delivered=j.update(index,c.ticks(),Phase.RETURN,false,true,spaces,Set.of(),data,"");if(!aircraftSupported(manifest.aircraft().get(m.aircraft()))||!clearStandReference(delivered,next,data,spaces)){save(delivered.hold("原泊位实际空机样本/承托收尾未完成"));return;}ground().pool().cancel(j.task(),j.original().owner());save(delivered.update(index,c.ticks(),Phase.COMPLETE,false,true,spaces,Set.of(),data,""));return;}
                        save(j.update(index+1,0,Phase.RETURN,false,true,spaces,Set.of(),data,""));return;
                    }
                }
                data.putInt("TransferAge",c.ticks());
            }
            save(j.update(0,0,Phase.RETREAT,false,false,held,c.gates(),data,"原飞机退出中；原载荷保持承托和租约"));
        }
        void cancelUnladen(Job j,Mission m,NervFlightProofR52.FlightPickupPreview p,Frame current,CompoundTag data)
        {
            // Reverse exactly the travelled current fraction, then the actual
            // completed prefix. The original outbound chain is never guessed.
            var original=manifest.corridor(m.outbound().get(j.leg()));var reverse=manifest.reverse(original);if(reverse==null){hold(j,"当前已走航段没有 Root 明确逆向返场链");return;}
            var chain=new ArrayList<String>();chain.add(reverse.id());for(int i=j.leg()-1;i>=0;i--){var r=manifest.reverse(manifest.corridor(m.outbound().get(i)));if(r==null){hold(j,"已走原航段缺实际逆向链");return;}chain.add(r.id());}
            var tag=new ListTag();chain.forEach(id->tag.add(StringTag.valueOf(id)));data.put("CancelChain",tag);data.putString("FlightStage","CANCEL");
            // Quintic is symmetric; t'=1-t restores the exact same stopped
            // point in the authored reciprocal corridor, without rebasing.
            var clocks=data.getCompound("AirCorridorTicksR53");int duration=clocks.contains(original.id())?clocks.getInt(original.id()):original.ticks();
            int reverseDuration=clocks.contains(reverse.id())?clocks.getInt(reverse.id()):reverse.ticks();
            int reverseAge=reverseDuration-Math.round((float)j.age()/duration*reverseDuration);if(reverseDuration!=duration){hold(j,"取消逆向时钟须与原物理段一致");return;}
            save(j.update(0,reverseAge,Phase.RETURN,false,false,j.spaces(),j.mechanisms(),data,"沿已走实际段逆向返场"));
        }
        boolean clearStandReference(Job j,Frame current,CompoundTag data,Set<String> spaces)
        {
            if(current.cargo()==null)return true;if(!j.payloadTransferred()||current.rig().deployment()!=0)return false;var plane=(UNTransportEntity)level.getEntity(j.aircraft());double clock=NervAircraftFrameR52.rotorClock(plane);var empty=new Frame(current.plane(),null,current.rig());var checked=NervFlightProofR52.checkAircraftStep(level,manifest,geometry,j.aircraft(),j.original(),j.kind(),current,empty,spaces,ground().bindings(),clock,clock);
            if(checked==null||!NervAircraftFrameR52.apply(plane,checked))return false;data.put("DetachedCargoReferenceR52",data.getCompound("Frame").getCompound("Cargo").copy());NervAircraftFrameR52.putFrame(data,"Frame",empty);return true;
        }
        final Map<String,Set<ChunkPos>> ticketChunksR53=new LinkedHashMap<>(256,.75F,true);
        final Map<ChunkPos,Long> ticketRenewalsR53=new HashMap<>();
        void tickets(Set<String> ids)
        {
            var chunks=new HashSet<ChunkPos>();
            for(String id:ids){var cached=ticketChunksR53.get(id);
                if(cached==null){var binding=ground().bindings().get(id);if(binding==null)continue;var selected=new HashSet<ChunkPos>();
                    for(var cell:binding.cells())selected.add(new ChunkPos(cell.position()));
                    // Door support feet extend beyond the aperture proxy.
                    if(ground().owner() instanceof NervAssemblyOwnerR52 owner)selected.addAll(owner.flightGateSupportChunksR53(id));
                    for(var box:binding.spaces())for(int x=(int)Math.floor(box.minX)>>4;x<=(int)Math.floor(Math.nextDown(box.maxX))>>4;x++)for(int z=(int)Math.floor(box.minZ)>>4;z<=(int)Math.floor(Math.nextDown(box.maxZ))>>4;z++)selected.add(new ChunkPos(x,z));
                    cached=Set.copyOf(selected);if(ticketChunksR53.size()>=4096){var it=ticketChunksR53.keySet().iterator();it.next();it.remove();}ticketChunksR53.put(id,cached);
                }chunks.addAll(cached);
            }
            long now=level.getGameTime();
            if(ticketRenewalsR53.size()>8192)ticketRenewalsR53.entrySet().removeIf(e->now-e.getValue()>=20);
            for(var at:chunks)if(now-ticketRenewalsR53.getOrDefault(at,now-20)>=20){level.getChunkSource().addRegionTicket(TICKET,at,1,at);ticketRenewalsR53.put(at,now);}
        }
        void tickets(Corridor c)
        {
            // A finite Root corridor can span many chunks. Loading only its
            // endpoints would permanently fail the full preflight sweep.
            var ids=new HashSet<>(c.spaces());ids.addAll(c.gates());tickets(ids);
            for(String node:List.of(c.from(),c.to()))ticketAt(manifest.node(node).frame().plane().translation());
        }
        void ticketAt(Vec3 p){var cp=new ChunkPos((int)Math.floor(p.x)>>4,(int)Math.floor(p.z)>>4);level.getChunkSource().addRegionTicket(TICKET,cp,6,cp);}
    }
    private static ListTag writeList(Set<String> ids){var list=new ListTag();ids.stream().sorted().forEach(id->list.add(StringTag.valueOf(id)));return list;}
    private static ListTag writeList(List<String> ids){var list=new ListTag();ids.forEach(id->list.add(StringTag.valueOf(id)));return list;}
    private static List<String> readList(CompoundTag data,String key){var r=new ArrayList<String>();for(var s:data.getList(key,Tag.TAG_STRING))r.add(s.getAsString());return List.copyOf(r);}
    private static Phase phase(String stage){return stage.equals("OUTBOUND")?Phase.FERRY:stage.equals("LOADED")?Phase.CRUISE:Phase.RETURN;}
    public static double ease(double t){t=Math.max(0,Math.min(1,t));return t*t*t*(t*(6*t-15)+10);}
    public static boolean clampRigMatches(int age,Frame frame){float t=Math.min(1,age/20F);return age>=0&&age<=20&&frame.rig().deployment()==t&&frame.rig().jaws()==1-t;}
    private NervAirTransportRuntimeR52(){}
}
