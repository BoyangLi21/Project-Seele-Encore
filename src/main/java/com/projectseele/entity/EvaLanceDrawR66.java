package com.projectseele.entity;

import com.projectseele.physics.AnatomicalLimbConstraints;
import com.projectseele.physics.CombatBodyProfiles;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A piloted Unit draws the Lance of Longinus out of Lilith (episode 22).
 * <p>
 * The spear is as long on her as in a Unit's hands, {@link #HELD} (owner 11-29; LilithSpearR66), and its butt
 * hangs over the ramp that runs down from Heaven's Door into the LCL, 52 blocks over the ramp's floor some 16
 * blocks down it, eight deep in the LCL. There the Unit takes the butt in its right hand, draws it in before its
 * chest along the spear's own line, sets its left hand on, and heaves it out of her in two more pulls, hand over
 * hand, feet planted on the ramp. Free of her, the Unit turns to face her with the lance levelled.
 * <p>
 * Everything drawn is a function of the time since the action began, of where Lilith is and of where the chassis
 * is; two synchronized fields carry the first two. From the tick the hand closes on it the lance is the Unit's
 * own (her spear is withdrawn, the Unit is given the lance and draws it in its lance bone at the very place and
 * size it had on her), so nothing changes hands again when the action ends.
 */
public final class EvaLanceDrawR66
{
    /** From the butt along the shaft to where it enters her chest, per unit of containment scale (50.4 blocks at 1.95,
     *  43.9 before the spear was drawn back out by LilithSpearR66.PULL_LENGTH). */
    private static final double WOUND=22.5323+LilithSpearR66.PULL_LENGTH;
    /**
     * Where the chassis stands, blocks in Lilith's frame (the formal world's, which TerminalDogma's commissioning
     * builds): on the ramp, its floor 51.8 under the butt and 16.9 from it level. The ramp falls a block in three
     * towards her between solid edges 24 blocks apart (x 20..43). 12-03: six blocks farther up the ramp than before
     * (z -60, floor 52.2 under and 16.4 from the butt), following the butt as the spear was drawn back out of her.
     */
    private static final Vec3 STANCE=new Vec3(2,-9,-66);
    /**
     * The chassis' heading against Lilith's own: facing the butt as it reaches and heaves, then turned to face her
     * across the ramp. Turned so, the stance the lance is held in afterwards has both feet on the ramp (squared up
     * to her the forward foot stands over the deep LCL beside it) and the lance clear of the gallery's deck.
     */
    private static final float STANCE_YAW=36,HELD_YAW=75;
    /** How far from the stance, level, a Unit may begin. */
    private static final double NEAR=8;
    /**
     * How far from the stance, level and in height, a pilot's right-click is still meant for the spear, and is
     * answered with where to stand: from the sill of Heaven's Door, 27 blocks up the ramp and 8 higher, to the foot
     * of the ramp before her. (The shaft's butt is 52 blocks over the ramp: short of the stance no hull is near it.)
     */
    private static final double ABOUT=32,ABOUT_HIGH=16;

    /** Ticks: the hand closes on the butt; the fork leaves her chest; the Unit turns to her; the action ends. */
    public static final int GRIP_AT=LanceDrawPlanR66.GRIP_AT,FREE_AT=LanceDrawPlanR66.FREE_AT,TURN_AT=LanceDrawPlanR66.TURN_AT,END=LanceDrawPlanR66.END;
    private static final int SETTLE=10;
    /**
     * The lance as a Unit holds it: its length, and from its butt to the right hand's grip (blocks). The mesh is
     * laid out on these (tools/make_longinus_lance.py); on Lilith it is drawn larger by her spear's length over
     * {@code HELD}.
     */
    public static final float HELD=LanceDrawPlanR66.HELD,GRIP=LanceDrawPlanR66.GRIP;
    /** From the butt to the left hand once the lance is held: behind the right hand, at the butt. */
    public static final float REAR=LanceDrawPlanR66.REAR;
    /**
     * The grip point in the lance bone's bind space (model units): the motion rig's lance socket on Unit-01. The
     * old lance stance, turning the bone about that point, holds it in the right fist.
     */
    public static final Vector3f MESH_GRIP=new Vector3f(1.5307F,5.5214F,.0547F);
    /**
     * The closed fist, measured on the hand's mesh (blocks): its hollow is {@code HOLLOW} in radius, and its middle
     * lies {@code FIST_ALONG} from the wrist along the fingers and {@code FIST_UNDER} under the back of the hand.
     * The shaft is thinner than the hollow: it lies in the curl of the fingers, which bear it.
     */
    private static final float FIST_ALONG=1.7F,FIST_UNDER=.7F,HOLLOW=1.06F;
    /**
     * The lance as the stance it is held in afterwards has it, straight before the Unit: its grip in the pose's
     * space (model units), and how far its point is down (degrees). Measured on that stance in the game.
     */
    private static final Vector3f HELD_AT=new Vector3f(-.3345F,7.1085F,-2.4636F);
    private static final float HELD_DOWN=31.3F;
    /**
     * The freed lance's way there, as how far its point is down (degrees) at headings from her (degrees, toward
     * the Unit's left as it faces her) on the way round to HELD_YAW: the point is raised a little as the shaft
     * starts round and goes down as it comes to the stance's heading, clear of every block with the lance a
     * quarter thicker than it is (replayed against the formal world's chamber with tools in fable-work,
     * 2026-11-29: the gallery's deck and the walkway by the lake are what a straight way meets). Change
     * HELD_YAW, the stance or these together.
     */
    private static final float[] FREE_HEADING={20,45,67},FREE_DOWN={8,16,26};
    /** Ticks from TURN_AT: the point goes down in the first; the heading comes round from the second, over the third. */
    private static final float FREE_DOWN_FOR=6,FREE_ROUND_AT=2,FREE_ROUND_FOR=14;
    /** The butt as the action can take it from the stance (blocks): above the stance's floor, and away from it level. There it is 52.2 and 16.4. */
    private static final double REACH_LOW=49,REACH_HIGH=54.5,REACH_NEAR=13.5,REACH_FAR=18.5;
    /**
     * The ankles of the stance the lance is held in afterwards (the old lance stance), blocks in the chassis' own
     * frame (x to its right, z behind it): the feet step there as the Unit turns to her, so that stance finds
     * them where it wants them.
     */
    private static final Vector3f READY_LEFT=new Vector3f(-9.6F,5.7F,-6F),READY_RIGHT=new Vector3f(10.7F,8F,7.2F);
    private static final float UNIT=EvaScale.RENDER_SCALE,ANKLE=5.8F,TOE=5.7F,HEEL=5.3F,WIDE=2.2F;
    /** The most a foot's floor may stand above or below the chassis' own before the foot is drawn in toward the body (blocks). */
    private static final double STEP_MOST=2.5;
    /** The most the hips come down for a foot whose floor is lower than the leg reaches (blocks). */
    public static final float HIPS_DOWN=6.5F;

    static void define(SynchedEntityData data)
    {
        data.define(EvaUnit01Entity.LANCE_DRAW_START_R66,Integer.MIN_VALUE);
        data.define(EvaUnit01Entity.LANCE_DRAW_LILITH_R66,0);
    }

    public static boolean active(EvaUnit01Entity eva)
    {
        return eva.getEntityData().get(EvaUnit01Entity.LANCE_DRAW_START_R66)!=Integer.MIN_VALUE;
    }

    private static float time(EvaUnit01Entity eva,float partial)
    {
        return Math.max(0,(int)eva.level().getGameTime()-eva.getEntityData().get(EvaUnit01Entity.LANCE_DRAW_START_R66)+partial);
    }

    private static LilithEntity lilith(EvaUnit01Entity eva)
    {
        return eva.level().getEntity(eva.getEntityData().get(EvaUnit01Entity.LANCE_DRAW_LILITH_R66)) instanceof LilithEntity lilith ? lilith : null;
    }

    private static Vec3 turned(LilithEntity lilith,Vec3 own)
    {
        return own.yRot(-lilith.getYRot()*Mth.DEG_TO_RAD);
    }

    /**
     * Where the chassis stands to draw the spear: on the floor under the stance. Null where the action does not
     * fit: no floor there, or the butt out of a standing Unit's reach from it (the stance is measured for the
     * chamber of the formal world; a Lilith of another size, or set down elsewhere, has her spear taken without it).
     */
    public static Vec3 stance(LilithEntity lilith)
    {
        Vec3 at=lilith.position().add(turned(lilith,STANCE));
        double floor=floor(lilith.level(),at.x,at.y+3,at.z);
        if (Double.isNaN(floor)) return null;
        float size=lilith.getContainmentScale();
        Vec3 butt=lilith.position().add(turned(lilith,new Vec3(LilithSpearR66.BUTT_X,LilithSpearR66.BUTT_Y,LilithSpearR66.BUTT_Z).scale(size)));
        double over=butt.y-floor,away=Math.hypot(butt.x-at.x,butt.z-at.z);
        return over<REACH_LOW || over>REACH_HIGH || away<REACH_NEAR || away>REACH_FAR ? null : new Vec3(at.x,floor,at.z);
    }

    /**
     * Where a foot's ankle is in the stance the lance is held in afterwards, about the chassis (blocks, the pose's
     * axes): the lance's own stance's (EvaLanceHoldR66), or without its clips the August stance's.
     */
    private static Vector3f ready(String side)
    {
        var own=EvaLanceHoldR66.stance();
        if (own==null) return new Vector3f(side.equals("l")?READY_LEFT:READY_RIGHT);
        return new Vector3f(side.equals("l")?own.ankleLeft():own.ankleRight()).mul(UNIT);
    }

    /** The chassis' heading at a time: to the stance, held there, then round to her. */
    private static float yaw(LilithEntity lilith,float t)
    {
        return Mth.wrapDegrees(lilith.getYRot()+Mth.lerp(EvaKeyPosesR57.ease((t-TURN_AT-2)/12),STANCE_YAW,HELD_YAW));
    }

    /** How much of the stance the lance is held in afterwards the model has taken over the action's last ticks (0 to 1). */
    public static float handover(EvaUnit01Entity eva,float partial)
    {
        return EvaKeyPosesR57.ease((time(eva,partial)-(END-10))/10);
    }

    /**
     * A hand closed round a shaft, in the pose's space: {@code on} the shaft's middle where the hand holds it,
     * {@code along} the shaft, {@code over} the way the back of the hand faces (squared to the shaft),
     * {@code thick} the shaft's radius there (blocks), {@code lifted} how far it is off the shaft on its way to
     * another grip, {@code come} how much of the way it has come from where the pose has the hand (0) to the
     * shaft (1). The fingers lie across the shaft away from the hand's own shoulder.
     */
    public static void fist(EvaBodyPose.Sample pose,CombatBodyProfiles.Profile profile,String side,Vector3f on,Vector3f along,Vector3f over,float thick,float lifted,float come)
    {
        fist(pose,profile,side,on,along,over,thick,lifted,come,new Vector3f((side.equals("l")?-1:1)*.5F,-.75F,.3F));
    }

    /**
     * Where the middle of the shaft is in a fist whose wrist is at {@code wrist}: {@link #fist}'s own measures the
     * other way round (the hand not lifted). {@code along} and {@code over} as there.
     */
    public static Vector3f palm(EvaBodyPose.Sample pose,String side,Vector3f wrist,Vector3f along,Vector3f over,float thick)
    {
        float under=FIST_UNDER+Math.max(0,HOLLOW-thick-.05F);
        var fingers=new Vector3f(along).cross(over).normalize();
        var shoulder=pose.matrix("arm_"+side).transformPosition(new Vector3f(pose.rig.get("arm_"+side).pivot()));
        if (fingers.dot(new Vector3f(wrist).sub(shoulder))<0) fingers.negate();
        return new Vector3f(wrist).fma(FIST_ALONG/UNIT,fingers).fma(-under/UNIT,over);
    }

    /** The same, with the way the elbow is to stand off the arm ({@code elbow}, in the pose's space). */
    public static void fist(EvaBodyPose.Sample pose,CombatBodyProfiles.Profile profile,String side,Vector3f on,Vector3f along,Vector3f over,float thick,float lifted,float come,Vector3f elbow)
    {
        float under=FIST_UNDER+Math.max(0,HOLLOW-thick-.05F);
        float out=side.equals("l")?-1:1;
        String hand="hand_"+side;
        var fingers=new Vector3f(along).cross(over).normalize();
        var shoulder=pose.matrix("arm_"+side).transformPosition(new Vector3f(pose.rig.get("arm_"+side).pivot()));
        if (fingers.dot(new Vector3f(on).sub(shoulder))<0) fingers.negate();
        var wrist=new Vector3f(on).fma(-(FIST_ALONG+1.2F*lifted)/UNIT,fingers).fma((under+2.2F*lifted)/UNIT,over);
        var held=pose.matrix(hand).transformPosition(new Vector3f(pose.rig.get(hand).pivot()));
        var was=pose.matrix(hand).getNormalizedRotation(new Quaternionf());
        AnatomicalLimbConstraints.reachHand(pose,profile,side,held.lerp(wrist,come),new Vector3f(elbow));
        var closed=new Quaternionf().setFromNormalized(EvaDogmaClimbR66.frame(fingers,new Vector3f(over).negate())
                .mul(EvaDogmaClimbR66.frame(new Vector3f(0,-1,0),new Vector3f(-out*.78F,0,-.63F)).transpose()));
        EvaDogmaClimbR66.turn(pose,hand,was.slerp(closed,come));
    }

    /** The top of the first block with a collision shape at or under {@code from}, searched ten down; NaN with none. */
    public static double floor(Level level,double x,double from,double z)
    {
        return floor(level,x,from,z,10);
    }

    /** The same, searched {@code depth} down. */
    public static double floor(Level level,double x,double from,double z,int depth)
    {
        var pos=new BlockPos.MutableBlockPos();
        for (int y=Mth.floor(from);y>=Mth.floor(from)-depth;y--)
        {
            pos.set(Mth.floor(x),y,Mth.floor(z));
            var shape=level.getBlockState(pos).getCollisionShape(level,pos);
            if (!shape.isEmpty()) return y+shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    /**
     * A sole laid on the floor under it, the ankle over (x, z) and the toes pointing along {@code toes} (level,
     * unit): {the ankle's height, the sole's slope in radians (toes up)}. The slope is the floor's from under the
     * heel to under the toes, and the sole is raised until no block's top under its length stands above it: on
     * the ramp's steps it lies on their edges. NaN height with no floor under its ends.
     */
    public static double[] seat(Level level,double x,double z,Vec3 toes,double from)
    {
        double toe=floor(level,x+toes.x*TOE,from,z+toes.z*TOE,18),heel=floor(level,x-toes.x*HEEL,from,z-toes.z*HEEL,18);
        if (Double.isNaN(toe) || Double.isNaN(heel)) return new double[]{Double.NaN,0};
        double slope=Math.atan2(toe-heel,TOE+HEEL),at=Mth.lerp(HEEL/(double)(TOE+HEEL),heel,toe),up=0;
        // (Down its middle and both edges: a foot turned across the steps has a corner over the step above.)
        for (double along=-HEEL;along<=TOE;along+=.5) for (double across=-WIDE;across<=WIDE;across+=WIDE)
        {
            double under=floor(level,x+toes.x*along+toes.z*across,from,z+toes.z*along-toes.x*across,18);
            if (!Double.isNaN(under)) up=Math.max(up,under-(at+Math.tan(slope)*along));
        }
        return new double[]{at+up+ANKLE*Math.cos(slope),slope};
    }

    /**
     * Where a foot of the wide lance stance can stand: over (x, z), or, where the floor there is more than
     * STEP_MOST above or below the floor the chassis stands over (the stance set along a ramp's steps: its feet
     * are 23 blocks apart, eight blocks of height on the ramp to Lilith, more than the legs fold and reach),
     * drawn in toward the chassis until it is not. {x, z}.
     */
    public static double[] within(Level level,Vec3 chassis,double x,double z)
    {
        double own=floor(level,chassis.x,chassis.y+8,chassis.z,20);
        if (Double.isNaN(own)) return new double[]{x,z};
        for (double part=1;part>.3;part-=.05)
        {
            double px=chassis.x+(x-chassis.x)*part,pz=chassis.z+(z-chassis.z)*part;
            double under=floor(level,px,chassis.y+8,pz,20);
            if (!Double.isNaN(under) && Math.abs(under-own)<=STEP_MOST) return new double[]{px,pz};
        }
        return new double[]{chassis.x+(x-chassis.x)*.3,chassis.z+(z-chassis.z)*.3};
    }

    /** Whether a Unit is about the place her spear is drawn from: its pilot's right-click there is meant for the spear. */
    public static boolean about(EvaUnit01Entity eva,LilithEntity lilith)
    {
        Vec3 stance=stance(lilith);
        return stance!=null && Math.abs(eva.getY()-stance.y)<=ABOUT_HIGH && eva.position().subtract(stance).horizontalDistance()<=ABOUT;
    }

    /** Why a Unit cannot begin, as a message key, or null when it can. */
    public static String hint(EvaUnit01Entity eva,LilithEntity lilith)
    {
        if (!lilith.isSpearShown()) return "message.projectseele.lance_draw.gone";
        Vec3 stance=stance(lilith);
        // (A Unit wading down the ramp sinks slowly in the LCL, eight deep here: it may still be well above the floor.)
        if (stance==null || Math.abs(eva.getY()-stance.y)>9
                || eva.position().subtract(stance).horizontalDistance()>NEAR) return "message.projectseele.lance_draw.stance";
        return null;
    }

    /**
     * Server: the Unit begins to draw the spear out of this Lilith. False when it cannot: no pilot, held by
     * another action, the spear gone, or not standing by the stance ({@link #hint} says which of the last two).
     */
    public static boolean begin(EvaUnit01Entity eva,LilithEntity lilith)
    {
        if (eva.level().isClientSide || active(eva) || eva.level()!=lilith.level()
                || !(eva.getControllingPassenger() instanceof Player) || eva.isPilotControlLocked()
                || eva.isPilotProne() || eva.isPilotCrouching() || !eva.onGround() || eva.isGrippingDogmaWall()
                || EvaSwordActionsR45.active(eva) || EvaFieldActionsR45.active(eva)
                || com.projectseele.physics.CombatBodyDynamics.active(eva)
                || eva.isFirstBattleActive() || eva.isNervLogisticsLocked() || eva.isLaunchSequenceActive()
                || (eva.getArmamentMask() & 1<<EvaUnit01Entity.WEAPON_LANCE)!=0
                || hint(eva,lilith)!=null) return false;
        eva.lanceDrawFromR66=eva.position();
        eva.lanceDrawYawR66=eva.getYRot();
        eva.setDeltaMovement(Vec3.ZERO);
        eva.getEntityData().set(EvaUnit01Entity.LANCE_DRAW_LILITH_R66,lilith.getId());
        eva.getEntityData().set(EvaUnit01Entity.LANCE_DRAW_START_R66,(int)eva.level().getGameTime());
        return true;
    }

    private static void release(EvaUnit01Entity eva)
    {
        eva.getEntityData().set(EvaUnit01Entity.LANCE_DRAW_START_R66,Integer.MIN_VALUE);
        eva.lanceDrawFromR66=null;
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
    }

    /**
     * In a draw of this Lilith's spear going on now (clients too): ticks since its fork left her chest, negative
     * before. NaN with none. Her own spear is hidden from the tick the hand closes on the butt, the Unit drawing
     * the lance in its place: what she shows once it is out of her (her legs) goes by this.
     */
    public static float freedTicks(LilithEntity lilith,float partial)
    {
        for (var eva : lilith.level().getEntitiesOfClass(EvaUnit01Entity.class,lilith.getBoundingBox().inflate(LilithSpearR66.SEARCH_RADIUS)))
            if (active(eva) && lilith(eva)==lilith) return time(eva,partial)-FREE_AT;
        return Float.NaN;
    }

    /** Whether a Unit is drawing this Lilith's spear and its fork is still in her chest. */
    public static boolean forkStillIn(LilithEntity lilith)
    {
        return freedTicks(lilith,0)<0;
    }

    /**
     * On a client: the chassis where the action has it, and the body turned as it has it. The server's own moves
     * of the chassis are not followed meanwhile ({@link EvaUnit01Entity#lerpTo}): they reach the pilot's client
     * as steps from wherever the server last reported the Unit, which that client, driving it until now, was ahead
     * of, and would hold it that far off the stance (1.4 blocks walking in) until the action's end set it right.
     */
    static void face(EvaUnit01Entity eva)
    {
        LilithEntity lilith=lilith(eva);
        Vec3 stance=lilith==null ? null : stance(lilith);
        if (stance==null) return;
        if (eva.lanceDrawFromR66==null) eva.lanceDrawFromR66=eva.position();
        Vec3 at=eva.lanceDrawFromR66.lerp(stance,EvaKeyPosesR57.ease(time(eva,1)/SETTLE));
        eva.setPos(at.x,at.y,at.z);
        eva.setDeltaMovement(Vec3.ZERO);
        float from=eva.yBodyRot,to=Mth.approachDegrees(from,yaw(lilith,time(eva,1)),12);
        eva.setYRot(to);
        eva.yRotO=eva.yBodyRotO=eva.yHeadRotO=from;
        eva.yBodyRot=eva.yHeadRot=to;
    }

    static void step(EvaUnit01Entity eva)
    {
        LilithEntity lilith=lilith(eva);
        int t=(int)eva.level().getGameTime()-eva.getEntityData().get(EvaUnit01Entity.LANCE_DRAW_START_R66);
        Vec3 stance=lilith==null ? null : stance(lilith);
        boolean taken=lilith!=null && !lilith.isSpearShown();
        // Abandoned before the hand closed (the pilot left, Lilith is gone): nothing has changed hands.
        if (stance==null || t<0 || !taken && !(eva.getControllingPassenger() instanceof Player))
        {
            release(eva);
            return;
        }
        // The chassis is taken to the stance and held there.
        float in=EvaKeyPosesR57.ease(t/(float)SETTLE);
        Vec3 from=eva.lanceDrawFromR66==null ? stance : eva.lanceDrawFromR66;
        float yaw=Mth.rotLerp(in,eva.lanceDrawFromR66==null ? yaw(lilith,t) : eva.lanceDrawYawR66,yaw(lilith,t));
        eva.setPos(from.x+(stance.x-from.x)*in,from.y+(stance.y-from.y)*in,from.z+(stance.z-from.z)*in);
        eva.setYRot(yaw);
        eva.yBodyRot=yaw;
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
        eva.setOnGround(true);
        if (t>=GRIP_AT && !taken && lilith.drawSpear())
        {
            // From here the lance is the Unit's: it draws it where her spear was.
            eva.installLonginusFromLilithR66();
            CombatFoleyR36.load(eva);
        }
        if (t==28 || t==48 || t==74) CombatFoleyR36.load(eva);
        if (t==40 || t==60 || t==86 || t==98 || t==106) CombatFoleyR36.step(eva,stance,false,.8F);
        if (t==FREE_AT)
        {
            double scale=lilith.getContainmentScale();
            Vec3 butt=new Vec3(LilithSpearR66.BUTT_X,LilithSpearR66.BUTT_Y,LilithSpearR66.BUTT_Z).scale(scale);
            Vec3 tip=new Vec3(LilithSpearR66.TIP_X,LilithSpearR66.TIP_Y,LilithSpearR66.TIP_Z).scale(scale);
            CombatFoleyR36.step(eva,lilith.position().add(turned(lilith,butt.add(tip.subtract(butt).normalize().scale(WOUND*scale)))),false,1);
            if (eva.getControllingPassenger() instanceof Player pilot)
                pilot.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.projectseele.lilith.spear_drawn_eva"),true);
        }
        if (t>=END)
        {
            eva.finishCapturedActionEndpointR45();
            release(eva);
        }
    }

    /** The hand preset of a side now: open on its way to the shaft, closed on it. */
    static String hand(EvaUnit01Entity eva,String side)
    {
        return LanceDrawPlanR66.grip(side,time(eva,0),1)[1]>=.85F ? "grab" : "relaxed";
    }

    // ----- the lance -----

    /**
     * The lance now: where its grip point is, the way it points (butt to fork), its own up (the mesh's: world up
     * squared to the shaft as it lay in her) and how much larger than {@link #HELD} it is drawn.
     */
    private record Lance(Vec3 grip,Vec3 along,Vec3 up,float scale)
    {
        /** A place on the shaft, by its distance from the butt on the lance as held. */
        Vec3 at(double fromButt) { return grip.add(along.scale((fromButt-GRIP)*scale)); }
    }

    private static Vec3 square(Vec3 v,Vec3 to)
    {
        return v.subtract(to.scale(v.dot(to))).normalize();
    }

    /** The shaft's radius (blocks) at a place from the butt on the lance as held, drawn at a size: measured on the mesh, where the hands go. */
    public static float thick(float fromButt,float size)
    {
        return (.204F+.02F*fromButt)*size;
    }

    /** Her spear's size over the lance's as held. */
    private static float full(LilithEntity lilith)
    {
        double scale=lilith.getContainmentScale();
        return (float)(new Vec3(LilithSpearR66.TIP_X-LilithSpearR66.BUTT_X,LilithSpearR66.TIP_Y-LilithSpearR66.BUTT_Y,LilithSpearR66.TIP_Z-LilithSpearR66.BUTT_Z).length()*scale/HELD);
    }

    private static Lance lance(EvaUnit01Entity eva,LilithEntity lilith,float t,float partial)
    {
        double scale=lilith.getContainmentScale();
        Vec3 origin=lilith.position();
        Vec3 butt=origin.add(turned(lilith,new Vec3(LilithSpearR66.BUTT_X,LilithSpearR66.BUTT_Y,LilithSpearR66.BUTT_Z).scale(scale)));
        Vec3 tip=origin.add(turned(lilith,new Vec3(LilithSpearR66.TIP_X,LilithSpearR66.TIP_Y,LilithSpearR66.TIP_Z).scale(scale)));
        Vec3 own=tip.subtract(butt).normalize();
        Vec3 wound=butt.add(own.scale(WOUND*scale));
        Vec3 along=own;
        float full=full(lilith);
        Vec3 grip=wound.subtract(along.scale(WOUND*scale+LanceDrawPlanR66.drawn(t))).add(along.scale(GRIP*full));
        Vec3 up=square(new Vec3(0,1,0),along);
        if (t<=TURN_AT) return new Lance(grip,along,up,full);
        // Free of her: carried before the chest of the turning Unit (drawn in to the length it is wielded at, for a
        // Lilith of another size than the formal chamber's).
        // Its heading and its point are led separately (FREE_HEADING), in her frame, by the action's own clock.
        Vec3 stance=stance(lilith);
        float turn=Mth.lerp(EvaKeyPosesR57.ease((t-TURN_AT-2)/12),STANCE_YAW,HELD_YAW);
        var kept=EvaLanceHoldR66.stance();
        var at=EvaRifleKinematics.frameWorldR52(stance==null ? eva.position() : stance,Mth.wrapDegrees(lilith.getYRot()+turn))
                .transformPosition(new Vector3f(kept==null ? HELD_AT : kept.grip()));
        Vec3 line=along.yRot(lilith.getYRot()*Mth.DEG_TO_RAD);
        double from=Math.toDegrees(Math.atan2(-line.x,line.z)),level=-Math.toDegrees(Math.asin(line.y));
        if (kept!=null)
        {
            // R66: the lance's own stance (EvaLanceHoldR66) carries it across the body, its point up and to the left
            // of where the Unit faces: from the line it left her on it goes straight to that one, heading and point
            // together (43 degrees of heading and 48 of pitch, where the August stance asked for 72 and a way
            // round the gallery's deck).
            var end=new Vec3(EvaRifleKinematics.frameWorldR52(Vec3.ZERO,HELD_YAW).transformDirection(new Vector3f(kept.along())).normalize());
            double to=Math.toDegrees(Math.atan2(-end.x,end.z)),toLevel=-Math.toDegrees(Math.asin(end.y));
            float led=EvaKeyPosesR57.ease((t-TURN_AT-FREE_ROUND_AT)/FREE_ROUND_FOR);
            double h=Math.toRadians(from+Mth.wrapDegrees((float)(to-from))*led),d=Math.toRadians(level+(toLevel-level)*led);
            Vec3 led_along=turned(lilith,new Vec3(-Math.sin(h)*Math.cos(d),-Math.sin(d),Math.cos(h)*Math.cos(d)));
            return new Lance(grip.lerp(new Vec3(at.x,at.y,at.z),EvaKeyPosesR57.ease((t-TURN_AT)/14)),led_along,square(new Vec3(0,1,0),led_along),drawnIn(t,full));
        }
        double heading=from+(turn-from)*EvaKeyPosesR57.ease((t-TURN_AT-FREE_ROUND_AT)/FREE_ROUND_FOR);
        double down=level+(FREE_DOWN[0]-level)*EvaKeyPosesR57.ease((t-TURN_AT)/FREE_DOWN_FOR);
        if (heading>from+.01) down=Math.max(down,downAt(heading,from,level));
        double h=Math.toRadians(heading),d=Math.toRadians(down);
        along=turned(lilith,new Vec3(-Math.sin(h)*Math.cos(d),-Math.sin(d),Math.cos(h)*Math.cos(d)));
        return new Lance(grip.lerp(new Vec3(at.x,at.y,at.z),EvaKeyPosesR57.ease((t-TURN_AT)/14)),along,square(new Vec3(0,1,0),along),drawnIn(t,full));
    }

    /** How far the freed lance's point is down at a heading: along FREE_HEADING, from the line it left her on to the stance's. */
    private static double downAt(double heading,double from,double level)
    {
        double h0=from,d0=level;
        for (int i=0;i<=FREE_HEADING.length;i++)
        {
            double h1=i<FREE_HEADING.length ? FREE_HEADING[i] : HELD_YAW,d1=i<FREE_DOWN.length ? FREE_DOWN[i] : HELD_DOWN;
            if (heading<=h1 || i==FREE_HEADING.length) return h1<=h0 ? d1 : d0+(d1-d0)*Mth.clamp((heading-h0)/(h1-h0),0,1);
            h0=h1;
            d0=d1;
        }
        return HELD_DOWN;
    }

    /** The lance's size over the length it is wielded at: her spear's until it is free, then drawn in. */
    private static float drawnIn(float t,float full)
    {
        return Mth.lerp(EvaKeyPosesR57.ease((t-TURN_AT)/12),full,1);
    }

    /** How much larger than its mesh the lance bone is drawn now. */
    public static float lanceScale(EvaUnit01Entity eva,float partial)
    {
        LilithEntity lilith=lilith(eva);
        return lilith==null ? 1 : drawnIn(time(eva,partial),full(lilith));
    }

    // ----- the pose -----

    private static Vector3f vec(Vec3 v) { return new Vector3f((float)v.x,(float)v.y,(float)v.z); }

    static EvaBodyPose.Sample pose(EvaUnit01Entity eva,EvaBodyPose.Sample base,float partial)
    {
        var pose=EvaBodyPose.copy(base);
        LilithEntity lilith=lilith(eva);
        Vec3 stance=lilith==null ? null : stance(lilith);
        if (stance==null) return pose;
        float t=time(eva,partial),in=EvaKeyPosesR57.ease(t/SETTLE)*(1-EvaKeyPosesR57.ease((t-TURN_AT-4)/18));
        var profile=CombatBodyProfiles.get(eva);
        Matrix4f toPose=EvaRifleKinematics.world(eva,partial).invert();
        float full=full(lilith);
        Lance lance=lance(eva,lilith,t,partial);
        float weight=LanceDrawPlanR66.weight(t);
        // The frame of the stance: the way the spear is drawn (level), and the way the chassis faces as it heaves.
        Vec3 origin=lilith.position();
        Vec3 line=new Vec3(LilithSpearR66.BUTT_X-LilithSpearR66.TIP_X,LilithSpearR66.BUTT_Y-LilithSpearR66.TIP_Y,LilithSpearR66.BUTT_Z-LilithSpearR66.TIP_Z);
        line=turned(lilith,line);
        Vec3 draw=new Vec3(line.x,0,line.z).normalize();
        Vec3 facing=Vec3.directionFromRotation(0,Mth.wrapDegrees(lilith.getYRot()+STANCE_YAW));
        // The body: sunk between its feet, its weight thrown from the forward foot to the rear one with each
        // heave, the trunk turning after the hands, bowed to the shaft as it reaches and laid back as it heaves.
        float reach=EvaKeyPosesR57.ease((t-6)/14)*(1-EvaKeyPosesR57.ease((t-26)/14));
        float back=Math.max(0,weight);
        // The stance it turns to at the end has one foot lower down the ramp than the leg reaches: the hips come
        // down for it as the feet step there (as EvaLanceRigR66.held has them afterwards).
        double lowest=0;
        for (Vector3f at : new Vector3f[]{ready("l"),ready("r")})
        {
            var ready=EvaRifleKinematics.frameWorldR52(stance,Mth.wrapDegrees(lilith.getYRot()+HELD_YAW)).transformPosition(new Vector3f(at).div(UNIT));
            double[] spot=within(eva.level(),stance,ready.x,ready.z);
            double under=floor(eva.level(),spot[0],stance.y+6,spot[1],18);
            if (!Double.isNaN(under)) lowest=Math.min(lowest,under-stance.y);
        }
        double sunk=Math.max(lowest,-HIPS_DOWN)*EvaKeyPosesR57.ease((t-TURN_AT-2)/12);
        Vec3 hips=draw.scale(3.4*weight).add(facing.scale(1.6*reach-1.5*back)).scale(in).add(0,-(3.5+.8*Math.abs(weight))*in+sunk,0);
        pose.positions.get("root").add(toPose.transformDirection(vec(hips)));
        float twist=(20+32*weight)*in;
        pose.rotations.get("torso_lower").rotationZYX(0,-.4F*twist*Mth.DEG_TO_RAD,(-4-12*reach+5*back)*in*Mth.DEG_TO_RAD);
        pose.rotations.get("torso_upper").rotationZYX(0,-.6F*twist*Mth.DEG_TO_RAD,(-3-8*reach+5*back)*in*Mth.DEG_TO_RAD);
        // The head stays on her.
        if (pose.rotations.containsKey("neck")) pose.rotations.get("neck").rotationY((.35F*twist+18)*in*Mth.DEG_TO_RAD);
        if (pose.rotations.containsKey("head")) pose.rotations.get("head").rotationY((.4F*twist+22)*in*Mth.DEG_TO_RAD);
        pose.dirty();
        Vec3 over=square(new Vec3(0,1,0),lance.along);
        for (String side : new String[]{"l","r"})
        {
            // The foot: planted, the left one towards her and lower on the ramp's steps (its sole laid to their
            // slope), the right one back in the door. It steps to its place as the action begins, and back
            // under the body as the Unit turns to her.
            String foot="foot_"+side;
            float heading=Mth.wrapDegrees(lilith.getYRot()+STANCE_YAW+(side.equals("l")?-30:28));
            Vec3 toes=Vec3.directionFromRotation(0,heading);
            Vec3 spot=stance.add(draw.scale(side.equals("l")?-6.2:6.2)).add(facing.scale(side.equals("l")?1:.4));
            double[] seat=seat(eva.level(),spot.x,spot.z,toes,stance.y+6);
            float slope=(float)seat[1];
            var planted=toPose.transformPosition(vec(new Vec3(spot.x,Double.isNaN(seat[0]) ? stance.y+ANKLE : seat[0],spot.z)));
            var stood=base.matrix(foot).transformPosition(new Vector3f(base.rig.get(foot).pivot()));
            // Where it stands afterwards: the held stance's place for it about the chassis as it will face her,
            // on the floor that is there (the left one comes down on the ramp's steps).
            var ready=EvaRifleKinematics.frameWorldR52(stance,Mth.wrapDegrees(lilith.getYRot()+HELD_YAW))
                    .transformPosition(ready(side).div(UNIT));
            double[] stands=within(eva.level(),stance,ready.x,ready.z);
            ready.x=(float)stands[0];
            ready.z=(float)stands[1];
            // The left foot is flat there, laid on the floor; the right is up on its toes, which are what bear
            // (in the August stance: the lance's own stance has both feet flat).
            float held=Mth.wrapDegrees(lilith.getYRot()+HELD_YAW);
            if (side.equals("l") || EvaLanceHoldR66.stance()!=null)
            {
                double[] laid=seat(eva.level(),ready.x,ready.z,Vec3.directionFromRotation(0,held),stance.y+6);
                if (!Double.isNaN(laid[0])) ready.y=(float)laid[0];
            }
            else
            {
                Vec3 out=Vec3.directionFromRotation(0,held+55);
                double under=floor(eva.level(),ready.x+out.x*TOE*.8,stance.y+6,ready.z+out.z*TOE*.8,18);
                ready.y+=Double.isNaN(under)?0:(float)(under-stance.y);
            }
            var after=toPose.transformPosition(ready);
            float there=Mth.clamp(side.equals("l")?t/6:(t-4)/6,0,1);
            float away=Mth.clamp(side.equals("r")?(t-TURN_AT-2)/8:(t-TURN_AT-8)/8,0,1);
            float set=EvaKeyPosesR57.ease(there)*(1-EvaKeyPosesR57.ease(away));
            float lift=2.4F*(Mth.sin((float)Math.PI*there)+Mth.sin((float)Math.PI*away));
            var ankle=new Vector3f(stood).lerp(planted,EvaKeyPosesR57.ease(there)).lerp(after,EvaKeyPosesR57.ease(away)).add(0,lift/UNIT,0);
            var toward=toPose.transformDirection(vec(toes)).normalize();
            var sole=new Quaternionf().rotationY((float)Math.atan2(-toward.x,-toward.z)*set).rotateX(slope*set);
            EvaDogmaClimbR66.kneeToward(pose,side,ankle,new Vector3f(toward).add(0,.15F,0),set);
            AnatomicalLimbConstraints.reachFoot(pose,profile,side,ankle,sole);
            // The hand: over the shaft from the body's side, the fist closed round it.
            float[] grip=LanceDrawPlanR66.grip(side,t,full);
            if (grip[1]>0) fist(pose,profile,side,toPose.transformPosition(vec(lance.at(grip[0]))),
                    toPose.transformDirection(vec(lance.along)).normalize(),toPose.transformDirection(vec(over)).normalize(),thick(grip[0],lance.scale),grip[2],grip[1]);
        }
        // The lance: its bone laid on the line, at the size it has now.
        if (pose.rig.containsKey("lance"))
        {
            var socket=pose.rig.get("lance");
            var y=toPose.transformDirection(vec(lance.along.scale(-1))).normalize();
            var z=toPose.transformDirection(vec(lance.up)).normalize();
            var fitted=new Matrix4f().translation(toPose.transformPosition(vec(lance.grip)))
                    .mul(new Matrix4f(new Matrix3f(new Vector3f(y).cross(z),y,z))).scale(lance.scale).translate(new Vector3f(MESH_GRIP).negate());
            var parent=socket.parent()==null ? new Matrix4f() : new Matrix4f(pose.matrix(socket.parent()));
            var local=parent.invert().mul(fitted);
            pose.rotations.put("lance",local.getUnnormalizedRotation(new Quaternionf()).normalize());
            pose.positions.put("lance",local.transformPosition(new Vector3f(socket.pivot())).sub(socket.pivot()));
            pose.dirty();
        }
        EvaBodyPose.preserveJointCentres(pose);
        return pose;
    }

    private EvaLanceDrawR66() {}
}
