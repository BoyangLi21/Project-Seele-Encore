package com.projectseele.client.render;

import com.projectseele.entity.NervStaffEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

public final class NervStaffRenderer extends MobRenderer<NervStaffEntity,PlayerModel<NervStaffEntity>>
{
    private static final class StaffModel extends PlayerModel<NervStaffEntity>
    {
        /** R66: how far a seated man's head turns from his shoulders, degrees. */
        private static final float SEATED_HEAD_TURN=60F;
        private final float shoulder;
        StaffModel(net.minecraft.client.model.geom.ModelPart root,boolean slim){super(root,slim);shoulder=slim?com.projectseele.world.StaffReachR66.SHOULDER_SLIM:com.projectseele.world.StaffReachR66.SHOULDER;}
        /** R66: console work: the trunk leans about the hips and StaffArmLayerR66 draws the arms with elbows. */
        private void work(NervStaffEntity entity,float time,float sit)
        {
            int packed=entity.gesture();
            boolean working=com.projectseele.world.StaffGestureR66.working(packed);
            rightArm.visible=leftArm.visible=rightSleeve.visible=leftSleeve.visible=true;
            if(entity.arms==null){if(!working)return;entity.arms=new com.projectseele.world.StaffArmsR66();}
            var arms=entity.arms;
            if(!working&&!arms.drawn)return;
            float partial=time-entity.tickCount;var at=entity.pressTarget();
            var feet=entity.getPosition(partial);
            float[] target=com.projectseele.world.StaffReachR66.local(at.getX()+com.projectseele.world.StaffGestureR66.offset(packed,0)-feet.x,
                    at.getY()+com.projectseele.world.StaffGestureR66.offset(packed,1)-feet.y+com.projectseele.world.StaffReachR66.drop(sit)/16,
                    at.getZ()+com.projectseele.world.StaffGestureR66.offset(packed,2)-feet.z,
                    net.minecraft.util.Mth.rotLerp(partial,entity.yBodyRotO,entity.yBodyRot));
            arms.update(time,packed,entity.level().getGameTime()-entity.gestureStart()+partial,entity.getId(),target,
                    com.projectseele.world.StaffArmsR66.hanging(rightArm.xRot,rightArm.yRot,rightArm.zRot),
                    com.projectseele.world.StaffArmsR66.hanging(leftArm.xRot,leftArm.yRot,leftArm.zRot),shoulder);
            if(!arms.drawn)return;
            float[] neck=com.projectseele.world.StaffReachR66.lean(0,0,0,arms.forward,arms.over);
            body.setPos(neck[0],neck[1],neck[2]);head.setPos(neck[0],neck[1],neck[2]);
            body.xRot=arms.forward;body.yRot=0;body.zRot=arms.over;
            rightArm.visible=leftArm.visible=rightSleeve.visible=leftSleeve.visible=false;
            jacket.copyFrom(body);hat.copyFrom(head);
        }
        @Override public void setupAnim(NervStaffEntity entity,float swing,float amount,float time,float yaw,float pitch)
        {
            float sit=net.minecraft.util.Mth.lerp(time-entity.tickCount,entity.sitO,entity.sit);
            // The model is shared, and the game sets back neither of these: it must happen before super copies the body
            // into the jacket and the head into the hat, or the outer layer keeps the lean of whoever was drawn before.
            body.x=body.z=head.x=head.z=body.zRot=0;
            super.setupAnim(entity,swing,amount,time,yaw,pitch);
            // R66: on a low seat StaffLegLayerR66 draws the legs with knees, and the hands lie on the thighs.
            rightLeg.visible=leftLeg.visible=rightPants.visible=leftPants.visible=sit<=0;
            if(sit>0)
            {
                rightArm.xRot=net.minecraft.util.Mth.lerp(sit,rightArm.xRot,-.72F);leftArm.xRot=net.minecraft.util.Mth.lerp(sit,leftArm.xRot,-.72F);
                rightArm.zRot=net.minecraft.util.Mth.lerp(sit,rightArm.zRot,-.06F);leftArm.zRot=net.minecraft.util.Mth.lerp(sit,leftArm.zRot,.06F);
                rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);
                // His body stays turned to his console (the director holds it there), so the head that follows a
                // passer-by must stop where a neck does: it used to turn right round to somebody behind the seat.
                float limit=net.minecraft.util.Mth.lerp(sit,180F,SEATED_HEAD_TURN);
                head.yRot=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw),-limit,limit)*net.minecraft.util.Mth.DEG_TO_RAD;hat.copyFrom(head);
            }
            work(entity,time,sit);
            hat.visible=!java.util.Set.of("misato","ritsuko","maya","fuyutsuki","saegusa","kuga").contains(entity.skin());
            float reach=entity.pressBlend(time-entity.tickCount);
            if(reach>0)
            {
                var target=net.minecraft.world.phys.Vec3.atCenterOf(entity.pressTarget());
                var state=entity.level().getBlockState(entity.pressTarget());
                var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
                if(state.getBlock() instanceof com.projectseele.world.DeckPartBlockR66)target=target.add(net.minecraft.world.phys.Vec3.atLowerCornerOf(state.getValue(facing).getNormal()).scale(-.15)).add(0,.2,0);
                else if(state.hasProperty(facing))target=target.add(net.minecraft.world.phys.Vec3.atLowerCornerOf(state.getValue(facing).getNormal()).scale(.38));
                boolean low=target.y-entity.getY()<1;
                if(low)
                {
                    body.xRot+=.45F*reach;body.y+=3.2F*reach;head.y+=4.2F*reach;
                    rightArm.y+=3.2F*reach;leftArm.y+=3.2F*reach;rightArm.z-=2.4F*reach;leftArm.z-=2.4F*reach;
                    rightLeg.z+=4*reach;leftLeg.z+=4*reach;rightLeg.y+=.2F*reach;leftLeg.y+=.2F*reach;
                }
                double angle=Math.toRadians(entity.yBodyRot);
                var forward=new net.minecraft.world.phys.Vec3(-Math.sin(angle),0,Math.cos(angle));
                var right=new net.minecraft.world.phys.Vec3(-Math.cos(angle),0,-Math.sin(angle));
                var shoulder=entity.position().add(right.scale(.3125)).add(forward.scale(low?.15:0)).add(0,low?1.175:1.375,0);
                var delta=target.subtract(shoulder);double ahead=delta.dot(forward),side=delta.dot(right);
                float pitchTarget=(float)-Math.atan2(Math.hypot(ahead,side),-delta.y);
                rightArm.xRot=net.minecraft.util.Mth.lerp(reach,rightArm.xRot,net.minecraft.util.Mth.clamp(pitchTarget,-2.6F,-.1F));
                rightArm.yRot=net.minecraft.util.Mth.lerp(reach,rightArm.yRot,(float)Math.atan2(side,Math.max(.01,ahead)));
                rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);jacket.copyFrom(body);
                rightPants.copyFrom(rightLeg);leftPants.copyFrom(leftLeg);hat.copyFrom(head);
            }
        }
    }
    private final PlayerModel<NervStaffEntity> slim,regular;
    public NervStaffRenderer(EntityRendererProvider.Context context)
    {
        super(context,new StaffModel(context.bakeLayer(ModelLayers.PLAYER),false),.35F);regular=model;slim=new StaffModel(context.bakeLayer(ModelLayers.PLAYER_SLIM),true);
        addLayer(new NervStaffAccessoryLayer(this));
        addLayer(new StaffArmLayerR66(this));
        addLayer(new StaffLegLayerR66(this));
    }
    /** R66: seated on a low seat the whole figure is as much lower as its thighs have come up (StaffReachR66.drop). */
    @Override protected void scale(NervStaffEntity entity,PoseStack pose,float partial)
    {
        float sit=net.minecraft.util.Mth.lerp(partial,entity.sitO,entity.sit);
        if(sit>0)pose.translate(0,com.projectseele.world.StaffReachR66.drop(sit)/16,0);
    }
    @Override public ResourceLocation getTextureLocation(NervStaffEntity entity){return NervStaffSkins.forStaff(entity).texture();}
    @Override public void render(NervStaffEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light)
    {
        model=NervStaffSkins.forStaff(entity).slim()?slim:regular;super.render(entity,yaw,partial,pose,buffers,light);
    }
    @Override protected boolean shouldShowName(NervStaffEntity entity){return super.shouldShowName(entity)&&entity.distanceToSqr(net.minecraft.client.Minecraft.getInstance().player)<144;}
}
