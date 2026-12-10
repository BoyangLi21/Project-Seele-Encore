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
