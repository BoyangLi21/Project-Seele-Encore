package com.projectseele.client.render;

import com.projectseele.entity.EvaBodyPose;
import com.projectseele.entity.EvaLanceDrawR66;
import com.projectseele.entity.EvaScale;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.physics.CombatBodyProfiles;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;

/**
 * The Lance of Longinus on the model: the last word on the joints while a Unit draws it out of Lilith, and while
 * it holds it afterwards.
 * <p>
 * With the lance selected the old arms controller poses the trunk, the arms and the lance bone itself (the lance
 * stance of August). That stance holds the motion rig's lance socket in the right fist when the bone is turned
 * about that socket, and three blocks off it when the bone is turned about its pivot in the geometry; which of
 * the two the model's bone has depends on whether a service pose was ever written to it. Here the bone is always
 * given the socket. The stance also leaves the left hand eleven blocks to the left of the shaft: it is brought
 * onto the shaft behind the right hand, at the butt (before the right hand the shaft is out of the left arm's
 * reach in that stance).
 */
final class EvaLanceRigR66
{
    /** A Unit standing with the lance: what its feet and hips are set by, from frame to frame. */
    private static final class Stand
    {
        /** How much each foot (left, right) has taken up its place on the floor (0 to 1), eased from frame to frame. */
        final float[] weight=new float[2];
        /** Each foot (left, right): whether it is set down, where the stance had its ankle then, and where it stands (the world's x, z). */
        final boolean[] known=new boolean[2];
        final double[][] from=new double[2][2],at=new double[2][2];
        /** When it was last standing so (the Unit's ticks). */
        float last=Float.NEGATIVE_INFINITY;
    }
    private static final Map<EvaUnit01Entity,Stand> STANDS=new java.util.WeakHashMap<>();
    /** The most a sole is tipped to its floor (radians), and how far the stance may take a foot before it is set down afresh (blocks). */
    private static final float SLOPE=.45F,REPLANT=2.5F;
    /** The sole under the ankle, its toe and heel from it, and half its width (model units; measured on Unit-01's rig). */
    private static final float SOLE=5.8F/EvaScale.RENDER_SCALE,TOE=5.7F/EvaScale.RENDER_SCALE,HEEL=5.3F/EvaScale.RENDER_SCALE,HALF=2.2F/EvaScale.RENDER_SCALE;
    /**
     * While the lance is drawn out of Lilith: the action's pose, the lance at the size it has now, and over the
     * action's last ticks more and more of the stance the lance is held in afterwards, so the one ends as the
     * other.
     */
    static EvaMotionEngineV2.BoneWrites draw(EvaUnit01Entity entity,BakedGeoModel model,float partial)
    {
        float over=EvaLanceDrawR66.handover(entity,partial);
        Map<String,Quaternionf> turns=new HashMap<>();
        Map<String,Vector3f> places=new HashMap<>();
        org.joml.Matrix4f heldLance=null;
        if (over>0)
        {
            // What the model has now is that stance: the lance has been the selected weapon since the hand closed on it.
            held(entity,model,partial);
            for (var bone : model.topLevelBones()) read(bone,turns,places);
            heldLance=model.getBone("lance").map(EvaRigTransforms::model).orElse(null);
        }
        var sample=EvaBodyPose.sample(entity,partial);
        var writes=EvaMechanicalServicePoseR52.write(sample,model,"LANCE_DRAW");
        float size=Math.max(1,EvaLanceDrawR66.lanceScale(entity,partial));
        model.getBone("lance").ifPresent(b->{b.setScaleX(size);b.setScaleY(size);b.setScaleZ(size);});
        if (over>0) for (String name : sample.rig.keySet()) model.getBone(name).ifPresent(b->
        {
            var turn=turns.get(name);var place=places.get(name);
            if (turn==null || place==null || name.equals("lance")) return;
            EvaRigTransforms.rotate(b,new Quaternionf(sample.rotations.get(name)).slerp(turn,over));
            var at=new Vector3f(sample.positions.get(name)).lerp(place,over);
            b.setPosX(-at.x*16);b.setPosY(at.y*16);b.setPosZ(at.z*16);
        });
        // The lance goes from where the action has it to where that stance has it in the model's own space. Turned
        // joint by joint under a hand that is itself turning, it swung up through thirty degrees on the way.
        var lance=model.getBone("lance").orElse(null);
        if (over>0 && heldLance!=null && lance!=null && lance.getParent()!=null)
        {
            var mine=sample.matrix("lance");
            var grip=mine.transformPosition(new Vector3f(EvaLanceDrawR66.MESH_GRIP)).lerp(heldLance.transformPosition(new Vector3f(EvaLanceDrawR66.MESH_GRIP)),over);
            var turn=mine.getNormalizedRotation(new Quaternionf()).slerp(heldLance.getNormalizedRotation(new Quaternionf()),over);
            float now=Mth.lerp(over,size,1);
            var local=EvaRigTransforms.model(lance.getParent()).invert().mul(new org.joml.Matrix4f().translation(grip).rotate(turn).scale(now)
                    .translate(new Vector3f(EvaLanceDrawR66.MESH_GRIP).negate()));
            var pivot=EvaRigTransforms.pivot(lance);
            var at=local.transformPosition(new Vector3f(pivot)).sub(pivot);
            EvaRigTransforms.rotate(lance,local.getUnnormalizedRotation(new Quaternionf()).normalize());
            lance.setPosX(-at.x*16);lance.setPosY(at.y*16);lance.setPosZ(at.z*16);
            lance.setScaleX(now);lance.setScaleY(now);lance.setScaleZ(now);
        }
        return writes;
    }

    private static void read(software.bernie.geckolib.cache.object.GeoBone bone,Map<String,Quaternionf> turns,Map<String,Vector3f> places)
    {
        turns.put(bone.getName(),new Quaternionf().rotationZYX(bone.getRotZ(),bone.getRotY(),bone.getRotX()));
        places.put(bone.getName(),new Vector3f(-bone.getPosX(),bone.getPosY(),bone.getPosZ()).div(16));
        for (var child : bone.getChildBones()) read(child,turns,places);
    }

    /**
     * The lance held, as the old lance stance has it, with what that stance lacks: the lance bone turned about
     * the rig's socket; standing, the feet on the floor that is under them, the hips come down for it and the
     * lance's point kept where it was; and the left hand on the shaft behind the right.
     */
    static void held(EvaUnit01Entity entity,BakedGeoModel model,float partial)
    {
        var lance=model.getBone("lance").orElse(null);
        if (lance==null) return;
        var pose=EvaBodyPose.neutralForTransportR32(entity);
        if (!pose.rig.containsKey("hand_l") || !pose.rig.containsKey("arm_l") || !pose.rig.containsKey("lance")) return;
        var socket=pose.rig.get("lance");
        lance.setPivotX(socket.pivot().x*16);lance.setPivotY(socket.pivot().y*16);lance.setPivotZ(socket.pivot().z*16);
        for (String name : pose.rig.keySet()) model.getBone(name).ifPresent(b->
        {
            pose.rotations.put(name,new Quaternionf().rotationZYX(b.getRotZ(),b.getRotY(),b.getRotX()));
            pose.positions.put(name,new Vector3f(-b.getPosX(),b.getPosY(),b.getPosZ()).div(16));
        });
        pose.dirty();
        var changed=new java.util.ArrayList<>(java.util.List.of("arm_l","forearm_l","hand_l"));
        // Standing, each foot set down on the floor that is under it. The stance was made on level ground, and
        // has the right foot up on its toes with the toes a block and a half under that ground; on the ramp down
        // from Heaven's Door, where the action leaves the Unit, the floor is four blocks higher under that foot
        // and as many lower under the other.
        double moved=Math.hypot(entity.getX()-entity.xo,entity.getZ()-entity.zo);
        float standing=(float)Math.max(0,1-moved*8);
        Stand stand=STANDS.computeIfAbsent(entity,ignored->new Stand());
        // Not standing with the lance until now (or the clock ran back): nothing to ease from.
        float now=entity.tickCount+partial;
        float ease=now-stand.last>3 || now<stand.last ? 1 : .2F;
        stand.last=now;
        if (standing<=0) stand.known[0]=stand.known[1]=false;
        if (pose.rig.containsKey("foot_l") && pose.rig.containsKey("foot_r") && pose.positions.containsKey("root"))
        {
            // What follows sets the feet and the hips where they have to be, whatever the layers before have done
            // with them this frame (the ground contact's pelvis spring is still swinging when a Unit has just
            // come to a stand: added to as an offset, its swing came through for a second and a half).
            var world=com.projectseele.entity.EvaRifleKinematics.world(entity,partial);
            var toPose=new org.joml.Matrix4f(world).invert();
            Vector3f[] ankles=new Vector3f[2];
            Quaternionf[] turns=new Quaternionf[2];
            for (int which=0;which<2;which++)
            {
                String foot=which==0 ? "foot_l" : "foot_r";
                var joint=pose.matrix(foot);
                var pivot=pose.rig.get(foot).pivot();
                var here=world.transformPosition(joint.transformPosition(new Vector3f(pivot)));
                var toes=world.transformDirection(joint.transformDirection(new Vector3f(0,0,-1))).normalize();
                // A foot stays where it was set down: the stance shifts its feet a little as it stands (a block or
                // so, sliding). It is set down afresh when the stance has taken it further than that.
                if (standing>0 && (!stand.known[which] || Math.hypot(here.x-stand.from[which][0],here.z-stand.from[which][1])>REPLANT))
                {
                    // (Drawn in toward the body where the floor under it is blocks above or below the Unit's own:
                    // set along the ramp's steps the stance's feet stand eight blocks of height apart.)
                    double[] spot=EvaLanceDrawR66.within(entity.level(),entity.position(),here.x,here.z);
                    stand.from[which][0]=here.x;
                    stand.from[which][1]=here.z;
                    stand.at[which][0]=spot[0];
                    stand.at[which][1]=spot[1];
                    stand.known[which]=true;
                }
                // How much of this the foot has taken up: eased in as the Unit comes to a stand, and out as it goes.
                stand.weight[which]+=((stand.known[which] ? standing : 0)-stand.weight[which])*ease;
                float weight=stand.weight[which];
                double x=stand.known[which] ? Mth.lerp(weight,here.x,stand.at[which][0]) : here.x;
                double z=stand.known[which] ? Mth.lerp(weight,here.z,stand.at[which][1]) : here.z;
                double y=here.y;
                float slope=0;
                var level=new net.minecraft.world.phys.Vec3(toes.x,0,toes.z);
                if (weight>0 && level.lengthSqr()>1e-6)
                {
                    if (toes.y<-.26F)
                    {
                        // Up on its toes (the stance's rear foot): the toes bear, and the foot keeps its own pitch.
                        // The forward part of the sole comes to the floor under it.
                        double best=Double.NaN;
                        for (float end=-TOE;end<=-TOE*.4F;end+=.1F) for (float across=-HALF;across<=HALF;across+=HALF)
                        {
                            var point=world.transformPosition(joint.transformPosition(new Vector3f(pivot).add(across,-SOLE,end)));
                            double under=EvaLanceDrawR66.floor(entity.level(),point.x+x-here.x,entity.getY()+6,point.z+z-here.z,18);
                            if (!Double.isNaN(under) && (Double.isNaN(best) || under-point.y>best)) best=under-point.y;
                        }
                        if (!Double.isNaN(best)) y=here.y+best*weight;
                    }
                    else
                    {
                        // Flat: the sole is laid on the floor under it, tipped to that floor's slope (the ramp's
                        // steps fall a block in three; left level it stood on its heel with its toes over the
                        // next steps down, or on one step's edge inside the others).
                        double[] seat=EvaLanceDrawR66.seat(entity.level(),x,z,level.normalize(),entity.getY()+6);
                        if (!Double.isNaN(seat[0]))
                        {
                            y=Mth.lerp(weight,here.y,seat[0]);
                            slope=Mth.clamp((float)seat[1],-SLOPE,SLOPE)*weight;
                        }
                    }
                }
                ankles[which]=toPose.transformPosition(new Vector3f((float)x,(float)y,(float)z));
                turns[which]=joint.getNormalizedRotation(new Quaternionf()).mul(new Quaternionf().rotationX(slope));
            }
            if (stand.weight[0]>.001F || stand.weight[1]>.001F)
            {
                // The hips come down as far as the legs need to reach those ankles, and no further: the stance's
                // forward leg is all but straight, and down the ramp its foot stands blocks lower than the other.
                float drop=0;
                for (int which=0;which<2;which++)
                {
                    String side=which==0 ? "l" : "r";
                    if (!pose.rig.containsKey("leg_"+side) || !pose.rig.containsKey("shin_"+side)) continue;
                    var hip=pose.rig.get("leg_"+side).pivot();
                    var knee=pose.rig.get("shin_"+side).pivot();
                    var bound=pose.rig.get("foot_"+side).pivot();
                    float reach=(hip.distance(knee)+knee.distance(bound))*.985F;
                    var from=pose.matrix("leg_"+side).transformPosition(new Vector3f(hip)).sub(ankles[which]);
                    float level=from.x*from.x+from.z*from.z;
                    drop=Math.max(drop,level<reach*reach ? from.y-(float)Math.sqrt(reach*reach-level) : EvaLanceDrawR66.HIPS_DOWN);
                }
                drop=Mth.clamp(drop,0,EvaLanceDrawR66.HIPS_DOWN/EvaScale.RENDER_SCALE);
                pose.positions.get("root").add(0,-drop,0);
                pose.dirty();
                changed.add("root");
                for (int which=0;which<2;which++)
                {
                    String side=which==0 ? "l" : "r";
                    com.projectseele.physics.AnatomicalLimbConstraints.reachFoot(pose,CombatBodyProfiles.get(entity),side,ankles[which],turns[which]);
                    changed.addAll(java.util.List.of("leg_"+side,"shin_"+side,"foot_"+side));
                }
                // The lance came down with the hips: its point is raised by as much, about the grip, so the fork
                // stays where the stance holds it (three blocks lower it is in the rail of the walkway by the lake).
                var held=pose.matrix("lance");
                var grip=held.transformPosition(new Vector3f(EvaLanceDrawR66.MESH_GRIP));
                var point=held.transformDirection(new Vector3f(0,-1,0)).normalize();
                var across=new Vector3f(point).cross(0,1,0);
                if (drop>.004F && socket.parent()!=null && across.lengthSquared()>1e-6F)
                {
                    var raise=new Quaternionf().rotationAxis(drop*EvaScale.RENDER_SCALE/(EvaLanceDrawR66.HELD-EvaLanceDrawR66.GRIP),across.normalize());
                    if (new Vector3f(point).rotate(raise).y<point.y) raise.conjugate();
                    var fitted=new org.joml.Matrix4f().translation(grip).rotate(raise.mul(held.getNormalizedRotation(new Quaternionf())))
                            .translate(new Vector3f(EvaLanceDrawR66.MESH_GRIP).negate());
                    var local=pose.matrix(socket.parent()).invert().mul(fitted);
                    pose.rotations.put("lance",local.getNormalizedRotation(new Quaternionf()));
                    pose.positions.put("lance",local.transformPosition(new Vector3f(socket.pivot())).sub(socket.pivot()));
                    pose.dirty();
                    changed.add("lance");
                }
            }
        }
        // The left hand: in the stance it is eleven blocks off the shaft. It takes the butt, behind the right hand
        // (before the right hand the shaft is out of its reach).
        var shaft=pose.matrix("lance");
        var along=shaft.transformDirection(new Vector3f(0,-1,0)).normalize();
        var on=shaft.transformPosition(new Vector3f(EvaLanceDrawR66.MESH_GRIP)).fma((EvaLanceDrawR66.REAR-EvaLanceDrawR66.GRIP)/EvaScale.RENDER_SCALE,along);
        var over=new Vector3f(0,1,0);
        over.fma(-over.dot(along),along).normalize();
        EvaLanceDrawR66.fist(pose,CombatBodyProfiles.get(entity),"l",on,along,over,EvaLanceDrawR66.thick(EvaLanceDrawR66.REAR,1),0,1);
        for (String name : changed) model.getBone(name).ifPresent(b->
        {
            EvaRigTransforms.rotate(b,pose.rotations.get(name));
            var at=pose.positions.get(name);
            b.setPosX(-at.x*16);b.setPosY(at.y*16);b.setPosZ(at.z*16);
        });
    }

    private EvaLanceRigR66() {}
}
