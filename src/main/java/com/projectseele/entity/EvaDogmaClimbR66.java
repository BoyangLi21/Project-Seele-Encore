package com.projectseele.entity;

import com.projectseele.physics.AnatomicalLimbConstraints;
import com.projectseele.physics.CombatBodyProfiles;
import com.projectseele.world.FacilitySchemaV2;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ridden main-shaft wall. The server carries the chassis; both ends are real landings.
 * <p>
 * The wall is one flat armoured face with a lit band every eight blocks, in a shaft too wide to brace across
 * (41 by 35 against a 60-block Unit). The Unit climbs it on its hands and toes: the fingers hooked into the
 * bands, the toes kicked into the plate with the knees out to the sides, the body hung back off its arms. A hand
 * and the opposite foot move together, then the other pair; a hand lets go only once the other pair holds.
 * <p>
 * The drawn pose is a function of where the chassis is and nothing else, so going down plays the climb backwards
 * and a Unit that stops holds the move it was in:
 * <ul>
 * <li>from the wall's foot up to {@link #ZONE} blocks under the lip, {@link #onWall}: every hand and foot has a
 * hold fixed on the wall until its turn to move, the first holds of the feet being where they stand on the floor;</li>
 * <li>over the last {@link #ZONE} blocks the Unit goes over the lip as it goes over any ledge that high (the
 * ledge climb of {@link EvaClimbChoreographyR57}: hang, pull up, press, a knee and a foot on the top, stand),
 * along that climb's own path.</li>
 * </ul>
 */
final class EvaDogmaClimbR66
{
    /** How far the chassis' middle stands off the wall while on it (blocks): the ledge climb's own distance. */
    private static final double STAND=EvaScale.NORMAL_WIDTH*.5+1;
    /** How far past the face the Unit is set down on the lip. */
    private static final double LIP=10;
    /** The last stretch under the lip, climbed as a ledge. */
    private static final double ZONE=62;
    /** Blocks a tick on the wall; share of the ledge climb a tick over the lip. */
    private static final double SPEED=.85,OVER=1/75.0;
    /** Ticks the chassis is held still at either end before it is let go. */
    private static final int ARRIVE=5;
    /**
     * Where the elbows point on the wall (out, up, back in the body's frame): out to the sides and down, as an arm
     * climbs, so the forearm comes up to the plate with its palm on it (EvaClimbHandsR66). Pointed down and back
     * (.55, -.65, .5) the hand had to be wrung round its forearm to lie on the plate.
     */
    private static final float ELBOW_OUT=1,ELBOW_DOWN=-.55F,ELBOW_BACK=.3F;
    /** The ledge climb's progress as the hands take the edge, and the share of it over which the wall pose gives way. */
    private static final float HANG=.2F,GIVE=.2F;

    private record Wall(BlockPos marker,double foot,double top,double face,double minZ,double maxZ)
    {
        double lip() { return face+LIP; }
        double grip() { return face-STAND; }
        double zone() { return top-ZONE; }
    }
    /**
     * Where along each wall (the chassis' z) it is gripped: across the whole open width of its shaft, the Unit's
     * own half width in from either side. (R66; the promo capture, 2026-12-03, and any pilot: it was a strip of four
     * or five blocks in the middle, and a Unit come up to the wall anywhere else along its 37 or 29 blocks got no
     * grip and no hint. Read from the saved world: the lower shaft is open over z 225 to 261, with a kerb on the
     * lip at 260; the upper over z 173 to 201, its lip clear across. The plate and its lit bands run the width.)
     */
    private static final Wall LOWER=new Wall(new BlockPos(146,-1054,242),-1264,-1051,145,234,251);
    private static final Wall UPPER=new Wall(new BlockPos(151,-469,188),-1051,-466,150,182,192);

    private static Wall wall(EvaUnit01Entity eva)
    {
        if (eva.getZ()>=LOWER.minZ && eva.getZ()<=LOWER.maxZ) return LOWER;
        if (eva.getZ()>=UPPER.minZ && eva.getZ()<=UPPER.maxZ) return UPPER;
        return null;
    }

    static void define(SynchedEntityData data) { data.define(EvaUnit01Entity.DOGMA_GRIP_R66, false); }
    static boolean active(EvaUnit01Entity eva) { return eva.getEntityData().get(EvaUnit01Entity.DOGMA_GRIP_R66); }

    private static boolean installed(EvaUnit01Entity eva,Wall wall)
    {
        // The dimension first: asked of any other, the interlocks' record would be made there.
        return wall!=null && eva.level() instanceof net.minecraft.server.level.ServerLevel server
                && eva.level().dimension().equals(FacilitySchemaV2.DIMENSION) && com.projectseele.world.DogmaInterlocks.released(server)
                && eva.level().hasChunkAt(wall.marker)
                && eva.level().getBlockState(wall.marker).is(Blocks.CHISELED_POLISHED_BLACKSTONE);
    }

    static boolean toggle(EvaUnit01Entity eva, ServerPlayer pilot)
    {
        if (eva.getControllingPassenger() != pilot) return false;
        if (active(eva))
        {
            release(eva);
            return true;
        }
        double feet = eva.getY();
        Wall wall=wall(eva);
        if (eva.isPilotControlLocked() || eva.isPilotProne() || eva.isPilotCrouching()
                || !installed(eva,wall) || feet < wall.foot - .5) return false;
        boolean byWall = Math.abs(eva.getBoundingBox().maxX - wall.face) <= 2.5;
        boolean onLip = feet >= wall.top - .1 && feet <= wall.top+3
                && eva.getX() >= wall.face - 9 && eva.getX() <= wall.lip() + 3;
        if ((!byWall || feet>wall.top+.6) && !onLip) return false;
        eva.getEntityData().set(EvaUnit01Entity.DOGMA_GRIP_R66,true);
        eva.dogmaDirectionR66=0;
        eva.dogmaSettleR66=0;
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
        pilot.displayClientMessage(Component.translatable("message.projectseele.dogma_climb.controls",
                Component.keybind("key.forward"),Component.keybind("key.back"),Component.keybind("key.jump")),true);
        return true;
    }

    static boolean hint(EvaUnit01Entity eva)
    {
        Wall wall=wall(eva);
        if (wall==null || active(eva) || eva.getX()<wall.face-12 || eva.getX()>wall.lip()+3
                || eva.getY()<wall.foot-.5 || eva.getY()>wall.top+3
                || !(eva.getControllingPassenger() instanceof ServerPlayer pilot) || !installed(eva,wall)) return false;
        pilot.displayClientMessage(Component.translatable("message.projectseele.dogma_climb.grip",Component.keybind("key.jump")),true);
        return true;
    }

    private static void release(EvaUnit01Entity eva)
    {
        eva.getEntityData().set(EvaUnit01Entity.DOGMA_GRIP_R66,false);
        eva.dogmaDirectionR66=0;
        eva.dogmaSettleR66=0;
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
    }

    /**
     * On a client: the body turned square to the wall. While the wall holds the Unit its pilot's client no longer
     * turns the body, and the server's turn is not what a client draws: left alone, the Unit climbed turned from
     * the wall by whatever heading it had gripped at (24 degrees in one capture, for the whole wall).
     */
    static void face(EvaUnit01Entity eva)
    {
        float from=eva.yBodyRot,to=Mth.approachDegrees(from,-90,15);
        eva.setYRot(to);
        eva.yRotO=eva.yBodyRotO=eva.yHeadRotO=from;
        eva.yBodyRot=eva.yHeadRot=to;
    }

    static void step(EvaUnit01Entity eva)
    {
        Wall wall=wall(eva);
        if (!(eva.getControllingPassenger() instanceof Player) || eva.isPilotControlLocked()
                || eva.isPilotProne() || eva.isPilotCrouching() || !installed(eva,wall))
        {
            release(eva);
            return;
        }
        eva.setYRot(-90);
        eva.yBodyRot = -90;
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
        if (eva.dogmaSettleR66>0)
        {
            // At the lip or the floor: held where it stands for a few ticks before the wall lets go. A pilot's
            // client draws the chassis two or three ticks behind the server and takes the chassis over from where
            // it draws it: let go on arrival, it was still blocks short (3.7 at the lip), the server refused its
            // first move, and the Unit walked off by itself for a second.
            if (++eva.dogmaSettleR66>ARRIVE)
            {
                eva.finishCapturedActionEndpointR45();
                release(eva);
            }
            return;
        }
        int forward=eva.level().getGameTime()<=eva.dogmaInputUntilR66?eva.dogmaDirectionR66:0;
        if (forward == 0) return;
        double x=eva.getX(),y = eva.getY();
        if (y>wall.zone()+1e-4 || forward>0 && y>=wall.zone()-1e-4)
        {
            // Over the lip, along the ledge climb's own path. Gripped further in on the lip than that path ends,
            // the Unit first backs up to its end.
            if (x>wall.lip()+.02)
            {
                eva.move(MoverType.SELF,new Vec3(Math.max(wall.lip()-x,-.95),0,0));
            }
            else
            {
                float before=progress(wall,x,y),p=(float)Mth.clamp(before+forward*OVER,HANG,1);
                float[] path=over(p);
                // No collision on the way, as on any ledge climb: the chassis' box passes the lip's corner while
                // the body is drawn pressing up over it. The lip and the room over it are the shaft's own.
                eva.setPos(wall.grip()+(wall.lip()-wall.grip())*path[1],wall.zone()+ZONE*path[0],eva.getZ());
                eva.setOnGround(true);
                overFoley(eva,wall,before,p);
                if (forward>0 && p>=.999F) eva.dogmaSettleR66=1;
            }
            eva.setDeltaMovement(Vec3.ZERO);
            eva.resetFallDistance();
            return;
        }
        // The posed chassis can extend beyond the nominal 17-block width.
        // Leave room for its actual forward extent before moving it vertically.
        Vec3 delta;
        if (Math.abs(x-wall.grip())>.02)
            delta = new Vec3(Mth.clamp(wall.grip()-x,-.95,.95),0,0);
        else
        {
            int handY = Mth.clamp(Mth.floor(y) + 30, (int)wall.foot + 4, (int)wall.top - 2);
            BlockPos contact = new BlockPos((int)wall.face,handY,Mth.floor(eva.getZ()));
            var state = eva.level().getBlockState(contact);
            if (state.getCollisionShape(eva.level(),contact).isEmpty())
            {
                release(eva);
                return;
            }
            delta = new Vec3(0,Mth.clamp(forward*SPEED,wall.foot-y,wall.zone()-y),0);
        }
        eva.move(MoverType.SELF,delta);
        eva.setDeltaMovement(Vec3.ZERO);
        eva.resetFallDistance();
        wallFoley(eva,wall,y,eva.getY());
        if (forward < 0 && eva.getY() <= wall.foot + .01) eva.dogmaSettleR66=1;
    }

    /**
     * The ledge climb's progress for a chassis at this place over the lip. Rise and advance both only grow with
     * it, so their sum finds it: the place is the server's, drawn a tick or two late, and the pose follows the
     * place.
     */
    private static float progress(Wall wall,double x,double y)
    {
        double travel=wall.lip()-wall.grip(),want=Mth.clamp(y-wall.zone(),0,ZONE)+Mth.clamp(x-wall.grip(),0,travel);
        float low=HANG,high=1;
        for (int i=0;i<18;i++)
        {
            float mid=(low+high)/2;
            float[] path=over(mid);
            if (ZONE*path[0]+travel*path[1]<want) low=mid; else high=mid;
        }
        return (low+high)/2;
    }

    /**
     * {rise, advance} over the lip at the ledge climb's progress, each 0..1. The rise is that climb's own. The
     * advance onto the lip begins where that climb's does and runs to its very end (that climb is forward by .97
     * and stands still for its last frames): the chassis keeps moving until the pose has stood up, so every
     * moment of the pose has a place of its own.
     */
    private static float[] over(float progress)
    {
        return new float[]{EvaClimbChoreographyR57.path(ZONE,progress)[0],EvaKeyPosesR57.ease((progress-.88F)/.12F)};
    }

    // The climb on the wall. Blocks, measured on Unit-01's rig: the hips stand 35.9 over the soles, the shoulders
    // 48.4; an arm reaches 19.4 from shoulder to wrist, a leg 30.1 from hip to ankle; the ankle is 5.8 over the sole.
    /** One hand's (and one foot's) climb from hold to hold. A band every eight blocks: a hand takes every second one. */
    private static final float CYCLE=16;
    /** Share of a cycle a hand or foot is off the wall. Under a half, so one pair holds before the other lets go. */
    private static final float SWING=.4F;
    /** A foot lets go this share of a cycle after the opposite hand. */
    private static final float FOOT_LAG=.05F;
    /** Where the cycle stands at the wall's foot: both hands on the wall and both feet still on the floor. */
    private static final float START=.425F;
    /**
     * A hand's wrist over the chassis' feet as it takes a hold (the fingers reach {@link #FINGERS} further, onto
     * a band), and a foot's ankle. By the cycle's end each is {@code CYCLE*(1-SWING)} lower against the body.
     */
    private static final float WRIST_HIGH=61.4F,ANKLE_HIGH=18.2F,FINGERS=3;
    /** Holds to each side of the body's middle. */
    private static final float HAND_OUT=7.2F,FOOT_OUT=6.6F;
    /** The wrist off the wall with the palm on it, and the ankle with the toes in it. */
    private static final float WRIST_OFF=1.4F,ANKLE_OFF=5.05F;
    /** The foot's toes up off the level and out to its side, kicked into the plate (degrees). */
    private static final float TOE_UP=12,TOE_OUT=22;
    /**
     * The knee stands out to its side and this much towards the wall with the hips KNEE_FREE blocks or more off
     * it, and not towards it at all from KNEE_ROOM blocks.
     */
    private static final float KNEE_IN=.75F,KNEE_ROOM=8,KNEE_FREE=16.5F;
    /** How near the wall the chassis' middle can stand upright with its horn clear of the plate. */
    private static final float HORN=10.2F;
    /** How far a hand or foot comes off the wall on its way to the next hold. */
    private static final float HAND_CLEAR=3.2F,FOOT_CLEAR=3.6F;
    /** The pelvis back off the chassis' middle and down, and the trunk's lean in to the wall (degrees). */
    private static final float HIPS_BACK=10.3F,HIPS_DOWN=0,LEAN_LOW=22,LEAN_HIGH=12;
    /** Blocks over the wall's foot by which the body has swung out into the climb. */
    private static final float SETTLE=14;
    private static final float UNIT=EvaScale.RENDER_SCALE;

    static EvaBodyPose.Sample pose(EvaUnit01Entity eva, EvaBodyPose.Sample base, float partial)
    {
        Wall wall=wall(eva);
        if (wall==null) return EvaBodyPose.copy(base);
        double x=Mth.lerp(partial,eva.xo,eva.getX()),y=Mth.lerp(partial,eva.yo,eva.getY());
        if (y<=wall.zone()+1e-4) return onWall(eva,base,wall,x,y);
        float p=progress(wall,x,y);
        float[] path=over(p);
        var over=EvaClimbChoreographyR57.pose(eva,base,p,path[0],path[1],(float)ZONE,(float)(wall.lip()-wall.grip()));
        float given=EvaKeyPosesR57.ease((p-HANG)/GIVE);
        if (given>=1) return over;
        // From the plate to the edge. The climb on the plate carries on under the lip, every hold where it was,
        // and gives way in this order, so that something always holds:
        // the right hand is taken from the plate out, up and onto the edge instead of to its next hold, then the
        // left; with a hand on the edge the feet let go, the trunk straightens and the hips are drawn in last.
        // (Turned joint by joint from the one pose to the other, the arms swung the hands through the wall's
        // corner; with the hips drawn in while the trunk still leaned in, the head went into it; with the trunk
        // straightened first, the feet came off the wall before a hand had the edge.)
        var held=onWall(eva,base,wall,wall.grip(),y);
        var pose=blend(held,over,EvaKeyPosesR57.ease((given-.45F)/.3F),EvaKeyPosesR57.ease((given-.55F)/.45F));
        var profile=CombatBodyProfiles.get(eva);
        float hang=EvaKeyPosesR57.ease((given-.5F)/.5F);
        for (String side : new String[]{"l","r"})
        {
            float out=side.equals("l")?-1:1;
            String foot="foot_"+side,hand="hand_"+side;
            // The foot: on its hold, whatever the trunk does over it, then let down to hang.
            var ankle=held.matrix(foot).transformPosition(new Vector3f(held.rig.get(foot).pivot()));
            AnatomicalLimbConstraints.reachFoot(pose,profile,side,ankle,held.matrix(foot).getNormalizedRotation(new Quaternionf()));
            for (String bone : new String[]{"leg_"+side,"shin_"+side,foot}) pose.rotations.get(bone).slerp(over.rotations.get(bone),hang);
            pose.dirty();
            float go=Mth.clamp(side.equals("r")?given/.5F:(given-.5F)/.5F,0,1),moved=EvaKeyPosesR57.ease(go);
            var from=held.matrix(hand).transformPosition(new Vector3f(held.rig.get(hand).pivot()));
            var to=over.matrix(hand).transformPosition(new Vector3f(over.rig.get(hand).pivot()));
            var wrist=from.lerp(to,moved).add(0,0,HAND_CLEAR*Mth.sin((float)Math.PI*go)/UNIT);
            var elbow=new Vector3f(ELBOW_OUT*out,ELBOW_DOWN,ELBOW_BACK).lerp(new Vector3f(out,-.3F,.35F),moved);
            AnatomicalLimbConstraints.reachHand(pose,profile,side,wrist,elbow);
            turn(pose,hand,held.matrix(hand).getNormalizedRotation(new Quaternionf())
                    .slerp(over.matrix(hand).getNormalizedRotation(new Quaternionf()),moved));
        }
        EvaBodyPose.preserveJointCentres(pose);
        return pose;
    }

    private static EvaBodyPose.Sample onWall(EvaUnit01Entity eva,EvaBodyPose.Sample base,Wall wall,double x,double y)
    {
        var pose=EvaBodyPose.copy(base);
        var profile=CombatBodyProfiles.get(eva);
        float climbed=(float)(y-wall.foot),tall=(float)(wall.top-wall.foot);
        float face=-(float)(wall.face-x)/UNIT;
        float settle=EvaKeyPosesR57.ease(climbed/SETTLE);
        float cycle=climbed/CYCLE+START;
        // The body: hung back off the arms, leaning in from the hips, carried towards the hand that holds highest
        // and rising a little faster as each pair takes its holds.
        float turn=(float)(cycle*2*Math.PI);
        float sway=1.3F*Mth.sin(turn+.9F)*settle,surge=.7F*Mth.sin(2*turn+.6F)*settle;
        // Standing at the wall's foot, upright, the horn reaches the plate from nearer than HORN: until the body
        // hangs back off its arms it is kept that far off (the chassis may have taken hold pressed to the wall).
        float near=Math.max(0,HORN-(float)(wall.face-x))*(1-settle);
        var root=pose.positions.get("root");
        root.add(sway/UNIT,(surge-HIPS_DOWN*settle-held(climbed))/UNIT,(HIPS_BACK*settle+near)/UNIT);
        pose.rotations.get("torso_lower").rotationZYX(2.5F*Mth.sin(turn+.9F)*settle*Mth.DEG_TO_RAD,0,-LEAN_LOW*settle*Mth.DEG_TO_RAD);
        pose.rotations.get("torso_upper").rotationZYX(-5*Mth.sin(turn+.5F)*settle*Mth.DEG_TO_RAD,4*Mth.sin(turn+.5F)*settle*Mth.DEG_TO_RAD,-LEAN_HIGH*settle*Mth.DEG_TO_RAD);
        if (pose.rotations.containsKey("neck")) pose.rotations.get("neck").rotationX(20*settle*Mth.DEG_TO_RAD);
        if (pose.rotations.containsKey("head")) pose.rotations.get("head").rotationX(24*settle*Mth.DEG_TO_RAD);
        pose.dirty();
        for (String side : new String[]{"l","r"})
        {
            float out=side.equals("l")?-1:1;
            // The right hand goes with the left foot.
            float handTurn=cycle+(side.equals("r")?0:.5F),footTurn=cycle+(side.equals("l")?0:.5F)+FOOT_LAG;
            // The hand: fingers up onto the band, the palm on the plate, the elbow down and out.
            float[] hand=hold(handTurn,climbed,WRIST_HIGH,tall-2-FINGERS);
            float handOff=HAND_CLEAR*Mth.sin((float)Math.PI*hand[1])*Math.min(1,Math.abs(hand[2])/4);
            var wrist=new Vector3f(out*HAND_OUT/UNIT,hand[0]/UNIT,face+(WRIST_OFF+handOff)/UNIT);
            AnatomicalLimbConstraints.reachHand(pose,profile,side,wrist,new Vector3f(ELBOW_OUT*out,ELBOW_DOWN,ELBOW_BACK));
            turn(pose,"hand_"+side,palmOnWall(side,handOff/HAND_CLEAR));
            // The foot: its toes kicked into the plate, the heel hanging, the knee out to its side (a foot set
            // flat on the plate has its shin along the wall, and an ankle folded past a right angle).
            float took=firstHold(footTurn,climbed);
            Vector3f ankle;float onPlate;
            if (climbed>=took)
            {
                float[] foot=hold(footTurn,climbed,ANKLE_HIGH,tall);
                float footOff=FOOT_CLEAR*Mth.sin((float)Math.PI*foot[1]);
                ankle=new Vector3f(out*FOOT_OUT/UNIT,foot[0]/UNIT,face+(ANKLE_OFF+footOff)/UNIT);
                onPlate=1;
            }
            else
            {
                // Still on the floor it stands on, or on its way from there to its first hold. It leaves the floor
                // in its turn, and no later than the other foot takes the wall: the body is pulled up from then.
                float leaves=Math.min(took-SWING*CYCLE,FIRST),share=climbed<=leaves?0:(climbed-leaves)/(took-leaves);
                var standing=new Vector3f(pose.rig.get("foot_"+side).pivot()).add(0,-climbed/UNIT,0);
                float footOff=FOOT_CLEAR*Mth.sin((float)Math.PI*share);
                var first=new Vector3f(out*FOOT_OUT/UNIT,(took+ANKLE_HIGH-climbed)/UNIT,face+(ANKLE_OFF+footOff)/UNIT);
                onPlate=EvaKeyPosesR57.ease(share);
                ankle=standing.lerp(first,onPlate);
            }
            // The knee is out to its side as soon as the foot is off the floor (turned out only as the foot neared
            // the plate, it went at the wall first, three blocks into it on the first high step), and the nearer
            // the hips are to the wall the further out it stands: there is no room for it in front of them.
            var hip=pose.matrix("leg_"+side).transformPosition(new Vector3f(pose.rig.get("leg_"+side).pivot()));
            float forward=Mth.clamp(((hip.z-face)*UNIT-KNEE_ROOM)/(KNEE_FREE-KNEE_ROOM),0,1)*KNEE_IN;
            // The foot turns out after its knee, by most of what the knee does, and the ankle is set nearer the
            // wall for it: the toes stay on the plate.
            float open=TOE_OUT+.6F*(float)Math.toDegrees(Math.atan2(1,forward)-Math.atan2(1,KNEE_IN));
            ankle.z-=ANKLE_OFF*(1-Mth.cos(open*Mth.DEG_TO_RAD)/Mth.cos(TOE_OUT*Mth.DEG_TO_RAD))*onPlate/UNIT;
            // The toes turn out with the knee, and tip up as the foot nears the plate: turned out later than the
            // knee, the foot was twisted sixty degrees against its shin as it left the floor.
            float opened=EvaKeyPosesR57.ease(Math.min(1,onPlate*4));
            var sole=new Quaternionf().rotationY(-out*open*opened*Mth.DEG_TO_RAD).rotateX(TOE_UP*onPlate*Mth.DEG_TO_RAD);
            kneeOut(pose,side,ankle,forward,opened);
            AnatomicalLimbConstraints.reachFoot(pose,profile,side,ankle,sole);
        }
        EvaBodyPose.preserveJointCentres(pose);
        return pose;
    }

    /**
     * Where a hand or foot is in its climb: {height of its joint over the chassis' feet now, share of its move
     * off the wall done (0 while it holds), how far that move takes it, the height over the wall's foot at which
     * the chassis stood when the hold it is leaving was taken (while it holds: the hold it has), and the same for
     * the hold it is going to or has}.
     * A hold is fixed on the wall from the moment it is taken; it is {@code high} over the chassis' feet then,
     * and no higher on the wall than {@code most}. The hands' first holds were taken, by this count, before the
     * climb began: they are where the hands are set on the wall as the Unit takes hold of it.
     */
    private static float[] hold(float turn,float climbed,float high,float most)
    {
        float index=(float)Math.floor(turn),share=turn-index;
        float taken=(index+SWING-(turn-climbed/CYCLE))*CYCLE,before=taken-CYCLE;
        float to=Math.min(taken+high,most),from=Math.min(before+high,most);
        if (share>=SWING) return new float[]{to-climbed,0,0,taken,taken};
        float moved=EvaKeyPosesR57.ease(share/SWING);
        return new float[]{Mth.lerp(moved,from,to)-climbed,share/SWING,to-from,before,taken};
    }

    /** The chassis' height over the wall's foot as a foot whose turn this is first takes a hold on the wall. */
    private static float firstHold(float turn,float climbed)
    {
        float shift=turn-climbed/CYCLE;
        return ((float)Math.ceil(shift-SWING)+SWING-shift)*CYCLE;
    }
    /** The same for the foot that takes the wall first (the right one). */
    private static final float FIRST=(1+SWING-.5F-FOOT_LAG-START)*CYCLE;

    /**
     * How far under the chassis the body is still drawn as the climb begins. A standing Unit's legs are straight:
     * the chassis cannot rise a block with both feet on the floor. So the body stays where it stood, hung back off
     * its hands, while the first foot is set high on the wall (the chassis {@link #FIRST} up by then); then it
     * stands up on that foot, pulled up after the chassis, the other foot leaving the floor as it goes, and has
     * caught the chassis as that foot takes its own hold. The holds are where the chassis' rise puts them, not
     * lower for this: a foot set lower for a body still down was out of the leg's reach once the body was up.
     */
    private static float held(float climbed)
    {
        if (climbed<=0) return 0;
        return climbed<=FIRST ? climbed : FIRST*(1-EvaKeyPosesR57.ease((climbed-FIRST)/(CYCLE*.5F)));
    }

    /** The hand's turn with its fingers up the wall and its palm on it; coming off, the fingers tip towards the wall. */
    private static Quaternionf palmOnWall(String side,float off)
    {
        float out=side.equals("l")?-1:1;
        return palmTo(side,new Vector3f(-out*.18F,1,0),new Vector3f(0,0,-1)).rotateLocalX(-.5F*off);
    }

    /** A hand's turn (in the pose's space) with its fingers along one direction and its palm facing another. */
    static Quaternionf palmTo(String side,Vector3f fingersTo,Vector3f palmTo)
    {
        float out=side.equals("l")?-1:1;
        // As the arm hangs the fingers point down and the palm faces in and a little forward (measured on the mesh).
        var fingers=new Vector3f(0,-1,0);var palm=new Vector3f(-out*.78F,0,-.63F).normalize();
        return new Quaternionf().setFromNormalized(frame(fingersTo,palmTo).mul(frame(fingers,palm).transpose()));
    }

    /**
     * The thigh turned so the knee stands out to its side of the line from hip to ankle, and a little towards the
     * wall: the foot solver that follows keeps the thigh's own twist, so the knee goes where this points it. Left
     * to the bind pose's twist the knee went straight at the wall and into it.
     */
    private static void kneeOut(EvaBodyPose.Sample pose,String side,Vector3f ankle,float forward,float weight)
    {
        float out=side.equals("l")?-1:1;
        kneeToward(pose,side,ankle,new Vector3f(out,.15F,-forward),weight);
    }

    /** The thigh turned so the knee stands to this side (a direction in the pose's space) of the line from hip to ankle. */
    static void kneeToward(EvaBodyPose.Sample pose,String side,Vector3f ankle,Vector3f toward,float weight)
    {
        if (weight<=0) return;
        String leg="leg_"+side,marker="r30_knee_socket_"+side;
        var hipBind=new Vector3f(pose.rig.get(leg).pivot());
        var kneeBind=pose.rig.containsKey(marker)?new Vector3f(pose.rig.get(marker).pivot())
                :new Vector3f(pose.rig.get("shin_"+side).pivot()).add(0,11.4F/16,0);
        float thigh=kneeBind.distance(hipBind),shin=pose.rig.get("foot_"+side).pivot().distance(kneeBind);
        var hip=pose.matrix(leg).transformPosition(new Vector3f(hipBind));
        var line=new Vector3f(ankle).sub(hip);
        float reach=Mth.clamp(line.length(),Math.abs(thigh-shin)+1e-3F,thigh+shin-1e-3F);
        line.normalize();
        float along=(thigh*thigh-shin*shin+reach*reach)/(2*reach),off=(float)Math.sqrt(Math.max(0,thigh*thigh-along*along));
        var pole=new Vector3f(toward);
        var bend=pole.fma(-pole.dot(line),line).normalize();
        var axis=new Vector3f(line).mul(along).fma(off,bend).normalize();
        var turned=new Quaternionf().setFromNormalized(frame(axis,bend).mul(frame(new Vector3f(kneeBind).sub(hipBind),new Vector3f(0,0,-1)).transpose()));
        String parent=pose.rig.get(leg).parent();
        var held=parent==null?new Quaternionf():pose.matrix(parent).getNormalizedRotation(new Quaternionf());
        pose.rotations.get(leg).slerp(held.invert().mul(turned),Mth.clamp(weight,0,1));
        pose.dirty();
    }

    /** Columns: first, the part of second square to it, and their cross. */
    static Matrix3f frame(Vector3f first,Vector3f second)
    {
        var a=new Vector3f(first).normalize();var b=new Vector3f(second).fma(-second.dot(a),a).normalize();
        return new Matrix3f().setColumn(0,a).setColumn(1,b).setColumn(2,new Vector3f(a).cross(b));
    }

    /** Give a bone this turn in the pose's own space, whatever its parents'. */
    static void turn(EvaBodyPose.Sample pose,String bone,Quaternionf turn)
    {
        String parent=pose.rig.get(bone).parent();
        var held=parent==null?new Quaternionf():pose.matrix(parent).getNormalizedRotation(new Quaternionf());
        pose.rotations.put(bone,held.invert().mul(turn));
        pose.dirty();
    }

    /** From one pose to the other: the joints' turns by one share, the places (the root's above all) by another. */
    private static EvaBodyPose.Sample blend(EvaBodyPose.Sample from,EvaBodyPose.Sample to,float turned,float placed)
    {
        var pose=EvaBodyPose.copy(from);
        for (var entry : to.rotations.entrySet())
        {
            var own=pose.rotations.get(entry.getKey());
            if (own!=null) own.slerp(entry.getValue(),turned);
        }
        for (var entry : to.positions.entrySet())
        {
            var own=pose.positions.get(entry.getKey());
            if (own!=null) own.lerp(entry.getValue(),placed);
        }
        pose.dirty();
        return pose;
    }

    /** A hand slapped onto a band, a foot set on the plate: told as each pair takes its holds, going up or down. */
    private static void wallFoley(EvaUnit01Entity eva,Wall wall,double before,double now)
    {
        float from=(float)((before-wall.foot)/CYCLE)+START,to=(float)((now-wall.foot)/CYCLE)+START;
        for (int pair=0;pair<2;pair++)
        {
            float shift=pair*.5F-SWING;
            if (Math.floor(from+shift)==Math.floor(to+shift)) continue;
            Vec3 at=new Vec3(wall.face-1,now+WRIST_HIGH*.6,eva.getZ()+(pair==0?HAND_OUT:-HAND_OUT));
            CombatFoleyR36.step(eva,at,false,.55F);
        }
    }

    /** Over the lip: the ledge climb's own sounds, as its progress passes them either way. */
    private static void overFoley(EvaUnit01Entity eva,Wall wall,float before,float now)
    {
        Vec3 top=new Vec3(wall.face+3,wall.top,eva.getZ());
        if (crossed(before,now,.45F)) CombatFoleyR36.load(eva);
        if (crossed(before,now,.82F)) CombatFoleyR36.step(eva,top,false,.9F);
        if (crossed(before,now,.91F)) CombatFoleyR36.step(eva,top,false,.8F);
    }

    private static boolean crossed(float before,float now,float mark)
    {
        return before<mark!=now<mark;
    }

    private EvaDogmaClimbR66() {}
}
