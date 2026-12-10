package com.projectseele.entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** R66 (owner 2026-11-30, "改，沿枪身"): the lance's own strikes land along the shaft, front hand to point. */
public final class LanceShaftHitR66Test
{
    private static int checked;
    private static void that(boolean ok,String message){if(!ok)throw new AssertionError(message);checked++;}
    private static boolean near(Vec3 a,Vec3 b){return a.distanceTo(b)<1e-3;}

    public static void main(String[] args) throws Exception
    {
        // A Unit at the origin facing south (yaw 0), its frame as EvaRifleKinematics.frameWorldR52 builds it.
        Matrix4f world=new Matrix4f().translation(0,0,0).rotateY((180-0)*Mth.DEG_TO_RAD).scale(EvaScale.RENDER_SCALE);
        // The thrust at contact: the grip 7 model units up, the shaft straight ahead (-Z in the pose's space), the
        // front hand 17.7 blocks ahead of the grip.
        float[] row={0,7,0,0,0,-1,17.7F};
        Vec3[] shaft=EvaLanceHoldR66.shaft(world,row,68,5.5F);
        that(near(shaft[0],new Vec3(0,35,17.7)),"the struck stretch begins at the front hand: "+shaft[0]);
        that(near(shaft[1],new Vec3(0,35,62.5)),"and ends at the point, 62.5 blocks past the grip: "+shaft[1]);
        // Facing east (yaw -90) the same strike points along +X.
        Matrix4f east=new Matrix4f().translation(10,64,-3).rotateY((180+90)*Mth.DEG_TO_RAD).scale(EvaScale.RENDER_SCALE);
        Vec3[] turned=EvaLanceHoldR66.shaft(east,row,68,5.5F);
        that(near(turned[1],new Vec3(10+62.5,64+35,-3)),"facing east the point is ahead along +X: "+turned[1]);

        String eva=Files.readString(Path.of("src/main/java/com/projectseele/entity/EvaUnit01Entity.java"),StandardCharsets.UTF_8);
        that(eva.contains("strikeAlongLanceR66(pilot, EvaLanceHoldR66.THRUST"),"the thrust lands along the shaft");
        that(eva.contains("strikeAlongLanceR66(pilot, EvaLanceHoldR66.SWEEP"),"the sweep lands along the shaft");
        System.out.println("R66 lance strikes along the shaft ("+checked+" checks) passed");
    }
}
