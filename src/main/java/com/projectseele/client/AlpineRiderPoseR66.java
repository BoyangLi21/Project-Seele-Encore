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
    /**
     * Owner 12-10 (second report): the head still came through the roof, and the rig shots show it too. Measured from the
     * meshes in the car frame: the seat point is 0.15 below the car origin, the roof lining over the head 1.49-1.52, the
     * outer roof 1.54, the side windows 1.01-1.41, the cushion 0.57 and the footwell floor 0.26. At 30 degrees and full size
     * the head top reached 1.66. Now 40 degrees, the rider drawn 0.12 lower and at 0.95 size: head top 1.38 (1.44 looking up
     * about 27 degrees), the head fills the side windows, the thighs stay above the floor (0.29). Superb Warfare places the
     * rider; these act on the picture only. -Dprojectseele.alpineLean / alpineDrop / alpineScale override them for the rig.
     */
    public static final float LEAN_DEG = Float.parseFloat(System.getProperty("projectseele.alpineLean", "40"));
    private static final float LEAN = LEAN_DEG * Mth.DEG_TO_RAD;
    private static final float DROP = Float.parseFloat(System.getProperty("projectseele.alpineDrop", "0.12"));
    private static final float SCALE = Float.parseFloat(System.getProperty("projectseele.alpineScale", "0.95"));
    /**
     * Owner 12-10 (third report): from outside the driver sat in the back, seen through the quarter window behind the B
     * pillar. Superb Warfare's seat point (0.20 behind the car origin) lies at the foot of the backrest, and the 40 degree
     * recline about the hip carried the head another 0.43 back, to 0.63 behind the origin, between the front and rear seats.
     * The picture now moves 0.55 forward: the hip sits on the cushion 0.35 ahead of the origin, the head (0.08 behind) is in
     * the door window in front of the headrest, the hands reach the wheel (0.43-0.57 ahead). The first-person eye stays on
     * the seat point. -Dprojectseele.alpineForward overrides it for the rig.
     */
    private static final float FORWARD = Float.parseFloat(System.getProperty("projectseele.alpineForward", "0.55"));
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
        pose.translate(0, -DROP, -FORWARD);
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(0, HIP, 0);
        pose.mulPose(Axis.XP.rotation(LEAN));
        pose.translate(0, -HIP, 0);
        if (DEBUG && System.currentTimeMillis() - lastDebug > 2000)
        {
            lastDebug = System.currentTimeMillis();
            Entity car = rider.getVehicle();
            double feet = rider.getY() - car.getY() - DROP;
            // Head top with the head held upright: hip, trunk to the neck, then the 8 px head and its 0.5 px hat (x 0.9375/16).
            double head = feet + SCALE * (HIP + HIP * Math.cos(LEAN) + 0.4980);
            // Seat point along the car's heading (+ ahead of the car origin) and to its left.
            double yaw = car.getYRot() * Mth.DEG_TO_RAD, dx = rider.getX() - car.getX(), dz = rider.getZ() - car.getZ();
            double ahead = -Math.sin(yaw) * dx + Math.cos(yaw) * dz, left = Math.cos(yaw) * dx + Math.sin(yaw) * dz;
            ProjectSeele.LOGGER.info("ALPINE_POSE rider {} feet-car {} seat ahead {} left {} drawn feet {} hip ahead {} head top {} lean {} scale {} car xRot {}",
                    rider.getName().getString(), String.format("%.3f", rider.getY() - car.getY()), String.format("%.3f", ahead),
                    String.format("%.3f", left), String.format("%.3f", feet), String.format("%.3f", ahead + FORWARD),
                    String.format("%.3f", head), LEAN_DEG, SCALE, String.format("%.2f", car.getXRot()));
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
