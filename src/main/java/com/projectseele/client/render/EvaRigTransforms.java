package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Collections;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtils;

final class EvaRigTransforms
{
    static Vector3f pivot(GeoBone bone) { return new Vector3f(bone.getPivotX(),bone.getPivotY(),bone.getPivotZ()).div(16); }
    static Matrix4f model(GeoBone bone)
    {
        var chain=new ArrayList<GeoBone>();for(var b=bone;b!=null;b=b.getParent())chain.add(b);
        Collections.reverse(chain);var pose=new PoseStack();for(var b:chain)RenderUtils.prepMatrixForBone(pose,b);
        return new Matrix4f(pose.last().pose());
    }
    static Matrix4f model(GeoBone bone,GeoBone excludedAncestor)
    {
        var pose=new PoseStack();prepBelow(bone,excludedAncestor,pose);return new Matrix4f(pose.last().pose());
    }
    private static void prepBelow(GeoBone bone,GeoBone excludedAncestor,PoseStack pose)
    {
        if(bone==excludedAncestor)return;
        if(bone.getParent()!=null)prepBelow(bone.getParent(),excludedAncestor,pose);
        software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(pose,bone);
    }
    static Matrix4f parent(GeoBone bone,Matrix4f root) { return bone.getParent()==null?new Matrix4f(root):new Matrix4f(root).mul(model(bone.getParent())); }
    static Quaternionf rotation(Matrix4f matrix) { return matrix.getUnnormalizedRotation(new Quaternionf()).normalize(); }
    static void rotate(GeoBone bone,Quaternionf q)
    {
        var a=EvaMotionEngineV2.motionQuaternionToAuthoredEuler(q);bone.setRotX(a.x);bone.setRotY(a.y);bone.setRotZ(a.z);
    }
    static Vector3f point(GeoBone bone,Vector3f point,Matrix4f root) { return new Matrix4f(root).mul(model(bone)).transformPosition(new Vector3f(point)); }
    static Vector3f elbow(String side) { return new Vector3f(side.equals("l")?-23.489652F:23.489652F,123.435069F,7.737214F).div(16); }
    static Vector3f elbow(GeoBone lower,String side)
    {for(var child:lower.getChildBones())if(child.getName().equals("r30_elbow_socket_"+side))return pivot(child);return elbow(side);}
    static Vector3f knee(GeoBone lower)
    {for(var child:lower.getChildBones())if(child.getName().startsWith("r30_knee_socket_"))return pivot(child);return pivot(lower).add(0,11.4F/16,0);}
    static void hinge(GeoBone bone,Vector3f centre)
    {
        var delta=new Vector3f(centre).sub(pivot(bone));var q=new Quaternionf().rotationZYX(bone.getRotZ(),bone.getRotY(),bone.getRotX());
        var offset=new Vector3f(delta).sub(q.transform(new Vector3f(delta)));
        bone.setPosX(-offset.x*16);bone.setPosY(offset.y*16);bone.setPosZ(offset.z*16);
    }
    private static Matrix3f frame(Vector3f direction,Vector3f axis)
    {
        var y=new Vector3f(direction).normalize();var x=new Vector3f(axis).sub(new Vector3f(y).mul(axis.dot(y))).normalize();
        return new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,new Vector3f(x).cross(y));
    }
    private static void orient(GeoBone bone,Vector3f rest,Vector3f direction,Vector3f hingeAxis,Matrix4f root)
    {orient(bone,rest,direction,hingeAxis,new Vector3f(1,0,0),root);}
    private static void orient(GeoBone bone,Vector3f rest,Vector3f direction,Vector3f hingeAxis,Vector3f restAxis,Matrix4f root)
    {
        var q=new Quaternionf().setFromNormalized(frame(direction,hingeAxis).mul(frame(rest,restAxis).transpose()));
        rotate(bone,rotation(parent(bone,root)).invert().mul(q));
    }
    static double solveArm(GeoBone upper,GeoBone lower,GeoBone wrist,GeoBone hand,String side,
                           Vector3f target,Quaternionf handRotation,Vector3f pole,Matrix4f root)
    {
        boolean anatomical=lower.getChildBones().stream().anyMatch(b->b.getName().equals("r30_elbow_socket_"+side));
        return solveChain(upper,lower,wrist,hand,elbow(lower,side),target,handRotation,pole,root,anatomical);
    }
    private static final boolean WRIST_DIAG_R66=Boolean.getBoolean("projectseele.wristDiagR66");
    /**
     * Keeps a hand's turn within what a forearm and a wrist do, after its arm has been solved and posed: about the
     * forearm's length (the line from the elbow's hinge to the wrist) at most twistMost degrees either way, bent
     * off that line at most bendMost; past either the hand is turned back to the limit, the direction of its bend
     * kept. Of the turn about the forearm that is kept, the forearm itself takes forearmShare and the wrist the
     * rest, as a forearm turns along its length; the elbow's centre and the wrist's place stay where they are.
     * Near a half turn about the forearm there is no telling which way round the hand was asked to go, so there the
     * twist kept falls away to none (from 150 degrees), and it cannot swap sides from one frame to the next.
     */
    static void limitWrist(GeoBone lower,GeoBone hand,Vector3f centre,float twistMost,float forearmShare,float bendMost,Matrix4f root,String label)
    {
        var elbow=parent(lower,root).transformPosition(new Vector3f(centre));
        var axis=point(hand,pivot(hand),root).sub(elbow);
        if(axis.lengthSquared()<1e-8F)return;
        axis.normalize();
        var fore=rotation(new Matrix4f(root).mul(model(lower)));var held=rotation(new Matrix4f(root).mul(model(hand)));
        // The hand's turn from the forearm's, and the forearm's length, both in the forearm's own frame.
        var rel=new Quaternionf(fore).invert().mul(held);
        var along=new Quaternionf(fore).invert().transform(new Vector3f(axis));
        float d=rel.x*along.x+rel.y*along.y+rel.z*along.z;
        var twist=new Quaternionf(along.x*d,along.y*d,along.z*d,rel.w);
        if(twist.lengthSquared()<1e-12F)twist.identity();else twist.normalize();
        var swing=new Quaternionf(rel).mul(new Quaternionf(twist).invert());
        if(swing.w<0)swing.set(-swing.x,-swing.y,-swing.z,-swing.w);
        float turned=2*(float)Math.atan2(along.x*twist.x+along.y*twist.y+along.z*twist.z,twist.w);
        if(turned>Math.PI)turned-=(float)(2*Math.PI);
        if(turned<-Math.PI)turned+=(float)(2*Math.PI);
        float bent=2*(float)Math.acos(Math.min(1F,swing.w));
        float tMost=(float)Math.toRadians(twistMost),bMost=(float)Math.toRadians(bendMost);
        float sure=Math.min(1,Math.max(0,((float)Math.PI-Math.abs(turned))/(float)Math.toRadians(30)));sure=sure*sure*(3-2*sure);
        float keptTurn=Math.max(-tMost,Math.min(tMost,turned))*sure,keptBend=Math.min(bent,bMost);
        if(WRIST_DIAG_R66)com.projectseele.ProjectSeele.LOGGER.info("R66WRIST {} asked twist {} bend {} kept twist {} bend {}",label,
                Math.round(Math.toDegrees(turned)),Math.round(Math.toDegrees(bent)),Math.round(Math.toDegrees(keptTurn)),Math.round(Math.toDegrees(keptBend)));
        if(Math.abs(keptTurn-turned)<1e-4F&&keptBend>=bent-1e-4F&&forearmShare<=0)return;
        var keptSwing=bent<1e-5F?new Quaternionf():new Quaternionf().slerp(swing,keptBend/bent);
        var kept=new Quaternionf(fore).mul(keptSwing).mul(new Quaternionf().rotationAxis(keptTurn,along.x,along.y,along.z)).normalize();
        if(forearmShare>0)
        {
            var rolled=new Quaternionf(fore).mul(new Quaternionf().rotationAxis(keptTurn*forearmShare,along.x,along.y,along.z)).normalize();
            rotate(lower,rotation(parent(lower,root)).invert().mul(rolled));
            hinge(lower,centre);
        }
        rotate(hand,rotation(parent(hand,root)).invert().mul(kept));
    }
    static double solveLeg(GeoBone upper,GeoBone lower,GeoBone ankle,GeoBone foot,Vector3f target,Quaternionf rotation,Vector3f pole,Matrix4f root)
    {
        return solveChain(upper,lower,ankle,foot,knee(lower),target,rotation,pole,root);
    }
    /**
     * {@link #solveLeg} faded in by {@code weight}. The solver rebuilds the
     * thigh twist and the ankle from scratch, so switching it on for a tiny
     * correction turned the leg several degrees within one frame; below full
     * weight the chain blends from its incoming pose instead.
     */
    static void solveLegFaded(GeoBone upper,GeoBone lower,GeoBone ankle,GeoBone foot,Vector3f target,Quaternionf rotation,Vector3f pole,Matrix4f root,float weight)
    {
        if(weight<=0)return;
        GeoBone[] chain={upper,lower,ankle,foot};
        Quaternionf[] rotations=new Quaternionf[4];Vector3f[] positions=new Vector3f[4];
        for(int i=0;i<4;i++)
        {
            rotations[i]=new Quaternionf().rotationZYX(chain[i].getRotZ(),chain[i].getRotY(),chain[i].getRotX());
            positions[i]=new Vector3f(chain[i].getPosX(),chain[i].getPosY(),chain[i].getPosZ());
        }
        solveLeg(upper,lower,ankle,foot,target,rotation,pole,root);
        if(weight>=1)return;
        for(int i=0;i<4;i++)
        {
            var solved=new Quaternionf().rotationZYX(chain[i].getRotZ(),chain[i].getRotY(),chain[i].getRotX());
            rotate(chain[i],rotations[i].slerp(solved,weight));
            var p=positions[i];
            chain[i].setPosX(p.x+(chain[i].getPosX()-p.x)*weight);
            chain[i].setPosY(p.y+(chain[i].getPosY()-p.y)*weight);
            chain[i].setPosZ(p.z+(chain[i].getPosZ()-p.z)*weight);
        }
    }
    /** A leg's pole closer than this share of its length to the hip-to-ankle line says nothing about the knee. */
    private static final float KNEE_PLANE_OFF=.25F;
    static double solveGenericArm(GeoBone upper,GeoBone lower,GeoBone hand,Vector3f target,Quaternionf rotation,Vector3f pole,Matrix4f root)
    {return solveChain(upper,lower,hand,hand,pivot(lower),target,rotation,pole,root);}
    private static double solveChain(GeoBone upper,GeoBone lower,GeoBone wrist,GeoBone hand,Vector3f centre,Vector3f target,Quaternionf handRotation,Vector3f pole,Matrix4f root)
    {return solveChain(upper,lower,wrist,hand,centre,target,handRotation,pole,root,false);}
    private static double solveChain(GeoBone upper,GeoBone lower,GeoBone wrist,GeoBone hand,Vector3f centre,Vector3f target,Quaternionf handRotation,Vector3f pole,Matrix4f root,boolean anatomical)
    {
        var shoulder=point(upper,pivot(upper),root);
        float scale=root.getScale(new Vector3f()).y;var u=new Vector3f(centre).sub(pivot(upper));var v=pivot(hand).sub(centre);
        float a=u.length()*scale,b=v.length()*scale;var direction=new Vector3f(target).sub(shoulder);float length=direction.length();
        if(length<1e-6F)direction.set(0,-1,0);else direction.div(length);
        float distance=Math.max(Math.abs(a-b)+.001F,Math.min(a+b-.001F,length));
        float along=(a*a-b*b+distance*distance)/(2*distance),height=(float)Math.sqrt(Math.max(0,a*a-along*along));
        var bend=new Vector3f(pole).sub(new Vector3f(direction).mul(pole.dot(direction)));
        // A leg nearly straight along its solve has no knee plane of its own: a pole read off it is
        // mostly noise, and the solver folded the knee backwards and twisted the thigh to match.
        // Close to the line the toes decide, the way a knee bends over its foot.
        if(upper.getName().startsWith("leg_"))
        {
            float off=bend.length()/Math.max(pole.length(),1e-5F);
            var toes=handRotation.transform(new Vector3f(0,0,-1)).add(0,.5F,0);toes.fma(-toes.dot(direction),direction);
            if(off<KNEE_PLANE_OFF&&toes.lengthSquared()>1e-6F)
            {
                float t=off/KNEE_PLANE_OFF;t=t*t*(3-2*t);toes.normalize();
                if(bend.lengthSquared()>1e-12F)bend.normalize().mul(t).fma(1-t,toes);else bend.set(toes);
            }
        }
        if(bend.lengthSquared()<1e-8F)bend.set(0,0,1).sub(new Vector3f(direction).mul(direction.z));
        bend.normalize();var joint=new Vector3f(shoulder).fma(along,direction).fma(height,bend);
        var du=new Vector3f(joint).sub(shoulder);var dl=new Vector3f(target).sub(joint);var axis=new Vector3f(du).cross(dl);
        if(axis.lengthSquared()<1e-8F)axis.set(du).cross(bend);
        axis.normalize();Vector3f restAxis=new Vector3f(1,0,0);
        if(anatomical)
        {
            // The UN bind elbow bends in its measured XY plane, whose normal
            // is Z, unlike the older rig's X-axis elbow. Using dot(axis, X)
            // there is mathematically zero: a two-degree dormant torso tilt
            // flips its floating-point sign and spins both arms by 180 degrees.
            restAxis.set(u).cross(v);
            if(restAxis.lengthSquared()<1e-8F)restAxis.set(u).cross(new Vector3f(0,0,1));
            restAxis.normalize();
        }
        if(anatomical)
        {
            var localSide=rotation(new Matrix4f(root).mul(model(upper))).transform(new Vector3f(restAxis));if(axis.dot(localSide)<0)axis.negate();
        }
        else
        {
            // Roll the limb by anatomy, never by the incoming pose: the rest frame's x-cross-limb side is
            // the front of the thigh/upper arm. A kneecap faces the way the knee bends out; an elbow's
            // front faces away from it (the point is behind). Keeping the incoming axis sign instead let
            // an already-twisted limb stay turned back to front.
            // The hinge is the normal of the plane the solve chose. Read off the two bones, its sign
            // turned over once the joint folded so far that the upper bone pointed past the target,
            // and a foot drawn up onto a high step rolled the thigh half a turn for two frames.
            boolean leg=upper.getName().startsWith("leg_");
            axis.set(direction).cross(bend).normalize();
            if(!leg)axis.negate();
        }
        for(var bone:new GeoBone[]{lower,wrist,hand}){bone.setPosX(0);bone.setPosY(0);bone.setPosZ(0);}
        wrist.setRotX(0);wrist.setRotY(0);wrist.setRotZ(0);
        orient(upper,u,du,axis,restAxis,root);var actual=parent(lower,root).transformPosition(new Vector3f(centre));
        orient(lower,v,new Vector3f(target).sub(actual),axis,restAxis,root);hinge(lower,centre);
        rotate(hand,rotation(parent(hand,root)).invert().mul(handRotation));
        return point(hand,pivot(hand),root).distance(target);
    }
}
