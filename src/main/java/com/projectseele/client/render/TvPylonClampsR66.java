package com.projectseele.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaDorsalMechanism;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * R66, the owner (2026-12-05): the hangar's shoulder restraints should truly grip the Unit's shoulder pylons, as in
 * the original. Each TV shoulder housing (TvCageEnclosureR44 shell_<unit>_<side>) holds its pylon with three shoes
 * fitted to that Unit's own pylon where the caged body stands (gantry + (0, 0.96, 0), the place at which the measured
 * arm pads bear): one on the pylon's outer face, one cupping its back edge, and a latch from the housing's front
 * lobe pressing down on the top of the pylon's nose. They ride the housing, and on the restraint's clock bite in over
 * its last 15 per cent (and lift off first as it opens). Only faces the housing's own lift leaves were chosen, so no
 * shoe passes through the Unit anywhere on the clock; none reaches below the housing plate, which clears the fixed
 * supports on its way out. Client visual only: the server moves a caged body only once the clock is open.
 * The shoes and these checks are made by fable-review/tools/fr_clamp_gen.py and fr_clamp_check.py.
 * -Dprojectseele.pylonClampsR66=false leaves them out.
 */
final class TvPylonClampsR66
{
    static final String SOURCE="mesh/hangar_pylon_clamps_r66.json";
    private static final boolean ENABLED=!"false".equals(System.getProperty("projectseele.pylonClampsR66"));
    private record Shoe(RigidMachineryPartR44 part,Vec3 stroke,double strokeMetres,float from,float to){}
    private static final Map<String,List<Shoe>> BY_HOUSING=new HashMap<>();
    private static CompletableFuture<Map<String,List<Shoe>>> pending;
    private static boolean attempted;

    static void clearCache(){BY_HOUSING.clear();pending=null;attempted=false;}

    /** Joining a world starts the parse in the background, as for the housings themselves. */
    static void preload()
    {
        if(ENABLED&&!attempted&&pending==null)pending=CompletableFuture.supplyAsync(TvPylonClampsR66::parse,net.minecraft.Util.backgroundExecutor());
    }

    private static void load()
    {
        if(attempted)return;
        preload();
        if(pending==null||!pending.isDone())return;
        attempted=true;
        try
        {
            BY_HOUSING.putAll(pending.join());
            ProjectSeele.LOGGER.info("R66 pylon clamps: {} housings",BY_HOUSING.size());
        }
        catch(Exception error)
        {
            BY_HOUSING.clear();
            ProjectSeele.LOGGER.error("R66 pylon clamps rejected; the housings are drawn without them",error);
        }
    }

    private static Vec3 vector(JsonArray a){return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());}

    private static Map<String,List<Shoe>> parse()
    {
        var path=new ResourceLocation(ProjectSeele.MODID,SOURCE);
        try(var stream=Minecraft.getInstance().getResourceManager().open(path))
        {
            var root=JsonParser.parseString(new String(stream.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
            if(root.get("stride").getAsInt()!=6||!root.get("frame").getAsString().equals("fixed_gantry_local_metres_world_axes"))
                throw new IllegalArgumentException("Unexpected clamp coordinate convention");
            var parts=root.getAsJsonObject("parts");
            Map<String,List<Shoe>> out=new HashMap<>();
            int count=0;
            for(var element:root.getAsJsonArray("components"))
            {
                var row=element.getAsJsonObject();
                String part=row.get("part").getAsString(),housing=row.get("shell").getAsString();
                int variant=row.get("variant").getAsInt(),side=row.get("side").getAsInt();
                Vec3 stroke=vector(row.getAsJsonArray("stroke"));
                double metres=row.get("stroke_m").getAsDouble();
                var interval=row.getAsJsonArray("stroke_interval");
                float from=interval.get(0).getAsFloat(),to=interval.get(1).getAsFloat();
                if(!parts.has(part)||variant<0||variant>2||Math.abs(side)!=1||!housing.equals("shell_"+variant+"_"+(side<0?"l":"r"))
                        ||Math.abs(stroke.length()-1)>1e-4||!(metres>0&&metres<=1)||from<0||to>1||from>=to)
                    throw new IllegalArgumentException("Incomplete pylon clamp "+part);
                out.computeIfAbsent(housing,k->new ArrayList<>()).add(new Shoe(RigidMachineryPartR44.triangles(parts.getAsJsonArray(part)),stroke,metres,from,to));
                count++;
            }
            if(out.size()!=6||count!=18)throw new IllegalArgumentException("Three shoes on each of the six housings are required");
            return out;
        }
        catch(Exception error)
        {
            throw new java.util.concurrent.CompletionException(error);
        }
    }

    /** The shoes of one housing; `move` is how far the housing itself stands moved at this opening (0 closed). */
    static void render(String housing,float opening,Vec3 move,PoseStack poses,int light)
    {
        if(!ENABLED)return;
        load();
        var shoes=BY_HOUSING.get(housing);
        if(shoes==null)return;
        for(var shoe:shoes)
        {
            double off=shoe.strokeMetres*EvaDorsalMechanism.smooth((opening-shoe.from)/(shoe.to-shoe.from));
            poses.pushPose();
            poses.translate(move.x-shoe.stroke.x*off,move.y-shoe.stroke.y*off,move.z-shoe.stroke.z*off);
            shoe.part.draw(poses,TvFacilityMeshes.currentBuffers(),light);
            poses.popPose();
        }
    }

    /**
     * -Dprojectseele.reviewReleaseR66=<ticks>: review only. Every parked restraint draws its release over and over, one
     * cycle in so many game ticks: closed for the first 30%, opening to the end over the next 60% (slowly at first, so
     * that stills two seconds apart catch the shoes letting go), open for the rest. Nothing moves on the server and the
     * Unit stays where it stands; only the housings and their shoes are drawn so, to film the release in the hangar.
     */
    private static final int REVIEW_RELEASE=Integer.getInteger("projectseele.reviewReleaseR66",0);
    static float reviewRestraint(float closed,long gameTime,float partialTick)
    {
        if(REVIEW_RELEASE<=0)return closed;
        double phase=(gameTime%REVIEW_RELEASE+partialTick)/REVIEW_RELEASE;
        double u=Math.max(0,Math.min(1,(phase-.3)/.6));
        return (float)(1-u*u);
    }

    private TvPylonClampsR66(){}
}
