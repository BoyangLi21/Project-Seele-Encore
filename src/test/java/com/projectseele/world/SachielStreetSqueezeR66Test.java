package com.projectseele.world;

import com.projectseele.entity.SachielSqueezeR66;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** R66: the real Sachiel edges down its street sideways with its arms in, on the measured clear line. */
public final class SachielStreetSqueezeR66Test
{
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static String read(String path)throws Exception
    {return Files.readString(Path.of("src/main/java/com/projectseele/"+path),StandardCharsets.UTF_8).replaceAll("\\s+","");}

    public static void main(String[] args)throws Exception
    {
        // Facing: square to the street, toward the armour column's side; a slant in the line does not turn the body.
        Vec3 aim=new Vec3(30.5,80.5,355.5);
        check(SachielSqueezeR66.sidleYaw(new Vec3(10.5,81,15.5),new Vec3(10.5,81,23.5),aim)==-90F,"Down the street, facing east toward the column");
        check(SachielSqueezeR66.sidleYaw(new Vec3(10.5,81,159.5),new Vec3(9,81,167.5),aim)==-90F,"The slant west keeps the facing");
        check(SachielSqueezeR66.sidleYaw(new Vec3(7.5,81,215.5),new Vec3(8.5,81,223.5),aim)==-90F,"The slant back keeps the facing");
        check(SachielSqueezeR66.sidleYaw(new Vec3(10.5,81,15.5),new Vec3(10.5,81,23.5),new Vec3(-30,80,200))==90F,"A target on the west side: facing west");
        check(Math.abs(SachielSqueezeR66.sidleYaw(new Vec3(0,81,0),new Vec3(-8,81,0),new Vec3(-50,80,40)))<1e-3F,"Along an east-west street, facing the south side's target");
        check(Float.isNaN(SachielSqueezeR66.sidleYaw(new Vec3(1,81,1),new Vec3(1,81,1),aim)),"No heading, no facing");

        // Folding takes a second each way and is eased.
        float w=0;for(int i=0;i<SachielSqueezeR66.FOLD_TICKS;i++)w=SachielSqueezeR66.approach(w,true);
        check(w==1F,"Folded in "+SachielSqueezeR66.FOLD_TICKS+" ticks");
        for(int i=0;i<SachielSqueezeR66.FOLD_TICKS;i++)w=SachielSqueezeR66.approach(w,false);
        check(w==0F,"Free again in as many");
        check(SachielSqueezeR66.weight(0,0,1)==0&&SachielSqueezeR66.weight(1,1,0)==1&&Math.abs(SachielSqueezeR66.weight(.4F,.6F,.5F)-.5F)<1e-6,"Eased weight");
        check(SachielSqueezeR66.FOLDED_WIDTH>=14&&SachielSqueezeR66.FOLDED_WIDTH<18,"The folded box is narrower than the full 18 and holds the folded body's 14");

        // The measured line: the plan's own points, x moved only on the bus stop's stretch.
        List<Vec3> authored=new ArrayList<>();for(double z=15.5;z<355;z+=8)authored.add(new Vec3(10.5,81,z));authored.add(new Vec3(10.5,81,355.5));
        var walked=SurfaceAngelCorridorR66.route(SurfaceAngelCorridorR66.PLAN,"sachiel",authored);
        check(walked.size()==authored.size(),"Same points, so a saved cursor still counts them");
        for(int i=0;i<walked.size();i++)
        {
            Vec3 a=authored.get(i),b=walked.get(i);double z=a.z;
            check(a.y==b.y&&a.z==b.z,"Only x moves at z "+z);
            if(z<=159.5||z>=239.5)check(b.x==10.5,"The middle of the street at z "+z);
            if(z>=175.5&&z<=215.5)check(b.x==7.5,"Three west past the bus stop and the shop front at z "+z);
            if(i>0)check(b.distanceTo(walked.get(i-1))<=64&&Math.abs(b.y-walked.get(i-1).y)<=2,"Still a continuous surface route");
        }
        check(walked.stream().anyMatch(p->Math.abs(p.z-167.5)<1e-9&&Math.abs(p.x-9)<1e-9),"Slants in from z 159.5");
        check(walked.stream().anyMatch(p->Math.abs(p.z-223.5)<1e-9&&Math.abs(p.x-8.5)<1e-9),"Slants back to z 239.5");
        check(SurfaceAngelCorridorR66.route(SurfaceAngelCorridorR66.PLAN,"shamshel",authored)==authored,"Shamshel flies its own line");
        check(SurfaceAngelCorridorR66.route("other/plan","sachiel",authored)==authored,"Another layout keeps its authored line");
        check(read("world/SurfaceAngelPlanR52.java").contains("SurfaceAngelCorridorR66.route(id,chapter,List.copyOf(route))"),"The plan hands out the walked line");

        // Wiring: folded on the march and at its appearance, free in a fight and at the march's end.
        String march=read("world/SurfaceAngelAssaultR52.java");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(false);boss.setNoAi(false);boss.setTarget(defender);"),"A fight frees the arms first");
        check(march.contains("{s.setSqueezedR66(true);facing=sidleYaw(level,site,cursor>0?site.route().get(cursor-1):boss.position(),point);}Vec3moved=marchStep(boss,point,site.speed(),facing);"),"The march folds and edges sideways");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(false);varaim=NervArmorColumnR50.surfaceAimR52(level)"),"The march's end frees the arms for the beam");
        check(march.contains("s.setSqueezedR66(true);floatsidle=sidleYaw(level,site,site.spawn()"),"It appears folded and facing its way");
        String pose=read("entity/SachielBodyPoseR35.java");
        check(pose.indexOf("SachielSqueezeR66.pose(actor,pose,partial);")>0&&pose.indexOf("SachielSqueezeR66.pose(actor,pose,partial);")<pose.indexOf("CombatBodyDynamics.normalize(actor,pose)"),
                "The fold is drawn and the elbow solver keeps it within its hinges");
        String entity=read("entity/SachielEntity.java");
        check(entity.contains("returnsqueezedR66?net.minecraft.world.entity.EntityDimensions.scalable(SachielSqueezeR66.FOLDED_WIDTH,full.height):full;"),"The box narrows while folded");
        check(entity.contains("if(squeezedR66&&!level().isClientSide&&(!isNoAi()||isFirstBattleActive()||isDeadOrDying()))setSqueezedR66(false);"),"Anything but the march gets the arms back");
        check(entity.contains("if(key.equals(SQUEEZE_R66)&&level().isClientSide"),"The client's box follows");
    }
}
