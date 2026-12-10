package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.LilithEntity;
import com.projectseele.entity.LilithSpearR66;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Static Terminal Dogma renderer. Public resources provide a clean-room
 * fallback; Kiki's reviewed geometry is loaded only from the local test pack.
 */
public final class LilithRenderer extends GeoEntityRenderer<LilithEntity>
{
    private static final ResourceLocation GEOMETRY = resource("geo/lilith.geo.json");
    private static final float MODEL_SCALE = 0.82F;
    private static final ResourceLocation FALLBACK_TEXTURE =
            minecraftResource("textures/block/white_concrete.png");
    private static final ResourceLocation ANIMATION =
            resource("animations/lilith.animation.json");
    private static final String[] LAYERS = {
            "lilith_body", "lilith_face_dark", "lilith_mask",
            "lilith_nails", "lilith_spear", "lilith_eyes"
    };
    private static final ResourceLocation PRIMARY_MESH =
            meshResource("lilith_body");
    /**
     * Her body once the spear is out of her (R66, episode 22): the mass of small legs below her waist become one
     * pair of legs. Private, like the body (tools/make_lilith_regrown.py): part "root" is the body above the cut,
     * vertex for vertex the same, and part "legs" the new lower body, drawn on the "legs" bone so it can grow.
     */
    private static final ResourceLocation REGROWN_MESH =
            meshResource("lilith_regrown");
    /** The cut's height in the mesh (its header's "legs_top"): the legs grow down from it. */
    private static final float LEGS_TOP = 243.771F;
    /** Ticks the legs take to grow once the fork is out of her: the rest of the draw (EvaLanceDrawR66). */
    private static final float GROW = com.projectseele.entity.LanceDrawPlanR66.END
            - com.projectseele.entity.LanceDrawPlanR66.FREE_AT;

    public LilithRenderer(EntityRendererProvider.Context context)
    {
        super(context, new LocalAddonGeoModel<>(GEOMETRY,
                FALLBACK_TEXTURE, ANIMATION));
        for (String layer : LAYERS)
        {
            // Her spear at the length a Unit wields it (LilithSpearR66), Kiki's own mesh scaled about its tip.
            ResourceLocation mesh = meshResource("lilith_spear".equals(layer) ? "lilith_spear_r66" : layer);
            ResourceLocation texture =
                    resource("textures/entity/" + layer + ".png");
            boolean body = "lilith_body".equals(layer), spear = "lilith_spear".equals(layer);
            if (spear)
            {
                this.addRenderLayer(new LocalTriangleMeshLayer<>(this,
                        entity -> EvaUnit01Renderer.lanceForkVariantR66("mesh/lilith_spear_r66", mesh, "root"), entity -> texture,
                        (entity, bone) -> entity.isSpearShown())
                {
                    @Override
                    public void renderForBone(PoseStack poseStack, LilithEntity animatable, GeoBone bone, RenderType renderType,
                                              MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick,
                                              int packedLight, int packedOverlay)
                    {
                        // Her frame at zero yaw is the model's with x and z turned (the loader mirrors x, her zero yaw
                        // turns half round); the pose is already scaled by her containment scale.
                        poseStack.pushPose();
                        poseStack.translate(-LilithSpearR66.PULL_X / MODEL_SCALE, LilithSpearR66.PULL_Y / MODEL_SCALE,
                                -LilithSpearR66.PULL_Z / MODEL_SCALE);
                        super.renderForBone(poseStack, animatable, bone, renderType, bufferSource, buffer, partialTick,
                                packedLight, packedOverlay);
                        poseStack.popPose();
                    }
                });
                continue;
            }
            this.addRenderLayer(new LocalTriangleMeshLayer<>(this,
                    entity -> body && grown(entity, 0) >= 0 ? REGROWN_MESH : mesh, entity -> texture,
                    (entity, bone) -> true));
        }
        this.shadowRadius = 0.0F;
    }
    @Override
    public void preRender(PoseStack poseStack, LilithEntity animatable,
                          BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource,
                          @Nullable VertexConsumer buffer,
                          boolean isReRender, float partialTick,
                          int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha)
    {
        float scale=MODEL_SCALE*animatable.getContainmentScale();
        poseStack.scale(scale,scale,scale);
        super.preRender(poseStack, animatable, model, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay,
                red, green, blue, alpha);
    }


    @Override
    public void renderRecursively(PoseStack poseStack, LilithEntity animatable, GeoBone bone,
                                  net.minecraft.client.renderer.RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha)
    {
        // The legs grow down out of her waist, swollen at first, as the fork leaves her chest. Set here, after the
        // animations have been applied to the bones, and for each Lilith drawn: the bone is shared by all of them.
        if ("legs".equals(bone.getName()))
        {
            float grown = grown(animatable, partialTick);
            float out = grown < 0 ? 1 : 1 - (1 - grown) * (1 - grown);
            bone.setPivotY(LEGS_TOP);
            bone.setScaleY(.15F + .85F * out);
            bone.setScaleX(1.2F - .2F * out);
            bone.setScaleZ(1.2F - .2F * out);
        }
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone,
                                  VertexConsumer buffer, int packedLight,
                                  int packedOverlay, float red, float green,
                                  float blue, float alpha)
    {
        if (LocalTriangleMeshLayer.hasPart(PRIMARY_MESH, "root"))
        {
            return;
        }
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight,
                packedOverlay, red, green, blue, alpha);
    }

    @Override
    public boolean shouldRender(LilithEntity entity, Frustum frustum,
                                double cameraX, double cameraY,
                                double cameraZ)
    {
        if (super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ))
        {
            return true;
        }
        // The local spear reaches the observation gallery while the crucified
        // wrists span almost the full 48-block containment chamber.
        double s=entity.getContainmentScale();
        // Her regrown legs hang 4.3 times her scale below the origin, into the lake.
        AABB visualBounds = new AABB(entity.getX() - 20*s,
                entity.getY() - 5*s, entity.getZ() - 44*s,
                entity.getX() + 20*s, entity.getY() + 30*s,
                entity.getZ() + 44*s);
        return frustum.isVisible(visualBounds);
    }

    @Override
    protected int getBlockLightLevel(LilithEntity entity, BlockPos floorProbe)
    {
        // The entity origin is at the lake. The mask and nailed wrists are
        // more than forty blocks above it in the full-size chamber.
        double scale = entity.getContainmentScale();
        BlockPos face = entity.blockPosition().offset(0,
                (int)Math.round(23.6 * scale), -(int)Math.round(2.4 * scale));
        return Math.max(super.getBlockLightLevel(entity, floorProbe),
                super.getBlockLightLevel(entity, face));
    }

    @Override
    public ResourceLocation getTextureLocation(LilithEntity entity)
    {
        return FALLBACK_TEXTURE;
    }


    /**
     * How far her legs have grown (0 to 1), or -1 while she has the mass of small legs: until her spear is out of
     * her (hidden, and, while a Unit draws it, the fork out of her chest), or without the private regrown mesh.
     */
    static float grown(LilithEntity lilith, float partial)
    {
        if (lilith.isSpearShown() || !LocalTriangleMeshLayer.hasPart(REGROWN_MESH, "legs")) return -1;
        float freed = com.projectseele.entity.EvaLanceDrawR66.freedTicks(lilith, partial);
        if (Float.isNaN(freed)) return 1;
        return freed < 0 ? -1 : Math.min(1, freed / GROW);
    }

    private static ResourceLocation meshResource(String layer)
    {
        return resource("mesh/" + layer + ".mesh.json");
    }

    @SuppressWarnings("removal")
    private static ResourceLocation resource(String path)
    {
        return new ResourceLocation(ProjectSeele.MODID, path);
    }

    @SuppressWarnings("removal")
    private static ResourceLocation minecraftResource(String path)
    {
        return new ResourceLocation("minecraft", path);
    }
}
