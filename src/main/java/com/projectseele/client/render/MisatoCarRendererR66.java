package com.projectseele.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Misato's Alpine A310 (boitaloran's Sketchfab model, CC BY 4.0, reduced and painted blue): body, glass and four
 * wheels drawn from mesh JSON. The vehicle turns like Superb Warfare's own GeoVehicleRenderer.rotateVehicleAxis (yaw,
 * pitch, then roll about the rotate-offset height) so the picture matches its collision boxes, and the wheels follow
 * its VehicleModel: spin 1.5 x the wheel angle about x, front wheels steered by the rudder angle about y (radians).
 */
public final class MisatoCarRendererR66 extends EntityRenderer<Entity>
{
    private static final ResourceLocation BODY = new ResourceLocation(ProjectSeele.MODID, "mesh/misato_alpine_body.mesh.json");
    private static final ResourceLocation GLASS = new ResourceLocation(ProjectSeele.MODID, "mesh/misato_alpine_glass.mesh.json");
    private static final ResourceLocation WHEEL = new ResourceLocation(ProjectSeele.MODID, "mesh/misato_alpine_wheel.mesh.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "textures/entity/misato_alpine.png");
    /** The body mesh rests on its lowest point; lifting it this far puts the hubs at the wheel radius. */
    private static final float BODY_LIFT = 0.231F, WHEEL_RADIUS = 0.4212F;
    /**
     * The glass texel is a near-black blue-grey (40, 52, 60). At 0.42 it hid the driver from behind (owner 12-10, third
     * person); at 0.18 the driver shows and the windows still read as tinted glass.
     */
    private static final float GLASS_ALPHA = 0.18F;
    /** Hubs in the car's frame (+x left, +z front), measured from the mesh. */
    private static final float HUB_X = 0.97F, HUB_FRONT = 1.603F, HUB_REAR = -1.447F;
    private static final String VEHICLE = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    private static MethodHandle yaw, height, fakePitch, fakePitchO, roll, prevRoll, fakeRoll, fakeRollO,
            leftWheel, leftWheelO, rightWheel, rightWheelO, rudder, rudderO;
    private static boolean broken;

    public MisatoCarRendererR66(EntityRendererProvider.Context context)
    {
        super(context);
        shadowRadius = 1.4F;
    }

    @Override
    public ResourceLocation getTextureLocation(Entity entity)
    {
        return TEXTURE;
    }

    private static boolean lookingOutFromInside(Entity car)
    {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        Entity viewer = minecraft.getCameraEntity();
        return viewer != null && viewer.getVehicle() == car && minecraft.options.getCameraType().isFirstPerson();
    }

    @Override
    public void render(Entity car, float entityYaw, float partial, PoseStack poses, MultiBufferSource buffers, int light)
    {
        if (!bind())
        {
            super.render(car, entityYaw, partial, poses, buffers, light);
            return;
        }
        try
        {
            float h = (float) (double) height.invoke(car);
            poses.pushPose();
            poses.rotateAround(Axis.YP.rotationDegrees(-(float) yaw.invoke(car, partial) + 180), 0, h, 0);
            float pitch = Mth.lerp(partial, car.xRotO + (float) fakePitchO.invoke(car), car.getXRot() + (float) fakePitch.invoke(car));
            poses.rotateAround(Axis.XP.rotationDegrees(-pitch), 0, h, 0);
            float tilt = Mth.lerp(partial, (float) prevRoll.invoke(car) + (float) fakeRollO.invoke(car), (float) roll.invoke(car) + (float) fakeRoll.invoke(car));
            poses.rotateAround(Axis.ZP.rotationDegrees(-tilt), 0, h, 0);
            // the meshes face +z; Superb Warfare's turn leaves the vehicle's front on -z
            poses.mulPose(Axis.YP.rotationDegrees(180));
            poses.pushPose();
            poses.translate(0, BODY_LIFT, 0);
            LocalTriangleMeshLayer.renderStandalone(poses, buffers, BODY, TEXTURE, light, OverlayTexture.NO_OVERLAY);
            // Owner 12-10: from the driver's seat the far view and the GeoFront were missing behind the windscreen. Under the
            // shader pack the far passes compare against depth, and translucent glass in front of the camera breaks that either
            // way, so the glass is left out while this car's rider looks through it in first person.
            if (!lookingOutFromInside(car))
                LocalTriangleMeshLayer.renderStandaloneTranslucent(poses, buffers, GlassType.GLASS, GLASS, light, OverlayTexture.NO_OVERLAY, GLASS_ALPHA);
            poses.popPose();
            float left = 1.5F * Mth.lerp(partial, (float) leftWheelO.invoke(car), (float) leftWheel.invoke(car));
            float right = 1.5F * Mth.lerp(partial, (float) rightWheelO.invoke(car), (float) rightWheel.invoke(car));
            float steer = Mth.lerp(partial, (float) rudderO.invoke(car), (float) rudder.invoke(car));
            wheel(poses, buffers, light, HUB_X, HUB_FRONT, steer, left, false);
            wheel(poses, buffers, light, -HUB_X, HUB_FRONT, steer, right, true);
            wheel(poses, buffers, light, HUB_X, HUB_REAR, 0, left, false);
            wheel(poses, buffers, light, -HUB_X, HUB_REAR, 0, right, true);
            poses.popPose();
        }
        catch (Throwable error)
        {
            broken = true;
            ProjectSeele.LOGGER.error("Misato's car: Superb Warfare's vehicle state could not be read", error);
        }
        super.render(car, entityYaw, partial, poses, buffers, light);
    }

    /**
     * Owner 12-10: through the windows the driver was not there. The glass wrote depth, so whenever it reached the screen
     * before the driver (draw order differs between worlds and under the shader pack's buffering) it hid him. The glass
     * now only tints: entity translucent without depth writes.
     */
    private static final class GlassType extends net.minecraft.client.renderer.RenderType
    {
        static final net.minecraft.client.renderer.RenderType GLASS = create("entity_translucent",
                com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 256, true, true,
                CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(TEXTURE, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(true));

        private GlassType()
        {
            super("projectseele_alpine_glass", com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,
                    com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 256, true, true, () -> {}, () -> {});
        }
    }

    /** The wheel mesh is the left front wheel; a right wheel is the same wheel turned round its hub. */
    private static void wheel(PoseStack poses, MultiBufferSource buffers, int light, float x, float z, float steer, float spin, boolean right)
    {
        poses.pushPose();
        poses.translate(x, WHEEL_RADIUS, z);
        if (steer != 0) poses.mulPose(Axis.YP.rotation(steer));
        poses.mulPose(Axis.XP.rotation(spin));
        if (right) poses.mulPose(Axis.YP.rotationDegrees(180));
        poses.translate(0, -WHEEL_RADIUS, 0);
        LocalTriangleMeshLayer.renderStandalone(poses, buffers, WHEEL, TEXTURE, light, OverlayTexture.NO_OVERLAY);
        poses.popPose();
    }

    private static boolean bind()
    {
        if (yaw != null) return true;
        if (broken) return false;
        try
        {
            Class<?> type = Class.forName(VEHICLE, true, MisatoCarRendererR66.class.getClassLoader());
            var lookup = MethodHandles.publicLookup();
            MethodType f = MethodType.methodType(float.class);
            yaw = lookup.findVirtual(type, "getYaw", MethodType.methodType(float.class, float.class));
            height = lookup.findVirtual(type, "getRotateOffsetHeight", MethodType.methodType(double.class));
            fakePitch = lookup.findVirtual(type, "getFakePitch", f);
            fakePitchO = lookup.findVirtual(type, "getFakePitchO", f);
            roll = lookup.findVirtual(type, "getRoll", f);
            prevRoll = lookup.findVirtual(type, "getPrevRoll", f);
            fakeRoll = lookup.findVirtual(type, "getFakeRoll", f);
            fakeRollO = lookup.findVirtual(type, "getFakeRollO", f);
            leftWheel = lookup.findVirtual(type, "getLeftWheelRot", f);
            leftWheelO = lookup.findVirtual(type, "getLeftWheelRotO", f);
            rightWheel = lookup.findVirtual(type, "getRightWheelRot", f);
            rightWheelO = lookup.findVirtual(type, "getRightWheelRotO", f);
            rudder = lookup.findVirtual(type, "getRudderRot", f);
            rudderO = lookup.findVirtual(type, "getRudderRotO", f);
            return true;
        }
        catch (ReflectiveOperationException | LinkageError error)
        {
            broken = true;
            yaw = null;
            ProjectSeele.LOGGER.error("Misato's car: Superb Warfare's VehicleEntity accessors not found", error);
            return false;
        }
    }
}
