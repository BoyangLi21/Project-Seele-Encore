package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.entity.NervStaffEntity;
import com.projectseele.world.StaffReachR66;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * R66: a staff member's legs with knees while he sits on a low seat: the thighs come up level, the shins stay upright
 * and the soles stay on the floor where his feet are, so the legs go under a console instead of through it.
 * Two pieces of his own skin a leg, the plug pilot's pieces (PlugPilotLimbLayerR64). NervStaffRenderer hides the game's
 * straight legs meanwhile and draws the whole figure lower by what the thighs have risen (StaffReachR66.drop).
 */
public final class StaffLegLayerR66 extends RenderLayer<NervStaffEntity, PlayerModel<NervStaffEntity>>
{
    /** The game's own hip joints: 1.9 pixels either side, 12 down from the neck. */
    private static final float HIP_X = 1.9F;
    /** [right or left][upper or lower][skin or second layer] */
    private final ModelPart[][][] pieces = new ModelPart[2][2][2];

    public StaffLegLayerR66(RenderLayerParent<NervStaffEntity, PlayerModel<NervStaffEntity>> parent)
    {
        super(parent);
        for (int leg = 0; leg < 2; leg++)
            for (int lower = 0; lower < 2; lower++)
            {
                int down = lower * 6;
                pieces[leg][lower][0] = PlugPilotLimbLayerR64.piece(PlugPilotLimbLayerR64.SKIN[2 + leg][0], PlugPilotLimbLayerR64.SKIN[2 + leg][1] + down, 4, 0);
                pieces[leg][lower][1] = PlugPilotLimbLayerR64.piece(PlugPilotLimbLayerR64.OVER[2 + leg][0], PlugPilotLimbLayerR64.OVER[2 + leg][1] + down, 4, .25F);
            }
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, NervStaffEntity entity, float limbSwing, float limbSwingAmount,
                       float partial, float age, float headYaw, float headPitch)
    {
        float sit = Mth.lerp(partial, entity.sitO, entity.sit);
        if (sit <= 0 || entity.isInvisible()) return;
        float bend = Math.min(1, sit) * Mth.HALF_PI, sin = Mth.sin(bend), cos = Mth.cos(bend);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(NervStaffSkins.forStaff(entity).texture()));
        int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0);
        // The shin starts far enough above the knee to close its outer corner, a hair thinner so that the two pieces
        // share no surface; the thigh starts as far behind the hip, so that the seat is sat on to its back edge.
        float corner = Math.min(2, 2 * (float) Math.tan(bend / 2));
        for (int leg = 0; leg < 2; leg++)
        {
            float x = leg == 0 ? -HIP_X : HIP_X;
            draw(poses, buffer, light, overlay, pieces[leg][0], x, StaffReachR66.HIP, 0, cos, -sin, -corner, StaffReachR66.THIGH, 1);
            draw(poses, buffer, light, overlay, pieces[leg][1], x, StaffReachR66.HIP + StaffReachR66.THIGH * cos, -StaffReachR66.THIGH * sin, 1, 0, -corner, 6, .99F);
        }
    }

    /** One piece from a joint (pixels, the model's own frame) along a direction in the figure's middle plane. */
    private static void draw(PoseStack poses, VertexConsumer buffer, int light, int overlay, ModelPart[] piece, float x, float y, float z,
                             float down, float back, float start, float end, float thickness)
    {
        poses.pushPose();
        poses.translate(x / 16, (y + down * start) / 16, (z + back * start) / 16);
        // The piece hangs down its own Y: turn that onto the bone.
        poses.mulPose(new Quaternionf().rotationTo(0, 1, 0, 0, down, back));
        poses.scale(thickness, (end - start) / 6, thickness);
        piece[0].render(poses, buffer, light, overlay);
        piece[1].render(poses, buffer, light, overlay);
        poses.popPose();
    }
}
