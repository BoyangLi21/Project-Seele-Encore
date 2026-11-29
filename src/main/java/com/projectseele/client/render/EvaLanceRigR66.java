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
        /**
         * How far its feet, and its hips, are set up or down for the floor under the feet (blocks; left, right,
         * hips), and how far each sole is tipped to that floor's slope (radians; left, right): eased.
         */
        final float[] set=new float[5];
        /** Each foot (left, right): whether it is set down, where its ankle was then (x, z), and the floor under its toe and heel there. */
        final boolean[] known=new boolean[2];
        final double[][] at=new double[2][2],under=new double[2][2];
    }
    private static final Map<EvaUnit01Entity,Stand> STANDS=new java.util.WeakHashMap<>();
    /** The most the hips come down for a foot whose floor is lower (blocks), and the most a sole is tipped to its floor (radians). */
    private static final float HIPS_DOWN=4,SLOPE=.45F;
    /** The sole under the ankle, and its toe and heel from it (model units; measured on Unit-01's rig). */
    private static final float SOLE=5.8F/EvaScale.RENDER_SCALE,TOE=5.7F/EvaScale.RENDER_SCALE,HEEL=5.3F/EvaScale.RENDER_SCALE;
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
        // has the right foot up on its toes with the toes a block and a half under that ground; on the sill inside
        // Heaven's Door, where the action leaves the Unit, the floor is a block higher under that foot and two to
        // five lower under the other, down the ramp's steps.
        double moved=Math.hypot(entity.getX()-entity.xo,entity.getZ()-entity.zo);
        float standing=(float)Math.max(0,1-moved*8);
        Stand stand=STANDS.computeIfAbsent(entity,ignored->new Stand());
        float[] set=stand.set;
        if (standing<=0) stand.known[0]=stand.known[1]=false;
        if (pose.rig.containsKey("foot_l") && pose.rig.containsKey("foot_r") && pose.positions.containsKey("root"))
        {
            var world=com.projectseele.entity.EvaRifleKinematics.world(entity,partial);
            float[] want=new float[2];
            Vector3f[] ankles=new Vector3f[2];
            Quaternionf[] turns=new Quaternionf[2];
            for (int which=0;which<2;which++)
            {
                String foot=which==0 ? "foot_l" : "foot_r";
                var joint=pose.matrix(foot);
                var pivot=pose.rig.get(foot).pivot();
                ankles[which]=joint.transformPosition(new Vector3f(pivot));
                float[] ends={-TOE,HEEL};
                double[] under=stand.under[which];
                // The floor under its toe and its heel is read where the foot is set down, and kept while it stays
                // within a block of there: the stance shifts its feet a little as it stands, and a toe crossing
                // the edge of a step of the ramp would otherwise send foot and hips a block up and down each time.
                var here=world.transformPosition(new Vector3f(ankles[which]));
                if (standing>0 && (!stand.known[which] || Math.hypot(here.x-stand.at[which][0],here.z-stand.at[which][1])>1))
                {
                    for (int end=0;end<2;end++)
                    {
                        var point=world.transformPosition(joint.transformPosition(new Vector3f(pivot).add(0,-SOLE,ends[end])));
                        under[end]=EvaLanceDrawR66.floor(entity.level(),point.x,entity.getY()+4,point.z);
                    }
                    stand.at[which][0]=here.x;
                    stand.at[which][1]=here.z;
                    stand.known[which]=true;
                }
                // The sole is tipped to the floor's own slope from under its heel to under its toe (the ramp's steps
                // fall a block in three; a foot left level stands on its heel there with its toes over the next
                // steps down). Then, how far the tipped sole's toe and heel are from the floor under each: the foot
                // comes down, or up, by the lesser distance (the greater rise).
                float slope=standing<=0 || Double.isNaN(under[0]) || Double.isNaN(under[1]) ? 0
                        : Mth.clamp((float)Math.atan2(under[0]-under[1],(TOE+HEEL)*EvaScale.RENDER_SCALE),-SLOPE,SLOPE)*standing;
                set[3+which]+=(slope-set[3+which])*.2F;
                var tipped=new Quaternionf().rotationX(set[3+which]);
                double lift=Double.NaN;
                if (standing>0) for (int end=0;end<2;end++)
                {
                    var point=world.transformPosition(joint.transformPosition(new Vector3f(0,-SOLE,ends[end]).rotate(tipped).add(pivot)));
                    if (!Double.isNaN(under[end]) && (Double.isNaN(lift) || under[end]-point.y>lift)) lift=under[end]-point.y;
                }
                // No lower than the hips come down for it: out of the leg's reach the foot would be drawn in under the
                // body, onto another step of the ramp, and from there sent back.
                want[which]=Double.isNaN(lift) ? 0 : Math.max((float)lift,-HIPS_DOWN)*standing;
                turns[which]=joint.getNormalizedRotation(new Quaternionf()).mul(tipped);
            }
            // The hips come down with the lower foot: the stance's forward leg is all but straight, and reaches
            // no further down by itself. Eased, all of it, from frame to frame.
            float hips=Mth.clamp(Math.min(want[0],want[1]),-HIPS_DOWN,0);
            set[2]+=(hips-set[2])*.2F;
            for (int which=0;which<2;which++) set[which]+=(want[which]-set[which])*.2F;
            if (Math.abs(set[0])>=.02F || Math.abs(set[1])>=.02F || Math.abs(set[2])>=.02F || Math.abs(set[3])>=.005F || Math.abs(set[4])>=.005F)
            {
                pose.positions.get("root").add(0,set[2]/EvaScale.RENDER_SCALE,0);
                pose.dirty();
                changed.add("root");
                for (int which=0;which<2;which++)
                {
                    String side=which==0 ? "l" : "r";
                    com.projectseele.physics.AnatomicalLimbConstraints.reachFoot(pose,CombatBodyProfiles.get(entity),side,
                            new Vector3f(ankles[which]).add(0,set[which]/EvaScale.RENDER_SCALE,0),turns[which]);
                    changed.addAll(java.util.List.of("leg_"+side,"shin_"+side,"foot_"+side));
                }
                // The lance came down with the hips: its point is raised by as much, about the grip, so the fork
                // stays where the stance holds it (three blocks lower it is in the rail of the walkway by the lake).
                var held=pose.matrix("lance");
                var grip=held.transformPosition(new Vector3f(EvaLanceDrawR66.MESH_GRIP));
                var point=held.transformDirection(new Vector3f(0,-1,0)).normalize();
                var across=new Vector3f(point).cross(0,1,0);
                if (set[2]<-.02F && socket.parent()!=null && across.lengthSquared()>1e-6F)
                {
                    var raise=new Quaternionf().rotationAxis(-set[2]/(EvaLanceDrawR66.HELD-EvaLanceDrawR66.GRIP),across.normalize());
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
