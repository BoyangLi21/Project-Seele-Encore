package com.projectseele.world;

import com.google.gson.*;
import com.projectseele.ProjectSeele;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Directions follow the measured floor graph, never a straight ray through walls. */
@Mod.EventBusSubscriber(modid=ProjectSeele.MODID)
public final class NervWayfindingR24
{
    private record LiftRoute(int next,BlockPos landing,double walkingMetres,boolean floorTransfer){}
    public record Transit(String line,String destination){}
    private record Graph(String dimension,List<String> ids,String[] names,BlockPos[] nodes,boolean[] active,int[][] next,Map<Long,List<Integer>> columns,LiftRoute[] nearestLifts,Map<Long,Transit> transit,Map<BlockPos,String> landingLabels,boolean relocated){}
    private record Selection(ServerLevel level,String goal){}
    public record Guide(String destination,BlockPos here,BlockPos next,String instruction,boolean arrived){}
    private static final Map<net.minecraft.server.MinecraftServer,Optional<Graph>> GRAPHS=new WeakHashMap<>();
    private static final Map<net.minecraft.server.MinecraftServer,Optional<Graph>> LOCAL_LIFT_GRAPHS=new WeakHashMap<>();
    private static final Map<net.minecraft.server.MinecraftServer,Map<UUID,Selection>> ACTIVE=new WeakHashMap<>();
    public static final List<String> GOALS=List.of("command","hangars","station","pyramid_station","launch_station","observation","dogma","experiment","nearest_lift");
    private static Graph graph(ServerPlayer player)
    {return loadGraph(player.server,"nerv_routes_r24.json.gz",GRAPHS);}
    private static Graph loadGraph(net.minecraft.server.MinecraftServer server,String filename,
            Map<net.minecraft.server.MinecraftServer,Optional<Graph>> cache)
    {
        return cache.computeIfAbsent(server,key->{
            Path path=key.getWorldPath(LevelResource.ROOT).resolve(filename);if(!Files.isRegularFile(path))return Optional.empty();
            try(var input=new InputStreamReader(new GZIPInputStream(Files.newInputStream(path)),StandardCharsets.UTF_8))
            {
                var json=JsonParser.parseReader(input).getAsJsonObject();var rows=json.getAsJsonArray("nodes");
                int version=json.get("version").getAsInt(),count=json.getAsJsonArray("goals").size();
                if((version!=1&&version!=2)||rows.size()>500000||count<1||count>16)throw new IllegalArgumentException("Routing schema");
                List<String> ids=new ArrayList<>();String[] names=new String[count];
                for(int i=0;i<count;i++){var goal=json.getAsJsonArray("goals").get(i).getAsJsonObject();ids.add(goal.get("id").getAsString());names[i]=goal.get("name").getAsString();}
                if(new HashSet<>(ids).size()!=count)throw new IllegalArgumentException("Repeated routing destination");
                BlockPos[] nodes=new BlockPos[rows.size()];int[][] next=new int[rows.size()][count];Map<Long,List<Integer>> columns=new HashMap<>();
                boolean[] active=new boolean[nodes.length];Arrays.fill(active,true);
                if(json.has("node_active"))
                {
                    var activity=json.getAsJsonArray("node_active");
                    if(activity.size()!=nodes.length)throw new IllegalArgumentException("Routing activity count");
                    for(int i=0;i<active.length;i++)
                    {
                        var value=activity.get(i);
                        if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isBoolean())throw new IllegalArgumentException("Routing activity type");
                        active[i]=value.getAsBoolean();
                    }
                }
                for(int i=0;i<nodes.length;i++)
                {
                    var row=rows.get(i).getAsJsonArray();if(row.size()!=3+count)throw new IllegalArgumentException("Routing row");
                    nodes[i]=new BlockPos(row.get(0).getAsInt(),row.get(1).getAsInt(),row.get(2).getAsInt());
                    for(int g=0;g<count;g++){next[i][g]=row.get(g+3).getAsInt();if(next[i][g]<0||next[i][g]>=nodes.length)throw new IllegalArgumentException("Routing edge");}
                    if(active[i]){long column=net.minecraft.world.level.ChunkPos.asLong(nodes[i].getX(),nodes[i].getZ());columns.computeIfAbsent(column,x->new ArrayList<>()).add(i);}
                }
                for(int i=0;i<nodes.length;i++)for(int g=0;g<count;g++)
                    if(!active[i]&&next[i][g]!=i||active[i]&&!active[next[i][g]])throw new IllegalArgumentException("Routing edge uses an inactive node");
                var labels=new HashMap<BlockPos,String>();
                if(json.has("named_lift_landings"))for(var raw:json.getAsJsonArray("named_lift_landings"))
                {var row=raw.getAsJsonObject();int node=row.get("node").getAsInt();String label=row.get("label").getAsString();
                    if(node<0||node>=nodes.length||!active[node]||label.isBlank()||label.length()>100)throw new IllegalArgumentException("Actual named lift landing required");labels.put(nodes[node],label);}
                return Optional.of(new Graph(json.get("dimension").getAsString(),List.copyOf(ids),names,nodes,active,next,columns,loadNearestLifts(path,nodes,active),readTransit(json,active),Map.copyOf(labels),json.has("r52_navigation")&&json.get("r52_navigation").getAsBoolean()));
            }
            catch(Exception failure){ProjectSeele.LOGGER.error("Measured wayfinding resource rejected",failure);return Optional.empty();}
        }).orElse(null);
    }
    public static Map<Long,Transit> readTransit(JsonObject root,boolean[] active)
    {
        var result=new HashMap<Long,Transit>();if(!root.has("transport_edges"))return Map.of();
        var rows=root.getAsJsonArray("transport_edges");if(rows.size()>128)throw new IllegalArgumentException("Bounded actual transit connections required");
        for(var raw:rows)
        {
            var row=raw.getAsJsonObject();int from=row.get("from").getAsBigDecimal().intValueExact(),to=row.get("to").getAsBigDecimal().intValueExact();
            String kind=row.get("kind").getAsString(),line=row.get("line").getAsString(),destination=row.get("destination").getAsString();
            if(!kind.equals("TRAIN")||from==to||from<0||to<0||from>=active.length||to>=active.length||!active[from]||!active[to]
                    ||line.isBlank()||line.length()>80||destination.isBlank()||destination.length()>100
                    ||row.get("source_station_id").getAsString().equals(row.get("destination_station_id").getAsString()))
                throw new IllegalArgumentException("Real distinct station-to-station transit edge required");
            if(result.putIfAbsent(edge(from,to),new Transit(line,destination))!=null)throw new IllegalArgumentException("Duplicate transit direction");
        }
        return Map.copyOf(result);
    }
    private static long edge(int from,int to){return((long)from<<32)|(to&0xffffffffL);}
    private static String zone(Graph graph,BlockPos at)
    {return graph.landingLabels.getOrDefault(at,graph.relocated?"Y="+at.getY()+" 层":zone(at));}
    private static LiftRoute[] loadNearestLifts(Path graphPath,BlockPos[] nodes,boolean[] active)
    {
        Path path=graphPath.resolveSibling(graphPath.getFileName().toString().equals("local_lift_routes_r45.json.gz")
                ?"local_nearest_lift_paths_r45.json.gz":"nearest_lift_paths_r44.json.gz");
        if(!Files.isRegularFile(path))return null;
        try(var input=new InputStreamReader(new GZIPInputStream(Files.newInputStream(path)),StandardCharsets.UTF_8))
        {
            var json=JsonParser.parseReader(input).getAsJsonObject();
            if(!json.has("same_floor")||!json.get("same_floor").getAsBoolean())
                throw new IllegalArgumentException("Nearest-lift table lacks the same-floor contract");
            var rows=json.getAsJsonArray("nodes");
            if(rows.size()!=nodes.length)throw new IllegalArgumentException("Nearest-lift node count");
            var floorKeys=json.has("node_floor_keys")?json.getAsJsonArray("node_floor_keys"):null;
            if(floorKeys!=null&&floorKeys.size()!=nodes.length)throw new IllegalArgumentException("Nearest-lift floor ownership count");
            Map<BlockPos,Integer> index=new HashMap<>();
            for(int i=0;i<nodes.length;i++)index.put(nodes[i],i);
            LiftRoute[] result=new LiftRoute[nodes.length];
            for(int i=0;i<result.length;i++)
            {
                if(rows.get(i).isJsonNull())continue;
                if(!active[i])throw new IllegalArgumentException("Inactive routing node has a nearest-lift route");
                var row=rows.get(i).getAsJsonObject();var nextRow=row.getAsJsonArray("next");var landingRow=row.getAsJsonArray("nearest_landing");
                if(nextRow.size()!=3||landingRow.size()!=3)throw new IllegalArgumentException("Nearest-lift coordinates");
                BlockPos next=new BlockPos(nextRow.get(0).getAsInt(),nextRow.get(1).getAsInt(),nextRow.get(2).getAsInt());
                BlockPos landing=new BlockPos(landingRow.get(0).getAsInt(),landingRow.get(1).getAsInt(),landingRow.get(2).getAsInt());
                Integer target=index.get(next),landingIndex=index.get(landing);double cost=row.get("walking_metres").getAsDouble();
                boolean sameFloor=target!=null&&landingIndex!=null&&(floorKeys==null
                        ?next.getY()==nodes[i].getY()&&landing.getY()==nodes[i].getY()
                        :floorKeys.get(i).getAsString().equals(floorKeys.get(target).getAsString())
                            &&floorKeys.get(i).getAsString().equals(floorKeys.get(landingIndex).getAsString())
                            &&row.has("floor_key")&&row.get("floor_key").getAsString().equals(floorKeys.get(i).getAsString()));
                boolean transfer=json.has("same_floor_schema")&&json.get("same_floor_schema").getAsInt()>=3
                        &&row.has("requires_floor_transfer")&&row.get("requires_floor_transfer").getAsBoolean();
                if(target==null||landingIndex==null||!active[target]||!active[landingIndex]||!sameFloor&&!transfer||!Double.isFinite(cost)||cost<0
                        ||Math.abs(next.getY()-nodes[i].getY())>1)
                    throw new IllegalArgumentException("Nearest-lift route contains a nonwalking edge");
                result[i]=new LiftRoute(target,landing,cost,transfer);
            }
            return result;
        }
        catch(Exception failure){ProjectSeele.LOGGER.error("Measured nearest-lift resource rejected",failure);return null;}
    }
    private static int nearest(ServerPlayer player,Graph graph)
    {
        int best=-1;double distance=16;BlockPos feet=player.blockPosition();
        for(int x=feet.getX()-3;x<=feet.getX()+3;x++)for(int z=feet.getZ()-3;z<=feet.getZ()+3;z++)
            for(int id:graph.columns.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(x,z),List.of()))
            {
                var at=graph.nodes[id];if(Math.abs(player.getY()-at.getY())>1.1)continue;
                Vec3 point=Vec3.atBottomCenterOf(at);double d=point.distanceToSqr(player.position());if(d>=distance||!player.level().hasChunkAt(at))continue;
                if(!player.level().noCollision(player,new AABB(point.x-.28,point.y+.01,point.z-.28,point.x+.28,point.y+1.79,point.z+.28)))continue;
                var hit=player.level().clip(new ClipContext(player.position().add(0,.8,0),point.add(0,.8,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
                if(hit.getType()!=HitResult.Type.MISS)continue;best=id;distance=d;
            }
        return best;
    }
    public static String start(ServerPlayer player,String goal)
    {
        var selections=ACTIVE.computeIfAbsent(player.server,key->new HashMap<>());
        if(goal.equals("operator_nearest_lift")){selections.remove(player.getUUID());return OperatorNavigationProductionR45.start(player);}
        OperatorNavigationProductionR45.stop(player);
        if(goal.equals("stop")){selections.remove(player.getUUID());return "ops.projectseele.route.walking_guidance_off";}
        var graph=graph(player);int index=graph==null?-1:graph.ids.indexOf(goal);
        if(goal.equals("nearest_lift"))
        {
            var guidance=nearestLift(player);
            if(guidance.isEmpty())return "ops.projectseele.route.no_accessible_lift_route_is_mapped_from";
            selections.put(player.getUUID(),new Selection(player.serverLevel(),goal));
            return "ops.projectseele.route.lift_guidance_on_head_to_the_landing";
        }
        if(index<0||graph==null||!player.level().dimension().location().toString().equals(graph.dimension))return "ops.projectseele.route.headquarters_walking_guidance_is_unavailable_in_this";
        if(nearest(player,graph)<0)return "ops.projectseele.route.go_to_a_public_corridor_or_doorway";
        selections.put(player.getUUID(),new Selection(player.serverLevel(),goal));
        return OperationText.format("ops.projectseele.route.start_destination", OperationText.read(graph.names[index]));
    }
    public static String describe(ServerPlayer player)
    {
        var graph=graph(player);if(graph==null||!player.level().dimension().location().toString().equals(graph.dimension))return "ops.projectseele.route.follow_the_posted_signs_the_command_room";
        int start=nearest(player,graph);if(start<0)return "ops.projectseele.route.you_are_outside_the_surveyed_public_passages";
        return OperationText.format("ops.projectseele.route.current_zone", OperationText.read(zone(graph,graph.nodes[start])));
    }
    /** R66 phone: the walk guidance this player follows now, as "destination · next step", or empty. */
    public static String activeGuidance(ServerPlayer player)
    {
        var selection=ACTIVE.getOrDefault(player.server,Map.of()).get(player.getUUID());
        if(selection==null||selection.level!=player.level())return "";
        var guidance=guide(player,selection.goal);if(guidance.isEmpty())return "";
        return OperationText.encode(Component.empty().append(OperationText.read(guidance.get().destination)).append("  ·  ").append(OperationText.read(guidance.get().instruction)));
    }
    public static Optional<Guide> guide(ServerPlayer player,String goal)
    {
        if(goal.equals("nearest_lift"))return nearestLift(player);
        var graph=graph(player);int index=graph==null?-1:graph.ids.indexOf(goal);
        if(graph==null||index<0||!player.level().dimension().location().toString().equals(graph.dimension))return Optional.empty();
        int node=nearest(player,graph);if(node<0)return Optional.empty();
        int next=graph.next[node][index];String cue=instruction(graph,node,index);
        var target=graph.nodes[next];
        if(!graph.transit.containsKey(edge(node,next))&&player.level().hasChunkAt(target))
        {
            var state=player.level().getBlockState(target);
            boolean sameLanding=Math.abs(target.getY()-graph.nodes[node].getY())<=1;
            if(sameLanding&&(state.is(net.minecraft.world.level.block.Blocks.BARRIER)||state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock&&!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)))
                cue="前方门禁：按门旁指示刷卡或操作出口开关，通过后继续";
            else if(sameLanding&&next!=node)
            {
                var sole=new AABB(target.getX()+.25,target.getY()-.6,target.getZ()+.25,target.getX()+.75,target.getY()+.01,target.getZ()+.75);
                if(!player.level().getBlockCollisions(player,sole).iterator().hasNext())cue="前方踏面暂不可用，请等待机械到位或循现场导向绕行";
            }
        }
        return Optional.of(new Guide(graph.names[index],graph.nodes[node],target,cue,next==node));
    }
    public static Optional<Guide> nearestLift(ServerPlayer player)
    {
        var graph=graph(player);
        int node=graph==null||graph.nearestLifts==null||!player.level().dimension().location().toString().equals(graph.dimension)?-1:nearest(player,graph);
        if(node<0||graph.nearestLifts[node]==null)
        {
            graph=loadGraph(player.server,"local_lift_routes_r45.json.gz",LOCAL_LIFT_GRAPHS);
            node=graph==null||graph.nearestLifts==null||!player.level().dimension().location().toString().equals(graph.dimension)?-1:nearest(player,graph);
        }
        if(node<0||graph.nearestLifts[node]==null)return Optional.empty();
        var route=graph.nearestLifts[node];BlockPos here=graph.nodes[node],next=graph.nodes[route.next];
        boolean arrived=route.next==node;
        String cue;
        if(arrived)cue="已到电梯层门；请在门外呼梯，到层后进入轿厢选层";
        else
        {
            int dy=Integer.signum(next.getY()-here.getY()),dx=Integer.signum(next.getX()-here.getX()),dz=Integer.signum(next.getZ()-here.getZ());
            String direction=dx>0?"东":dx<0?"西":dz>0?"南":"北";
            cue=OperationText.format(dy == 0 ? "ops.projectseele.route.lift_walk" : "ops.projectseele.route.lift_stairs",
                    OperationText.read(dy == 0 ? direction : dy > 0 ? "上行" : "下行"), Math.max(1,Math.round(route.walkingMetres)));
            if(route.floorTransfer)cue=OperationText.format("ops.projectseele.route.via_level", OperationText.read(zone(graph,route.landing)), OperationText.read(cue));
        }
        if(!arrived&&player.level().hasChunkAt(next))
        {
            var state=player.level().getBlockState(next);
            if(state.is(net.minecraft.world.level.block.Blocks.BARRIER)||state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock&&!state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN))
                cue="前方门禁：按门旁指示刷卡或操作出口开关，通过后继续";
            else if(!player.level().noCollision(player,new AABB(next.getX()+.2,next.getY()+.01,next.getZ()+.2,next.getX()+.8,next.getY()+1.79,next.getZ()+.8)))
                cue="前方通道暂被设备占用，请等待通道清空后继续";
            else if(!player.level().getBlockCollisions(player,new AABB(next.getX()+.25,next.getY()-.6,next.getZ()+.25,
                    next.getX()+.75,next.getY()+.01,next.getZ()+.75)).iterator().hasNext())
                cue="前方踏面暂不可用，请等待机械到位或循现场导向绕行";
        }
        return Optional.of(new Guide(OperationText.format("ops.projectseele.route.nearest_lift", OperationText.read(zone(graph,route.landing))),here,next,cue,arrived));
    }
    public static String zone(int y)
    {
        if(y<-520)return "ops.projectseele.route.terminal_dogma_sector";
        if(y<=-465)return "ops.projectseele.route.headquarters_station_level";if(y<=-455)return "ops.projectseele.route.transit_interchange_level";if(y<=-440)return "ops.projectseele.route.headquarters_main_ring_corridor";
        if(y<=-426)return "ops.projectseele.route.operations_liaison_level";if(y<=-412)return "ops.projectseele.route.technical_liaison_level";if(y<=-399)return "ops.projectseele.route.command_liaison_level";
        if(y<=-384)return "ops.projectseele.route.general_services_level";return y<-355?"上层接待区":"总指挥层";
    }
    private static String zone(BlockPos at)
    {
        if(at.getY()>=-469&&at.getY()<=-467&&at.getX()>=-37&&at.getX()<=106&&at.getZ()>=-289&&at.getZ()<=-42)
            return "ops.projectseele.route.lcl_synchronization_laboratory_level";
        return at.getZ()<0?(at.getY()>=-380?"机库观景层":at.getY()>=-405?"机库登机层":"发射区交通层"):zone(at.getY());
    }
    private static String instruction(Graph graph,int from,int goal)
    {
        BlockPos start=graph.nodes[from];int cursor=graph.next[from][goal];if(cursor==from)return OperationText.format("ops.projectseele.route.arrived", OperationText.read(graph.names[goal]));
        var transit=graph.transit.get(edge(from,cursor));if(transit!=null)return OperationText.format("ops.projectseele.route.train_transfer", OperationText.read(transit.line()), OperationText.read(transit.destination()));
        BlockPos first=graph.nodes[cursor];int dx=Integer.signum(first.getX()-start.getX()),dy=Integer.signum(first.getY()-start.getY()),dz=Integer.signum(first.getZ()-start.getZ());
        if(Math.abs(first.getY()-start.getY())>1)return OperationText.format("ops.projectseele.route.lift_to", OperationText.read(dy > 0 ? "上行" : "下行"), OperationText.read(zone(graph,first)));
        double metres=start.distSqr(first)==0?0:Math.sqrt(start.distSqr(first));
        for(int i=0;i<60;i++)
        {
            int next=graph.next[cursor][goal];if(next==cursor)break;BlockPos a=graph.nodes[cursor],b=graph.nodes[next];
            if(graph.transit.containsKey(edge(cursor,next)))break;
            if(Integer.signum(b.getX()-a.getX())!=dx||Integer.signum(b.getY()-a.getY())!=dy||Integer.signum(b.getZ()-a.getZ())!=dz||Math.abs(b.getY()-a.getY())>1)break;
            metres+=Math.sqrt(a.distSqr(b));cursor=next;
        }
        String direction=dx>0?"东":dx<0?"西":dz>0?"南":"北";
        return OperationText.format(dy == 0 ? "ops.projectseele.route.walk" : "ops.projectseele.route.stairs",
                OperationText.read(dy == 0 ? direction : dy > 0 ? "上行" : "下行"), Math.max(1,Math.round(metres)));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event)
    {
        if(event.phase!=TickEvent.Phase.END||event.getServer().getTickCount()%30!=0)return;
        var selections=ACTIVE.get(event.getServer());if(selections==null)return;
        for(var entry:List.copyOf(selections.entrySet()))
        {
            var player=event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(player==null||player.level()!=entry.getValue().level){selections.remove(entry.getKey());continue;}
            var guidance=guide(player,entry.getValue().goal);
            if(guidance.isEmpty()){boolean train=player.isPassenger()&&player.getRootVehicle().getType().builtInRegistryHolder().key().location().getNamespace().equals("mtr");player.displayClientMessage(OperationText.read(train?"乘车途中，请留意站内导向与到站播报，下车后继续引导":"步行引导：请回到公共通道，或等待直梯到层"),true);continue;}
            var guide=guidance.get();player.displayClientMessage(Component.empty().append(OperationText.read(guide.destination)).append("  ·  ").append(OperationText.read(guide.instruction)),true);
            if(guide.arrived)selections.remove(entry.getKey());
        }
    }
    private NervWayfindingR24(){}
}
