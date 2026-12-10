package com.projectseele.client.render;

import com.projectseele.entity.EvaScale;
import com.projectseele.entity.EvaUnit01Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import java.util.Map;
import java.util.WeakHashMap;

/** The final torso palette owns the cable plug, including crouch and prone. */
final class EvaPowerAttachmentR25
{
    /** {@code origin} and {@code yaw}: where the Unit stood and faced when the frame was taken. */
    record Frame(Vec3 mount,Vec3 socket,Vec3 right,Vec3 up,Vec3 rear,Vec3 cableDirection,long tick,Vec3 origin,float yaw)
    {
        /** The same frame carried along with the Unit: moved by its position change and turned by its yaw change. */
        Frame moved(Vec3 at,float facing,long now)
        {
            double a=Math.toRadians(yaw-facing),c=Math.cos(a),s=Math.sin(a);
            return new Frame(point(mount,at,c,s),point(socket,at,c,s),turn(right,c,s),turn(up,c,s),turn(rear,c,s),
                    turn(cableDirection,c,s),now,at,facing);
        }
        private Vec3 point(Vec3 p,Vec3 at,double c,double s)
        {
            Vec3 r=turn(p.subtract(origin),c,s);
            return at.add(r);
        }
        private static Vec3 turn(Vec3 v,double c,double s)
        {
            return new Vec3(v.x*c+v.z*s,v.y,-v.x*s+v.z*c);
        }
    }
    private static final Map<EvaUnit01Entity,Frame> FRAMES=new WeakHashMap<>();
    private static Vec3 point(Matrix4f m,double y,double z)
    {
        var p=m.transformPosition(new Vector3f(0,(float)(y/EvaScale.RENDER_SCALE),(float)(z/EvaScale.RENDER_SCALE)));
        return new Vec3(p.x,p.y,p.z);
    }
    private static Vec3 axis(Matrix4f m,float x,float y,float z)
    {var p=m.transformDirection(new Vector3f(x,y,z)).normalize();return new Vec3(p.x,p.y,p.z);}
    private static float facing(EvaUnit01Entity eva,float partial)
    {return Mth.rotLerp(partial,eva.yBodyRotO,eva.yBodyRot);}
    static void capture(EvaUnit01Entity eva,BakedGeoModel model,Matrix4f root,float partial)
    {
        if(root==null)return;var torso=model.getBone("torso_upper").orElse(null);if(torso==null)return;
        var m=new Matrix4f(root).mul(EvaRigTransforms.model(torso));
        var fitted=com.projectseele.entity.EvaPowerPortsR48.of(eva);
        long now=com.projectseele.entity.FirstBattleSignals.clientFrameTime();
        Vec3 origin=eva.getPosition(partial);float yaw=facing(eva,partial);
        if(fitted!=null)
        {
            var direction=fitted.cableDirection();
            FRAMES.put(eva,new Frame(new Vec3(m.transformPosition(fitted.mountPixels().scale(1D/16).toVector3f())),
                    new Vec3(m.transformPosition(fitted.cableTailPixels().scale(1D/16).toVector3f())),
                    axis(m,1,0,0),axis(m,0,1,0),axis(m,0,0,1),axis(m,(float)direction.x,(float)direction.y,(float)direction.z),now,origin,yaw));
            return;
        }
        FRAMES.put(eva,new Frame(point(m,EvaScale.UMBILICAL_MOUNT_HEIGHT,eva.powerMountRearOffset()),
                point(m,EvaScale.UMBILICAL_SOCKET_HEIGHT,eva.powerSocketRearOffset()),
                axis(m,1,0,0),axis(m,0,1,0),axis(m,0,0,1),axis(m,0,0,1),now,origin,yaw));
    }
    /**
     * The plug's frame this frame. A Unit not drawn this frame (off screen while its cable is on screen) reuses its
     * last drawn frame carried along with it; a full pose sample per frame here cost more than drawing the cable.
     */
    static Frame frame(EvaUnit01Entity eva,float partial)
    {
        long now=com.projectseele.entity.FirstBattleSignals.clientFrameTime();
        var value=FRAMES.get(eva);if(value!=null&&value.tick()==now)return value;
        Vec3 at=eva.getPosition(partial);float yaw=facing(eva,partial);
        if(value!=null)
        {
            var moved=value.moved(at,yaw,now);
            FRAMES.put(eva,moved);
            return moved;
        }
        // Never drawn yet: the standing pose's plug, straight behind the back.
        Vec3 rear=eva.getRearDirection();
        return new Frame(at.add(0,EvaScale.UMBILICAL_MOUNT_HEIGHT,0).add(rear.scale(eva.powerMountRearOffset())),
                at.add(0,EvaScale.UMBILICAL_SOCKET_HEIGHT,0).add(rear.scale(eva.powerSocketRearOffset())),
                new Vec3(-rear.z,0,rear.x),new Vec3(0,1,0),rear,rear,now,at,yaw);
    }
    private EvaPowerAttachmentR25() {}
}
