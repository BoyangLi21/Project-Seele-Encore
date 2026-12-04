package com.projectseele.client.render;

import com.projectseele.client.AircraftRenderClockR21;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.HashMap;
import java.util.Map;
import java.util.function.DoublePredicate;

/**
 * R64 (M3): the arms of a Unit of the planted model keep out of walls.
 * <p>
 * The Unit's box is 17 blocks across and its hands hang and swing 11 to 14 blocks from its axis: a body walking
 * with its box against a building had the arm on that side inside the building, to the elbow at the reach of its
 * swing. Nothing in the pose looked at blocks beside the body (the wall stance looks ahead only).
 * <p>
 * Each frame, after the feet have been set: a hand whose place is taken by a block is drawn in, as far as it must
 * go to be clear, and the arm is solved to it with the elbow kept where it pointed. The draw is taken up quickly and
 * let go slowly, so an arm swinging past a wall is held in and not flicked. What the Unit walks through (fences,
 * panes, trees) does not move an arm.
 * <p>
 * R66 (the owner, 2026-12-03: weapons and arms went into buildings; a blow that meets one is to be stopped there
 * with sparks, and the arms drawn in to keep clear, standing with a weapon too, as an EVA would and not huddled up).
 * Tokyo-3's streets are 21 to 23 blocks across. Now in every pose whose arms are the body's own (runs):
 * <ul>
 * <li>a hand in a wall is drawn toward a place before its own hip at the belly (TUCK_*), the elbow at the side and
 * the forearm forward. R64 drew it toward the body's axis at the hand's own height, through the thigh;</li>
 * <li>a weapon in a wall is raised about its hand toward upright, the muzzle or the point up as a man carries a rifle
 * through a doorway, and drawn in with the hand where that is not enough. The other hand, where it is on the weapon
 * (the rifle's, the lance's, the cannon's), goes with it;</li>
 * <li>in a blow the fist or the weapon stops where it meets the wall, held back toward its shoulder (a weapon is
 * raised only where that is not enough); sparks fly from the place with the sound of a hit, and the arm goes back to
 * the blow's own path as the blow draws back.</li>
 * </ul>
 * Ground lower than a kerb over the feet is floor and not wall: a hand set down on the ground stays.
 */
final class EvaArmWallR64
{
    /** -Dprojectseele.armWallR64=false: the arms are left as the clips have them (the witness still says how far in they are). */
    private static final boolean ON=!"false".equals(System.getProperty("projectseele.armWallR64"));
    /** R66: -Dprojectseele.armWallR66=false: the planted walk's arms only, as in R64. */
    private static final boolean EVERY_POSE=!"false".equals(System.getProperty("projectseele.armWallR66"));
    /** Half the side of the box about a hand that must be clear (blocks), and the share of the way further a hand is drawn. */
    private static final float PROBE=1.4F,CLEAR=.04F;
    /** Seconds over which the draw is taken up and let go; in a blow it is let go as the arm comes back. */
    private static final double IN=.045,OUT=.35,OUT_BLOW=.12;
    /** Where a hand is drawn in to (blocks): ahead of the body's axis, out to its own side, over the pelvis. */
    private static final float TUCK_FRONT=6.5F,TUCK_SIDE=4.5F,TUCK_BELLY=3F;
    /** The most of the way to its shoulder a hand in a blow is held back. */
    private static final float BLOW_MOST=.85F;
    /** Ground lower than this over the feet is floor. */
    private static final float KERB=2.6F;
    /** A weapon's probes: half their side, a share of its thickness within these (blocks); how many along it at most. */
    private static final float WEAPON_SHARE=.6F,WEAPON_LEAST=.6F,WEAPON_MOST=2F;
    private static final int WEAPON_STATIONS=12;
    /** The other hand within this of a weapon (blocks, past its thickness) holds it. */
    private static final float GRIP=3F;
    /** The most a weapon is raised: this share of the way to upright; and the share of a raise further it is taken. */
    private static final float RAISE_MOST=.95F,RAISE_CLEAR=.03F;
    /** The least time between two showers of sparks from one Unit (nanoseconds). */
    private static final long SPARK_GAP=250_000_000L;

    private static final class State{final float[] draw=new float[2];final boolean[] met=new boolean[2];float raise;long frame,sparked;}
    private static final Map<Integer,State> STATES=new HashMap<>();
    /** By mesh and part: the ends of the part's length in the model and its half thickness; empty for a part with none. */
    private static final Map<String,float[]> LENGTHS=new HashMap<>();

    private EvaArmWallR64(){}

    /** R66: whether the arms are the body's own, in a pose the planted walk does not own. */
    static boolean runs(EvaUnit01Entity e)
    {
        return EVERY_POSE&&e.isPoweredOn()&&e.getActivationTicks()<=0&&!e.isNervLogisticsLocked()&&!e.isLaunchSequenceActive()
                &&!e.isFirstBattleActive()&&!e.isCrucified()&&!e.isBerserk()&&!e.isPilotProne()&&!e.hasActiveCarrierMotion()
                &&!e.fixedCannonOperatingR52()&&!e.isGrippingDogmaWall()
                &&!com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(e)&&!com.projectseele.entity.EvaShutdownR30.displayed(e)
                &&!com.projectseele.physics.CombatBodyDynamics.active(e)&&!com.projectseele.entity.EvaLanceDrawR66.active(e)
                &&!com.projectseele.entity.EvaClimbHandsR66.climbing(e)&&!com.projectseele.entity.EvaFieldActionsR45.active(e)
                &&!EvaRackReleaseR63.active(e);
    }

    /** A blow in hand: a punch, a cut, a thrust, a smash. */
    private static boolean blow(EvaUnit01Entity e,float partial)
    {
        return e.getOrdinaryAttackStage()>=0||e.isHeavyMotionActive()||e.getKnifeMotionType(partial)>=0
                ||com.projectseele.entity.EvaSwordActionsR45.active(e)||com.projectseele.entity.EvaGameplayMotionR32.activeSupportedPunchR64(e)
                ||com.projectseele.entity.EvaCombatR31.action(e)!=com.projectseele.entity.EvaCombatR31.NONE||e.hasLegacyStrikeForRender();
    }

    /** One hand, or a hand with its weapon and the other hand on that, moved as one. */
    private static final class Group
    {
        final EvaUnit01Entity eva;
        /** The leading hand, and the way it goes at the most. */
        final Vector3f grip,path;
        /** The other hand on the weapon (or null); the weapon's ends (or null) and its probes' half side. */
        Vector3f other,wa,wb;float half;
        /** What a raise turns about (null: no raise) and the most it turns (radians). */
        Vector3f axis;float raiseMost;
        Group(EvaUnit01Entity eva,Vector3f grip,Vector3f goal){this.eva=eva;this.grip=grip;this.path=new Vector3f(goal).sub(grip);}
        Quaternionf turn(float raise){return axis==null||raise<=0?new Quaternionf():new Quaternionf().rotateAxis(raise,axis.x,axis.y,axis.z);}
        /** Where a point of the group goes, drawn by f of the way and turned about the leading hand. */
        Vector3f place(Vector3f p,float f,Quaternionf q){return q.transform(new Vector3f(p).sub(grip)).add(grip).fma(f,path);}
        boolean hands(float f,float raise)
        {
            var q=turn(raise);
            return blocked(eva,place(grip,f,q),PROBE)||other!=null&&blocked(eva,place(other,f,q),PROBE);
        }
        int stations(){return wa==null?0:Mth.clamp((int)Math.ceil(wa.distance(wb)/(2*half)),2,WEAPON_STATIONS);}
        Vector3f station(int k){return new Vector3f(wa).lerp(wb,k/(stations()-1F));}
        boolean weapon(float f,float raise)
        {
            var q=turn(raise);
            for(int k=0,n=stations();k<n;k++)if(blocked(eva,place(station(k),f,q),half))return true;
            return false;
        }
        boolean clear(float f,float raise){return !hands(f,raise)&&(wa==null||!weapon(f,raise));}
        /** The first place in a wall in the pose as it came, or null. */
        Vector3f met()
        {
            if(blocked(eva,grip,PROBE))return grip;
            if(other!=null&&blocked(eva,other,PROBE))return other;
            for(int k=0,n=stations();k<n;k++){var p=station(k);if(blocked(eva,p,half))return p;}
            return null;
        }
    }

    /** The least x in [from, to] at which clear holds, by halves; NaN where it does not hold at to. */
    private static float least(DoublePredicate clear,float from,float to)
    {
        if(clear.test(from))return from;
        if(!clear.test(to))return Float.NaN;
        float low=from,high=to;
        for(int k=0;k<7;k++){float mid=(low+high)*.5F;if(clear.test(mid))high=mid;else low=mid;}
        return high;
    }

    static void apply(EvaUnit01Entity eva,BakedGeoModel model,Matrix4f root,float partial)
    {
        if(STATES.size()>64)STATES.clear();
        State s=STATES.computeIfAbsent(eva.getId(),k->new State());
        long now=AircraftRenderClockR21.frameNanos();
        // The same frame drawn again (the shadow pass): as it was, with no time gone.
        double dt=s.frame==0?0:Math.min(.1,Math.max(0,(now-s.frame)/1e9));
        s.frame=now;
        String[] sides={"l","r"};
        GeoBone[] upper=new GeoBone[2],lower=new GeoBone[2],wrist=new GeoBone[2],hand=new GeoBone[2];
        for(int i=0;i<2;i++)
        {
            upper[i]=model.getBone("arm_"+sides[i]).orElse(null);lower[i]=model.getBone("forearm_"+sides[i]).orElse(null);
            wrist[i]=model.getBone("wrist_"+sides[i]).orElse(null);hand[i]=model.getBone("hand_"+sides[i]).orElse(null);
            if(upper[i]==null||lower[i]==null||wrist[i]==null||hand[i]==null)return;
        }
        Vector3f origin=root.transformPosition(new Vector3f());
        Vector3f[] at=new Vector3f[2],shoulder=new Vector3f[2];
        for(int i=0;i<2;i++)
        {
            at[i]=EvaRigTransforms.point(hand[i],EvaRigTransforms.pivot(hand[i]),root);
            shoulder[i]=EvaRigTransforms.point(upper[i],EvaRigTransforms.pivot(upper[i]),root);
        }
        float yaw=Mth.rotLerp(partial,eva.yBodyRotO,eva.yBodyRot)*Mth.DEG_TO_RAD;
        Vector3f forward=new Vector3f(-Mth.sin(yaw),0,Mth.cos(yaw));
        float belly=model.getBone("torso_lower").map(b->EvaRigTransforms.point(b,EvaRigTransforms.pivot(b),root).y)
                .orElse(origin.y+eva.getBbHeight()*.5F)+TUCK_BELLY;
        boolean blow=blow(eva,partial);
        float scale=new Vector3f(root.m00(),root.m01(),root.m02()).length();

        // The weapon drawn in a hand, if any.
        GeoBone weapon=null;int armed=-1;float[] length=null;
        for(String name:new String[]{"lance","cannon","knife"})
        {
            var bone=model.getBone(name).orElse(null);
            if(bone==null||bone.isHidden())continue;
            var mesh=EvaUnit01Renderer.heldMeshR66(eva,name);
            float[] l=mesh==null?null:length(mesh,name);
            if(l==null)continue;
            int side=-1;
            for(var b=bone.getParent();b!=null&&side<0;b=b.getParent())side=b.getName().equals("hand_l")?0:b.getName().equals("hand_r")?1:-1;
            if(side<0)continue;
            weapon=bone;armed=side;length=l;break;
        }

        Vector3f[] goals=new Vector3f[2];
        for(int i=0;i<2;i++)
        {
            if(blow){goals[i]=new Vector3f(at[i]).lerp(shoulder[i],BLOW_MOST);continue;}
            var out=new Vector3f(shoulder[i]).sub(shoulder[1-i]);out.y=0;
            if(out.lengthSquared()>1e-6F)out.normalize();
            goals[i]=new Vector3f(origin.x,Math.max(at[i].y,belly),origin.z).fma(TUCK_FRONT,forward).fma(TUCK_SIDE,out);
        }
        Group[] groups=new Group[2];
        if(weapon!=null)
        {
            var g=new Group(eva,at[armed],goals[armed]);
            g.wa=EvaRigTransforms.point(weapon,new Vector3f(length[0],length[1],length[2]),root);
            g.wb=EvaRigTransforms.point(weapon,new Vector3f(length[3],length[4],length[5]),root);
            float thick=length[6]*scale;
            g.half=Mth.clamp(thick*WEAPON_SHARE,WEAPON_LEAST,WEAPON_MOST);
            int o=1-armed;
            if(distance(at[o],g.wa,g.wb)<thick+GRIP)g.other=at[o];
            var far=g.wa.distanceSquared(g.grip)>=g.wb.distanceSquared(g.grip)?g.wa:g.wb;
            var along=new Vector3f(far).sub(g.grip);
            if(along.lengthSquared()>1e-4F)
            {
                along.normalize();
                // Toward upright: up, unless it points well down already.
                var upright=new Vector3f(0,along.y>=-.5F?1:-1,0);
                var axis=new Vector3f(along).cross(upright);
                if(axis.lengthSquared()>1e-6F){g.axis=axis.normalize();g.raiseMost=RAISE_MOST*(float)Math.acos(Mth.clamp(along.dot(upright),-1,1));}
            }
            groups[armed]=g;
            if(g.other==null)groups[o]=new Group(eva,at[o],goals[o]);
        }
        else for(int i=0;i<2;i++)groups[i]=new Group(eva,at[i],goals[i]);
        if(weapon==null&&dt>0)s.raise=0;

        double[] witness=EvaPlantedGaitR64.LAST.get(eva.getId());
        boolean sparked=false;
        for(int i=0;i<2;i++)
        {
            final Group g=groups[i];
            if(g==null)
            {
                // The other hand on the weapon, moved with it.
                if(dt>0)s.draw[i]=0;
                s.met[i]=false;
                continue;
            }
            float f=least(x->!g.hands((float)x,0),0,1);
            if(Float.isNaN(f))f=1;
            float raise=0;
            if(g.wa!=null&&g.weapon(f,0))
            {
                final float f0=f;
                if(blow)
                {
                    // Held back first; raised only where that is not enough.
                    float back=least(x->g.clear((float)x,0),f0,1);
                    if(!Float.isNaN(back))f=back;
                    else
                    {
                        f=1;
                        float up=least(x->g.clear(1,(float)x*g.raiseMost),0,1);
                        raise=(Float.isNaN(up)?1:up)*g.raiseMost;
                    }
                }
                else
                {
                    float up=least(x->g.clear(f0,(float)x*g.raiseMost),0,1);
                    if(!Float.isNaN(up))raise=up*g.raiseMost;
                    else
                    {
                        raise=g.raiseMost;
                        final float r0=raise;
                        float in=least(x->g.clear((float)x,r0),f0,1);
                        f=Float.isNaN(in)?1:in;
                    }
                }
            }
            if(f>0)f=Math.min(1,f+CLEAR);
            if(raise>0)raise=Math.min(g.raiseMost,raise+RAISE_CLEAR*g.raiseMost);
            boolean touching=f>0||raise>0;
            if(dt>0)
            {
                if(blow&&f>s.draw[i])s.draw[i]=f;
                else s.draw[i]+=(f-s.draw[i])*(float)(1-Math.exp(-dt/(f>s.draw[i]?IN:blow?OUT_BLOW:OUT)));
                if(g.wa!=null)
                {
                    if(blow&&raise>s.raise)s.raise=raise;
                    else s.raise+=(raise-s.raise)*(float)(1-Math.exp(-dt/(raise>s.raise?IN:blow?OUT_BLOW:OUT)));
                }
                // Sparks where a blow comes to the wall: once as it meets it, not for as long as it stays.
                if(blow&&touching&&!s.met[i]&&!sparked&&now-s.sparked>SPARK_GAP)
                {
                    var met=g.met();
                    if(met!=null)
                    {
                        // Out of the wall: level, from the body's axis toward where it was met (the way the arm is
                        // held back goes to the shoulder, mostly up, and sprayed the sparks down along the wall).
                        var cleared=g.place(met,f,g.turn(raise));
                        var into=new Vector3f(met.x-origin.x,0,met.z-origin.z);
                        if(into.lengthSquared()<1e-6F)into.set(forward);
                        into.normalize();
                        boolean handMet=met==g.grip||met==g.other;
                        spark(eva,cleared.fma((handMet?PROBE:g.half)*.9F,into),into,!handMet);
                        s.sparked=now;sparked=true;
                    }
                }
                s.met[i]=blow&&touching;
            }
            if(witness!=null&&witness.length>=36)
            {
                witness[32+i]=f*g.path.length();witness[34+i]=blocked(eva,at[i],PROBE)?1:0;
                if(g.other!=null){witness[33-i]=witness[32+i];witness[35-i]=blocked(eva,at[1-i],PROBE)?1:0;}
            }
            if(DIAG_R66&&dt>0)toldR66(eva,i,blow,g,f,raise,s.draw[i],g.wa!=null?s.raise:0,origin,forward);
            float draw=s.draw[i],turn=g.wa!=null?s.raise:0;
            if(!ON||draw<.004F&&turn<.004F)continue;
            var q=g.turn(turn);
            Quaternionf inModel=null;
            if(turn>0)
            {
                // The turn as the model has it: the way from the model to the world is scaled and mirrored.
                Matrix3f lin=root.get3x3(new Matrix3f());
                inModel=new Matrix3f(lin).invert().mul(new Matrix3f().set(q)).mul(lin).getNormalizedRotation(new Quaternionf());
            }
            solve(upper[i],lower[i],wrist[i],hand[i],sides[i],root,g.place(g.grip,draw,q),inModel);
            if(g.other!=null){int o=1-i;solve(upper[o],lower[o],wrist[o],hand[o],sides[o],root,g.place(g.other,draw,q),inModel);}
            if(witness!=null&&witness.length>=36)
                witness[34+i]=blocked(eva,EvaRigTransforms.point(hand[i],EvaRigTransforms.pivot(hand[i]),root),PROBE)?1:0;
        }
        if(DIAG&&dt>0)for(int i=0;i<2;i++)if(s.draw[i]>0)told(eva,sides[i],at[i]);
    }

    private static void solve(GeoBone upper,GeoBone lower,GeoBone wrist,GeoBone hand,String side,Matrix4f root,Vector3f world,Quaternionf turn)
    {
        // Solved in the model's own space, as the arm's other solver is: the way from the model to the world
        // is mirrored, and a hand's turn read through it came out inside out (the hand drawn as a dark slab).
        var model0=new Matrix4f();
        Vector3f target=new Matrix4f(root).invert().transformPosition(new Vector3f(world));
        var centre=EvaRigTransforms.elbow(lower,side);
        Vector3f shoulder=EvaRigTransforms.point(upper,EvaRigTransforms.pivot(upper),model0),elbow=EvaRigTransforms.point(upper,centre,model0);
        var orientation=EvaRigTransforms.rotation(EvaRigTransforms.model(hand));
        if(turn!=null)orientation=new Quaternionf(turn).mul(orientation);
        // Just inside the arm's reach, so a straight arm has one answer from frame to frame.
        float reach=new Vector3f(centre).sub(EvaRigTransforms.pivot(upper)).length()+EvaRigTransforms.pivot(hand).sub(centre).length();
        float far=target.distance(shoulder);
        if(far>reach-.001F)target.set(new Vector3f(target).sub(shoulder).mul((reach-.001F)/Math.max(far,1e-6F)).add(shoulder));
        EvaRigTransforms.solveArm(upper,lower,wrist,hand,side,target,orientation,elbow.sub(shoulder),model0);
    }

    /** Sparks and dust of what was struck fly back out of the wall; with the sound of the hit (metal for a weapon). */
    private static void spark(EvaUnit01Entity eva,Vector3f at,Vector3f into,boolean weapon)
    {
        var level=eva.level();var random=eva.getRandom();
        for(int k=0;k<40;k++)
        {
            double speed=.25+random.nextDouble()*.5;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK,true,at.x+random.nextGaussian()*.9,at.y+random.nextGaussian()*.9,at.z+random.nextGaussian()*.9,
                    -into.x*speed+random.nextGaussian()*.22,-into.y*speed+random.nextGaussian()*.22+.12,-into.z*speed+random.nextGaussian()*.22);
        }
        for(int k=0;k<10;k++)level.addParticle(ParticleTypes.LAVA,true,at.x+random.nextGaussian()*.7,at.y+random.nextGaussian()*.7,at.z+random.nextGaussian()*.7,0,0,0);
        BlockState struck=null;
        var behind=new Vector3f(at).fma(1.5F,into);
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(behind.x-1,behind.y-1,behind.z-1),BlockPos.containing(behind.x+1,behind.y+1,behind.z+1)))
        {
            var state=level.getBlockState(pos);
            if(!state.isAir()){struck=state;break;}
        }
        if(struck!=null)for(int k=0;k<16;k++)
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,struck),true,at.x+random.nextGaussian()*1.1,at.y+random.nextGaussian()*1.1,at.z+random.nextGaussian()*1.1,
                    -into.x*.3+random.nextGaussian()*.12,random.nextDouble()*.2,-into.z*.3+random.nextGaussian()*.12);
        for(int k=0;k<4;k++)level.addParticle(ParticleTypes.POOF,true,at.x+random.nextGaussian(),at.y+random.nextGaussian(),at.z+random.nextGaussian(),0,.03,0);
        SoundEvent sound=(weapon?ModSounds.EVA_ARMOR_IMPACT:ModSounds.EVA_IMPACT).get();
        level.playLocalSound(at.x,at.y,at.z,SoundEvent.createFixedRangeEvent(sound.getLocation(),256F),SoundSource.PLAYERS,2.2F,
                .92F+.16F*random.nextFloat(),false);
        if(DIAG_R66)com.projectseele.ProjectSeele.LOGGER.info("R66ARMWALL spark tick {} at {} {} {} into {} {} {} weapon {} struck {}",eva.tickCount,
                f1(at.x),f1(at.y),f1(at.z),f1(into.x),f1(into.y),f1(into.z),weapon,struck==null?"nothing":struck.getBlock());
    }

    /**
     * The two ends of a mesh part's length in the model (its two points furthest apart, near enough: the point
     * furthest from its middle and the point furthest from that) and the furthest its points lie off that line.
     */
    private static float[] length(ResourceLocation mesh,String part)
    {
        String key=mesh+"#"+part;
        float[] known=LENGTHS.get(key);
        if(known!=null)return known.length==0?null:known;
        var view=LocalTriangleMeshLayer.partView(mesh,part);
        // Not read yet: asked again on the next frame.
        if(view==null)return null;
        int n=view.count();
        if(n<2){LENGTHS.put(key,new float[0]);return null;}
        float cx=0,cy=0,cz=0;
        for(int v=0;v<n;v++){cx+=view.x(v);cy+=view.y(v);cz+=view.z(v);}
        int a=furthest(view,cx/n,cy/n,cz/n),b=furthest(view,view.x(a),view.y(a),view.z(a));
        Vector3f ea=new Vector3f(view.x(a),view.y(a),view.z(a)),eb=new Vector3f(view.x(b),view.y(b),view.z(b));
        float thick=0;var p=new Vector3f();
        for(int v=0;v<n;v++)thick=Math.max(thick,distance(p.set(view.x(v),view.y(v),view.z(v)),ea,eb));
        float[] result={ea.x,ea.y,ea.z,eb.x,eb.y,eb.z,thick};
        LENGTHS.put(key,result);
        return result;
    }
    private static int furthest(LocalTriangleMeshLayer.PartView view,float x,float y,float z)
    {
        int best=0;float most=-1;
        for(int v=0;v<view.count();v++)
        {
            float dx=view.x(v)-x,dy=view.y(v)-y,dz=view.z(v)-z,d=dx*dx+dy*dy+dz*dz;
            if(d>most){most=d;best=v;}
        }
        return best;
    }
    /** From a point to the segment between a and b. */
    private static float distance(Vector3f p,Vector3f a,Vector3f b)
    {
        var ab=new Vector3f(b).sub(a);float span=ab.lengthSquared();
        float t=span<1e-9F?0:Mth.clamp(new Vector3f(p).sub(a).dot(ab)/span,0,1);
        return new Vector3f(a).fma(t,ab).distance(p);
    }

    /** Review only (-Dprojectseele.plantedDiagR64=true): what a hand has met, once a tick. */
    private static final boolean DIAG=Boolean.getBoolean("projectseele.plantedDiagR64");
    private static int toldTick=-1;
    private static void told(EvaUnit01Entity eva,String side,Vector3f p)
    {
        if(eva.tickCount==toldTick)return;
        toldTick=eva.tickCount;
        var box=new AABB(p.x-PROBE,p.y-PROBE,p.z-PROBE,p.x+PROBE,p.y+PROBE,p.z+PROBE);
        String what="nothing";
        for(var pos:net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(box.minX,box.minY,box.minZ),net.minecraft.core.BlockPos.containing(box.maxX,box.maxY,box.maxZ)))
        {
            var state=eva.level().getBlockState(pos);
            if(!state.isAir()){what=state.getBlock().toString()+" at "+pos.toShortString();break;}
        }
        com.projectseele.ProjectSeele.LOGGER.info("R64ARM tick {} hand {} at {} {} {} (unit at {} {} {}): {}",eva.tickCount,side,
                String.format(java.util.Locale.ROOT,"%.1f",p.x),String.format(java.util.Locale.ROOT,"%.1f",p.y),String.format(java.util.Locale.ROOT,"%.1f",p.z),
                String.format(java.util.Locale.ROOT,"%.1f",eva.getX()),String.format(java.util.Locale.ROOT,"%.1f",eva.getY()),String.format(java.util.Locale.ROOT,"%.1f",eva.getZ()),what);
    }

    /**
     * Review only (-Dprojectseele.armWallDiagR66=true): each group once a tick, the hands and the weapon's ends
     * across, ahead of and over the Unit's feet, what was wanted and what is drawn.
     */
    private static final boolean DIAG_R66=Boolean.getBoolean("projectseele.armWallDiagR66");
    private static final Map<Integer,Integer> TOLD_R66=new HashMap<>();
    private static void toldR66(EvaUnit01Entity eva,int i,boolean blow,Group g,float f,float raise,float draw,float turn,Vector3f origin,Vector3f forward)
    {
        int key=eva.getId()*2+i;
        Integer last=TOLD_R66.get(key);
        if(last!=null&&last==eva.tickCount)return;
        if(TOLD_R66.size()>64)TOLD_R66.clear();
        TOLD_R66.put(key,eva.tickCount);
        com.projectseele.ProjectSeele.LOGGER.info("R66ARMWALL tick {} unit {} hand {} blow {} weapon {} other {} grip {} goal {} wa {} wb {} half {} want f {} raise {} drawn f {} raise {} (of {})",
                eva.tickCount,eva.getId(),i==0?"l":"r",blow,g.wa!=null,g.other!=null,body(g.grip,origin,forward),body(new Vector3f(g.grip).add(g.path),origin,forward),
                g.wa==null?"-":body(g.wa,origin,forward),g.wb==null?"-":body(g.wb,origin,forward),f1(g.half),f2(f),f2(raise),f2(draw),f2(turn),f2(g.raiseMost));
    }
    /** A point as across (left +), ahead and over the feet. */
    private static String body(Vector3f p,Vector3f origin,Vector3f forward)
    {
        float dx=p.x-origin.x,dz=p.z-origin.z;
        return "("+f1(dx*forward.z-dz*forward.x)+" "+f1(dx*forward.x+dz*forward.z)+" "+f1(p.y-origin.y)+")";
    }
    private static String f1(float v){return String.format(java.util.Locale.ROOT,"%.1f",v);}
    private static String f2(float v){return String.format(java.util.Locale.ROOT,"%.2f",v);}

    /** A block the Unit does not walk through stands in the box about a point, above a kerb over its feet. */
    private static boolean blocked(EvaUnit01Entity eva,Vector3f p,float half)
    {
        double low=Math.max(p.y-half,eva.getY()+KERB);
        if(low>=p.y+half)return false;
        return eva.level().getBlockCollisions(eva,new AABB(p.x-half,low,p.z-half,p.x+half,p.y+half,p.z+half)).iterator().hasNext();
    }
}
