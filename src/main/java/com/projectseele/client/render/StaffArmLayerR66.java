package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.entity.NervStaffEntity;
import com.projectseele.world.StaffArmsR66;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.joml.Quaternionf;

/**
 * R66: a staff member's arms with elbows while he works a console (StaffArmsR66), in two pieces of his own skin each,
 * the plug pilot's pieces (PlugPilotLimbLayerR64). NervStaffRenderer hides the game's straight arms meanwhile.
 */
public final class StaffArmLayerR66 extends RenderLayer<NervStaffEntity, PlayerModel<NervStaffEntity>>
{
    private static final int[][] OVER = {{40, 32}, {48, 48}};
    /** [wide or slim][right or left][upper or lower][skin or second layer] */
    private final ModelPart[][][][] pieces = new ModelPart[2][2][2][2];

    public StaffArmLayerR66(RenderLayerParent<NervStaffEntity, PlayerModel<NervStaffEntity>> parent)
    {
        super(parent);
        for (int slim = 0; slim < 2; slim++)
            for (int arm = 0; arm < 2; arm++)
                for (int lower = 0; lower < 2; lower++)
                {
                    int down = lower * 6, width = 4 - slim;
                    pieces[slim][arm][lower][0] = PlugPilotLimbLayerR64.piece(PlugPilotLimbLayerR64.SKIN[arm][0], PlugPilotLimbLayerR64.SKIN[arm][1] + down, width, 0);
                    pieces[slim][arm][lower][1] = PlugPilotLimbLayerR64.piece(OVER[arm][0], OVER[arm][1] + down, width, .25F);
                }
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, NervStaffEntity entity, float limbSwing, float limbSwingAmount,
                       float partial, float age, float headYaw, float headPitch)
    {
        StaffArmsR66 arms = entity.arms;
        if (arms == null || !arms.drawn || entity.isInvisible()) return;
        var skin = NervStaffSkins.forStaff(entity);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(skin.texture()));
        int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0);
        for (int i = 0; i < 2; i++)
        {
            ModelPart[][] arm = pieces[skin.slim() ? 1 : 0][i];
            float[] up = direction(arms.shoulder[i], arms.elbow[i]), fore = direction(arms.elbow[i], arms.hand[i]);
            // The upper piece starts two pixels above the joint, as the game's arm does. The lower one starts far enough
            // behind the elbow to close its outer corner, a hair thinner so that the two do not share a surface.
            float cos = Math.max(-.2F, Math.min(1, up[0] * fore[0] + up[1] * fore[1] + up[2] * fore[2]));
            float corner = Math.min(2, 2 * (float) Math.sqrt((1 - cos) / (1 + cos)));
            draw(poses, buffer, light, overlay, arm[0], arms.shoulder[i], up, -2, 4, 1);
            draw(poses, buffer, light, overlay, arm[1], arms.elbow[i], fore, -corner, 6, .99F);
        }
    }

    private static float[] direction(float[] from, float[] to)
    {
        float length = Math.max(1e-4F, com.projectseele.world.StaffReachR66.distance(from, to));
        return new float[]{(to[0] - from[0]) / length, (to[1] - from[1]) / length, (to[2] - from[2]) / length};
    }

    private static void draw(PoseStack poses, VertexConsumer buffer, int light, int overlay, ModelPart[] piece, float[] joint, float[] along,
                             float start, float end, float thickness)
    {
        poses.pushPose();
        poses.translate((joint[0] + along[0] * start) / 16, (joint[1] + along[1] * start) / 16, (joint[2] + along[2] * start) / 16);
        // The piece hangs down its own Y: turn that onto the bone.
        poses.mulPose(new Quaternionf().rotationTo(0, 1, 0, along[0], along[1], along[2]));
        poses.scale(thickness, (end - start) / 6, thickness);
        piece[0].render(poses, buffer, light, overlay);
        piece[1].render(poses, buffer, light, overlay);
        poses.popPose();
    }
}
