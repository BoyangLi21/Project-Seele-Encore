package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.ClinicalRestEntity;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class ClinicalRestView {
    private ClinicalRestView() {}

    /*
     * Owner 12-10: lying on the ward bed the head sank into the pillow. Two causes, measured against ward_room_art.py's bed
     * (blanket top 0.719, pillow 0.770-0.796 over the head): HumanoidModel turns the head by the look pitch as if the body
     * stood, so the -67.5 degree pillow look tipped the head 67.5 degrees back into pillow and mattress; and the body's
     * centre line lay on the rest entity, 0.759, which put the jacket's back at 0.627 and the hair at 0.495. Now the body
     * is drawn 0.092 higher (back on the blanket), the head lies face up in line with the body (turning only sideways) and
     * sits 3.25 px forward of the neck, as a pillow props it: the hair at 0.78. The first-person eye stays where it was.
     */
    public static final float LIFT = 0.092F;
    /*
     * Owner 12-10 (second report): the head pressed against the headboard. Minecraft lays a sleeper with the feet 1.52 from
     * the rest entity toward the foot, so the 1.875 long body reached 0.005 past the head block's edge (the hat 0.034) and
     * into the headboard panel (its face 0.06 in from the edge). The body now lies 0.14 further toward the foot: hat 0.106 in,
     * a 0.045 gap to the panel, the head centred on the pillow (0.09-0.50), the soles 0.05 short of the footboard rail. The
     * head also sinks a little into the pillow: raised 2.5 px instead of 3.25, hair at 0.734 in a pillow 0.68-0.80.
     */
    private static final float FOOTWARD = 0.14F;
    private static final float HEAD_RAISE = 2.5F;
    private static final float HEAD_TURN = 30 * net.minecraft.util.Mth.DEG_TO_RAD;

    private static boolean lying(net.minecraft.world.entity.LivingEntity patient) {
        return patient.getVehicle() instanceof ClinicalRestEntity && patient.hasPose(net.minecraft.world.entity.Pose.SLEEPING);
    }

    /** Called just before LivingEntityRenderer.setupRotations. */
    public static void lift(net.minecraft.world.entity.LivingEntity patient, com.mojang.blaze3d.vertex.PoseStack pose) {
        if (!lying(patient)) return;
        var foot = ((ClinicalRestEntity) patient.getVehicle()).headward().getOpposite();
        pose.translate(foot.getStepX() * FOOTWARD, LIFT, foot.getStepZ() * FOOTWARD);
    }

    /**
     * After PlayerModel.setupAnim, for every player drawn. The model is shared, so a head moved for a patient is put back
     * for the next player. Returns whether the player lies on a ward bed.
     */
    public static boolean head(net.minecraft.client.model.PlayerModel<?> model, net.minecraft.world.entity.LivingEntity patient) {
        if (!lying(patient)) {
            if (model.head.z == -HEAD_RAISE) {
                model.head.z = 0;
                model.hat.copyFrom(model.head);
            }
            return false;
        }
        var foot = ((ClinicalRestEntity) patient.getVehicle()).headward().getOpposite();
        float turn = net.minecraft.util.Mth.wrapDegrees(patient.getViewYRot(Minecraft.getInstance().getFrameTime()) - foot.toYRot());
        model.head.xRot = 0;
        model.head.yRot = net.minecraft.util.Mth.clamp(turn * net.minecraft.util.Mth.DEG_TO_RAD, -HEAD_TURN, HEAD_TURN);
        model.head.zRot = 0;
        model.head.z = -HEAD_RAISE;
        model.hat.copyFrom(model.head);
        return true;
    }

    private static boolean atPillow() {
        var client = Minecraft.getInstance();
        return client.options.getCameraType().isFirstPerson() && client.getCameraEntity() == client.player
                && client.player != null && client.player.getVehicle() instanceof ClinicalRestEntity;
    }

    @SubscribeEvent public static void fieldOfView(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov() && atPillow()) {
            double halfAngle = Math.toRadians(event.getFOV() / 2);
            event.setFOV(2 * Math.toDegrees(Math.atan(0.90 * Math.tan(halfAngle))));
        }
    }

    @SubscribeEvent public static void restingHands(RenderHandEvent event) {
        if (atPillow()) event.setCanceled(true);
    }

    @SubscribeEvent public static void blockOutline(RenderHighlightEvent.Block event) {
        if (atPillow()) event.setCanceled(true);
    }

    @SubscribeEvent public static void crosshair(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id()) && atPillow())
            event.setCanceled(true);
    }
}
