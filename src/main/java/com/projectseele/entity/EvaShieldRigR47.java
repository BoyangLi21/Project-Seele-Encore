package com.projectseele.entity;

import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.AABB;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;

/** The displayed shield and beam interception share the fitted, actual hand frame. */
public final class EvaShieldRigR47
{
    private record Triangle(Vec3 a,Vec3 edge1,Vec3 edge2){}
    private record Attachment(Vector3f source,Vector3f target,Quaternionf rotation){}
    private record Surface(List<Triangle> triangles,Vec3 pivot,AABB bounds,Attachment attachment){}
    private static Surface surface;
    private static synchronized Surface surface()
    {
        if(surface!=null)return surface;
        try(var stream=com.projectseele.mesh.MeshAssets.classpathStream(EvaShieldRigR47.class,"/assets/projectseele/mesh/yashima_shield.mesh.json"))
        {
            if(stream==null)throw new IllegalStateException("Shield mesh is absent");
            var root=JsonParser.parseString(new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var part=root.getAsJsonObject("parts").getAsJsonObject("shield");
            var vertices=part.getAsJsonArray("vertices");
            if(root.get("stride").getAsInt()!=8||vertices.size()%24!=0)throw new IllegalStateException("Invalid shield triangles");
            var pivot=part.getAsJsonArray("pivot");
            Vec3 origin=new Vec3(pivot.get(0).getAsDouble(),pivot.get(1).getAsDouble(),pivot.get(2).getAsDouble());
            var result=new ArrayList<Triangle>();
            double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
            double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
            for(int i=0;i<vertices.size();i+=24)
            {
                Vec3 a=new Vec3(vertices.get(i).getAsDouble(),vertices.get(i+1).getAsDouble(),vertices.get(i+2).getAsDouble());
                Vec3 b=new Vec3(vertices.get(i+8).getAsDouble(),vertices.get(i+9).getAsDouble(),vertices.get(i+10).getAsDouble());
                Vec3 c=new Vec3(vertices.get(i+16).getAsDouble(),vertices.get(i+17).getAsDouble(),vertices.get(i+18).getAsDouble());
                if(b.subtract(a).cross(c.subtract(a)).lengthSqr()>1e-16)result.add(new Triangle(a,b.subtract(a),c.subtract(a)));
                for(Vec3 point:List.of(a,b,c))
                {
                    minX=Math.min(minX,point.x);minY=Math.min(minY,point.y);minZ=Math.min(minZ,point.z);
                    maxX=Math.max(maxX,point.x);maxY=Math.max(maxY,point.y);maxZ=Math.max(maxZ,point.z);
                }
            }
            if(result.isEmpty())throw new IllegalStateException("Shield surface is empty");
            Attachment attachment=null;
            if(root.has("shield_attachment"))
            {
                var binding=root.getAsJsonObject("shield_attachment");
                if(!"hand_l".equals(binding.get("hand").getAsString()))throw new IllegalStateException("Shield hand mismatch");
                var source=binding.getAsJsonArray("source_handle_centre");
                var target=binding.getAsJsonArray("target_handle_centre");
                var rotation=binding.getAsJsonArray("rotation_column_major");
                if(source.size()!=3||target.size()!=3||rotation.size()!=9)throw new IllegalStateException("Incomplete shield attachment");
                var basis=new Matrix3f();
                for(int column=0;column<3;column++)basis.setColumn(column,new Vector3f(
                        rotation.get(column*3).getAsFloat(),rotation.get(column*3+1).getAsFloat(),rotation.get(column*3+2).getAsFloat()));
                attachment=new Attachment(new Vector3f(source.get(0).getAsFloat(),source.get(1).getAsFloat(),source.get(2).getAsFloat()),
                        new Vector3f(target.get(0).getAsFloat(),target.get(1).getAsFloat(),target.get(2).getAsFloat()),
                        new Quaternionf().setFromNormalized(basis).normalize());
            }
            return surface=new Surface(List.copyOf(result),origin,new AABB(minX,minY,minZ,maxX,maxY,maxZ),attachment);
        }
        catch(Exception error){throw new IllegalStateException("Shield surface is unavailable",error);}
    }
    public static boolean equipped(EvaUnit01Entity e)
    {
        return !e.isExperimentalUnit()&&e.getUnitVariant()==0&&e.getWeapon()==EvaUnit01Entity.WEAPON_SHIELD_R45
                &&(e.getArmamentMask()&EvaUnit01Entity.ARMAMENT_MASK_SHIELD_R45)!=0;
    }

    public static void attach(EvaUnit01Entity entity,EvaBodyPose.Sample body)
    {
        if(!equipped(entity))return;
        var attachment=surface().attachment();if(attachment==null)return;
        var socket=body.rig.get("shield");
        if(socket==null||!body.rig.containsKey("hand_l"))throw new IllegalStateException("Shield socket is absent from the actual rig");
        Matrix4f fitted=new Matrix4f(body.matrix("hand_l")).translate(attachment.target())
                .rotate(attachment.rotation()).translate(new Vector3f(attachment.source()).negate());
        Matrix4f parent=socket.parent()==null?new Matrix4f():new Matrix4f(body.matrix(socket.parent()));
        Matrix4f local=parent.invert().mul(fitted);
        body.rotations.put("shield",local.getUnnormalizedRotation(new Quaternionf()).normalize());
        body.positions.put("shield",local.transformPosition(new Vector3f(socket.pivot())).sub(socket.pivot()));body.dirty();
    }

    /** Share of the arm's length the rail may lie from the shoulder. */
    private static final float REACH_R63=.97F;
    /** How far behind the chest's own plane the arm may point (a sine: 25 degrees). */
    private static final float BEHIND_R63=.42F;
    private static float[] dropR63;
    /** How far below its handle the plate's lowest point lies when it leans back by each whole degree. */
    private static synchronized float[] dropR63()
    {
        if(dropR63!=null)return dropR63;
        var mesh=surface();var handle=mesh.attachment().source();
        float[] result=new float[91];
        for(int degree=0;degree<=90;degree++)
        {
            double cos=Math.cos(Math.toRadians(degree)),sin=Math.sin(Math.toRadians(degree)),lowest=0;
            for(var triangle:mesh.triangles())
                for(Vec3 point:List.of(triangle.a(),triangle.a().add(triangle.edge1()),triangle.a().add(triangle.edge2())))
                    lowest=Math.min(lowest,(point.y/16-handle.y)*cos-(point.z/16-handle.z)*sin);
            result[degree]=(float)-lowest;
        }
        return dropR63=result;
    }
    private record LeanR63(Quaternionf hand,Vector3f target){}
    /**
     * The hand for a plate leaning back by so many degrees with its foot on the ground, or null
     * where the arm cannot hold it there: the wrist at the rail's height, as far ahead as the arm
     * reaches, no nearer the body than the upright rail and not behind the chest's own plane.
     */
    private static LeanR63 leanR63(float degrees,Quaternionf upright,Quaternionf fit,Vector3f grip,Vector3f right,Vector3f forward,
            Vector3f between,Vector3f origin,Vector3f chest,float reach)
    {
        float[] drop=dropR63();int whole=(int)degrees;
        float rail=.15F+drop[whole]+(degrees-whole)*(drop[Math.min(90,whole+1)]-drop[whole]);
        var hand=new Quaternionf().rotationAxis((float)Math.toRadians(degrees),right.x,right.y,right.z).mul(upright).mul(fit);
        var offset=hand.transform(new Vector3f(grip));
        float up=rail-offset.y-origin.y,side=new Vector3f(between).sub(offset).sub(origin).dot(right);
        float ahead=reach*reach-up*up-side*side;
        if(ahead<0)return null;
        ahead=(float)Math.sqrt(ahead);
        if(origin.dot(forward)+ahead+offset.dot(forward)<between.dot(forward)+2F)return null;
        var arm=new Vector3f(forward).mul(ahead).fma(side,right).add(0,up,0);
        if(arm.dot(chest)<-BEHIND_R63*reach)return null;
        return new LeanR63(hand,arm.add(origin));
    }

    /** Carry the full-size plate upright, with the real rear handrail in the palm.
     * The library's generic shield hand is not calibrated to this tall rail.
     * <p>
     * The rail stands eight units (40 blocks) above the plate's foot, twice an arm's length. A
     * unit lying down cannot hold it there: the arm went straight up from the prone chest and the
     * plate hung from it with its lower 13 blocks in the ground. Where the arm cannot reach the
     * upright rail, the plate keeps its foot on the ground and leans back over the unit by the
     * least angle at which the arm can hold the rail. */
    public static void applyCarryR48(EvaUnit01Entity entity,EvaBodyPose.Sample body)
    {
        if(!equipped(entity)||entity.isNervLogisticsLocked()||entity.isFirstBattleActive()
                ||EvaShutdownR30.disabled(entity)||entity.hasLiveActionForRender(0))return;
        var attachment=surface().attachment();if(attachment==null)return;
        var physics=com.projectseele.physics.CombatBodyProfiles.get(entity);if(physics==null)return;
        String upper="arm_l",lower="forearm_l",hand="hand_l";
        var root=body.matrix("root");var forward=root.transformDirection(new Vector3f(0,0,-1));forward.y=0;
        if(forward.lengthSquared()<1e-8F)return;forward.normalize();
        var right=new Vector3f(forward).cross(new Vector3f(0,1,0)).normalize();
        var shieldRotation=new Quaternionf().setFromNormalized(new Matrix3f()
                .setColumn(0,right).setColumn(1,new Vector3f(0,1,0)).setColumn(2,new Vector3f(forward).negate()));
        var shoulder=body.matrix(upper).transformPosition(new Vector3f(body.rig.get(upper).pivot()));
        var other=body.matrix("arm_r").transformPosition(new Vector3f(body.rig.get("arm_r").pivot()));
        var between=shoulder.lerp(other,.5F);
        var rail=new Vector3f(between).fma(2F,forward);
        float minimumRail=attachment.source().y-(float)surface().bounds().minY/16F+.15F;
        rail.y=Math.max(minimumRail,rail.y-1.5F);
        var fit=new Quaternionf(attachment.rotation()).invert();
        var grip=new Vector3f(attachment.target()).sub(body.rig.get(hand).pivot());
        var handRotation=new Quaternionf(shieldRotation).mul(fit);
        var target=new Vector3f(rail).sub(handRotation.transform(new Vector3f(grip)));
        var joint=com.projectseele.physics.AnatomicalLimbConstraints.elbowJoint(physics,"l",body.rig.get(lower).pivot());
        var upperWorld=body.matrix(upper).getUnnormalizedRotation(new Quaternionf()).normalize();
        var lowerWorld=body.matrix(lower).getUnnormalizedRotation(new Quaternionf()).normalize();
        var origin=body.matrix(upper).transformPosition(new Vector3f(body.rig.get(upper).pivot()));
        var middle=body.matrix(upper).transformPosition(new Vector3f(joint));
        var end=body.matrix(hand).transformPosition(new Vector3f(body.rig.get(hand).pivot()));
        float reach=REACH_R63*(origin.distance(middle)+middle.distance(end));
        if(target.distance(origin)>reach)
        {
            var chest=body.matrix("torso_upper").transformDirection(new Vector3f(0,0,-1)).normalize();
            LeanR63 lean=null;float held=0;
            for(int degree=0;degree<=88&&lean==null;degree++)
            {lean=leanR63(degree,shieldRotation,fit,grip,right,forward,between,origin,chest,reach);held=degree;}
            // Between the last whole degree the arm cannot hold and the first it can.
            for(float free=held-1,step=0;lean!=null&&free>=0&&step<6;step++)
            {
                float half=(free+held)/2;var nearer=leanR63(half,shieldRotation,fit,grip,right,forward,between,origin,chest,reach);
                if(nearer==null)free=half;else{lean=nearer;held=half;}
            }
            if(lean!=null){handRotation=lean.hand();target=lean.target();}
        }
        var pole=new Vector3f(origin).fma(-.55F,right).add(0,-1.2F,.4F);
        var solved=com.projectseele.physics.AuthoredTwoBoneIKR45.solveWithPole(origin,middle,end,target,pole,new Vector3f(right));
        if(solved==null)return;
        upperWorld=solved.upperSwing().mul(upperWorld);lowerWorld=solved.lowerSwing().mul(lowerWorld);
        String parent=body.rig.get(upper).parent();
        body.rotations.put(upper,body.matrix(parent).getUnnormalizedRotation(new Quaternionf()).normalize().invert().mul(upperWorld));body.dirty();
        parent=body.rig.get(lower).parent();
        var localLower=body.matrix(parent).getUnnormalizedRotation(new Quaternionf()).normalize().invert().mul(lowerWorld);
        body.rotations.put(lower,localLower);
        body.positions.put(lower,com.projectseele.physics.AuthoredJointCentreR45.translation(new Vector3f(joint).sub(body.rig.get(lower).pivot()),localLower));body.dirty();
        parent=body.rig.get(hand).parent();
        body.rotations.put(hand,body.matrix(parent).getUnnormalizedRotation(new Quaternionf()).normalize().invert().mul(handRotation));body.dirty();
    }

    private static Vec3 local(Matrix4f inverse,Vec3 point,Vec3 pivot)
    {
        var p=inverse.transformPosition(point.toVector3f());
        return new Vec3(-p.x*16-pivot.x,p.y*16-pivot.y,p.z*16-pivot.z);
    }

    /** Analytic tactical placement only; damage still uses the real triangles. */
    public record GuardPlaneR54(Vec3 centre,Vec3 normal,Vec3 right,Vec3 up,double halfWidth,double halfHeight)
    {
        public boolean intersects(Vec3 shift,Vec3 from,Vec3 to,double margin)
        {
            Vec3 ray=to.subtract(from);double divisor=ray.dot(normal);
            if(Math.abs(divisor)<1e-8)return false;
            double t=centre.add(shift).subtract(from).dot(normal)/divisor;
            if(t<0||t>1)return false;
            Vec3 local=from.add(ray.scale(t)).subtract(centre.add(shift));
            return Math.abs(local.dot(right))<=Math.max(0,halfWidth-margin)
                    &&Math.abs(local.dot(up))<=Math.max(0,halfHeight-margin);
        }
    }
    public static GuardPlaneR54 guardPlaneR54(EvaUnit01Entity e)
    {
        if(!equipped(e))return null;
        var pose=EvaBodyPose.sample(e,0);if(!pose.rig.containsKey("shield"))return null;
        var matrix=EvaRifleKinematics.world(e,0).mul(pose.matrix("shield"));var mesh=surface();var b=mesh.bounds();
        Vec3 middle=b.getCenter().add(mesh.pivot());
        var centre=matrix.transformPosition(new Vector3f((float)-middle.x/16,(float)middle.y/16,(float)middle.z/16));
        var right=matrix.transformDirection(new Vector3f(-1,0,0));var up=matrix.transformDirection(new Vector3f(0,1,0));
        double width=b.getXsize()*right.length()/32,height=b.getYsize()*up.length()/32;
        right.normalize();up.normalize();var normal=new Vector3f(right).cross(up).normalize();
        return new GuardPlaneR54(new Vec3(centre),new Vec3(normal),new Vec3(right),new Vec3(up),width,height);
    }
    public static Optional<Vec3> intercept(EvaUnit01Entity e,Vec3 from,Vec3 to)
    {
        if(!equipped(e))return Optional.empty();
        var pose=EvaBodyPose.sample(e,0);if(!pose.rig.containsKey("shield"))return Optional.empty();
        var matrix=EvaRifleKinematics.world(e,0).mul(pose.matrix("shield"));
        var mesh=surface();matrix.invert();Vec3 start=local(matrix,from,mesh.pivot()),end=local(matrix,to,mesh.pivot()),direction=end.subtract(start);
        if(!mesh.bounds().contains(start)&&!mesh.bounds().contains(end)&&mesh.bounds().clip(start,end).isEmpty())return Optional.empty();
        double nearest=Double.POSITIVE_INFINITY;
        for(var triangle:mesh.triangles())
        {
            Vec3 cross=direction.cross(triangle.edge2());double determinant=triangle.edge1().dot(cross);
            if(Math.abs(determinant)<1e-10)continue;
            Vec3 offset=start.subtract(triangle.a());double u=offset.dot(cross)/determinant;
            if(u<0||u>1)continue;
            Vec3 q=offset.cross(triangle.edge1());double v=direction.dot(q)/determinant;
            if(v<0||u+v>1)continue;
            double t=triangle.edge2().dot(q)/determinant;
            if(t>=0&&t<=1&&t<nearest)nearest=t;
        }
        return Double.isFinite(nearest)?Optional.of(from.lerp(to,nearest)):Optional.empty();
    }

    private EvaShieldRigR47(){}
}
