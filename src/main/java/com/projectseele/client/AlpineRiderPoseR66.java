package com.projectseele.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.registry.ModEntities;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Misato's Alpine is a low coupe and an upright seated player's head went through its roof. Owner 2026-12-10: show the
 * driver's upper body and lean it back so the head stays under the roof. The trunk and head lean back about the hip;
 * arms, legs and the line of sight keep the direction Superb Warfare's seated pose gives them.
 */
public final class AlpineRiderPoseR66
{
    /** Hip joint above the feet once the vehicle's rotations are applied: 12/16 of the model times PlayerRenderer's 0.9375. */
    private static final float HIP = 0.7031F;
    /** Degrees; -Dprojectseele.alpineLean overrides it for the test rig. */
    public static final float LEAN_DEG = Float.parseFloat(System.getProperty("projectseele.alpineLean", "30"));
    private static final float LEAN = LEAN_DEG * Mth.DEG_TO_RAD;
    /**
     * First-person eye drop while driving. At the seated eye height the windscreen header sat level with the eye, so the
     * roof hid everything above the horizon (the far view, the GeoFront); 0.12 lower the opening is about -10 to +23
     * degrees. -Dprojectseele.alpineEyeDrop overrides it for the test rig.
     */
    public static final float EYE_DROP = Float.parseFloat(System.getProperty("projectseele.alpineEyeDrop", "0.12"));
    private static final boolean DEBUG = Boolean.getBoolean("projectseele.alpinePoseDebug");
    private static long lastDebug;

    private AlpineRiderPoseR66() {}

    public static boolean riding(Entity rider)
    {
        Entity car = rider.getVehicle();
        return car != null && ModEntities.MISATO_CAR_R66 != null && car.getType() == ModEntities.MISATO_CAR_R66.get();
    }

    /** Called right after LivingEntityRenderer.setupRotations, where the vehicle's frame is applied and the front is -z. */
    public static void lean(LivingEntity rider, PoseStack pose)
    {
        if (!riding(rider)) return;
        pose.translate(0, HIP, 0);
        pose.mulPose(Axis.XP.rotation(LEAN));
        pose.translate(0, -HIP, 0);
        if (DEBUG && System.currentTimeMillis() - lastDebug > 2000)
        {
            lastDebug = System.currentTimeMillis();
            Entity car = rider.getVehicle();
            ProjectSeele.LOGGER.info("ALPINE_POSE rider {} feet-car {} lean {} car xRot {}", rider.getName().getString(),
                    String.format("%.3f", rider.getY() - car.getY()), LEAN_DEG, String.format("%.2f", car.getXRot()));
        }
    }

    /** Test rig only (-Dprojectseele.alpinePoseDebug=true): fog, camera and section state each 2 s while in first person. */
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = net.minecraftforge.api.distmarker.Dist.CLIENT)
    public static final class FogProbe
    {
        private static long last;

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST, receiveCanceled = true)
        public static void fog(net.minecraftforge.client.event.ViewportEvent.RenderFog event)
        {
            if (!DEBUG || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player == null || System.currentTimeMillis() - last < 2000) return;
            last = System.currentTimeMillis();
            var cam = event.getCamera();
            ProjectSeele.LOGGER.info("ALPINE_FOG riding {} firstPerson {} type {} near {} far {} canceled {} cam {} eyeBlock {} renderDist {} sections {}",
                    riding(mc.player), mc.options.getCameraType().isFirstPerson(), event.getType(),
                    String.format("%.1f", event.getNearPlaneDistance()), String.format("%.1f", event.getFarPlaneDistance()), event.isCanceled(),
                    cam.getPosition(), mc.level.getBlockState(cam.getBlockPosition()), mc.options.getEffectiveRenderDistance(),
                    mc.levelRenderer.getChunkStatistics());
        }
    }

    /** After the model's own setupAnim: undo the lean for the limbs and the head so only the trunk reclines. */
    public static void limbs(PlayerModel<?> model)
    {
        model.leftLeg.xRot += LEAN;
        model.rightLeg.xRot += LEAN;
        model.leftArm.xRot += LEAN;
        model.rightArm.xRot += LEAN;
        model.head.xRot += LEAN;
        model.hat.copyFrom(model.head);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
    }
}
