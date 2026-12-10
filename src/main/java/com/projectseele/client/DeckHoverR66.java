package com.projectseele.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.world.DeckConsoleBlockR66;
import com.projectseele.world.DeckPartBlockR66;
import com.projectseele.world.DeckPartsR66;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66: aiming at a console of the rebuilt bridge. A console block holds several keys, so the outline is drawn round
 * the one key a click would press (the same reading of the line of sight as DeckConsoleBlockR66.use), and its name
 * stands under the crosshair. Off a key the block's ordinary outline is left as it is.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class DeckHoverR66
{
    /** Edges of a box whose corner i takes the high side on axis k when bit k of i is set. */
    private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    public static final IGuiOverlay OVERLAY = (gui, graphics, partial, width, height) ->
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || mc.player == null || mc.player.isSpectator()) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var key = aimed(hit.getBlockPos(), partial);
        if (key == null) return;
        graphics.drawCenteredString(gui.getFont(), name(key), width / 2, height / 2 + 12, 0xFFE8D2A0);
    };

    private DeckHoverR66() {}

    private static DeckPartsR66.Control aimed(BlockPos at, float partial)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        var state = mc.level.getBlockState(at);
        if (!(state.getBlock() instanceof DeckConsoleBlockR66 console)) return null;
        return console.keyAt(state, at, mc.player.getEyePosition(partial), mc.player.getViewVector(partial));
    }

    /** The screens' keys keep the old buttons' ids; what they switch is named as display.battleScreens has it. */
    private static Component name(DeckPartsR66.Control key)
    {
        boolean classic = !key.id().equals("screen_city") && key.id().startsWith("screen_") && !SeeleConfig.battleScreensEnabled();
        return Component.translatable("deck.projectseele.control." + key.id() + (classic ? ".classic" : ""));
    }

    @SubscribeEvent
    public static void block(RenderHighlightEvent.Block event)
    {
        Minecraft mc = Minecraft.getInstance();
        BlockPos at = event.getTarget().getBlockPos();
        var key = aimed(at, event.getPartialTick());
        if (key == null || mc.level == null) return;
        double[][] corners = DeckPartsR66.corners(key, DeckPartBlockR66.turns(mc.level.getBlockState(at)));
        Vec3 camera = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        for (int[] edge : EDGES)
        {
            double[] a = corners[edge[0]], b = corners[edge[1]];
            float nx = (float) (b[0] - a[0]), ny = (float) (b[1] - a[1]), nz = (float) (b[2] - a[2]);
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length < 1e-6F) continue;
            for (double[] p : new double[][] {a, b})
                lines.vertex(pose.pose(), (float) (at.getX() + p[0] - camera.x), (float) (at.getY() + p[1] - camera.y), (float) (at.getZ() + p[2] - camera.z))
                        .color(1F, .82F, .45F, .9F).normal(pose.normal(), nx / length, ny / length, nz / length).endVertex();
        }
        event.setCanceled(true);
    }
}
