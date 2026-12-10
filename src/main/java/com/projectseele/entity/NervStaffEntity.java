package com.projectseele.entity;

import com.projectseele.world.NervStaffDialogue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;

/** Persistent posted personnel. Only an active, nearby operator task runs navigation. */
public final class NervStaffEntity extends PathfinderMob
{
    private static final EntityDataAccessor<String> SKIN=SynchedEntityData.defineId(NervStaffEntity.class,EntityDataSerializers.STRING);
    /** Who it is: the client picks a person's own skin by it (NervStaffSkins). */
    private static final EntityDataAccessor<String> MEMBER=SynchedEntityData.defineId(NervStaffEntity.class,EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ACTIVITY=SynchedEntityData.defineId(NervStaffEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> PRESS_TARGET=SynchedEntityData.defineId(NervStaffEntity.class,EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Long> PRESS_START=SynchedEntityData.defineId(NervStaffEntity.class,EntityDataSerializers.LONG);
    private String role="technician";
    private BlockPos station=BlockPos.ZERO;
    private java.util.UUID requester;
    private String operation="";
    private int variant,taskTicks,pressTicks,returnTicks,pressCount,settleTicks=10;
    private float stationYaw;
    private boolean returning;
    /** R66: symbolic console work (StaffConsoleDirectorR66). Never busy(): a real order takes the actor at once. */
    private boolean atWork,crew;
    private long greetedAt=Long.MIN_VALUE/2;
    /** The drawn arms, eased from frame to frame (the renderer's). */
    public com.projectseele.world.StaffArmsR66 arms;
    /** R66: how far down on a low seat the figure is drawn, 0 standing to 1 seated, this tick and the last (the client's). */
    public float sit,sitO;
    private BlockPos control,approach;
    public NervStaffEntity(EntityType<? extends NervStaffEntity> type,Level level)
    {
        super(type,level);setPersistenceRequired();setInvulnerable(true);
    }
    public static AttributeSupplier.Builder createAttributes()
    {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.25).add(Attributes.FOLLOW_RANGE,16);
    }
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(SKIN,"technician");entityData.define(MEMBER,"");entityData.define(ACTIVITY,0);entityData.define(PRESS_TARGET,BlockPos.ZERO);entityData.define(PRESS_START,-1L);}
    public void assign(String id,String name,String role,String skin,BlockPos station)
    {
        entityData.set(MEMBER,id);this.role=role;this.station=station;entityData.set(SKIN,skin.matches("[a-z0-9_]{1,40}")?skin:"technician");setCustomName(net.minecraft.network.chat.Component.literal(name));setCustomNameVisible(false);
    }
    public String memberId(){return entityData.get(MEMBER);}
    public String staffRole(){return role;}
    public String skin(){return entityData.get(SKIN);}
    public int activity(){return com.projectseele.world.StaffGestureR66.kind(entityData.get(ACTIVITY));}
    public int gesture(){return entityData.get(ACTIVITY);}
    public long gestureStart(){return entityData.get(PRESS_START);}
    /** Takes no order, carries none out and is not on the way back from one. */
    public boolean free(){return isAlive()&&requester==null&&!returning&&pressTicks==0&&settleTicks==0&&!isPassenger();}
    public boolean atWork(){return atWork;}
    public boolean greetedWithin(int ticks){return level().getGameTime()-greetedAt<ticks;}
    public float stationYaw(){return stationYaw;}
    /** A gesture of StaffGestureR66 with its point's block. Looks only: no block is touched and nobody is told. */
    public void work(int packed,BlockPos target)
    {
        atWork=true;entityData.set(PRESS_TARGET,target.immutable());entityData.set(PRESS_START,level().getGameTime());entityData.set(ACTIVITY,packed);
    }
    public void walkOnly(java.util.function.Predicate<BlockPos> cells){if(getNavigation() instanceof StaffNavigationR26 way)way.allowed=cells;}
    /** On the way between two stations. */
    public void workWalk(){atWork=true;entityData.set(PRESS_START,-1L);entityData.set(ACTIVITY,1);}
    public void endWork()
    {
        walkOnly(null);if(!atWork)return;
        // Whoever sits stays seated between two pieces of work, and while he is talked to.
        atWork=false;entityData.set(PRESS_START,-1L);entityData.set(ACTIVITY,entityData.get(ACTIVITY)&com.projectseele.world.StaffGestureR66.SEATED);
    }
    /** An extra of StaffConsoleDirectorR66 (a reserve desk's, or an operator a station table brings itself): never saved, gone with its room's last visitor. */
    public void crew(){crew=true;settleTicks=0;setNoAi(true);}
    public boolean isCrew(){return crew;}
    @Override public boolean shouldBeSaved(){return !crew&&super.shouldBeSaved();}
    @Override protected float tickHeadTurn(float yaw,float step)
    {
        if((entityData.get(ACTIVITY)&(com.projectseele.world.StaffGestureR66.WORK|com.projectseele.world.StaffGestureR66.SEATED))==0)return super.tickHeadTurn(yaw,step);
        // At a console the body keeps its own turn while the head looks about.
        yBodyRot=net.minecraft.util.Mth.approachDegrees(yBodyRot,getYRot(),14);return step;
    }
    public int pressCount(){return pressCount;}
    public BlockPos pressTarget(){return entityData.get(PRESS_TARGET);}
    public float pressBlend(float partial)
    {
        long start=entityData.get(PRESS_START);if(start<0||activity()!=2)return 0;
        float age=level().getGameTime()-start+partial;
        float t=age<6?net.minecraft.util.Mth.clamp(age/6,0,1):age<10?1:net.minecraft.util.Mth.clamp((16-age)/6,0,1);
        return t*t*(3-2*t);
    }
    @Override protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level)
    {return new StaffNavigationR26(this,level);}
    public boolean beginPressGesture(BlockPos target)
    {
        if(entityData.get(PRESS_START)<0){entityData.set(PRESS_TARGET,target.immutable());entityData.set(PRESS_START,level().getGameTime());entityData.set(ACTIVITY,2);}
        return level().getGameTime()-entityData.get(PRESS_START)>=6;
    }
    public BlockPos station(){return station;}
    public boolean busy(){return requester!=null;}
    public java.util.UUID requester(){return requester;}
    public void stationYaw(float yaw){stationYaw=yaw;}
    public void begin(java.util.UUID requester,String operation,int variant,BlockPos control,BlockPos approach)
    {
        endWork();this.requester=requester;this.operation=operation;this.variant=variant;this.control=control;this.approach=approach;taskTicks=pressTicks=0;returning=false;setNoAi(false);entityData.set(ACTIVITY,1);getNavigation().moveTo(approach.getX()+.5,approach.getY(),approach.getZ()+.5,.9);
    }
    public void finishTask()
    {
        endWork();requester=null;operation="";control=approach=null;getNavigation().stop();
        returning=distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(station))>1;
        returnTicks=0;setNoAi(true);if(pressTicks==0){entityData.set(ACTIVITY,0);entityData.set(PRESS_START,-1L);}
    }
    @Override public void tick()
    {
        if(level() instanceof net.minecraft.server.level.ServerLevel server&&com.projectseele.world.NervRouteRuntimeR52.claimed(server)
                &&!com.projectseele.world.NervOriginalActorsR52.mappedPersonnel(server))
        {getNavigation().stop();setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);setNoAi(true);}
        super.tick();
        if(level().isClientSide)
        {
            // Sitting down and getting up are drawn over a few ticks; someone first seen seated is seated at once.
            float to=com.projectseele.world.StaffGestureR66.seated(entityData.get(ACTIVITY))&&!isPassenger()?1:0;
            sitO=tickCount<3?to:sit;sit=tickCount<3?to:net.minecraft.util.Mth.approach(sit,to,.125F);return;
        }
        if(level() instanceof net.minecraft.server.level.ServerLevel server&&com.projectseele.world.NervRouteRuntimeR52.claimed(server)
                &&!com.projectseele.world.NervOriginalActorsR52.mappedPersonnel(server))return;
        if(settleTicks>0)
        {
            setNoAi(false);if(--settleTicks==0||onGround()){settleTicks=0;if(requester==null)setNoAi(true);}return;
        }
        if(requester!=null)NervStaffDialogue.tickTask(this,requester,operation,variant,control,approach,++taskTicks);
        else if(pressTicks>0){if(--pressTicks==0){entityData.set(ACTIVITY,0);entityData.set(PRESS_START,-1L);}}
        else if(returning)
        {
            // Never teleport a staff member through a locked door to restore a post.
            if(!level().hasChunkAt(station)||++returnTicks>240||distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(station))<.4)
            {returning=false;getNavigation().stop();setNoAi(true);entityData.set(ACTIVITY,0);setYRot(stationYaw);yBodyRot=stationYaw;setYHeadRot(stationYaw);}
            else if(returnTicks%20==1){setNoAi(false);entityData.set(ACTIVITY,1);getNavigation().moveTo(station.getX()+.5,station.getY(),station.getZ()+.5,.8);}
        }
        else if(!atWork&&tickCount%40==getId()%40)
        {
            var player=level().getNearestPlayer(this,7);if(player!=null){double dx=player.getX()-getX(),dz=player.getZ()-getZ();setYHeadRot((float)Math.toDegrees(Math.atan2(-dx,dz)));}
        }
    }
    public void pressing(){pressCount++;pressTicks=10;entityData.set(ACTIVITY,2);if(entityData.get(PRESS_START)<0)entityData.set(PRESS_START,level().getGameTime()-6);}
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand)
    {
        if(hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        if(player instanceof net.minecraft.server.level.ServerPlayer server)
        {greetedAt=level().getGameTime();NervStaffDialogue.greet(server,this);}
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override public boolean shouldRenderAtSqrDistance(double distance){return distance<72*72&&super.shouldRenderAtSqrDistance(distance);}
    @Override public boolean isPushable(){return busy();}
    @Override public void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);tag.putString("StaffId",memberId());tag.putString("StaffRole",role);tag.putString("StaffSkin",skin());tag.putLong("StaffStation",station.asLong());tag.putFloat("StaffStationYaw",stationYaw);
        // A reload cancels unconfirmed operations; it never repeats a physical press.
        tag.putBoolean("HadPendingStaffTask",busy());tag.putInt("StaffPressCount",pressCount);
        // R66: whoever sits at a console is found sitting there when the world is opened again.
        tag.putBoolean("StaffSeated",!busy()&&!returning&&com.projectseele.world.StaffGestureR66.seated(entityData.get(ACTIVITY)));
    }
    @Override public void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);entityData.set(MEMBER,tag.getString("StaffId"));role=tag.getString("StaffRole");String s=tag.getString("StaffSkin");entityData.set(SKIN,s.matches("[a-z0-9_]{1,40}")?s:"technician");station=BlockPos.of(tag.getLong("StaffStation"));stationYaw=tag.getFloat("StaffStationYaw");pressCount=tag.getInt("StaffPressCount");pressTicks=0;finishTask();
        if(tag.getBoolean("StaffSeated")){returning=false;entityData.set(ACTIVITY,com.projectseele.world.StaffGestureR66.SEATED);}
    }
}
