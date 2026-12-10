package com.projectseele.client.visual;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.projectseele.ProjectSeele;
import com.projectseele.client.BattleMapClientR66;
import com.projectseele.client.SachielPrologueClientR66;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Locale;

/**
 * R66 review tool (-Dprojectseele.frameFlickerDiagR66=true): finds flicker without eyes on the screen (the owner,
 * 2026-12-04: the screen kept flashing through the UN prologue seen from the command room). Every finished frame is
 * read back small and reduced to 48 x 27 cells, each cell's mean brightness and the roughness inside it. A frame is
 * logged when it differs from the frame before it far more than the last second's frames did (step), when it is the
 * odd one between two frames that are alike (blip), or when the picture turns rough at once (a temporal filter that
 * lost its history shows its raw, noisy frame); each line says whether a NERV broadcast pass was drawn just before
 * that frame. Every five seconds a summary: how many frames, how many of them after a pass, and how many of each
 * were odd. A late frame alone moves the picture further (a large step) but leaves it as smooth as before and is
 * not a blip. What is usual is the median of the last 60 frames, so a moving camera or a rough picture is no alarm.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class FrameFlickerDiagR66
{
    private static final boolean ON = Boolean.getBoolean("projectseele.frameFlickerDiagR66");
    private static final int READ_W = 480, READ_H = 270, CELL = 10, W = READ_W / CELL, H = READ_H / CELL;
    private static TextureTarget small;
    private static ByteBuffer pixels;
    private static final float[][] CELLS = new float[3][W * H];
    private static final float[] LUMA = new float[3], ROUGH = new float[3];
    private static final int[] PASSES = new int[3];
    private static long frames, summaryAt;
    private static final double[] STEPS = new double[60], ROUGHS = new double[60];
    private static int seen, seenAfterPass, odd, oddAfterPass, lines;

    private FrameFlickerDiagR66() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void frame(TickEvent.RenderTickEvent event)
    {
        if (!ON || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        RenderTarget main = mc.getMainRenderTarget();
        if (small == null)
        {
            small = new TextureTarget(READ_W, READ_H, false, Minecraft.ON_OSX);
            pixels = MemoryUtil.memAlloc(READ_W * READ_H * 4);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, small.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, READ_W, READ_H, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, small.frameBufferId);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 1);
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
        pixels.clear();
        GL11.glReadPixels(0, 0, READ_W, READ_H, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        main.bindWrite(true);

        int cur = (int) (frames % 3), before = (int) ((frames + 2) % 3), before2 = (int) ((frames + 1) % 3);
        reduce(cur);
        PASSES[cur] = BattleMapClientR66.passCount();
        frames++;
        if (frames < 3) return;
        // The frame before this one is judged, now that both its neighbours are known.
        double in = difference(before2, before), out = difference(before, cur), across = difference(before2, cur);
        double blip = Math.min(in, out) - across;
        double rough = ROUGH[before];
        boolean afterPass = PASSES[before] != PASSES[before2];
        int at = (int) (frames % STEPS.length);
        long known = Math.min(frames - 3, STEPS.length);
        double usualStep = known == 0 ? in : median(STEPS, (int) known), usualRough = known == 0 ? rough : median(ROUGHS, (int) known);
        STEPS[at] = in;
        ROUGHS[at] = rough;
        boolean step = in > Math.max(1.5, usualStep * 4), blipped = blip > Math.max(1.0, usualStep * 2), roughened = rough > usualRough * 1.15 + .3;
        seen++;
        if (afterPass) seenAfterPass++;
        if (step || blipped || roughened)
        {
            odd++;
            if (afterPass) oddAfterPass++;
            if (lines++ < 12)
                ProjectSeele.LOGGER.info(String.format(Locale.ROOT, "Frame flicker diag: frame %d%s%s%s%s step %.2f (usual %.2f) blip %.2f brightness %.1f > %.1f > %.1f roughness %.2f (usual %.2f)%s",
                        frames - 2, step ? " STEP" : "", blipped ? " BLIP" : "", roughened ? " ROUGH" : "", afterPass ? " after a broadcast pass" : "",
                        in, usualStep, blip, LUMA[before2], LUMA[before], LUMA[cur], rough, usualRough,
                        SachielPrologueClientR66.running() ? String.format(Locale.ROOT, " prologue t=%.0f", SachielPrologueClientR66.elapsed(0)) : ""));
        }
        long now = System.nanoTime();
        if (summaryAt == 0) summaryAt = now;
        if (now - summaryAt >= 5_000_000_000L)
        {
            ProjectSeele.LOGGER.info(String.format(Locale.ROOT, "Frame flicker diag: %d frames in 5 s, %d odd; %d of them after a broadcast pass, %d odd; usual step %.2f roughness %.2f%s",
                    seen, odd, seenAfterPass, oddAfterPass, usualStep, usualRough, SachielPrologueClientR66.directed() ? " (prologue, directed)" : ""));
            summaryAt = now;
            seen = seenAfterPass = odd = oddAfterPass = lines = 0;
        }
    }

    /** The frame just read, as cells of mean brightness (0-255), and the mean spread of brightness inside a cell. */
    private static void reduce(int slot)
    {
        float[] cells = CELLS[slot];
        double total = 0, spread = 0;
        for (int cy = 0; cy < H; cy++)
            for (int cx = 0; cx < W; cx++)
            {
                double sum = 0, squares = 0;
                for (int y = cy * CELL; y < cy * CELL + CELL; y++)
                {
                    int row = (y * READ_W + cx * CELL) * 4;
                    for (int x = 0; x < CELL; x++)
                    {
                        int i = row + x * 4;
                        double l = .299 * (pixels.get(i) & 255) + .587 * (pixels.get(i + 1) & 255) + .114 * (pixels.get(i + 2) & 255);
                        sum += l;
                        squares += l * l;
                    }
                }
                double mean = sum / (CELL * CELL);
                cells[cy * W + cx] = (float) mean;
                total += mean;
                spread += Math.sqrt(Math.max(0, squares / (CELL * CELL) - mean * mean));
            }
        LUMA[slot] = (float) (total / (W * H));
        ROUGH[slot] = (float) (spread / (W * H));
    }

    private static double median(double[] values, int count)
    {
        double[] sorted = java.util.Arrays.copyOf(values, count);
        java.util.Arrays.sort(sorted);
        return sorted[count / 2];
    }

    private static double difference(int a, int b)
    {
        double sum = 0;
        for (int i = 0; i < W * H; i++) sum += Math.abs(CELLS[a][i] - CELLS[b][i]);
        return sum / (W * H);
    }
}
