package com.projectseele.world;

import com.projectseele.entity.SachielSqueezeR66;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** R66: the real Sachiel walks its street face first, arms let down, on the measured line. */
public final class SachielStreetMarchR66Test
{
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static String read(String path)throws Exception
    {return Files.readString(Path.of("src/main/java/com/projectseele/"+path),StandardCharsets.UTF_8).replaceAll("\\s+","");}
    private static double x(List<Vec3> line,double z)
    {for(var p:line)if(Math.abs(p.z-z)<1e-9)return p.x;throw new AssertionError("No point at z "+z);}

    public static void main(String[] args)throws Exception
    {
        // The measured line: the plan's own points, only x moved.
        List<Vec3> authored=new ArrayList<>();for(double z=15.5;z<355;z+=8)authored.add(new Vec3(10.5,81,z));authored.add(new Vec3(10.5,81,355.5));
        var walked=SurfaceAngelCorridorR66.route(SurfaceAngelCorridorR66.PLAN,"sachiel",authored);
        check(walked.size()==authored.size(),"Same points, so a saved cursor still counts them");
        for(int i=0;i<walked.size();i++)
        {
            Vec3 a=authored.get(i),b=walked.get(i);double z=a.z;
            check(a.y==b.y&&a.z==b.z,"Only x moves at z "+z);
            if(z<=159.5||z>=335.5)check(b.x==10.5,"The middle of the street at z "+z);
            if(z>=175.5&&z<=199.5)check(b.x==7.5,"Three west past the bus stop at z "+z);
            if(z>=223.5&&z<=311.5)check(b.x==19.5,"On the open ground east at z "+z);
            if(i>0)
            {
                Vec3 c=walked.get(i-1);double turn=Math.toDegrees(Math.atan2(Math.abs(b.x-c.x),b.z-c.z));
                check(b.z>c.z&&turn<=36,"Always walking on down the street, no more than a diagonal, at z "+z);
            }
        }
        check(x(walked,207.5)<=8.5,"Still west until the box is past the bus stop's end");
        check(Math.abs(x(walked,215.5)-14)<1e-9&&Math.abs(x(walked,319.5)-16)<1e-9&&Math.abs(x(walked,327.5)-12.5)<1e-9,"The diagonals out and back");
        check(walked.get(walked.size()-1).equals(new Vec3(10.5,81,355.5)),"The march still ends where the beam sees the plate");
        check(SurfaceAngelCorridorR66.route(SurfaceAngelCorridorR66.PLAN,"shamshel",authored)==authored,"Shamshel flies its own line");
        check(SurfaceAngelCorridorR66.route("other/plan","sachiel",authored)==authored,"Another layout keeps its authored line");
        check(read("world/SurfaceAngelPlanR52.java").contains("SurfaceAngelCorridorR66.route(id,chapter,List.copyOf(route))"),"The plan hands out the walked line");

        // The arms: hanging, swinging against the legs, the left forward while the right foot leads.
        check(Math.abs(SachielSqueezeR66.swing(.31F))<1e-4F,"Arms pass hanging as the feet pass");
        check(Math.abs(SachielSqueezeR66.swing(.56F)-7F)<1e-3F&&Math.abs(SachielSqueezeR66.swing(.06F)+7F)<1e-3F,"A small swing, opposite in the two halves of the step");
        float w=0;for(int i=0;i<SachielSqueezeR66.FOLD_TICKS;i++)w=SachielSqueezeR66.approach(w,true);
        check(w==1F,"Let down in "+SachielSqueezeR66.FOLD_TICKS+" ticks");
        for(int i=0;i<SachielSqueezeR66.FOLD_TICKS;i++)w=SachielSqueezeR66.approach(w,false);
        check(w==0F,"And free again");
        check(SachielSqueezeR66.weight(0,0,1)==0&&SachielSqueezeR66.weight(1,1,0)==1&&Math.abs(SachielSqueezeR66.weight(.4F,.6F,.5F)-.5F)<1e-6,"Eased weight");
        check(SachielSqueezeR66.FOLDED_WIDTH==14F,"The march box the line was measured with");
        String squeeze=read("entity/SachielSqueezeR66.java");
        check(squeeze.contains("fold(pose,\"arm_\"+side,newQuaternionf().rotationX(swing*mirror),w);")&&!squeeze.contains("rotateY"),"The upper arm only swings fore and aft, never turned about its length");

        // Wiring: face first, arms down on the march and at its appearance, free in a fight and at the march's end.
        String march=read("world/SurfaceAngelAssaultR52.java");
        check(!march.contains("sidle")&&!march.contains("facing"),"No sideways facing left");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(true);boss.moveTo(site.spawn().x,site.spawn().y,site.spawn().z,site.yaw(),0);"),"It appears arms down, facing down its street");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(true);Vec3moved=marchStep(boss,point,site.speed());"),"The march lets the arms down and faces the way it goes");
        check(march.contains("floatyaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));"),"Each step turns it toward the next point");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(false);boss.setNoAi(false);boss.setTarget(defender);"),"A fight frees the arms first");
        check(march.contains("if(bossinstanceofSachielEntitys)s.setSqueezedR66(false);varaim=NervArmorColumnR50.surfaceAimR52(level)"),"The march's end frees the arms for the beam");
        String pose=read("entity/SachielBodyPoseR35.java");
        check(pose.indexOf("SachielSqueezeR66.pose(actor,pose,partial);")>0&&pose.indexOf("SachielSqueezeR66.pose(actor,pose,partial);")<pose.indexOf("CombatBodyDynamics.normalize(actor,pose)"),
                "The arms are drawn and the elbow solver keeps them within their hinges");
        String entity=read("entity/SachielEntity.java");
        check(entity.contains("returnsqueezedR66?net.minecraft.world.entity.EntityDimensions.scalable(SachielSqueezeR66.FOLDED_WIDTH,full.height):full;"),"The box narrows on the march");
        check(entity.contains("if(squeezedR66&&!level().isClientSide&&(!isNoAi()||isFirstBattleActive()||isDeadOrDying()))setSqueezedR66(false);"),"Anything but the march gets the arms back");
        check(entity.contains("if(key.equals(SQUEEZE_R66)&&level().isClientSide"),"The client's box follows");
    }
}
