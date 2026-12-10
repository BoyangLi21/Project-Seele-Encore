package com.projectseele.client.render;

import com.projectseele.entity.EvaPrototypeEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.util.WeakIdentityMap;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * R66: the last word on both wrists of a Unit, whichever pose owner drew its arms. Units 00, 01 and 02 share the
 * rig, so one pass serves the three.
 * <p>
 * The forearm ends in a cuff that is skinned half to the forearm and half to the hand over three model pixels, so
 * every degree between the two bones shows there. Drawn with the game's own mesh at chosen angles (2026-12-06): a
 * hand hanging relaxed stands 22 degrees toward the palm and 14 toward the little finger of the bind pose; tipped
 * past some 45 toward the palm it reads folded, back at the bind pose it reads cocked out of the cuff, and more than
 * some 12 to either side of the relaxed line it reads bent sideways. Turned about the forearm the cuff shears from
 * 50 degrees on and stands out as a spike at 80. Measured before this pass on Unit-01: 82 toward the palm in the
 * air (a relaxing turn laid over a clip already bent 62), 94 changing to the knife, a half turn about the forearm
 * on the left hand through most of the evasions and in a body knocked down, and the bind pose itself in the cage.
 * <p>
 * A free hand (nothing held: see {@link #empty}; not set on a wall) is kept within an ellipse about the relaxed line and within a turn
 * about the forearm; lower than standing, where the hands take the ground, and in a body thrown by a blow, the
 * ellipse is as wide back and sideways as {@link EvaStanceFinishR56} already keeps it. A hand that holds something is left as drawn:
 * what it holds turns with it. The rifle's left hand is free while it is off the fore-end: kneeling down to lying
 * and back it goes to the ground and turns palm down on the way ({@link EvaRifleContactRig}), 137 degrees about a
 * forearm that stood upright over it. Under either, the forearm takes {@link #SHARE} of the turn about its own length, as
 * a forearm does, rolled about the line from its elbow to the hand so that both stay where they are. More than
 * that wrings the elbow instead (see {@link com.projectseele.entity.EvaClimbHandsR66}).
 * <p>
 * The turn asked is followed from frame to frame. Past the limit the hand stays at the limit on the side it came
 * from, through a half turn and beyond, and only an ask that goes on round the far side brings it across. Deciding
 * the side anew in every frame turned a still hand by 20 to 88 degrees in a frame when the forearm rolled under it.
 * <p>
 * -Dprojectseele.wristsR66=false: as before.
 */
final class EvaWristsR66
{
    private static final boolean ON=!"false".equals(System.getProperty("projectseele.wristsR66"));
    /** The relaxed line of a hand against its forearm, from the bind pose: toward the palm, and toward the thumb (degrees). */
    private static final float FLEX_REST=22,DEV_REST=-14;
    /** A free hand, standing or in the air: the most about the forearm, and from the relaxed line toward the palm, the back of the hand, the thumb and the little finger. */
    private static final float[] FREE={75,23,20,10,12};
    /**
     * A free hand lower than standing or in a thrown body: back and sideways what {@link EvaStanceFinishR56} gives it
     * (80 back for a palm on the ground under an upright forearm, 30 sideways). Toward the palm no more than standing:
     * nothing on the ground asks for it, and rising with the 60 that class allows the hands still read folded.
     */
    private static final float[] LOW={90,23,102,44,16};
    /** A hand that holds something: the turn about the forearm that the forearm still shares in. */
    private static final float GRIP_TWIST=90;
    /** A hand that holds, turned further than the first: the forearm shares less, and from the second nothing. */
    private static final float GRIP_FADE=150,GRIP_NONE=175;
    /** The forearm's share of the turn about its length. */
    private static final float SHARE=.4F;
    /** The forearm rolls no faster than this (degrees a tick): a clip that snaps a hand round does not snap the forearm with it. */
    private static final float ROLL_RATE=12;
    /** A hand changes between held, free and left alone over this many ticks. */
    private static final float EASE_TICKS=4;
    /** The stance level from which a free hand has the lower limits in full, as in {@link EvaStanceFinishR56}. */
    private static final float LOW_BY=.08F;
    /**
     * The rifle's left hand counts as free from this much of {@link EvaRifleContactRig#groundSupport}, and in full by the
     * second: its fingers have opened by .20 and its palm begins to turn at .35 (EvaAnatomicalHandsR45).
     */
    private static final float OFF_FROM=.10F,OFF_BY=.35F;
    /** Not drawn for this long (ticks): the turn is not carried on from before. */
    private static final float STALE_TICKS=10;
    /** Layers of {@code EvaPoseGraph.finish} that set the hands themselves: rack release, shaft wall grip, lance draw, climb. */
    private static final int OWN_HANDS=2|8|16|128;

    private static final class Side
    {
        boolean known;
        float asked,roll,free,rolls,rest;
    }
    private static final class State
    {
        boolean seen;
        int tick;
        float partial,low;
        final Side[] sides={new Side(),new Side()};
    }
    private static final WeakIdentityMap<EvaUnit01Entity,State> STATES=new WeakIdentityMap<>();

    /**
     * @param physical the body is thrown by a blow (CombatBodyDynamics)
     * @param late     the late layers at work this frame, as {@code EvaPoseGraph.finish} counts them
     */
    static void apply(EvaUnit01Entity entity,BakedGeoModel model,float partialTick,boolean physical,int late)
    {
        if(!ON||entity instanceof EvaPrototypeEntity)return;
        State state=STATES.get(entity);
        if(state==null){state=new State();STATES.put(entity,state);}
        // Game time: the main and the shadow pass of one frame come here with the same time and change nothing twice.
        float dt=entity.tickCount-state.tick+(partialTick-state.partial);
        boolean fresh=!state.seen||dt<0||dt>STALE_TICKS;
        if(fresh)dt=0;
        state.seen=true;state.tick=entity.tickCount;state.partial=partialTick;
        boolean others=entity.isFirstBattleActive()||(late&OWN_HANDS)!=0;
        // The cage's bind pose, where it is the pose drawn (EvaPoseGraph.commit asks for a held service pose first).
        boolean caged=EvaLockedCagePoseR44.applies(entity)&&!com.projectseele.entity.EvaMechanicalFrameR52.serviceSourceHeldR52(entity);
        int weapon=entity.getWeapon();
        float lowTo=physical?1:smooth(Math.max(entity.rifleProneBlend(partialTick),entity.rifleStanceLevel(partialTick))/LOW_BY);
        state.low=fresh?lowTo:toward(state.low,lowTo,dt/EASE_TICKS);
        float low=state.low;
        float ground=others||weapon!=EvaUnit01Entity.WEAPON_RIFLE?0
                :smooth((EvaRifleContactRig.groundSupport(entity.rifleStanceLevel(partialTick))-OFF_FROM)/(OFF_BY-OFF_FROM));
        for(int i=0;i<2;i++)
        {
            boolean free=!others&&empty(weapon,i);
            // The shield rides the left forearm and would roll with it.
            boolean rolls=!others&&!(i==0&&com.projectseele.entity.EvaShieldRigR47.equipped(entity));
            hold(model,i==0?"l":"r",state.sides[i],free?1:i==0?ground:0,rolls?1:0,caged&&free?1:0,low,dt,fresh);
        }
    }

    private static void hold(BakedGeoModel model,String side,Side s,float freeTo,float rollsTo,float restTo,float low,float dt,boolean fresh)
    {
        GeoBone lower=model.getBone("forearm_"+side).orElse(null),hand=model.getBone("hand_"+side).orElse(null);
        GeoBone index=model.getBone("finger_index_"+side).orElse(null),little=model.getBone("finger_little_"+side).orElse(null),thumb=model.getBone("finger_thumb_"+side).orElse(null);
        if(lower==null||hand==null||hand.getParent()==null||index==null||little==null||thumb==null)return;
        // The bind pose: the forearm's line from its elbow to the hand, the palm's normal, and the thumb's side square to both.
        Vector3f centre=EvaRigTransforms.elbow(lower,side),wrist=EvaRigTransforms.pivot(hand);
        Vector3f a=new Vector3f(wrist).sub(centre);
        Vector3f across=EvaRigTransforms.pivot(index).sub(EvaRigTransforms.pivot(little));
        if(a.lengthSquared()<1e-8F||across.lengthSquared()<1e-8F)return;
        a.normalize();
        Vector3f n=new Vector3f(across).negate().cross(a);
        if(n.lengthSquared()<1e-8F)return;
        n.normalize();
        Vector3f middle=EvaRigTransforms.pivot(index).add(EvaRigTransforms.pivot(little)).mul(.5F);
        if(EvaRigTransforms.pivot(thumb).sub(middle).dot(n)<0)n.negate();
        Vector3f c=new Vector3f(across).fma(-across.dot(a),a).fma(-across.dot(n),n);
        if(c.lengthSquared()<1e-8F)return;
        c.normalize();

        float step=fresh?1:dt/EASE_TICKS;
        s.free=toward(s.free,freeTo,step);s.rolls=toward(s.rolls,rollsTo,step);s.rest=toward(s.rest,restTo,step);

        Matrix4f root=new Matrix4f();
        Quaternionf fore=EvaRigTransforms.rotation(EvaRigTransforms.model(lower)),held=EvaRigTransforms.rotation(EvaRigTransforms.model(hand));
        // The forearm as the hand has it: a swing that carries the bind line to where the forearm now lies, after a turn about that line.
        Quaternionf inHand=new Quaternionf(held).invert().mul(fore);
        Vector3f g=inHand.transform(new Vector3f(a));
        Quaternionf twist=new Quaternionf().rotationTo(a,g).invert().mul(inHand);
        float turned=-wrap(2*(float)Math.atan2(twist.x*a.x+twist.y*a.y+twist.z*a.z,twist.w));
        float bend=(float)Math.acos(Mth.clamp(g.dot(a),-1,1));
        // A bone scaled away has no turn to read.
        if(!Float.isFinite(turned)||!Float.isFinite(bend)){s.known=false;return;}
        // The bend split by its direction: toward the palm and toward the thumb are the two parts of one angle,
        // steady right up to a hand folded flat on its forearm (two arctangents were not).
        float pf=-g.dot(n),pd=-g.dot(c),across2=(float)Math.hypot(pf,pd);
        float flex=across2>1e-6F?bend*pf/across2:0,dev=across2>1e-6F?bend*pd/across2:0;

        float[] limit=new float[5];
        for(int k=0;k<5;k++)limit[k]=Mth.lerp(low,FREE[k],LOW[k])*Mth.DEG_TO_RAD;
        float most=Mth.lerp(s.free,GRIP_TWIST*Mth.DEG_TO_RAD,limit[0]);
        float asked=turned;
        if(s.known&&!fresh)
        {
            asked=s.asked+wrap(turned-s.asked);
            // Back within the limit on the far side: counted from there again.
            if(asked>Mth.TWO_PI-most)asked-=Mth.TWO_PI;
            else if(asked<most-Mth.TWO_PI)asked+=Mth.TWO_PI;
        }
        s.asked=asked;s.known=true;
        float keptTurn=kept(asked,most);

        Quaternionf drawn=held;
        if(s.free>1e-4F)
        {
            float f=flex-FLEX_REST*Mth.DEG_TO_RAD,d=dev-DEV_REST*Mth.DEG_TO_RAD;
            float size=(float)Math.hypot(f/(f>=0?limit[1]:limit[2]),d/(d>=0?limit[3]:limit[4]));
            boolean bent=size>1;
            if(bent){f/=size;d/=size;}
            // A restrained Unit stands in the bind pose: its hands hang on the relaxed line.
            f*=1-s.rest;d*=1-s.rest;
            float turnTo=keptTurn*(1-s.rest);
            if(bent||s.rest>1e-4F||Math.abs(turnTo-turned)>1e-5F)
            {
                float f2=FLEX_REST*Mth.DEG_TO_RAD+f,d2=DEV_REST*Mth.DEG_TO_RAD+d,b2=(float)Math.hypot(f2,d2);
                Vector3f g2=new Vector3f(a);
                if(b2>1e-6F)g2.mul((float)Math.cos(b2)).fma(-f2/b2*(float)Math.sin(b2),n).fma(-d2/b2*(float)Math.sin(b2),c);
                Quaternionf inHand2=new Quaternionf().rotationTo(a,g2).mul(new Quaternionf().rotationAxis(-turnTo,a.x,a.y,a.z));
                drawn=new Quaternionf(held).slerp(new Quaternionf(fore).mul(inHand2.invert()),s.free).normalize();
            }
        }

        float rollTo=Mth.lerp(s.free,shared(turned),keptTurn*SHARE)*s.rolls;
        s.roll=fresh?rollTo:toward(s.roll,rollTo,ROLL_RATE*Mth.DEG_TO_RAD*dt);
        if(Math.abs(s.roll)>1e-5F)
        {
            // About the line from the elbow to the hand as they now stand, in the forearm's own frame: both stay where they are.
            Vector3f elbow=EvaRigTransforms.parent(lower,root).transformPosition(new Vector3f(centre));
            Vector3f along=EvaRigTransforms.point(hand,wrist,root).sub(elbow);
            if(along.lengthSquared()<1e-8F)along.set(fore.transform(new Vector3f(a)));
            new Quaternionf(fore).invert().transform(along.normalize());
            Quaternionf rolled=new Quaternionf(fore).mul(new Quaternionf().rotationAxis(s.roll,along.x,along.y,along.z)).normalize();
            EvaRigTransforms.rotate(lower,EvaRigTransforms.rotation(EvaRigTransforms.parent(lower,root)).invert().mul(rolled));
            EvaRigTransforms.hinge(lower,centre);
        }
        else if(drawn==held)return;
        EvaRigTransforms.rotate(hand,EvaRigTransforms.rotation(EvaRigTransforms.parent(hand,root)).invert().mul(drawn));
    }

    /**
     * The turn about the forearm a hand is drawn with, for the turn asked (radians, carried on past a half turn).
     * Up to the limit, the turn asked. Past it the hand stays at the limit through a half turn; an ask that goes on
     * round the far side brings it across evenly, to arrive at the far limit as the ask comes into range there.
     */
    static float kept(float asked,float most)
    {
        float size=Math.abs(asked);
        if(size<=Mth.PI)return Math.copySign(Math.min(size,most),asked);
        float far=Mth.TWO_PI-most,t=Math.min(1,(size-Mth.PI)/(far-Mth.PI));
        return (asked>=0?1:-1)*most*(1-2*t);
    }

    /**
     * Whether a hand (0 the left, 1 the right) holds nothing with this weapon selected: bare hands; the left beside
     * the knife and beside Unit-02's sword, which the right hand has alone; the right beside Unit-00's shield, which
     * is on the left arm. Everything else takes both. (The fingers of these hands are the relaxed ones in
     * EvaAnatomicalHandsR45. The sword's left hand walked turned 150 degrees about its forearm, the shield's right 102.)
     */
    static boolean empty(int weapon,int side)
    {
        return weapon==EvaUnit01Entity.WEAPON_FISTS
                ||side==0&&(weapon==EvaUnit01Entity.WEAPON_KNIFE||weapon==EvaUnit01Entity.WEAPON_SWORD_R45)
                ||side==1&&weapon==EvaUnit01Entity.WEAPON_SHIELD_R45;
    }

    /**
     * The forearm's turn about its length under a hand that holds, for the turn that hand stands at (radians, within
     * a half turn either way): its share of it, less of it from {@link #GRIP_FADE} on and none from {@link #GRIP_NONE}.
     * A hand set near a half turn is another grip, not a turn of the wrist, and no way round is the nearer one: a
     * share taken by the way the hand had come round rolled the forearm one way and then the other as the hand
     * crossed (the lance tucked in from a wall, 2026-12-06: a wrist changed 107 degrees in a frame, 64 without).
     */
    static float shared(float turned)
    {
        float size=Math.abs(turned);
        float left=1-smooth((size-GRIP_FADE*Mth.DEG_TO_RAD)/((GRIP_NONE-GRIP_FADE)*Mth.DEG_TO_RAD));
        return Math.copySign(Math.min(size,GRIP_TWIST*Mth.DEG_TO_RAD),turned)*SHARE*left;
    }

    private static float wrap(float angle){return (float)Math.IEEEremainder(angle,2*Math.PI);}

    private static float toward(float value,float target,float step)
    {
        return Math.abs(target-value)<=step?target:value+Math.copySign(step,target-value);
    }

    private static float smooth(float t)
    {
        t=Mth.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    private EvaWristsR66() {}
}
