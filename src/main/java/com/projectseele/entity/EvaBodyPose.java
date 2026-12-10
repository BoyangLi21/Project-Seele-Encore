package com.projectseele.entity;

import com.google.gson.*;
import com.projectseele.ProjectSeele;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The same body pose supplies rendered bones and authoritative firearm sockets. */
public final class EvaBodyPose
{
    public record Bone(String name,String parent,Vector3f pivot,Quaternionf bindRotation) {}
    private record Clip(float duration,String[] names,Quaternionf[][] rotations,Vector3f[][] positions) {}
    private record Data(String[] names,Map<String,Integer> index,Map<String,Clip> clips,
                        Map<Integer,Map<String,Bone>> rigs,Map<String,Vector3f[]> support,
                        JsonObject prone,JsonObject grip,JsonObject mocap,Map<Integer,Vector3f> eyes,Map<Integer,Map<String,Vector3f[]>> rigSupport,
                        Map<Integer,List<net.minecraft.world.phys.AABB>> carrierHulls,Map<Integer,Map<String,Clip>> combatClips,JsonObject locomotion) {}
    private static volatile Data data;

    public static final class Sample
    {
        public final Map<String,Bone> rig;
        public final Map<String,Quaternionf> rotations=new HashMap<>();
        public final Map<String,Vector3f> positions=new HashMap<>();
        public final Map<String,Vector3f> contactGoals=new HashMap<>();
        public final Map<String,Vector3f> contactOffsets=new HashMap<>();
        private final Map<String,Matrix4f> matrices=new HashMap<>();
        public Sample(Map<String,Bone> rig)
        {
            this.rig=rig;for(String n:rig.keySet()){rotations.put(n,new Quaternionf());positions.put(n,new Vector3f());}
        }
        public Matrix4f matrix(String name)
        {
            Matrix4f cached=matrices.get(name);if(cached!=null)return new Matrix4f(cached);
            Bone b=rig.get(name);Vector3f p=b.pivot();var local=new Matrix4f().translation(positions.get(name))
                    .translate(p).rotate(rotations.get(name)).translate(-p.x,-p.y,-p.z);
            if(b.parent()!=null)local=matrix(b.parent()).mul(local);
            matrices.put(name,local);return new Matrix4f(local);
        }
        public void dirty(){matrices.clear();}
    }

    private static JsonObject resource(String path)throws Exception
    {
        try(var stream=EvaBodyPose.class.getResourceAsStream("/assets/projectseele/"+path))
        {
            if(stream==null)throw new IllegalStateException(path);
            return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    public static void prepareBeforeServerLoadR53(){if(data==null)reload();}
    public static synchronized void reload()
    {
        try
        {
            EvaGameplayMotionR32.reload();
            String explicit=System.getProperty("projectseele.bodyPoseReview","");
            Path path=explicit.isEmpty()?CombatMotionResourcesR44.resolve("projectseele.bodyPoseReviewDirectory",
                    "eva_body_r44.json","eva_body_r43.json","eva_body_r42.json","eva_body_r41.json","eva_body_r25.json"):Path.of(explicit);
            if(!Files.isRegularFile(path))path=Path.of("projectseele-local-maps/eva_body_r11.json");
            if(!Files.isRegularFile(path))path=Path.of("projectseele-local-maps/eva_body_r06.json");
            if(!Files.isRegularFile(path))path=Path.of("projectseele-local-maps/eva_body_r05.json");
            JsonObject all;
            if(Files.isRegularFile(path))
            {
                byte[] bytes=CombatMotionResourcesR44.read(path,"eva-body");all=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
                ProjectSeele.LOGGER.info("EVA body profile resolved: file={} sha256={}",path.toAbsolutePath().normalize(),
                        java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
            }
            else
            {
                all=new JsonObject();all.add("motion",resource("motion/eva_connected_locomotion_v1.json"));
                all.add("rig",resource("eva/eva_rig_schema.json").get("bones"));
            }
            boolean sourceUnit03=false;
            if(all.has("rigs")&&all.getAsJsonObject("rigs").has("4"))for(var bone:all.getAsJsonObject("rigs").getAsJsonArray("4"))
                if(bone.getAsJsonObject().get("name").getAsString().equals(Unit03SourceRigR53.MARKER))sourceUnit03=true;
            EvaCapturedLocomotionR44.reload(sourceUnit03);
            var motion=all.getAsJsonObject("motion");var boneNames=motion.getAsJsonArray("bones");String[] names=new String[boneNames.size()];Map<String,Integer> index=new HashMap<>();
            for(int i=0;i<names.length;i++){names[i]=boneNames.get(i).getAsString();index.put(names[i],i);}
            Map<String,Clip> clips=new HashMap<>();
            for(var e:motion.getAsJsonObject("clips").entrySet())
            {
                var c=e.getValue().getAsJsonObject();var fs=c.getAsJsonArray("frames");Quaternionf[][] qs=new Quaternionf[fs.size()][names.length];Vector3f[][] ps=new Vector3f[fs.size()][names.length];
                for(int f=0;f<fs.size();f++)
                {
                    var frame=fs.get(f).getAsJsonObject();var a=frame.getAsJsonArray("rotation_wxyz");
                    for(int b=0;b<names.length;b++)
                    {
                        var q=a.get(b).getAsJsonArray();qs[f][b]=new Quaternionf(-q.get(1).getAsFloat(),-q.get(2).getAsFloat(),q.get(3).getAsFloat(),q.get(0).getAsFloat()).normalize();
                        Vector3f v=new Vector3f();if(names[b].equals("root"))v=vector(frame.get("root_m")).mul(112);
                        else if(frame.has("bone_position_xyz")&&frame.getAsJsonObject("bone_position_xyz").has(names[b]))v=vector(frame.getAsJsonObject("bone_position_xyz").get(names[b]));
                        ps[f][b]=v.mul(-1,1,1).div(16);
                    }
                }
                clips.put(e.getKey(),new Clip(c.get("duration_seconds").getAsFloat(),names,qs,ps));
            }
            Map<Integer,Map<String,Bone>> rigs=new HashMap<>();
            for(int variant=0;variant<5;variant++)
            {
                if(variant>=3&&(!all.has("rigs")||!all.getAsJsonObject("rigs").has(Integer.toString(variant))))continue;
                var list=all.has("rigs")?all.getAsJsonObject("rigs").getAsJsonArray(Integer.toString(variant)):all.getAsJsonArray("rig");Map<String,Bone> bones=new HashMap<>();
                EvaCapturedLocomotionR44.validateRig(variant,list);
                for(var e:list)
                {
                    var b=e.getAsJsonObject();String parent=b.has("parent")&&!b.get("parent").isJsonNull()?b.get("parent").getAsString():null;
                    String name=b.get("name").getAsString();Vector3f bind=b.has("rotation")?vector(b.get("rotation")):b.has("bindRotationDegrees")?vector(b.get("bindRotationDegrees")):new Vector3f();bind.mul(Mth.DEG_TO_RAD);
                    bones.put(name,new Bone(name,parent,vector(b.get("pivot")).mul(-1,1,1).div(16),new Quaternionf().rotationZYX(bind.z,-bind.y,-bind.x)));
                }
                rigs.put(variant,Map.copyOf(bones));
            }
            Map<String,Vector3f[]> support=new HashMap<>();
            if(all.has("support"))for(var e:all.getAsJsonObject("support").entrySet())
            {
                var a=e.getValue().getAsJsonArray();Vector3f[] points=new Vector3f[a.size()];for(int i=0;i<points.length;i++)points[i]=vector(a.get(i)).div(16);support.put(e.getKey(),points);
            }
            Map<Integer,Vector3f> eyes=new HashMap<>();
            for(int variant:rigs.keySet())eyes.put(variant,all.has("eye_positions")&&all.getAsJsonObject("eye_positions").has(Integer.toString(variant))?vector(all.getAsJsonObject("eye_positions").get(Integer.toString(variant))).div(16):new Vector3f(variant==0?0:.15F,10.64F,-.75F));
            Map<Integer,Map<String,Vector3f[]>> rigSupport=new HashMap<>();
            if(all.has("rig_support"))for(var entry:all.getAsJsonObject("rig_support").entrySet())
            {
                Map<String,Vector3f[]> points=new HashMap<>();for(var e:entry.getValue().getAsJsonObject().entrySet())
                {var a=e.getValue().getAsJsonArray();Vector3f[] p=new Vector3f[a.size()];for(int i=0;i<p.length;i++)p[i]=vector(a.get(i)).div(16);points.put(e.getKey(),p);}rigSupport.put(Integer.parseInt(entry.getKey()),Map.copyOf(points));
            }
            Map<Integer,List<net.minecraft.world.phys.AABB>> carrierHulls=new HashMap<>();
            if(all.has("carrier_hulls"))for(var entry:all.getAsJsonObject("carrier_hulls").entrySet())
            {
                var boxes=new ArrayList<net.minecraft.world.phys.AABB>();
                for(var row:entry.getValue().getAsJsonArray())
                {var a=row.getAsJsonArray();boxes.add(new net.minecraft.world.phys.AABB(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble(),a.get(3).getAsDouble(),a.get(4).getAsDouble(),a.get(5).getAsDouble()));}
                carrierHulls.put(Integer.parseInt(entry.getKey()),List.copyOf(boxes));
            }
            Map<Integer,Map<String,Clip>> combatClips=new HashMap<>();
            for(int variant:rigs.keySet())
            {
                var capture=Path.of("projectseele-local-maps/eva_combat_capture_r31"+(variant>=3?(variant==3?"_un00":"_un01"):"")+".json");
                if(Files.isRegularFile(capture))combatClips.put(variant,readCombatClipsR31(JsonParser.parseString(Files.readString(capture)).getAsJsonObject(),names));
                var gameplay=EvaGameplayMotionR32.profile(variant);
                if(gameplay!=null&&gameplay.has("rig_contract_r44")
                        &&(!all.has("rigs")||!gameplay.get("rig_contract_r44").equals(all.getAsJsonObject("rigs").get(Integer.toString(variant)))))
                    throw new IllegalArgumentException("R44 gameplay/body rig identity mismatch: "+variant);
                if(gameplay!=null){var merged=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));merged.putAll(readCombatClipsR31(gameplay,names));combatClips.put(variant,Map.copyOf(merged));}
                if(all.has("stance_clips_by_rig")&&all.getAsJsonObject("stance_clips_by_rig").has(Integer.toString(variant)))
                {
                    var merged=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));
                    merged.putAll(readCombatClipsR31(all.getAsJsonObject("stance_clips_by_rig").getAsJsonObject(Integer.toString(variant)),names));
                    combatClips.put(variant,Map.copyOf(merged));
                }
                // The settled stance authored in tools/finale/idle.py replaces the capture's frozen mid-stride.
                if(variant<=2)try(var stream=EvaBodyPose.class.getResourceAsStream("/assets/projectseele/motion/eva_idle_r59.json"))
                {
                    if(stream!=null)
                    {
                        var merged=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));
                        merged.putAll(readCombatClipsR31(JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject(),names));
                        combatClips.put(variant,Map.copyOf(merged));
                    }
                }
                // R66: the Lance of Longinus' own stance, gaits and strikes (EvaLanceHoldR66), made from licensed
                // captures: a private asset, never in the repository. Without it the lance is held as before.
                if(variant<=2)try(var stream=EvaBodyPose.class.getResourceAsStream("/assets/projectseele/motion/"+EvaLanceHoldR66.FILE))
                {
                    if(stream!=null)
                    {
                        var file=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                        var merged=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));
                        var held=readCombatClipsR31(file,names);
                        merged.putAll(held);
                        combatClips.put(variant,Map.copyOf(merged));
                        if(variant==1)
                        {
                            EvaLanceHoldR66.load(file);
                            com.projectseele.ProjectSeele.LOGGER.info("Private lance hold clips loaded: {}",new java.util.TreeSet<>(held.keySet()));
                        }
                    }
                    else if(variant==1)EvaLanceHoldR66.load(null);
                }
                if(variant<=2)
                {
                    overlayClipR59(combatClips,variant,"rifle_stance","rifle_stance","eva_rifle_legs_r59.json");
                    overlayClipR59(combatClips,variant,"dash_run","dash_run","eva_dash_r59.json");
                    // (Review only: -Dprojectseele.crawlClipR64=eva_crawl_r59_1111.json puts the crawl of R60 to R62 in its place.)
                    overlayClipR59(combatClips,variant,"prone_crawl","prone_crawl",System.getProperty("projectseele.crawlClipR64","eva_crawl_r59.json"));
                    overlayClipR59(combatClips,variant,"prone_crawl","prone_crawl_armed_r59","eva_crawl_armed_r59.json");
                    smoothGaitsR59(combatClips,variant);
                }
            }
            // The clips above were the only readers of the gameplay profiles' per-bone channels.
            EvaGameplayMotionR32.dropBoneChannelsR64();
            // One instance per equal rotation and position (130 MB of clip entries become about 30); every reader copies before it changes anything.
            var sharedValues=new com.projectseele.util.SharedPoseValues();
            for(var clip:clips.values()){sharedValues.share(clip.rotations());sharedValues.share(clip.positions());}
            for(var set:combatClips.values())for(var clip:set.values()){sharedValues.share(clip.rotations());sharedValues.share(clip.positions());}
            data=new Data(names,index,Map.copyOf(clips),Map.copyOf(rigs),Map.copyOf(support),object(all,"prone"),object(all,"grip"),object(all,"rifle_mocap"),Map.copyOf(eyes),Map.copyOf(rigSupport),Map.copyOf(carrierHulls),Map.copyOf(combatClips),object(all,"locomotion_contract_r43"));
            ProjectSeele.LOGGER.info("EVA shared body/socket pose loaded: private={} clips={} bones={} gameplayProfiles={}",Files.isRegularFile(path),clips.size(),names.length,combatClips.values().stream().filter(c->c.containsKey("r32_jab")).count());
        }
        catch(Exception failure){throw new IllegalStateException("Shared EVA body pose could not load",failure);}
    }
    /**
     * Channels authored in tools/finale replace the capture's, frame by frame.
     * The armed kneel-to-prone keeps its captured upper body and takes pelvis
     * and legs from rifle_stance.py: the captured front foot folded up through
     * the far thigh. The dash is a captured sprint at its own full stride, from
     * run_retarget.py: warped down to the distance travelled it was a crouched
     * shuffle. An overlay may carry the root: its rotation is replaced with the
     * rest, and its position always comes from root_m. The crawl comes from
     * crawl.py: the captured one held the trunk still and shivered its feet.
     */
    private static void overlayClipR59(Map<Integer,Map<String,Clip>> combatClips,int variant,String from,String name,String file) throws java.io.IOException
    {
        var clips=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));
        var clip=clips.get(from);
        if(clip==null)return;
        try(var stream=EvaBodyPose.class.getResourceAsStream("/assets/projectseele/motion/"+file))
        {
            if(stream==null)return;
            var overlay=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var names=Arrays.asList(clip.names());var bones=overlay.getAsJsonArray("bones");
            int first=overlay.get("first_frame").getAsInt(),root=names.indexOf("root");
            var rotations=clip.rotations().clone();var positions=clip.positions().clone();var frames=overlay.getAsJsonArray("frames");
            for(int f=0;f<frames.size();f++)
            {
                var frame=frames.get(f).getAsJsonObject();var quaternions=frame.getAsJsonArray("rotation_wxyz");var offsets=frame.getAsJsonObject("bone_position_xyz");
                var q=rotations[first+f].clone();var p=positions[first+f].clone();
                p[root]=vector(frame.get("root_m")).mul(112).mul(-1,1,1).div(16);
                for(int b=0;b<bones.size();b++)
                {
                    String bone=bones.get(b).getAsString();int at=names.indexOf(bone);var value=quaternions.get(b).getAsJsonArray();
                    q[at]=new Quaternionf(-value.get(1).getAsFloat(),-value.get(2).getAsFloat(),value.get(3).getAsFloat(),value.get(0).getAsFloat()).normalize();
                    if(at!=root)p[at]=offsets.has(bone)?vector(offsets.get(bone)).mul(-1,1,1).div(16):new Vector3f();
                }
                rotations[first+f]=q;positions[first+f]=p;
            }
            clips.put(name,new Clip(clip.duration(),clip.names(),rotations,positions));
            combatClips.put(variant,Map.copyOf(clips));
        }
    }
    /** Width of the gait low-pass (Gaussian sigma, clip frames). */
    private static final float GAIT_SMOOTHING_FRAMES=2F;
    /**
     * The walk and run captures shiver: the run has 23 source frames a cycle
     * joined by straight lines, and the walk's pelvis lurches .7 blocks in one
     * frame at each footfall and jumps at the loop seam. Played at a stride a
     * second that is nearly all of the tremor measured on the drawn body. A low-pass
     * round the loop takes out about nine tenths of it and leaves the poses,
     * pelvis travel included, where they were.
     */
    private static void smoothGaitsR59(Map<Integer,Map<String,Clip>> combatClips,int variant)
    {
        var clips=new HashMap<>(combatClips.getOrDefault(variant,Map.of()));
        for(String name:List.of("walk","run","crouch_walk","dash_run"))
        {
            var clip=clips.get(name);
            if(clip!=null)clips.put(name,smoothLoopR59(clip,GAIT_SMOOTHING_FRAMES));
        }
        combatClips.put(variant,Map.copyOf(clips));
    }
    private static Clip smoothLoopR59(Clip clip,float sigma)
    {
        // The last frame repeats the first.
        int period=clip.rotations().length-1,reach=Mth.ceil(3*sigma),bones=clip.names().length;
        if(period<=2*reach)return clip;
        float[] kernel=new float[2*reach+1];float total=0;
        for(int k=-reach;k<=reach;k++){kernel[k+reach]=(float)Math.exp(-.5F*k*k/(sigma*sigma));total+=kernel[k+reach];}
        for(int k=0;k<kernel.length;k++)kernel[k]/=total;
        var rotations=new Quaternionf[period+1][bones];var positions=new Vector3f[period+1][bones];
        for(int f=0;f<period;f++)for(int b=0;b<bones;b++)
        {
            var centre=clip.rotations()[f][b];float x=0,y=0,z=0,w=0;var p=new Vector3f();
            for(int k=-reach;k<=reach;k++)
            {
                int at=Math.floorMod(f+k,period);float weight=kernel[k+reach];
                var q=clip.rotations()[at][b];if(q.dot(centre)<0)weight=-weight;
                x+=weight*q.x;y+=weight*q.y;z+=weight*q.z;w+=weight*q.w;
                p.fma(kernel[k+reach],clip.positions()[at][b]);
            }
            rotations[f][b]=new Quaternionf(x,y,z,w).normalize();positions[f][b]=p;
        }
        rotations[period]=rotations[0];positions[period]=positions[0];
        return new Clip(clip.duration(),clip.names(),rotations,positions);
    }
    private static JsonObject object(JsonObject p,String n){return p.has(n)?p.getAsJsonObject(n):new JsonObject();}
    private static JsonObject locomotionContractR43(EvaUnit01Entity e,String clip)
    {
        if(data==null)reload();String key=Integer.toString(rigKey(e));var all=data.locomotion();
        if(!all.has(key)||!all.getAsJsonObject(key).has(clip))return null;
        return all.getAsJsonObject(key).getAsJsonObject(clip);
    }
    public static double locomotionStrideR43(EvaUnit01Entity e,String clip,double fallback)
    {
        var contract=locomotionContractR43(e,clip);if(contract==null)return fallback;
        double value=contract.get("stride_blocks").getAsDouble();
        if(!Double.isFinite(value)||value<1||value>200)throw new IllegalStateException("Invalid captured locomotion stride: "+clip);
        return value;
    }
    public static double locomotionRuntimeStrideR44(EvaUnit01Entity e,String clip,double fallback)
    {
        var contract=locomotionContractR43(e,clip);
        if(contract==null||!contract.has("runtime_stride_blocks_r44"))return fallback;
        double value=contract.get("runtime_stride_blocks_r44").getAsDouble();
        if(!Double.isFinite(value)||value<1||value>200)throw new IllegalStateException("Invalid warped locomotion stride: "+clip);
        return value;
    }
    public static boolean runtimeLocomotionR44(EvaUnit01Entity e)
    {var c=locomotionContractR43(e,"walk");return c!=null&&c.has("support_mask_r44");}
    public static boolean locomotionPlantedR44(EvaUnit01Entity e,String side,float partial)
    {
        float phase=e.rifleGaitPhase(partial);phase-=Mth.floor(phase);float run=e.rifleRunBlend(partial),dash=EvaSprintR50.blend(e,partial),weight=0;
        for(String name:List.of("walk","run","dash_run"))
        {
            var c=locomotionContractR43(e,name);if(c==null||!c.has("support_mask_r44")){if(name.equals("dash_run"))continue;return false;}
            var frames=c.getAsJsonArray("support_mask_r44");int at=Math.min(frames.size()-1,Math.round(phase*(frames.size()-1)));
            if(frames.get(at).getAsJsonArray().get(side.equals("l")?0:1).getAsBoolean())weight+=name.equals("walk")?1-run:name.equals("run")?run*(1-dash):run*dash;
        }
        return weight>.5F;
    }
    /**
     * Whether a foot is down by its gait clip alone. The fleet's contract has no
     * masks for walk and run, so {@link #locomotionPlantedR44} is never true on
     * those rigs. These windows (where the foot lands, the share of the cycle it
     * stays) are read off the clips' soles.
     */
    public static boolean gaitFootDownR59(EvaUnit01Entity e,String side,float partial)
    {
        float phase=e.rifleGaitPhase(partial),run=e.rifleRunBlend(partial),dash=EvaSprintR50.blend(e,partial);
        phase-=Mth.floor(phase);
        boolean left=side.equals("l");
        float weight=(1-run)*down(phase,left?.69F:.20F,.5F)+run*(1-dash)*down(phase,left?.84F:.31F,.23F)
                +run*dash*down(phase,left?.82F:.36F,left?.26F:.22F);
        return weight>.5F;
    }
    private static float down(float phase,float from,float share){return Mth.positiveModulo(phase-from,1F)<share?1:0;}
    public static float locomotionContactR43(EvaUnit01Entity e,String clip,String side,boolean backwards,float fallback)
    {
        if(clip.equals("run")&&EvaSprintR50.blend(e,1)>.5F&&locomotionContractR43(e,"dash_run")!=null)clip="dash_run";
        var contract=locomotionContractR43(e,clip);if(contract==null)return fallback;
        var values=contract.getAsJsonObject("contacts").getAsJsonObject(side).getAsJsonArray(backwards?"reverse":"forward");
        if(values.isEmpty())return fallback;float value=values.get(0).getAsFloat();
        if(!Float.isFinite(value)||value<0||value>1)throw new IllegalStateException("Invalid captured foot contact phase");
        return value;
    }
    private static Map<String,Clip> readCombatClipsR31(JsonObject capture,String[] names)
    {
        var order=capture.getAsJsonArray("bones");var channels=new ArrayList<String>();
        for(var value:order)channels.add(value.getAsString());
        if(new HashSet<>(channels).size()!=channels.size()||!channels.containsAll(Arrays.asList(names)))throw new IllegalArgumentException("Combat capture has missing or duplicate bones");
        // Each capture owns its channel order. The old fixed locomotion order
        // omitted thumbs and cannot describe the UN hand adapters.
        names=channels.toArray(String[]::new);
        Map<String,Clip> result=new HashMap<>();
        for(var entry:capture.getAsJsonObject("clips").entrySet())
        {
            var clip=entry.getValue().getAsJsonObject();var frames=clip.getAsJsonArray("frames");var rotations=new Quaternionf[frames.size()][names.length];var positions=new Vector3f[frames.size()][names.length];
            for(int f=0;f<frames.size();f++)
            {
                var frame=frames.get(f).getAsJsonObject();var q=frame.getAsJsonArray("rotation_wxyz");
                for(int b=0;b<names.length;b++)
                {
                    var value=q.get(b).getAsJsonArray();rotations[f][b]=new Quaternionf(-value.get(1).getAsFloat(),-value.get(2).getAsFloat(),value.get(3).getAsFloat(),value.get(0).getAsFloat()).normalize();
                    var p=names[b].equals("root")?vector(frame.get("root_m")).mul(112):frame.has("bone_position_xyz")&&frame.getAsJsonObject("bone_position_xyz").has(names[b])?vector(frame.getAsJsonObject("bone_position_xyz").get(names[b])):new Vector3f();
                    positions[f][b]=p.mul(-1,1,1).div(16);
                }
            }
            result.put(entry.getKey(),new Clip(clip.get("duration_seconds").getAsFloat(),names,rotations,positions));
        }
        return Map.copyOf(result);
    }
    public static boolean combatCaptureReadyR31(EvaUnit01Entity e,String clip)
    {if(data==null)reload();return data.combatClips().getOrDefault(rigKey(e),Map.of()).containsKey(clip);}
    /**
     * The lance's stance (EvaLanceHoldR66) on this Unit's rig, as it breathes now; null without its clips. For the
     * draw out of Lilith, which ends in it while {@link #sample} still returns the draw.
     */
    public static Sample lanceStanceR66(EvaUnit01Entity entity,float partial)
    {
        if(data==null)reload();Data d=data;int variant=rigKey(entity);
        var clips=d.combatClips().get(variant);
        if(clips==null||!clips.containsKey(EvaLanceHoldR66.STANCE))return null;
        double clock=((double)entity.level().getGameTime()+partial)/20.0;
        return clip(d,variant,EvaLanceHoldR66.STANCE,(float)((clock/clips.get(EvaLanceHoldR66.STANCE).duration())%1.0));
    }
    /** Whether this Unit's rig has a clip by this name (EvaLanceHoldR66). */
    public static boolean hasCombatClip(EvaUnit01Entity e,String clip)
    {if(data==null)reload();return data.combatClips().getOrDefault(rigKey(e),Map.of()).containsKey(clip);}
    public static List<net.minecraft.world.phys.AABB> carrierHulls(EvaUnit01Entity eva)
    {if(data==null)reload();return data.carrierHulls().getOrDefault(rigKey(eva),List.of());}
    public static Sample neutralForTransportR32(EvaUnit01Entity eva)
    {if(data==null)reload();return new Sample(data.rigs().get(rigKey(eva)));}
    public static List<net.minecraft.world.phys.Vec3> carrierVerticesR40(EvaUnit01Entity eva,Sample pose)
    {
        if(data==null)reload();var result=new ArrayList<net.minecraft.world.phys.Vec3>();
        for(var entry:data.rigSupport().getOrDefault(rigKey(eva),data.support()).entrySet())
        {
            if(!pose.rig.containsKey(entry.getKey()))continue;var matrix=pose.matrix(entry.getKey());
            for(var vertex:entry.getValue())
            {var p=matrix.transformPosition(new Vector3f(vertex)).mul(EvaScale.RENDER_SCALE);result.add(new net.minecraft.world.phys.Vec3(p.x,p.y,p.z));}
        }
        return result;
    }
    /** Surface vertices under each measured part, used by the receiving dolly. */
    public static List<net.minecraft.world.phys.Vec3> carrierBearingPointsR40(EvaUnit01Entity eva,Sample pose)
    {
        if(data==null)reload();var result=new ArrayList<net.minecraft.world.phys.Vec3>();
        for(var entry:data.rigSupport().getOrDefault(rigKey(eva),data.support()).entrySet())
        {
            if(!pose.rig.containsKey(entry.getKey()))continue;
            var matrix=pose.matrix(entry.getKey());var points=new ArrayList<Vector3f>();float low=Float.POSITIVE_INFINITY;
            for(var vertex:entry.getValue())
            {var p=matrix.transformPosition(new Vector3f(vertex)).mul(EvaScale.RENDER_SCALE);points.add(p);low=Math.min(low,p.y);}
            Vector3f centre=new Vector3f();int count=0;
            for(var p:points)if(p.y<=low+.12F){centre.add(p);count++;}
            if(count>0){centre.div(count);centre.y=low;result.add(new net.minecraft.world.phys.Vec3(centre.x,centre.y,centre.z));}
        }
        return result;
    }
    /** Two complete foot projections in one supplied shared pose/world frame. */
    public static List<net.minecraft.world.phys.AABB> posedFootSupportHullsR48(EvaUnit01Entity eva,Sample pose,Matrix4f world)
    {
        if(data==null)reload();var result=new ArrayList<net.minecraft.world.phys.AABB>();
        var support=data.rigSupport().getOrDefault(rigKey(eva),data.support());
        for(String name:List.of("foot_l","foot_r"))
        {
            var vertices=support.get(name);
            if(vertices==null||vertices.length==0||!pose.rig.containsKey(name))return List.of();
            var matrix=new Matrix4f(world).mul(pose.matrix(name));net.minecraft.world.phys.AABB box=null;
            for(var vertex:vertices)
            {
                var p=matrix.transformPosition(new Vector3f(vertex));
                if(!Float.isFinite(p.x)||!Float.isFinite(p.y)||!Float.isFinite(p.z))return List.of();
                var point=new net.minecraft.world.phys.Vec3(p.x,p.y,p.z);
                var cell=new net.minecraft.world.phys.AABB(point,point);box=box==null?cell:box.minmax(cell);
            }
            if(box==null||box.getXsize()<=0||box.getZsize()<=0)return List.of();
            result.add(box);
        }
        return List.copyOf(result);
    }
    /** Individual posed parts, in model-local metres; never a standing bounding box for a fallen body. */
    public static List<net.minecraft.world.phys.AABB> posedCarrierHulls(EvaUnit01Entity eva, Sample pose)
    {
        if(data==null)reload();var result=new ArrayList<net.minecraft.world.phys.AABB>();
        for(var entry:data.rigSupport().getOrDefault(rigKey(eva),data.support()).entrySet())
        {
            if(!pose.rig.containsKey(entry.getKey()))continue;
            var matrix=pose.matrix(entry.getKey());net.minecraft.world.phys.AABB box=null;
            for(var vertex:entry.getValue())
            {
                var p=matrix.transformPosition(new Vector3f(vertex)).mul(EvaScale.RENDER_SCALE);
                var point=new net.minecraft.world.phys.Vec3(p.x,p.y,p.z);
                var q=new net.minecraft.world.phys.AABB(point,point);box=box==null?q:box.minmax(q);
            }
            if(box!=null)result.add(box.inflate(.08));
        }
        for(String side:List.of("l","r"))for(String[] chain:new String[][]{{"arm_","forearm_"},{"forearm_","wrist_"},{"wrist_","finger_middle_"}})
        {
            String a=chain[0]+side,b=chain[1]+side;if(!pose.rig.containsKey(a)||!pose.rig.containsKey(b))continue;
            var first=pose.matrix(a).transformPosition(new Vector3f(pose.rig.get(a).pivot())).mul(EvaScale.RENDER_SCALE);
            var last=pose.matrix(b).transformPosition(new Vector3f(pose.rig.get(b).pivot())).mul(EvaScale.RENDER_SCALE);
            result.add(new net.minecraft.world.phys.AABB(new net.minecraft.world.phys.Vec3(first),new net.minecraft.world.phys.Vec3(last)).inflate(3));
        }
        return result.isEmpty()?carrierHulls(eva):result;
    }
    private static Vector3f vector(JsonElement e){var a=e.getAsJsonArray();return new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat());}
    private static Vector3f first(JsonElement e)
    {
        if(e.isJsonObject())e=e.getAsJsonObject().entrySet().stream().min(Comparator.comparingDouble(p->Double.parseDouble(p.getKey()))).orElseThrow().getValue();
        return vector(e);
    }
    private static Sample clip(Data d,int variant,String name,float phase)
    {
        var c=d.combatClips().getOrDefault(variant,Map.of()).getOrDefault(name,d.clips().get(name));var result=new Sample(d.rigs().get(variant));float f=Mth.clamp(phase,0,1)*(c.rotations().length-1);int a=(int)f,b=Math.min(a+1,c.rotations().length-1);
        for(int i=0;i<c.names().length;i++)
        {
            String n=c.names()[i];if(!result.rig.containsKey(n))throw new IllegalArgumentException("Combat capture bone absent from rig: "+n);
            result.rotations.put(n,new Quaternionf(c.rotations()[a][i]).slerp(c.rotations()[b][i],f-a));result.positions.put(n,new Vector3f(c.positions()[a][i]).lerp(c.positions()[b][i],f-a));
        }
        for(var bone:result.rig.values())if(bone.name().contains("_axis_")&&!Arrays.asList(c.names()).contains(bone.name()))result.rotations.put(bone.name(),new Quaternionf(bone.bindRotation()));
        var all=d.locomotion();String key=Integer.toString(variant);
        if(all.has(key)&&all.getAsJsonObject(key).has(name))
        {
            var contract=all.getAsJsonObject(key).getAsJsonObject(name);
            if(contract.has("forefoot_curves_r44"))for(String side:List.of("l","r"))
            {
                var points=contract.getAsJsonObject("forefoot_curves_r44").getAsJsonArray(side);
                if(points.size()!=c.rotations().length)throw new IllegalStateException("Foot contact curve/frame mismatch: "+name);
                var goal=vector(points.get(a)).lerp(vector(points.get(b)),f-a);
                result.contactGoals.put("foot_"+side,goal);
                result.contactOffsets.put("foot_"+side,vector(contract.getAsJsonObject("forefoot_offsets_r44").get(side)));
            }
        }
        return result;
    }
    private static Sample mix(Sample a,Sample b,float amount)
    {
        Map<String,Vector3f> goals=new HashMap<>(),offsets=new HashMap<>();
        for(String name:List.of("foot_l","foot_r"))
        {
            var offset=a.contactOffsets.getOrDefault(name,b.contactOffsets.get(name));if(offset==null)continue;
            var first=a.contactGoals.get(name);if(first==null)first=a.matrix(name).transformPosition(new Vector3f(a.rig.get(name).pivot()).add(offset));
            var last=b.contactGoals.get(name);if(last==null)last=b.matrix(name).transformPosition(new Vector3f(b.rig.get(name).pivot()).add(offset));
            goals.put(name,new Vector3f(first).lerp(last,amount));offsets.put(name,new Vector3f(offset));
        }
        for(String n:a.rig.keySet()){a.rotations.get(n).slerp(b.rotations.get(n),amount);a.positions.get(n).lerp(b.positions.get(n),amount);}
        a.contactGoals.clear();a.contactGoals.putAll(goals);a.contactOffsets.clear();a.contactOffsets.putAll(offsets);a.dirty();return a;
    }
    public static Sample gameplayClip(EvaUnit01Entity e,String clip,float phase)
    {if(data==null)reload();return clip(data,rigKey(e),"r32_"+clip,phase);}
    public static Sample blend(Sample a,Sample b,float amount)
    {var result=mix(a,b,Mth.clamp(amount,0,1));preserveJointCentres(result);result.dirty();return result;}

    public static Sample copy(Sample source)
    {
        var result=new Sample(source.rig);
        source.rotations.forEach((name,q)->result.rotations.put(name,new Quaternionf(q)));
        source.positions.forEach((name,p)->result.positions.put(name,new Vector3f(p)));
        source.contactGoals.forEach((name,p)->result.contactGoals.put(name,new Vector3f(p)));
        source.contactOffsets.forEach((name,p)->result.contactOffsets.put(name,new Vector3f(p)));
        return result;
    }

    public static boolean locomotionBoneR51(String name)
    {
        return name.equals("root")||name.equals("torso_lower")||name.startsWith("leg_")
                ||name.startsWith("shin_")||name.startsWith("ankle_")||name.startsWith("foot_")||name.startsWith("toe_");
    }

    /** Keep the strike's chest orientation as seen in model space, over the current standing or walking legs. */
    static void strikeOverSupportR64(Sample strike,Sample support)
    {
        String chest="torso_upper",parent=strike.rig.get(chest).parent();
        var chestRotation=strike.matrix(chest).getUnnormalizedRotation(new Quaternionf()).normalize();
        for(String name:support.rig.keySet())if(locomotionBoneR51(name))
        {
            strike.rotations.get(name).set(support.rotations.get(name));
            strike.positions.get(name).set(support.positions.get(name));
        }
        strike.contactGoals.clear();strike.contactGoals.putAll(support.contactGoals);
        strike.contactOffsets.clear();strike.contactOffsets.putAll(support.contactOffsets);
        strike.dirty();
        var parentRotation=strike.matrix(parent).getUnnormalizedRotation(new Quaternionf()).normalize();
        strike.rotations.get(chest).set(parentRotation.invert().mul(chestRotation));
        strike.dirty();
    }

    public static Sample blendUpperKeepingLocomotionR51(Sample base,Sample upper,float amount)
    {
        Map<String,Quaternionf> rotations=new HashMap<>();Map<String,Vector3f> positions=new HashMap<>();
        for(String name:base.rig.keySet())if(locomotionBoneR51(name))
        {
            rotations.put(name,new Quaternionf(base.rotations.get(name)));
            positions.put(name,new Vector3f(base.positions.get(name)));
        }
        var goals=new HashMap<>(base.contactGoals);var offsets=new HashMap<>(base.contactOffsets);
        var result=blend(base,upper,amount);result.rotations.putAll(rotations);result.positions.putAll(positions);
        result.contactGoals.clear();result.contactGoals.putAll(goals);
        result.contactOffsets.clear();result.contactOffsets.putAll(offsets);
        result.dirty();return result;
    }
    private static Quaternionf mocap(Data d,String name,float phase)
    {
        if(!d.mocap().has("clips"))return new Quaternionf().rotationXYZ(-.20F,-.25F,0);
        var frames=d.mocap().getAsJsonObject("clips").getAsJsonObject(name).getAsJsonArray("frames");float at=phase*(frames.size()-1);int a=(int)at,b=Math.min(a+1,frames.size()-1);Quaternionf[] out=new Quaternionf[2];
        for(int j=0;j<2;j++)
        {
            var x=frames.get(a).getAsJsonArray().get(j).getAsJsonArray();var y=frames.get(b).getAsJsonArray().get(j).getAsJsonArray();out[j]=new Quaternionf(x.get(1).getAsFloat(),x.get(2).getAsFloat(),x.get(3).getAsFloat(),x.get(0).getAsFloat()).slerp(new Quaternionf(y.get(1).getAsFloat(),y.get(2).getAsFloat(),y.get(3).getAsFloat(),y.get(0).getAsFloat()),at-a);
        }
        return out[0].mul(out[1]);
    }
    public static boolean hasSupportedStances(){if(data==null)reload();return data.clips().containsKey("rifle_stance");}
    public static boolean hasTerrainStances(){if(data==null)reload();return data.clips().containsKey("unarmed_stance");}
    public static Vector3f eyePoint(int variant){if(data==null)reload();return new Vector3f(data.eyes().get(variant));}
    public static int rigKey(EvaUnit01Entity eva)
    {if(data==null)reload();int candidate=eva instanceof EvaPrototypeEntity un?3+un.getUNSerial():eva.getUnitVariant();return data.rigs().containsKey(candidate)?candidate:eva.getUnitVariant();}
    public static boolean hasOwnUnRig(EvaUnit01Entity eva){return eva.isExperimentalUnit()&&rigKey(eva)>=3;}
    public static boolean hasRigBoneR53(int key,String name)
    {if(data==null)reload();var rig=data.rigs().get(key);return rig!=null&&rig.containsKey(name);}
    public static boolean usesUnit01SkeletonR53(EvaUnit01Entity eva)
    {
        if (!(eva instanceof EvaPrototypeEntity un) || un.getUNSerial() != 1) return false;
        if (data == null) reload();
        var rig = data.rigs().get(4);
        return rig != null && rig.containsKey("unit03_shared_unit01_r53");
    }
    public static Vector3f eyePoint(EvaUnit01Entity eva){return eva instanceof EvaPrototypeEntity un?EvaUNOptics.lens(un):eyePoint(eva.getUnitVariant());}
    public static net.minecraft.world.phys.Vec3 opticalEye(EvaUnit01Entity eva,float partial)
    {
        var body=sample(eva,partial);
        if(!EvaAirTransportR31.active(eva)&&!EvaShutdownR30.displayed(eva)&&!eva.isBerserk()
                &&eva.getWeapon()!=EvaUnit01Entity.WEAPON_RIFLE
                &&!(eva instanceof EvaPrototypeEntity un&&un.isEyeLaserActive()))
            body.rotations.get("head").rotateY((float)Math.toRadians(-eva.pilotHeadYawForRender(partial))).rotateX((float)Math.toRadians(-eva.pilotHeadPitchForRender(partial)));
        body.dirty();
        var p=new Matrix4f(EvaRifleKinematics.world(eva,partial)).mul(body.matrix("head")).transformPosition(eyePoint(eva));return new net.minecraft.world.phys.Vec3(p.x,p.y,p.z);
    }
    private static Sample ordinaryClipBaseR52(Data d,int variant,float phase,float idlePhase,float move,float run,float crouch,float prone,float stance,float dash,boolean rifle,boolean rests)
    {return ordinaryClipBaseR52(d,variant,phase,idlePhase,move,run,crouch,prone,stance,dash,rifle,rests,false,0,0);}

    /**
     * {@code lance}: the Unit holds the Lance of Longinus by its own clips (EvaLanceHoldR66): it stands in the
     * lance's stance and walks and runs in the lance's gaits. {@code clock}: seconds, for that stance's own loop.
     * {@code back}: how far the travel is walked backward (0 to 1).
     */
    private static Sample ordinaryClipBaseR52(Data d,int variant,float phase,float idlePhase,float move,float run,float crouch,float prone,float stance,float dash,boolean rifle,boolean rests,boolean lance,double clock,float back)
    {
        var gait=lance?mix(clip(d,variant,EvaLanceHoldR66.WALK,phase),clip(d,variant,EvaLanceHoldR66.RUN,phase),run)
                :mix(clip(d,variant,"walk",phase),clip(d,variant,"run",phase),run);
        // Backward the gait's phase runs down (EvaUnit01Entity). The lance has a walk backward of its own, laid in
        // the file so that read the other way round its feet are down when the forward walk's are.
        if(lance&&back>.001F)gait=mix(gait,clip(d,variant,EvaLanceHoldR66.BACK,1-phase),EvaPoseBlendR51.smooth(back)*(1-run));

        if(dash>0&&d.combatClips().getOrDefault(variant,Map.of()).containsKey("dash_run"))
            gait=mix(gait,clip(d,variant,"dash_run",phase),dash);
        boolean supported=d.clips().containsKey("rifle_stance");
        Sample body;
        if(supported)
        {
            boolean armed=rifle;
            String stanceClip=!armed&&d.clips().containsKey("unarmed_stance")?"unarmed_stance":"rifle_stance";
            body=clip(d,variant,stanceClip,stance/3);
            // The old zero-stance branch switched to an unrelated idle pose in
            // one tick (95 degrees at a wrist). Apply the standing-reference
            // difference continuously and remove it by the crouched endpoint.
            float standing=1-Mth.clamp(stance,0,1);standing=standing*standing*(3-2*standing)*(1-move);
            if(standing>0)
            {
                var idle=lance?clip(d,variant,EvaLanceHoldR66.STANCE,(float)((clock/d.combatClips().get(variant).get(EvaLanceHoldR66.STANCE).duration())%1.0))
                        :clip(d,variant,"idle",idlePhase);
                var reference=clip(d,variant,stanceClip,0);
                for(String name:body.rig.keySet())
                {
                    var delta=new Quaternionf(idle.rotations.get(name)).mul(new Quaternionf(reference.rotations.get(name)).invert());
                    var correction=new Quaternionf().slerp(delta,standing);
                    body.rotations.put(name,correction.mul(body.rotations.get(name)));
                    body.positions.get(name).add(new Vector3f(idle.positions.get(name)).sub(reference.positions.get(name)).mul(standing));
                }
                body.dirty();
            }
            float supportWeight=Mth.clamp((stance-1)/.5F,0,1);
            supportWeight=supportWeight*supportWeight*(3-2*supportWeight);
            float mobility=move*(1-supportWeight);
            if(mobility>0)body=mix(body,mix(gait,clip(d,variant,"crouch_walk",phase),Math.min(1,stance)),mobility);
            if(stance>2.5F&&(move>0||rests&&!armed)&&d.clips().containsKey("prone_crawl"))
            {
                float t=Mth.clamp((stance-2.5F)*2,0,1);t=t*t*(3-2*t);
                // On the gun the arms cannot prop the chest up: the body stays down on its belly.
                boolean belly=armed&&d.combatClips().getOrDefault(variant,Map.of()).containsKey("prone_crawl_armed_r59");
                // R64: a Unit of the planted model lies still as it crawls, on its forearms with its legs trailing in
                // line: the crawl stopped where both hands are on the ground. (The capture's lying body has its legs
                // rolled out and its soles turned out in a V; a body that crawled with its feet in line and lay with
                // them turned out changed them every time it stopped. The crawl's two halves met in the middle were
                // tried for a body that lies evenly: the elbows of that stood 5 blocks in the air.)
                if(rests&&!armed)body=mix(body,clip(d,variant,"prone_crawl",0),t);
                body=mix(body,clip(d,variant,belly?"prone_crawl_armed_r59":"prone_crawl",phase),move*t);
            }
        }
        else
        {
            var standing=mix(clip(d,variant,"idle",idlePhase),gait,move);
            var low=mix(clip(d,variant,"crouch_idle",idlePhase),clip(d,variant,"crouch_walk",phase),move);
            body=mix(standing,low,crouch);
            if(move<.05F&&crouch>.001F&&crouch<.999F)body=clip(d,variant,"stand_to_crouch",crouch);
        }
        return body;
    }

    public static final class OrdinaryReleaseInputsR52
    {
        private final UUID original;private final int variant;private final long epoch;private final float phase,crouch,prone,stance,ready;private final Vector3f terrain;private final EvaGameplayMotionR32.OrdinaryIdleInputsR52 idle;
        private OrdinaryReleaseInputsR52(EvaUnit01Entity e,float partial)
        {
            if(data==null)reload();if(e.isExperimentalUnit()||e.getWeapon()!=EvaUnit01Entity.WEAPON_FISTS||!e.isPoweredOn()||e.isBerserk()||e.isFirstBattleActive()||e.isCrucified()||e.hasLiveActionForRender(partial)||com.projectseele.physics.CombatBodyDynamics.active(e)||e.rifleMoveBlend(partial)>.01F||e.rifleRunBlend(partial)>.01F)throw new IllegalStateException("Actual stationary powered original FISTS ordinary target required");
            original=e.getUUID();variant=e.getUnitVariant();epoch=EvaMechanicalFrameR52.epoch(e);var source=EvaMechanicalFrameR52.originalStanceR52(e);if(source.isEmpty())throw new IllegalStateException("Actual captured stance provenance is absent");
            phase=e.rifleGaitPhase(partial);crouch=source.getFloat("CrouchBlend");prone=source.getFloat("ProneBlend");stance=source.getFloat("StanceLevel");ready=e.rifleReadyBlend(partial);terrain=EvaTerrainSupport.sample(e);idle=EvaGameplayMotionR32.ordinaryIdleInputsR52(e,partial,stance);
            if(!Float.isFinite(phase+crouch+prone+stance+ready)||crouch<0||crouch>1||prone<0||prone>1||stance<0||stance>3)throw new IllegalStateException("Actual original stance channels invalid");
        }
        public UUID original(){return original;}public long epoch(){return epoch;}public int variant(){return variant;}public float stance(){return stance;}public boolean prone(){return prone>.5F;}public float guard(){return idle.guard();}
        public boolean current(EvaUnit01Entity e){return original.equals(e.getUUID())&&variant==e.getUnitVariant()&&epoch==EvaMechanicalFrameR52.epoch(e)&&e.getWeapon()==EvaUnit01Entity.WEAPON_FISTS&&e.isPoweredOn()&&!e.hasLiveActionForRender(1)&&!e.isBerserk()&&!e.isFirstBattleActive()&&!com.projectseele.physics.CombatBodyDynamics.active(e);}
    }
    public static OrdinaryReleaseInputsR52 ordinaryReleaseInputsR52(EvaUnit01Entity e,float partial){return new OrdinaryReleaseInputsR52(e,partial);}
    /** Explicit clock and frozen normal inputs; no call to the captured,
     * contact, gameplay-state or final-feet cache writers is made here. */
    public static Sample ordinaryReleaseTargetR52(EvaUnit01Entity e,OrdinaryReleaseInputsR52 input,double clock)
    {
        if(!input.current(e)||!Double.isFinite(clock))throw new IllegalStateException("Original ordinary target identity changed");Data d=data;int variant=input.variant;float phase=input.phase-Mth.floor(input.phase),time=(float)((clock%24000)/20);
        var idleClip=d.combatClips().getOrDefault(variant,Map.of()).getOrDefault("idle",d.clips().get("idle"));float idlePhase=(float)((clock/20/idleClip.duration())%1);boolean supported=d.clips().containsKey("rifle_stance");float prone=input.prone;prone=prone*prone*prone*(10+prone*(-15+6*prone));
        var body=ordinaryClipBaseR52(d,variant,phase,idlePhase,0,0,input.crouch,prone,input.stance,0,false,EvaMotionModelR64.ground(e));
        var bareChest=new Quaternionf(body.rotations.get("torso_lower")).mul(body.rotations.get("torso_upper"));var chest=new Quaternionf(bareChest);if(!supported)chest.rotateY(-.22F);
        var captured=mocap(d,"idle",(time/4)%1);captured.slerp(chest,supported?Math.min(1,input.stance):input.crouch);float ready=input.ready*input.ready*(3-2*input.ready);captured=bareChest.slerp(captured,ready);body.rotations.put("torso_upper",new Quaternionf(body.rotations.get("torso_lower")).invert().mul(captured));body.dirty();
        if(!supported&&prone>0&&!d.prone().entrySet().isEmpty())
        {var lying=new Sample(body.rig);for(var entry:d.prone().entrySet()){if(!lying.rig.containsKey(entry.getKey()))continue;var channels=entry.getValue().getAsJsonObject();if(channels.has("rotation")){var v=first(channels.get("rotation")).mul(Mth.DEG_TO_RAD);lying.rotations.put(entry.getKey(),new Quaternionf().rotationZYX(v.z,-v.y,-v.x));}if(channels.has("position"))lying.positions.put(entry.getKey(),first(channels.get("position")).mul(-1,1,1).div(16));}body=mix(body,lying,prone);}
        float floor=Float.POSITIVE_INFINITY;for(var entry:d.rigSupport().getOrDefault(variant,d.support()).entrySet()){if(!body.rig.containsKey(entry.getKey()))continue;var matrix=body.matrix(entry.getKey());for(var v:entry.getValue())floor=Math.min(floor,matrix.m01()*v.x+matrix.m11()*v.y+matrix.m21()*v.z+matrix.m31());}if(Float.isFinite(floor)&&!supported){body.positions.get("root").y-=floor;body.dirty();}
        for(var bone:body.rig.values())if(bone.name().contains("_axis_"))body.rotations.put(bone.name(),new Quaternionf(bone.bindRotation()));
        EvaAnatomicalHandsR45.naturalCarryTargetR52(variant,body,input.stance);body=EvaGameplayMotionR32.ordinaryIdleTargetR52(e,body,input.idle);preserveJointCentres(body);body.rotations.get("root").rotateX(input.terrain.x).rotateZ(input.terrain.y);body.positions.get("root").y+=input.terrain.z/5;body.dirty();
        EvaProneLegSupportR52.apply(variant,body,input.stance,input.terrain);
        EvaProneArmSupportR53.apply(variant,body,input.stance,input.terrain);return body;
    }
    public static Sample ordinaryReleaseTargetR52(EvaUnit01Entity e,float partial){return ordinaryReleaseTargetR52(e,ordinaryReleaseInputsR52(e,partial),e.level().getGameTime()+partial);}
    /**
     * R66: how far the launch rack's hard stop at a street exit sinks this Unit just now, as a share of its
     * height (0 nearly always). The client's staging of the surfacing answers (LaunchSurfacingClientR66); on a
     * server nothing does.
     */
    public static java.util.function.ToDoubleBiFunction<EvaUnit01Entity,Float> rackSettleR66=(unit,partial)->0;

    public static Sample sample(EvaUnit01Entity entity,float partial)
    {
        var pose=sampleStandingR66(entity,partial);
        double sink=rackSettleR66.applyAsDouble(entity,partial);
        return sink==0?pose:sunkR66(entity,pose,(float)sink);
    }

    /**
     * The rack has stopped dead and the body has not: it sinks into its knees, comes back a little past where it
     * stood and rests (LaunchSurfacingTimelineR66.settle). The pelvis goes down by that much, the feet stay on
     * the rack's deck where they were and each leg is solved to them again, so the knees take it. (The stand-in
     * for this squashed the whole drawn body by the same share.)
     */
    private static Sample sunkR66(EvaUnit01Entity entity,Sample stood,float sink)
    {
        var pose=copy(stood);
        if(!pose.positions.containsKey("root")||!pose.rig.containsKey("foot_l")||!pose.rig.containsKey("foot_r"))return stood;
        var profile=com.projectseele.physics.CombatBodyProfiles.get(entity);
        String[] sides={"l","r"};
        Vector3f[] ankles=new Vector3f[2];Quaternionf[] soles=new Quaternionf[2];
        for(int i=0;i<2;i++)
        {
            var foot=pose.matrix("foot_"+sides[i]);
            ankles[i]=foot.transformPosition(new Vector3f(pose.rig.get("foot_"+sides[i]).pivot()));
            soles[i]=foot.getNormalizedRotation(new Quaternionf());
        }
        // The Unit stands twelve of the pose's units (five blocks each) tall.
        pose.positions.get("root").y-=sink*12F;
        pose.dirty();
        for(int i=0;i<2;i++)com.projectseele.physics.AnatomicalLimbConstraints.reachFoot(pose,profile,sides[i],ankles[i],soles[i]);
        preserveJointCentres(pose);
        return pose;
    }

    private static Sample sampleStandingR66(EvaUnit01Entity entity,float partial)
    {
        if (EvaDogmaClimbR66.active(entity))
            return EvaDogmaClimbR66.pose(entity,neutralForTransportR32(entity),partial);
        if (EvaLanceDrawR66.active(entity))
        {
            var drawn=EvaLanceDrawR66.pose(entity,neutralForTransportR32(entity),partial);
            // Over its last ticks the draw gives way to the stance the lance is held in afterwards
            // (EvaLanceRigR66.draw lays the hands and the lance on it). The body does so here too: what follows
            // the pose from frame to frame (the joints' lag, the settle between owners) then has the stance by
            // the time the draw ends. With the draw's own last pose it went on from that, and for a frame or two
            // after the draw the body stood in it, the lance swung fifty degrees aside with the chest.
            float handed=EvaLanceHoldR66.stance()==null?0:EvaLanceDrawR66.handover(entity,partial);
            var stood=handed>0?lanceStanceR66(entity,partial):null;
            return stood==null?drawn:mix(drawn,stood,handed);
        }
        if(com.projectseele.physics.CombatBodyDynamics.active(entity))
        {
            var physical=com.projectseele.physics.CombatBodyDynamics.sample(entity,partial);
            EvaAnatomicalHandsR45.attachSwordR45(entity,physical);EvaShieldRigR47.attach(entity,physical);return physical;
        }
        if(data==null)reload();Data d=data;int variant=rigKey(entity);float phase=entity.rifleGaitPhase(partial);phase-=Mth.floor(phase);
        if(EvaMechanicalFrameR52.serviceSourceHeldR52(entity))return EvaMechanicalFrameR52.serviceBodyR52(entity);
        if(EvaAirTransportR31.active(entity))return EvaAirTransportR31.sample(entity,new Sample(d.rigs().get(variant)),partial);
        if(EvaShutdownR30.displayed(entity)&&!EvaShutdownR30.pose(entity).isEmpty())
        {
            var frozen=new Sample(d.rigs().get(variant));EvaShutdownR30.decode(EvaShutdownR30.pose(entity),frozen);
            if(!EvaShutdownR30.retainsPoseR45(entity))com.projectseele.physics.CombatBodyDynamics.alignJoints(entity,frozen);
            float blend=EvaShutdownR30.collapse(entity,partial);
            if(blend<1&&!EvaShutdownR30.origin(entity).isEmpty())
            {
                var old=new Sample(d.rigs().get(variant));EvaShutdownR30.decode(EvaShutdownR30.origin(entity),old);var mixed=mix(old,frozen,blend);
                if(!EvaShutdownR30.retainsPoseR45(entity))com.projectseele.physics.CombatBodyDynamics.alignJoints(entity,mixed);
                return mixed;
            }
            return frozen;
        }
        if(!entity.isExperimentalUnit()&&entity.isNervLogisticsLocked()
                &&!entity.isFirstBattleActive()&&!entity.isCrucified())
        {
            // Match EvaLockedCagePoseR44: a bolted airframe does not sample an
            // idle/carry clip underneath its capsule and external-power ports.
            var locked=new Sample(d.rigs().get(variant));
            for(var bone:locked.rig.values())locked.rotations.put(bone.name(),new Quaternionf(bone.bindRotation()));
            var head=locked.rotations.get("head");
            if(head!=null)head.rotationX(-.72F*EvaDorsalMechanism.bow(entity));
            locked.dirty();return locked;
        }
        if(com.projectseele.anim.EvaAnimator.owns(entity,partial))
        {
            var animated=com.projectseele.anim.EvaAnimator.sample(entity,partial);
            EvaCombatSupportR33.rememberFinalFeetR44(entity,animated,partial);
            return animated;
        }
        float time=((entity.level().getGameTime()%24000)+partial)/20;
        var idleClip=d.combatClips().getOrDefault(variant,Map.of()).getOrDefault("idle",d.clips().get("idle"));
        float idlePhase=(float)((((double)entity.level().getGameTime()+partial)/20.0/idleClip.duration())%1.0);
        float move=entity.rifleMoveBlend(partial),run=entity.rifleRunBlend(partial),crouch=entity.rifleCrouchBlend(partial),prone=entity.rifleProneBlend(partial);prone=prone*prone*prone*(10+prone*(-15+6*prone));
        float dash=EvaSprintR50.blend(entity,partial);boolean supported=d.clips().containsKey("rifle_stance");float stance=entity.rifleStanceLevel(partial);
        boolean lanceHold=EvaLanceHoldR66.holds(entity);
        Sample body=ordinaryClipBaseR52(d,variant,phase,idlePhase,move,run,crouch,prone,stance,dash,entity.getWeapon()==EvaUnit01Entity.WEAPON_RIFLE||entity.fixedCannonOperatingR52(),EvaMotionModelR64.ground(entity),
                lanceHold,((double)entity.level().getGameTime()+partial)/20.0,lanceHold?EvaStrideHeadingR59.backward(entity,partial):0);
        // A strike with the lance: the thrust or the sweep over the stance or the gait. Walking, the legs stay with
        // the gait and the strike has the trunk and the arms.
        var lanceStrike=lanceHold?EvaLanceHoldR66.strike(entity,partial):null;
        if(lanceStrike!=null)
        {
            // (under it, a strike it cut short, for the few ticks that takes to give way)
            var cut=EvaLanceHoldR66.giving(entity,partial);
            var struck=mix(cut==null?body:mix(body,clip(d,variant,cut.clip(),cut.phase()),cut.weight()),clip(d,variant,lanceStrike.clip(),lanceStrike.phase()),lanceStrike.weight());
            float legs=EvaPoseBlendR51.smooth(Mth.clamp(move,0,1));
            if(legs>0)for(String name:struck.rig.keySet())
            {
                if(!(name.equals("root")||name.equals("torso_lower")||name.startsWith("leg_")||name.startsWith("shin_")||name.startsWith("ankle_")||name.startsWith("foot_")))continue;
                struck.rotations.put(name,new Quaternionf(struck.rotations.get(name)).slerp(body.rotations.get(name),legs));
                struck.positions.put(name,new Vector3f(struck.positions.get(name)).lerp(body.positions.get(name),legs));
            }
            struck.dirty();
            body=struck;
        }
        var capturedLocomotion=EvaCapturedLocomotionR44.sample(entity,variant,d.rigs().get(variant),partial);
        boolean capturedLocomotionOwns=capturedLocomotion!=null;
        if(capturedLocomotionOwns)body=capturedLocomotion;
        if(!capturedLocomotionOwns)
        {
        var bareChest=new Quaternionf(body.rotations.get("torso_lower")).mul(body.rotations.get("torso_upper"));
        var chest=new Quaternionf(bareChest);if(!supported)chest.rotateY(-.22F);
        var captured=mocap(d,"idle",(time/4)%1).slerp(mocap(d,"walk",phase).slerp(mocap(d,"run",phase),run),move);
        captured.slerp(chest,supported?Math.min(1,stance):crouch);
        float ready=entity.rifleReadyBlend(partial);ready=ready*ready*(3-2*ready);
        captured=bareChest.slerp(captured,ready);
        body.rotations.put("torso_upper",new Quaternionf(body.rotations.get("torso_lower")).invert().mul(captured));body.dirty();
        if(!supported&&prone>0&&!d.prone().entrySet().isEmpty())
        {
            var lying=new Sample(body.rig);
            for(var e:d.prone().entrySet())
            {
                if(!lying.rig.containsKey(e.getKey()))continue;var channels=e.getValue().getAsJsonObject();
                if(channels.has("rotation")){var v=first(channels.get("rotation")).mul(Mth.DEG_TO_RAD);lying.rotations.put(e.getKey(),new Quaternionf().rotationZYX(v.z,-v.y,-v.x));}
                if(channels.has("position"))lying.positions.put(e.getKey(),first(channels.get("position")).mul(-1,1,1).div(16));
            }
            body=mix(body,lying,prone);
        }
        EvaHandsR41.apply(entity,body,partial);
        // Ground the actual body hull during stance blending, including chest support in prone.
        float floor=Float.POSITIVE_INFINITY;
        for(var e:d.rigSupport().getOrDefault(variant,d.support()).entrySet())
        {
            if(!body.rig.containsKey(e.getKey()))continue;var matrix=body.matrix(e.getKey());
            for(var v:e.getValue())floor=Math.min(floor,matrix.m01()*v.x+matrix.m11()*v.y+matrix.m21()*v.z+matrix.m31());
        }
        // Authored support clips already include the deformed ankle surfaces.
        // Applying the rigid-foot correction again would lift the prone belly.
        if(Float.isFinite(floor))
        {
            float groundWeight=variant>=3||!supported?1
                    :EvaPoseBlendR51.smooth(move/.12F)*(1-EvaPoseBlendR51.smooth((stance-1)/.5F));
            // A run keeps its own rise and fall: set on its lowest sole every frame, the body stayed down
            // through the flight of the stride and came up at each footfall, the wrong way round.
            float flight=gaitFlight(entity,partial);
            body.positions.get("root").y-=Mth.lerp(flight,floor,-RUN_CLEARANCE*(1-dash))*groundWeight;body.dirty();
        }
        }
        if(!capturedLocomotionOwns)for(var b:body.rig.values())if(b.name().contains("_axis_"))body.rotations.put(b.name(),new Quaternionf(b.bindRotation()));
        for(var e:d.grip().entrySet())if(entity.getWeapon()==EvaUnit01Entity.WEAPON_RIFLE&&e.getKey().startsWith("finger_")&&body.rig.containsKey(e.getKey()))
        {
            var c=e.getValue().getAsJsonObject();if(c.has("rotation")){var v=first(c.get("rotation")).mul(Mth.DEG_TO_RAD);body.rotations.put(e.getKey(),new Quaternionf().rotationZYX(v.z,-v.y,-v.x));}
        }
        float cervicalOffset=EvaCervicalKinematicsR25.modelOffset(entity,partial)/16F;
        if(cervicalOffset>0 && body.rig.containsKey("head"))
        {
            var bones=new HashMap<>(body.rig);var head=bones.get("head");
            bones.put("head",new Bone(head.name(),head.parent(),new Vector3f(head.pivot()).add(0,cervicalOffset,cervicalOffset),head.bindRotation()));
            var corrected=new Sample(Map.copyOf(bones));corrected.rotations.putAll(body.rotations);corrected.positions.putAll(body.positions);
            corrected.contactGoals.putAll(body.contactGoals);corrected.contactOffsets.putAll(body.contactOffsets);body=corrected;
        }
        int combat=EvaCombatR31.action(entity);float combatAge=EvaCombatR31.age(entity,partial);
        String capture=switch(combat){case EvaCombatR31.AIR_STRIKE,EvaCombatR31.AIR_SLAM,EvaCombatR31.LAND->"r31_air_downstrike";default->"";};
        if(!capture.isEmpty()&&combatCaptureReadyR31(entity,capture)&&!(EvaGameplayMotionR32.ready(entity)&&(combat==EvaCombatR31.AIR_STRIKE||combat==EvaCombatR31.AIR_SLAM||combat==EvaCombatR31.LAND)))
        {
            float capturePhase=switch(combat){case EvaCombatR31.LAND->.7F+combatAge/40;default->combatAge/28;};
            float w=(float)CombatMotionR29.ease(combatAge/5);
            body=mix(body,clip(d,variant,capture,capturePhase),w);
            preserveJointCentres(body);
        }
        if(!capturedLocomotionOwns)EvaHandsR41.apply(entity,body,partial);
        EvaAnatomicalHandsR45.naturalCarryR45(entity,body,partial);
        // The fitted ready arm is the action/release target. Applying it after
        // release blending replaced the recovering knife arm in one frame.
        if(EvaWeaponHandlingR45.holding(entity,partial))body=EvaWeaponHandlingR45.apply(entity,body,partial);
        var gameplayApplied=EvaGameplayMotionR32.applyWithCapturedBaseR44(entity,body,partial,capturedLocomotionOwns);
        body=gameplayApplied.pose();
        boolean capturedSupport=capturedLocomotionOwns&&!entity.hasLiveActionForRender(partial)&&!entity.isVisuallyAirborneForRender()
                &&EvaCombatR31.action(entity)==EvaCombatR31.NONE&&!CombatReactionsR36.active(entity);
        if(EvaCapturedLocomotionR44.SUPPORT_OWNERSHIP_CANDIDATE)capturedSupport&=gameplayApplied.capturedMovementSupport();
        if(!capturedSupport)EvaCapturedLocomotionR44.invalidateSupportOwnerR44(entity);
        if(!capturedSupport)preserveJointCentres(body);
        EvaTerrainSupport.apply(entity,body);body.dirty();
        if(capturedSupport)EvaCapturedLocomotionR44.adapt(entity,body,partial);
        var beat=CombatFeelR31.beat(entity);
        if(beat!=null&&beat.kind()==CombatFeelR31.STAGGER&&!CombatReactionsR36.enabled(entity)&&!entity.isPilotProne()&&!entity.isPilotCrouching()&&entity.onGround())
        {
            float age=CombatFeelR31.age(entity,partial);
            float weight=(float)(CombatMotionR29.ease(age/2)*(1-CombatMotionR29.ease((age-7)/9)));
            if(EvaCombatSupportR33.ready(entity)&&entity.getWeapon()==EvaUnit01Entity.WEAPON_FISTS)
                body=mix(body,EvaCombatSupportR33.reactionStep(entity,beat,partial),weight);
            else
            {
            double forward=beat.direction().dot(entity.getForward());
            float stride=(float)(.85*beat.strength()*6*(1-Math.exp(-Math.max(0,age-beat.stopTicks())/6))/25.8334);
            var stepping=clip(d,variant,"walk",forward<0?1-stride:stride);
            for(String side:List.of("l","r"))for(String prefix:List.of("leg_","shin_","ankle_","foot_"))
            {
                String name=prefix+side;if(!body.rig.containsKey(name))continue;
                body.rotations.get(name).slerp(stepping.rotations.get(name),weight);
            }
            }
            preserveJointCentres(body);body.dirty();
        }
        if(!CombatReactionsR36.active(entity))EvaImpactResponse.applyBody(body,entity,partial);body=CombatReactionsR36.apply(entity,body,partial);body.dirty();
        if(beat!=null&&(beat.kind()==CombatFeelR31.DOWN||beat.kind()==CombatFeelR31.THROWN))
        {
            float age=CombatFeelR31.age(entity,partial);
            if(EvaRecoveryPoseR31.ready(entity))body=EvaRecoveryPoseR31.apply(entity,body,inactivePoseR30(entity,true),age,beat.duration(),beat.kind()==CombatFeelR31.THROWN&&!entity.onGround());
            else
            {
                float w=(float)CombatMotionR29.ease(age/12)*(1-(float)CombatMotionR29.ease((age-beat.duration()+18)/18));
                body=mix(body,inactivePoseR30(entity,true),w);
            }
        }
        if(!capturedSupport)groundGameplay(entity,body,partial);
        boolean capturedRootAction=EvaFieldActionsR45.active(entity)||EvaSwordActionsR45.active(entity);
        if(!capturedSupport&&!capturedRootAction)EvaCombatSupportR33.apply(entity,body,partial);
        if(!capturedSupport&&!entity.isNervLogisticsLocked()&&!entity.isFirstBattleActive()&&!EvaAirTransportR31.active(entity))
        {EvaAerialContactR35.apply(entity,body,partial);com.projectseele.physics.CombatBodyDynamics.normalize(entity,body);}
        if(!capturedSupport&&!capturedRootAction)
        {
            applyLocomotionContactGoalsR44(entity,body,partial);
            EvaCombatSupportR33.preventFreeFootPenetrationR44(entity,body,partial);
        }
        // R64 (M1): the planted model steps the way the body goes with the hips square; nothing to turn.
        if(!EvaMotionModelR64.walks(entity))EvaStrideHeadingR59.apply(entity,body,partial);
        EvaPunchAimR59.apply(entity,body,partial);
        supportProneFirearmChestR45(entity,body,partial);
        EvaCervicalKinematicsR25.apply(entity,body,partial);
        EvaOriginalHandsR45.apply(entity,body);
        if(EvaWeaponHandlingR45.active(entity))body=EvaWeaponHandlingR45.apply(entity,body,partial);
        EvaMarineBraceR50.apply(entity,body,partial);
        if(!EvaWeaponHandlingR45.active(entity))EvaAnatomicalHandsR45.attachKnife(entity,body);
        EvaAnatomicalHandsR45.liftBladeR63(entity,body);
        EvaAnatomicalHandsR45.attachSwordR45(entity,body);
        EvaShieldRigR47.applyCarryR48(entity,body);
        EvaShieldRigR47.attach(entity,body);
        EvaTripoHandsR48.apply(entity,body,partial);
        EvaAnatomicalHandsR45.alignPunchWristR53(entity,body,partial);
        EvaOrdinaryStandingSupportR52.apply(entity,body,partial);
        EvaProneLegSupportR52.apply(entity,body,partial);
        EvaProneArmSupportR53.apply(entity,body,partial);
        EvaAnatomicalHandsR45.alignCrawlWrists(entity,body,partial);
        FixedCannonPoseR52.apply(entity,body,partial);
        EvaCombatSupportR33.rememberFinalFeetR44(entity,body,partial);
        return body;
    }
    private static final float PRONE_FIREARM_CHEST=Float.parseFloat(System.getProperty("projectseele.proneFirearmChestR56","25"));
    private static void supportProneFirearmChestR45(EvaUnit01Entity entity,Sample body,float partial)
    {
        if(entity.getWeapon()!=EvaUnit01Entity.WEAPON_RIFLE&&entity.getWeapon()!=EvaUnit01Entity.WEAPON_CANNON)return;
        if(entity.isExperimentalUnit()||entity.isNervLogisticsLocked()||entity.isFirstBattleActive()
                ||EvaShutdownR30.disabled(entity)||entity.isVisuallyAirborneForRender())return;
        float support=Mth.clamp((entity.rifleStanceLevel(partial)-2.4F)/.6F,0,1);
        support=support*support*(3-2*support);if(support<=0)return;
        var matrix=body.matrix("torso_upper");var up=matrix.transformDirection(new Vector3f(0,1,0)).normalize();
        float elevation=(float)Math.asin(Mth.clamp(up.y,-1,1));
        // A twelve-degree chest left almost the entire prone look-up angle to
        // the neck, swinging the helmet through its dorsal collar. Support the
        // upper trunk first; the same chest drives both arm IK and gun optics.
        // More lifts the shoulders so high the elbows cannot reach the ground
        // and the arms and gun hang in the air; with the pylons and dorsal
        // cover folded back a lower chest keeps the helmet clear.
        float minimum=PRONE_FIREARM_CHEST*Mth.DEG_TO_RAD;if(elevation>=minimum)return;
        var headWorld=body.matrix("head").getUnnormalizedRotation(new Quaternionf()).normalize();
        float horizontal=(float)Math.hypot(up.x,up.z);if(horizontal<1e-6F)return;
        float target=Mth.lerp(support,elevation,minimum),radius=(float)Math.cos(target);
        var raised=new Vector3f(up.x*radius/horizontal,(float)Math.sin(target),up.z*radius/horizontal);
        var rotation=new Quaternionf().rotationTo(up,raised).mul(matrix.getUnnormalizedRotation(new Quaternionf()).normalize());
        String parent=body.rig.get("torso_upper").parent();
        if(parent!=null)rotation=body.matrix(parent).getUnnormalizedRotation(new Quaternionf()).normalize().invert().mul(rotation);
        // Support the upper chest for prone fire instead of moving the head
        // socket off its neck. The held gun/arms are solved from this same
        // shared chest on both sides, with the original limb lengths intact.
        body.rotations.put("torso_upper",rotation);body.dirty();
        // Raising the chest must not add that same rotation to an already
        // horizon-aligned head; doing so pushes the helmet back into the collar.
        String headParent=body.rig.get("head").parent();
        if(headParent!=null)
        {
            var parentWorld=body.matrix(headParent).getUnnormalizedRotation(new Quaternionf()).normalize();
            body.rotations.put("head",parentWorld.invert().mul(headWorld));body.dirty();
        }
    }
    private static void applyLocomotionContactGoalsR44(EvaUnit01Entity e,Sample pose,float partial)
    {
        if(pose.contactGoals.isEmpty()||!EvaGameplayMotionR32.sharedWeapon(e)||e.hasLiveActionForRender(partial)
                ||e.isVisuallyAirborneForRender()||e.rifleStanceLevel(partial)>=1F||e.rifleMoveBlend(partial)<=0
                ||e.isNervLogisticsLocked()||e.isFirstBattleActive()||EvaShutdownR30.disabled(e)
                ||EvaCombatR31.action(e)!=EvaCombatR31.NONE||CombatReactionsR36.active(e))return;
        var profile=com.projectseele.physics.CombatBodyProfiles.get(e);
        for(String side:List.of("l","r"))
        {
            String name="foot_"+side;var goal=pose.contactGoals.get(name);var offset=pose.contactOffsets.get(name);
            if(goal==null||offset==null||EvaCombatSupportR33.anchor(e,side,partial)!=null)continue;
            var matrix=pose.matrix(name);var orientation=matrix.getUnnormalizedRotation(new Quaternionf()).normalize();
            var actual=matrix.transformPosition(new Vector3f(pose.rig.get(name).pivot()).add(offset));
            // Keep the final terrain height and captured heel roll. Correct the
            // end effector after quaternion blending, not its individual bones.
            var target=new Vector3f(actual).lerp(new Vector3f(goal.x,actual.y,goal.z),
                    EvaPoseBlendR51.smooth(e.rifleMoveBlend(partial)/.16F)
                            *(1-EvaPoseBlendR51.smooth(e.rifleStanceLevel(partial)))*(1-EvaSprintR50.blend(e,partial)))
                    .sub(orientation.transform(new Vector3f(offset)));
            com.projectseele.physics.AnatomicalLimbConstraints.reachFoot(pose,profile,side,target,orientation);
        }
        preserveJointCentres(pose);
    }

    public static Sample inactivePoseR30(EvaUnit01Entity entity,boolean prone)
    {
        if(data==null)reload();var d=data;String clip=d.clips.containsKey("unarmed_stance")?"unarmed_stance":"rifle_stance";
        var result=clip(d,rigKey(entity),prone?"idle":clip,prone?0:1F/3F);
        if(prone)
        {
            // A disabled humanoid relaxes onto its back. Reusing a live rifle
            // prone pose left the arms aiming and compressed the new UN knees.
            result.rotations.get("root").rotationXYZ((float)Math.PI/2,0,.10F);
            result.rotations.get("torso_lower").rotationXYZ(-.10F,0,0);
            result.rotations.get("torso_upper").rotationXYZ(.10F,-.12F,0);
            result.rotations.get("head").rotationXYZ(.08F,.30F,-.10F);
            for(String side:List.of("l","r"))
            {
                boolean left=side.equals("l");result.rotations.get("leg_"+side).rotationXYZ(left?.24F:.12F,0,left?-.12F:.12F);
                result.rotations.get("shin_"+side).rotationXYZ(left?-.60F:-.32F,0,0);
                result.rotations.get("arm_"+side).rotationXYZ(.18F,0,left?-.32F:.27F);
                result.rotations.get("forearm_"+side).rotationXYZ(left?.48F:.68F,0,0);
            }
        }
        else result.rotations.get("head").rotateX(.25F);
        preserveJointCentres(result);
        result.dirty();
        if(prone||hasOwnUnRig(entity))
        {
            float floor=Float.POSITIVE_INFINITY;for(var entry:d.rigSupport().getOrDefault(rigKey(entity),d.support()).entrySet())
            {if(!result.rig.containsKey(entry.getKey()))continue;var matrix=result.matrix(entry.getKey());for(var v:entry.getValue())floor=Math.min(floor,matrix.m01()*v.x+matrix.m11()*v.y+matrix.m21()*v.z+matrix.m31());}
            if(Float.isFinite(floor))result.positions.get("root").y-=floor;
        }
        result.dirty();return result;
    }

    /** Recompute the offset from the composed rotation, never blend the two independently. */
    public static void preserveJointCentres(Sample pose)
    {
        for(String side:List.of("l","r"))for(String family:List.of("shin_","forearm_"))
        {
            String name=family+side;if(!pose.rig.containsKey(name))continue;
            String marker=(family.equals("shin_")?"r30_knee_socket_":"r30_elbow_socket_")+side;
            Vector3f centre=pose.rig.containsKey(marker)?new Vector3f(pose.rig.get(marker).pivot())
                    :family.equals("shin_")?new Vector3f(pose.rig.get(name).pivot()).add(0,11.4F/16,0)
                    :new Vector3f(side.equals("l")?-23.489652F:23.489652F,123.435069F,7.737214F).div(16);
            Vector3f delta=centre.sub(pose.rig.get(name).pivot());
            pose.positions.put(name,new Vector3f(delta).sub(pose.rotations.get(name).transform(new Vector3f(delta))));
        }
        pose.dirty();
    }
    /** Actual rigid sole clearance relative to the authored forefoot marker. */
    public static float soleBelowToeR33(EvaUnit01Entity e,String side,Quaternionf orientation,Vector3f toeOffset)
    {
        if(data==null)reload();String name="foot_"+side;int variant=rigKey(e);
        var points=data.rigSupport().getOrDefault(variant,data.support()).get(name);if(points==null)return 0;
        var marker=new Vector3f(data.rigs().get(variant).get(name).pivot()).add(toeOffset);
        var m=new org.joml.Matrix3f().rotation(orientation);float lowest=Float.POSITIVE_INFINITY;
        for(var v:points)lowest=Math.min(lowest,m.m01()*(v.x-marker.x)+m.m11()*(v.y-marker.y)+m.m21()*(v.z-marker.z));
        return Float.isFinite(lowest)?-lowest:0;
    }
    public static Vector3f lowestRigidFootR44(EvaUnit01Entity e,Sample pose,String side)
    {
        if(data==null)reload();String name="foot_"+side;var points=data.rigSupport().getOrDefault(rigKey(e),data.support()).get(name);
        if(points==null||!pose.rig.containsKey(name))return null;var matrix=pose.matrix(name);float lowest=Float.POSITIVE_INFINITY;Vector3f result=null;
        for(var point:points){var actual=matrix.transformPosition(new Vector3f(point));if(actual.y<lowest){lowest=actual.y;result=actual;}}
        return result;
    }
    /**
     * The furthest forward (least z, model units) any support hull point of
     * the named parts reaches below a ledge's top, +infinity if none. Within
     * fade of the top a point counts as up to fade further back, so a part
     * rising over the edge lets go of the face gradually, not all at once.
     */
    static float frontBelow(EvaUnit01Entity e,Sample pose,Collection<String> parts,float top,float fade)
    {
        if(data==null)reload();var mesh=data.rigSupport().getOrDefault(rigKey(e),data.support());float front=Float.POSITIVE_INFINITY;
        for(String name:parts)
        {
            var points=mesh.get(name);if(points==null||!pose.rig.containsKey(name))continue;var m=pose.matrix(name);
            for(Vector3f p:points)
            {
                float y=m.m01()*p.x+m.m11()*p.y+m.m21()*p.z+m.m31();if(y>=top)continue;
                front=Math.min(front,m.m02()*p.x+m.m12()*p.y+m.m22()*p.z+m.m32()+fade*(1-Math.min(1,(top-y)/fade)));
            }
        }
        return front;
    }
    private static void groundGameplay(EvaUnit01Entity e,Sample pose,float partial)
    {
        if(!EvaGameplayMotionR32.owns(e,partial)||EvaGameplayMotionR32.airAge(e,partial)>=0||e.isVisuallyAirborneForRender()&&!e.onGround())return;
        // A ledge climb sets its hands and foot against the ledge itself, and
        // is only kept from going below the ground it started from. Set down
        // on its lowest part, the climbing body sank six blocks once both feet
        // were raised: the foot on the top went into it and the hands left the edge.
        boolean climb=EvaFieldActionsR45.CLIMB.equals(EvaFieldActionsR45.clip(e));
        var reaction=CombatFeelR31.beat(e);if(reaction!=null&&(reaction.kind()==CombatFeelR31.DOWN||reaction.kind()==CombatFeelR31.THROWN))return;
        var mesh=data.rigSupport().getOrDefault(rigKey(e),data.support());float lowest=Float.POSITIVE_INFINITY;
        // Low actions bear on the actual crouched/prone body. Supporting only
        // their feet can push the prone chest below the same terrain surface.
        java.util.Collection<String> bearing=!climb&&(EvaGameplayMotionR32.lowActionR44(e)||EvaFieldActionsR45.active(e))?mesh.keySet():List.of("foot_l","foot_r");
        for(String name:bearing)
        {
            var points=mesh.get(name);if(points==null||!pose.rig.containsKey(name))continue;var m=pose.matrix(name);
            for(Vector3f p:points)lowest=Math.min(lowest,m.m01()*p.x+m.m11()*p.y+m.m21()*p.z+m.m31());
        }
        // Quaternion crossfades preserve joints, but do not preserve sole height.
        // Support the rigid assembly after blending instead of stretching its legs.
        if(climb)
        {
            float floor=(float)((EvaWeaponHandlingR45.fieldActionR45(e).getDouble("y0")-e.getPosition(partial).y)/EvaScale.RENDER_SCALE);
            if(lowest<floor){pose.positions.get("root").y+=.006F+floor-lowest;pose.dirty();}
            return;
        }
        if(Float.isFinite(lowest))
        {
            float set=(.006F-lowest)*(1-gaitFlight(e,partial));
            // R64 (flow, "body"): a blow's leap is drawn as high as it is written. Stood on its lower foot like every
            // other frame, a blow that springs off the ground stayed on it: the knee, written to go in at the
            // chest's height 6.5 blocks up, went in under its mark. While neither foot of its clip is on the
            // ground the body is set by what set it as it left the ground. (Not by nothing: a clip's own height is
            // some blocks off the ground's, which this setting always took up; left out, the leap was drawn eight
            // blocks lower than the stand.)
            if(EvaGameplayMotionR32.flownR64(e,partial)){Float left=LEAP_SET_R64.get(e);if(left!=null)set=left;}
            else LEAP_SET_R64.put(e,set);
            pose.positions.get("root").y+=set;pose.dirty();
        }
    }
    private static final com.projectseele.util.WeakIdentityMap<EvaUnit01Entity,Float> LEAP_SET_R64=new com.projectseele.util.WeakIdentityMap<>();
    /** The run clip's stance soles sit this far below its zero (model units); the dash clip's are on it. */
    private static final float RUN_CLEARANCE=.18F;
    /** How much of the stride's own height stands: 0 walking or acting, 1 running on the flat. */
    public static float gaitFlight(EvaUnit01Entity e,float partial)
    {
        if(e.isPilotProne()||e.isPilotCrouching()||e.getOrdinaryAttackStage()>=0||e.isHeavyMotionActive()||e.isKickMotionActive(partial)
                ||e.hasLiveActionForRender(partial)||e.isVisuallyAirborneForRender()||EvaFieldActionsR45.active(e)||EvaSwordActionsR45.active(e)
                ||EvaGameplayMotionR32.airAge(e,partial)>=0)return 0;
        return Mth.clamp(e.rifleMoveBlend(partial),0,1)*Mth.clamp(e.rifleRunBlend(partial),0,1);
    }
}
