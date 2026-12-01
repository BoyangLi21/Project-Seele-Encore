package com.projectseele.client.render;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.vertex.PoseStack;
import com.projectseele.ProjectSeele;
import com.projectseele.client.FacilityFrameClientR52;
import com.projectseele.entity.NervCarrierPlatformEntity;
import com.projectseele.world.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Same immutable facets and transforms as rear-guide mechanical checks. */
final class CarrierRearGuideRendererR53
{
    private record Key(int x,int y,int z)
    {Vec3 origin(){return new Vec3(x*32D,y*32D,z*32D);}}
    private static final class Cell
    {
        final Key key;final RigidMachineryPartR44 mesh;final AABB bounds;final List<CarrierRearGuideR53.Anchor> anchors;
        long nextCheck;boolean ready;
        Cell(Key key,RigidMachineryPartR44 mesh,List<CarrierRearGuideR53.Anchor> anchors)
        {
            this.key=key;this.mesh=mesh;this.anchors=List.copyOf(anchors);var b=mesh.bounds();var o=key.origin();
            bounds=new AABB(b[0]+o.x,b[1]+o.y,b[2]+o.z,b[3]+o.x,b[4]+o.y,b[5]+o.z);
        }
    }
    private record Loaded(List<Cell> cells,NervStaticSpatialIndexR52<Cell> index,String legacy){}
    private static final ExecutorService READER=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"seele-rear-guide-reader");t.setDaemon(true);return t;});
    private static final Map<String,RigidMachineryPartR44> MOVING=new HashMap<>();
    private static CompletableFuture<Loaded> pending;
    private static Loaded loaded;
    private static boolean attempted;
    private static volatile Map<String,Object> diagnostic=Map.of("status","UNSELECTED");

    static void clear()
    {
        if(pending!=null)pending.cancel(true);pending=null;
        if(loaded!=null)for(var cell:loaded.cells())RigidMachineryGpuR44.releaseR52(cell.mesh);
        for(var mesh:MOVING.values())RigidMachineryGpuR44.releaseR52(mesh);
        MOVING.clear();loaded=null;attempted=false;diagnostic=Map.of("status","UNSELECTED");
    }

    static void drawMoving(NervCarrierPlatformEntity entity,float partial,PoseStack poses,MultiBufferSource buffers,int light,
                           RigidTransform root,float rise)
    {drawMoving(entity,partial,poses,buffers,light,root,rise,CarrierMountProfileR53.read(entity,partial));}

    static void drawMoving(NervCarrierPlatformEntity entity,float partial,PoseStack poses,MultiBufferSource buffers,int light,
                           RigidTransform root,float rise,CarrierMountProfileR53.State mounting)
    {
        var hardware=CarrierRearGuideR53.selected();if(hardware==null)return;
        boolean outlet=NervR50CarrierModeR53.launchDeckDropR53(root,0)!=0;
        var actual=root.compose(new RigidTransform(new Vec3(0,NervR50CarrierModeR53.launchDeckDropR53(root,rise),0),0,0,0,1));
        var parts=hardware.partsAt(actual,outlet?1:rise,NervOriginalCarrierR52.uprightDirectionR52(entity,partial),NervOriginalCarrierR52.headSlideR53(entity,partial),CarrierRearGuideR53.actualLift(entity,partial),mounting);
        var dispatcher=new Vec3(net.minecraft.util.Mth.lerp((double)partial,entity.xOld,entity.getX()),
                net.minecraft.util.Mth.lerp((double)partial,entity.yOld,entity.getY()),net.minecraft.util.Mth.lerp((double)partial,entity.zOld,entity.getZ()));
        for(var part:parts)
        {
            if(mounting.shallowBay()&&part.name().contains("/lift_sleeve/"))
            {
                if(part.name().endsWith("/lift_sleeve/0"))drawJackHousingR66(hardware,part,dispatcher,poses,buffers,light);
                continue;
            }
            var mesh=MOVING.computeIfAbsent(hardware.fingerprint()+"/"+mounting.aboveFloor()+"/"+mounting.shallowBay()+"/"+CarrierMountProfileR53.BAY_RECEIVER_REVISION+"/"+part.name(),name->{var encoded=new JsonArray();for(double d:part.rgb())encoded.add(d);return RigidMachineryPartR44.triangles(encoded);});
            var p=part.frame().translation().subtract(dispatcher);
            poses.pushPose();poses.translate(p.x,p.y,p.z);poses.mulPose(part.frame().rotation());mesh.draw(poses,buffers,light);poses.popPose();
        }
    }

    /**
     * At a street exit the mast slides through sleeves that reach fifty-eight blocks up its back, four strips four
     * centimetres thick around each lift rod. Beside a Unit they were two thin black lines standing higher than the
     * rack (the owner, 2026-12-01: there are still black lines on both sides of the rack). The strips are not drawn
     * there; each rod gets a steel jack housing nine tenths of a block square, from the sleeve's foot to just over
     * the stowed rod's head. Drawing only: the sleeves the mechanical checks use are unchanged.
     */
    private static void drawJackHousingR66(CarrierRearGuideR53.Hardware hardware,NervLegacyCarrierRideR52.Piece sleeve,Vec3 dispatcher,
                                           PoseStack poses,MultiBufferSource buffers,int light)
    {
        String prefix=sleeve.name().substring(0,sleeve.name().indexOf("/lift_sleeve/"));
        var mesh=MOVING.computeIfAbsent(hardware.fingerprint()+"/jack_housing_r66/"+prefix,name->
        {
            var rod=hardware.parts().stream().filter(p->p.name().equals(prefix+"/lift_rod")).findFirst().orElseThrow().mesh().bounds();
            double foot=hardware.parts().stream().filter(p->p.name().startsWith(prefix+"/lift_sleeve/")).mapToDouble(p->p.mesh().bounds().minY).min().orElse(rod.minY);
            double x=(rod.minX+rod.maxX)/2,z=(rod.minZ+rod.maxZ)/2;
            var encoded=new JsonArray();
            for(double d:HeavyGuideRailProfileR66.post(x-.45,foot,z-.45,x+.45,rod.maxY+CarrierRearGuideR53.STOW_LIFT+.4,z+.45,HeavyGuideRailProfileR66.FLANGE_RGB))encoded.add(d);
            return RigidMachineryPartR44.triangles(encoded);
        });
        var p=sleeve.frame().translation().subtract(dispatcher);
        poses.pushPose();poses.translate(p.x,p.y,p.z);poses.mulPose(sleeve.frame().rotation());mesh.draw(poses,buffers,light);poses.popPose();
    }

    private static Loaded load()
    {
        var source=CarrierRearGuideR53.fixed();var members=new LinkedHashMap<Key,List<CarrierRearGuideR53.Fixed>>();
        var memberships=new HashMap<Key,Set<String>>();
        for(var piece:source.pieces())
        {
            var centre=piece.bounds().getCenter();var key=new Key((int)Math.floor(centre.x/32),(int)Math.floor(centre.y/32),(int)Math.floor(centre.z/32));
            members.computeIfAbsent(key,k->new ArrayList<>()).add(piece);
            memberships.computeIfAbsent(key,k->new HashSet<>()).add(piece.leg());
        }
        // R66: the upright rails are drawn as heavy rails (HeavyGuideRailProfileR66). A web is drawn from its
        // own head, which may fall in the next cell; only references are kept, the section is built per upload.
        var heads=new HashMap<String,CarrierRearGuideR53.Fixed>();
        for(var piece:source.pieces())if(piece.name().startsWith("upright_rail/")&&piece.name().endsWith("/head"))
            heads.put(piece.name().substring(0,piece.name().length()-"head".length()),piece);
        var cells=new ArrayList<Cell>();
        members.forEach((key,pieces)->
        {
            // A cell's vertices are built from its pieces again for each GPU upload and not kept:
            // all cells together were 123 MB that nothing read between uploads.
            var steel=List.copyOf(pieces);
            var mesh=RigidMachineryPartR44.deferredR64(()->
            {
                var builder=new RigidMachineryPartR44.Builder();
                for(var piece:steel)
                {
                    var heavy=heavyRailR66(piece,heads);
                    boolean worldSpace=heavy!=null&&piece.name().endsWith("/web");
                    var rgb=heavy==null?piece.steel().rgb():heavy;
                    var frame=worldSpace?RigidTransform.identity():piece.steel().frame();
                    for(int i=0;i<rgb.length;i+=18)builder.triangleNormalizedR52(rgb,i,frame,key.origin());
                }
                return builder;
            });
            var box=mesh.bounds();var centre=key.origin().add((box[0]+box[3])/2,(box[1]+box[4])/2,(box[2]+box[5])/2);
            var anchors=new ArrayList<CarrierRearGuideR53.Anchor>();
            for(var leg:memberships.get(key))
            {
                CarrierRearGuideR53.Anchor found=null;
                for(double radius=32;radius<=4096&&found==null;radius*=2)
                    found=source.anchorIndex().query(new AABB(centre,centre).inflate(radius)).stream().filter(a->a.leg().equals(leg)).min(Comparator.comparingDouble(a->a.point().distanceToSqr(centre))).orElse(null);
                if(found==null)throw new IllegalStateException("Measured rear support missing for "+leg);
                anchors.add(found);
            }
            cells.add(new Cell(key,mesh,anchors));
        });
        return new Loaded(List.copyOf(cells),new NervStaticSpatialIndexR52<>(cells,c->c.bounds),source.legacySource());
    }

    /** Heavy-rail triangles for an upright rail head (declared facets, light steel, in its own frame) or web
     *  (web and back flange, world space); null keeps the declared piece as it is. */
    private static double[] heavyRailR66(CarrierRearGuideR53.Fixed piece,Map<String,CarrierRearGuideR53.Fixed> heads)
    {
        String name=piece.name();
        if(!name.startsWith("upright_rail/"))return null;
        if(name.endsWith("/head"))return HeavyGuideRailProfileR66.recolour(piece.steel().rgb(),HeavyGuideRailProfileR66.HEAD_RGB);
        if(!name.endsWith("/web"))return null;
        var head=heads.get(name.substring(0,name.length()-"web".length()));
        if(head==null)return null;
        return HeavyGuideRailProfileR66.section(head.steel().rgb(),head.steel().frame(),piece.steel().rgb(),piece.steel().frame());
    }

    /** The rails sit in floodlit shafts: never darker than this block light, so they read as lit steel. */
    private static final int RAIL_MIN_BLOCK_LIGHT_R66=11;

    static void drawFixed(RenderLevelStageEvent event,ClientLevel level)
    {
        if(CarrierRearGuideR53.selected()==null||!FacilityFrameClientR52.claimed(level))return;
        if(!attempted){attempted=true;pending=CompletableFuture.supplyAsync(CarrierRearGuideRendererR53::load,READER);}
        if(pending!=null&&pending.isDone())
        {
            try{loaded=pending.join();}catch(RuntimeException failure){ProjectSeele.LOGGER.error("Selected rear rails rejected",failure);diagnostic=Map.of("status","FAILED");}
            pending=null;
        }
        if(loaded==null||FacilityFrameClientR52.uprightGuideSourceR52(level).isEmpty())return;
        var camera=event.getCamera().getPosition();int distance=Math.min(512,Math.max(FacilityVisibilityR54.DISTANCE,Minecraft.getInstance().options.getEffectiveRenderDistance()*16));
        int budget=4,visible=0,drawn=0;long now=System.nanoTime();
        for(var cell:loaded.index().query(new AABB(camera,camera).inflate(distance)))
        {
            if(!event.getFrustum().isVisible(cell.bounds))continue;visible++;
            if(now>=cell.nextCheck)
            {
                // The connection's exact installed source was matched above.
                // Loaded anchors still veto missing or changed real supports.
                cell.ready=cell.anchors.stream().allMatch(a->!level.hasChunkAt(a.at())||CarrierRearGuideR53.anchorBears(level,a));cell.nextCheck=now+200_000_000L;
            }
            if(!cell.ready||!RigidMachineryGpuR44.cachedR52(cell.mesh)&&budget--<=0)continue;
            RigidMachineryGpuR44.stateLimitR52(cell.mesh,4);var poses=event.getPoseStack();var p=cell.key.origin().subtract(camera);
            poses.pushPose();poses.translate(p.x,p.y,p.z);
            int light=LevelRenderer.getLightColor(level,BlockPos.containing(cell.bounds.getCenter()));
            light=LightTexture.pack(Math.max(LightTexture.block(light),RAIL_MIN_BLOCK_LIGHT_R66),LightTexture.sky(light));
            if(cell.mesh.drawWithProofR52(poses,TvFacilityMeshes.currentBuffers(),light))drawn++;
            poses.popPose();
        }
        diagnostic=Map.of("status","LOADED","cells",loaded.cells().size(),"visible",visible,"drawn",drawn,"render_nanos",now);
    }

    public static Map<String,Object> diagnostic(){return diagnostic;}
    private CarrierRearGuideRendererR53(){}
}
